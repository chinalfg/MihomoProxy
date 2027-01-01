package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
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
