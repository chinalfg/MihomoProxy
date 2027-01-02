package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"strconv"
	"strings"
	"testing"
)

// 重启被吞（进程没换）必须明示失败并自动重试一次，不假成功。
func TestTriggerRestartAndWaitDetectsSwallowedRestart(t *testing.T) {
	s, _ := structureTestState(t, syncedSample)
	cb := &fakeCallbacks{}
	s.cb = cb
	s.setRunning(true)
	s.ext.pid = 4242 // 真外部进程在跑，但 RestartVPN 不换代次/pid
	_, err := s.triggerRestartAndWait(5 * 1000000000)
	if err == nil || !strings.Contains(err.Error(), "未生效") {
		t.Fatalf("expected swallowed-restart error, got %v", err)
	}
	if cb.restarts.Load() != 2 {
		t.Fatalf("restarts=%d want 2 (retry once)", cb.restarts.Load())
	}
}

// 代次变化 = 真重启，回报成功。
func TestTriggerRestartAndWaitGenChangeOK(t *testing.T) {
	s, _ := structureTestState(t, syncedSample)
	s.cb = &genBumpCallbacks{s: s}
	s.setRunning(true)
	s.ext.pid = 4242
	restarted, err := s.triggerRestartAndWait(5 * 1000000000)
	if err != nil || !restarted {
		t.Fatalf("restarted=%v err=%v", restarted, err)
	}
}

type genBumpCallbacks struct{ s *appState }

func (g *genBumpCallbacks) StartVPN() error { return nil }
func (g *genBumpCallbacks) StopVPN() error  { return nil }
func (g *genBumpCallbacks) RestartVPN() error {
	g.s.coreGen.Add(1)
	g.s.ext.pid = 4243
	return nil
}

// 模式热切换：PATCH 后回读校验，内核没改模式必须报错。
func TestCtlPatchModeVerifies(t *testing.T) {
	mode := "rule"
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method == http.MethodPatch {
			var body map[string]string
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["mode"] == "global" {
				mode = "global"
			}
			w.WriteHeader(204)
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"mode": mode})
	}))
	defer srv.Close()
	oldPort := ctlPort
	ctlPort, _ = strconv.Atoi(strings.TrimPrefix(srv.URL, "http://127.0.0.1:"))
	defer func() { ctlPort = oldPort }()
	s, _ := structureTestState(t, syncedSample)
	if err := s.ctlPatchMode("global"); err != nil {
		t.Fatalf("patch global: %v", err)
	}
	if err := s.ctlPatchMode("direct"); err == nil {
		t.Fatal("expected verify failure when core ignores mode")
	}
}

// 节点就绪判定：有 provider 时空组/选中不存在 = 未就绪。
func TestNodesReady(t *testing.T) {
	empty := []proxyGroupItem{{Name: "国外代理", Type: "Selector", All: nil},
		{Name: "国内直连", Type: "Selector", Now: "DIRECT", All: []string{"DIRECT"}}}
	if nodesReady(empty, true) {
		t.Fatal("empty group with providers must not be ready")
	}
	if !nodesReady(empty, false) {
		t.Fatal("no providers: inline config ready immediately")
	}
	full := []proxyGroupItem{{Name: "国外代理", Type: "Selector", Now: "hk-1", All: []string{"hk-1"}},
		{Name: "GLOBAL", Type: "Selector", All: nil}}
	if !nodesReady(full, true) {
		t.Fatal("filled groups (GLOBAL ignored) must be ready")
	}
	stale := []proxyGroupItem{{Name: "国外代理", Type: "Selector", Now: "gone", All: []string{"hk-1"}}}
	if nodesReady(stale, true) {
		t.Fatal("selected node missing must not be ready")
	}
}

// waitNodesReady：provider 填充中先空后满，等到满才返回；
// 一直空则超时明示未就绪，不假成功。
func TestWaitNodesReady(t *testing.T) {
	calls := 0
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method == http.MethodPut {
			w.WriteHeader(204)
			return
		}
		calls++
		all := []string{}
		if calls >= 3 {
			all = []string{"hk-1"}
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"proxies": map[string]any{
			"国外代理": map[string]any{"type": "Selector", "now": "hk-1", "all": all},
		}})
	}))
	defer srv.Close()
	oldPort := ctlPort
	ctlPort, _ = strconv.Atoi(strings.TrimPrefix(srv.URL, "http://127.0.0.1:"))
	defer func() { ctlPort = oldPort }()
	markCtlUp()
	cfg := "proxy-providers:\n  sub:\n    type: http\n    url: https://example.com/sub\nproxy-groups:\n  - name: 国外代理\n    type: select\n    include-all: true\nrules:\n  - MATCH,国外代理\n"
	s, _ := structureTestState(t, cfg)
	if err := os.WriteFile(s.activePath, []byte(cfg), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := s.waitNodesReady(5 * 1000000000); err != nil {
		t.Fatalf("wait fill: %v", err)
	}
	// 一直空：短超时明示
	calls = -100
	if err := s.waitNodesReady(1200 * 1000000); err == nil || !strings.Contains(err.Error(), "节点未就绪") {
		t.Fatalf("expected not-ready error, got %v", err)
	}
}
