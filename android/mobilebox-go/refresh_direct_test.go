package mobilebox

import (
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
)

// 「活人」场景：代理集合只有 1 条 http 条目、meta source_url 为空
// （滞后），单条更新必须按条目 url 直连拉取并同步回 meta，
// 不能因 meta 空失败/禁用；环境代理指向死地址也不影响（直连）。
func TestRefreshDerivesURLFromMainProviderWhenMetaEmpty(t *testing.T) {
	var hits atomic.Int32
	srv := subServer(t, structureSampleV2, &hits, nil)
	content := `mixed-port: 7890
mode: rule
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-providers:
  活人:
    type: http
    url: ` + srv.URL + `
    interval: 3600
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1, DIRECT]
    use: [活人]
rules:
  - MATCH,PROXY
`
	s, path := structureTestState(t, content)
	if s.meta["sub"]["source_url"] != "" {
		t.Fatalf("fixture meta should start empty: %v", s.meta["sub"])
	}
	// 卡片口径：listProfiles 派生 source_url 并同步回 meta，
	// 前端按钮不再因 meta 空禁用。
	item := s.listProfiles()["profiles"].([]map[string]any)[0]
	if item["source_url"] != srv.URL {
		t.Fatalf("listProfiles source_url = %v, want derived %v", item["source_url"], srv.URL)
	}
	if got := s.meta["sub"]["source_url"]; got != srv.URL {
		t.Fatalf("meta source_url after list = %v, want synced %v", got, srv.URL)
	}
	// 再把 meta 清空模拟滞后，单条更新仍按条目直连（死代理环境）。
	s.meta["sub"]["source_url"] = ""
	t.Setenv("HTTP_PROXY", "http://127.0.0.1:1")
	t.Setenv("HTTPS_PROXY", "http://127.0.0.1:1")
	restarted, warnings, err := s.refreshProfileInternal("sub")
	if err != nil {
		t.Fatalf("refresh with empty meta: %v", err)
	}
	if hits.Load() != 1 {
		t.Fatalf("subscription hits = %d, want 1 direct fetch", hits.Load())
	}
	if got := s.meta["sub"]["source_url"]; got != srv.URL {
		t.Fatalf("meta source_url after refresh = %v, want synced %v", got, srv.URL)
	}
	if raw := readProfile(t, path); !strings.Contains(raw, "us-1") {
		t.Fatalf("fresh subscription not applied:\n%s", raw)
	}
	// 内核未运行必须明示需启动，不能静默假装生效。
	if restarted {
		t.Fatal("restarted=true while kernel stopped")
	}
	if !notesContain(warnings, "内核未运行") || !notesContain(warnings, "启动内核后才生效") {
		t.Fatalf("warnings should say kernel not running: %v", warnings)
	}
}

// meta 滞后为旧链接、条目已换新链接：条目优先，旧链接不被拉。
func TestRefreshProviderURLWinsOverStaleMeta(t *testing.T) {
	var hits atomic.Int32
	srv := subServer(t, structureSampleV2, &hits, nil)
	s, path := structureTestState(t, structureSample)
	pointMainProviderAt(t, path, srv.URL)
	s.meta["sub"]["source_url"] = "https://example.com/old-sub"
	if _, _, err := s.refreshProfileInternal("sub"); err != nil {
		t.Fatalf("refresh: %v", err)
	}
	if hits.Load() != 1 {
		t.Fatalf("hits = %d, want provider url fetched once", hits.Load())
	}
	if got := s.meta["sub"]["source_url"]; got != srv.URL {
		t.Fatalf("meta source_url = %v, want synced to provider %v", got, srv.URL)
	}
}

// 全部更新同口径：meta 空但条目有链接的配置不跳过；
// 真没链接（无 http 条目、meta 空）的才 skipped。
func TestRefreshAllDerivesURLFromMainProvider(t *testing.T) {
	var hits atomic.Int32
	srv := subServer(t, structureSampleV2, &hits, nil)
	s, path := structureTestState(t, structureSample)
	pointMainProviderAt(t, path, srv.URL)
	s.meta["sub"]["source_url"] = ""
	if err := os.WriteFile(filepath.Join(s.profilesDir, "local.yaml"),
		[]byte("mixed-port: 7890\nproxies: []\nrules:\n  - MATCH,DIRECT\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	s.meta["local"] = map[string]any{"source_url": ""}
	req := httptest.NewRequest(http.MethodPost, "/api/profiles/refresh-all", nil)
	rec := httptest.NewRecorder()
	s.handleRefreshAll(rec, req)
	if rec.Code != 200 {
		t.Fatalf("refresh-all -> %d %s", rec.Code, rec.Body.String())
	}
	var out map[string]any
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if out["total"] != float64(2) || out["success"] != float64(1) ||
		out["skipped"] != float64(1) || out["failed"] != float64(0) {
		t.Fatalf("summary = %v", out)
	}
	if hits.Load() != 1 {
		t.Fatalf("hits = %d, want 1", hits.Load())
	}
	if got := s.meta["sub"]["source_url"]; got != srv.URL {
		t.Fatalf("meta source_url = %v, want synced %v", got, srv.URL)
	}
}

// 保存代理集合区：http 条目 proxy 缺失/为空自动写 DIRECT 并提示；
// 显式代理组保留原样并提示经它拉取、没代理可能拉不下。
func TestStructureSaveProviderProxyDirectNormalization(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	code, out := structurePut(t, s, `{"sections":{"proxy-providers":{`+
		`"活人":{"type":"http","url":"https://example.com/a","interval":3600},`+
		`"空代理":{"type":"http","url":"https://example.com/b","interval":3600,"proxy":""},`+
		`"经组":{"type":"http","url":"https://example.com/c","interval":3600,"proxy":"PROXY"},`+
		`"本地":{"type":"file","path":"./providers/local.yaml"}}}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	if strings.Count(raw, "proxy: DIRECT") != 2 {
		t.Fatalf("missing/empty proxy should become DIRECT x2:\n%s", raw)
	}
	if !strings.Contains(raw, "proxy: PROXY") {
		t.Fatalf("explicit proxy group not preserved:\n%s", raw)
	}
	notes := outNotes(out)
	if !notesContain(notes, "「活人」未填 proxy，已自动写 DIRECT") ||
		!notesContain(notes, "「空代理」未填 proxy，已自动写 DIRECT") {
		t.Fatalf("notes missing DIRECT normalization: %v", notes)
	}
	if !notesContain(notes, "「经组」经「PROXY」拉取") ||
		!notesContain(notes, "没代理可能拉不下") {
		t.Fatalf("notes missing explicit-proxy warning: %v", notes)
	}
	// 保存响应明示生效状态：active 但内核未运行。
	if out["active"] != true || out["kernel_running"] != false || out["restarted"] != false {
		t.Fatalf("save state fields = %v", out)
	}
	if !notesContain(outStringList(out, "warnings"), "内核未运行") {
		t.Fatalf("warnings should say kernel not running: %v", out["warnings"])
	}
}

// 更新后内核运行中：等重启完成才回报 restarted；重启失败进
// warnings 明示新节点可能未生效，不假装成功。
func TestRefreshRestartsRunningKernelAndSurfacesFailure(t *testing.T) {
	srv := subServer(t, structureSampleV2, nil, nil)
	s, path := structureTestState(t, structureSample)
	pointMainProviderAt(t, path, srv.URL)
	s.meta["sub"]["source_url"] = ""
	cb := &fakeCallbacks{}
	s.cb = cb
	s.setRunning(true)
	restarted, warnings, err := s.refreshProfileInternal("sub")
	if err != nil {
		t.Fatalf("refresh: %v", err)
	}
	if !restarted || cb.restarts.Load() != 1 {
		t.Fatalf("restarted=%v restarts=%d warnings=%v", restarted, cb.restarts.Load(), warnings)
	}
	if notesContain(warnings, "内核未运行") || notesContain(warnings, "重启失败") {
		t.Fatalf("unexpected warnings on clean restart: %v", warnings)
	}

	// 第二轮：条目已被新原文覆盖（V2 无 provider），meta 兜底仍可拉；
	// 重启失败必须明示。
	cb.err = errors.New("boom")
	restarted, warnings, err = s.refreshProfileInternal("sub")
	if err != nil {
		t.Fatalf("refresh with restart failure should not fail fetch: %v", err)
	}
	if !notesContain(warnings, "内核重启失败") || !notesContain(warnings, "可能未生效") {
		t.Fatalf("restart failure not surfaced: restarted=%v warnings=%v", restarted, warnings)
	}
}

// 非当前配置更新：不重启内核，warnings 明示启用后生效。
func TestRefreshInactiveProfileSaysActivateToApply(t *testing.T) {
	srv := subServer(t, structureSampleV2, nil, nil)
	s, path := structureTestState(t, structureSample)
	pointMainProviderAt(t, path, srv.URL)
	s.meta["sub"]["source_url"] = ""
	s.mu.Lock()
	s.profileState["active"] = "other"
	s.mu.Unlock()
	restarted, warnings, err := s.refreshProfileInternal("sub")
	if err != nil {
		t.Fatalf("refresh: %v", err)
	}
	if restarted || !notesContain(warnings, "不是当前使用配置") ||
		!notesContain(warnings, "启用该配置后生效") {
		t.Fatalf("restarted=%v warnings=%v", restarted, warnings)
	}
}
