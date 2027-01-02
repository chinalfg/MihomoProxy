package mobilebox

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"gopkg.in/yaml.v3"
)

// 后端全面自检补测：空覆盖/假开关/缓存毒化/坏值落盘等回归。

func auditPut(t *testing.T, handler func(http.ResponseWriter, *http.Request), body string) *httptest.ResponseRecorder {
	t.Helper()
	rec := httptest.NewRecorder()
	handler(rec, httptest.NewRequest(http.MethodPut, "/api/x", strings.NewReader(body)))
	return rec
}

// 配置资源里的 JS 脚本与 JS 覆写一样不进 compose 缓存：脚本用
// 计数器模拟 Date/随机，每次 compose 必须真跑。
func TestComposeCacheBypassesResourceScripts(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	isolateResources(t, s)
	res := ProfileResources{Scripts: []ScriptItem{{
		Name: "counter", Enabled: true,
		Content: "var n = (globalThis.__n = (globalThis.__n || 0) + 1); function main(c) { c['x-count'] = n; return c; }",
	}}}
	// goja 每次新建 VM，globalThis 不跨 compose；改用时间戳字段验证
	// 缓存不回旧结果：脚本把 mixed-port 写成当前毫秒尾数，两次
	// compose 间隔后结果应变化。确定性地验证则看缓存表不增长。
	res.Scripts[0].Content = "function main(c) { c['mixed-port'] = 7891; return c; }"
	if err := saveProfileResources("sub", res); err != nil {
		t.Fatal(err)
	}
	composeCacheMu.Lock()
	composeCache = map[string]struct {
		out      []byte
		warnings []string
	}{}
	composeCacheMu.Unlock()
	raw := []byte("mixed-port: 7890\nproxies: []\nrules:\n  - MATCH,DIRECT\n")
	out, _ := composeConfig("sub", raw)
	if !strings.Contains(string(out), "7891") {
		t.Fatalf("script not applied:\n%s", out)
	}
	composeCacheMu.Lock()
	n := len(composeCache)
	composeCacheMu.Unlock()
	if n != 0 {
		t.Fatalf("JS script result entered compose cache (%d entries), stale result would be served", n)
	}
}

// 空覆写启用拒绝；缺 override 字段不清空现有覆写；显式 null 才关。
func TestOverrideEmptyAndMissingField(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	isolateResources(t, s)
	if err := saveGlobalOverride(&GlobalOverride{Name: "keep", Enabled: true, Kind: "yaml", Content: "mode: global\n"}); err != nil {
		t.Fatal(err)
	}
	rec := auditPut(t, s.handleOverride, `{}`)
	if rec.Code != 400 {
		t.Fatalf("missing override field -> %d, want 400", rec.Code)
	}
	if ov := loadGlobalOverride(); ov == nil || ov.Name != "keep" {
		t.Fatalf("override cleared by empty body: %+v", ov)
	}
	rec = auditPut(t, s.handleOverride, `{"override":{"name":"x","enabled":true,"kind":"yaml","content":"  "}}`)
	if rec.Code != 400 {
		t.Fatalf("empty enabled override -> %d, want 400: %s", rec.Code, rec.Body.String())
	}
	if ov := loadGlobalOverride(); ov == nil || ov.Name != "keep" {
		t.Fatalf("override replaced by empty enabled: %+v", ov)
	}
	rec = auditPut(t, s.handleOverride, `{"override":null}`)
	if rec.Code != 200 || loadGlobalOverride() != nil {
		t.Fatalf("explicit null should clear: %d %s", rec.Code, rec.Body.String())
	}
}

// resources/global-rules 缺字段不清空，显式空才清。
func TestResourcesMissingFieldDoesNotClear(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	isolateResources(t, s)
	res := ProfileResources{Filters: []FilterItem{{Label: "hk", Regex: "hk"}}}
	if err := saveProfileResources("sub", res); err != nil {
		t.Fatal(err)
	}
	if err := saveGlobalRules([]AddedRule{{Type: "DOMAIN", Value: "a.example", Target: "DIRECT", Position: "prepend"}}); err != nil {
		t.Fatal(err)
	}
	if rec := auditPut(t, s.handleResources, `{"profile":"sub"}`); rec.Code != 400 {
		t.Fatalf("resources missing field -> %d, want 400", rec.Code)
	}
	if len(loadProfileResources("sub").Filters) != 1 {
		t.Fatal("resources cleared by missing field")
	}
	if rec := auditPut(t, s.handleGlobalRules, `{"profile":"sub"}`); rec.Code != 400 {
		t.Fatalf("global-rules missing field -> %d, want 400", rec.Code)
	}
	if len(loadGlobalRules()) != 1 {
		t.Fatal("global rules cleared by missing field")
	}
	if rec := auditPut(t, s.handleResources, `{"profile":"sub","resources":{}}`); rec.Code != 200 {
		t.Fatalf("explicit empty resources -> %d %s", rec.Code, rec.Body.String())
	}
	if !loadProfileResources("sub").isEmpty() {
		t.Fatal("explicit empty resources should clear")
	}
	if rec := auditPut(t, s.handleGlobalRules, `{"profile":"sub","rules":[]}`); rec.Code != 200 {
		t.Fatalf("explicit empty rules -> %d %s", rec.Code, rec.Body.String())
	}
	if len(loadGlobalRules()) != 0 {
		t.Fatal("explicit empty rules should clear")
	}
}

// kernel-settings：空提交/未知字段/错类型/坏 CIDR/坏 dns_mode 全拒，
// 且不落盘不重启（profileState 不被污染）。
func TestKernelSettingsValidation(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	for _, body := range []string{
		`{}`,
		`{"bogus_field":true}`,
		`{"dns_enable":"yes"}`,
		`{"nameserver":"223.5.5.5"}`,
		`{"nameserver":[123]}`,
		`{"dns_mode":"bogus"}`,
		`{"fake_ip_range":"not-a-cidr"}`,
		`{"nameserver_policy":{"a.example":123}}`,
		`{"sniff_tls":1}`,
	} {
		rec := auditPut(t, s.handleKernelSettings, body)
		if rec.Code != 400 {
			t.Fatalf("kernel-settings %s -> %d, want 400: %s", body, rec.Code, rec.Body.String())
		}
	}
	if _, ok := s.profileState["kernel_settings"]; ok {
		t.Fatalf("invalid kernel settings persisted: %v", s.profileState["kernel_settings"])
	}
	rec := auditPut(t, s.handleKernelSettings, `{"dns_enable":true,"dns_mode":"redir-host","fake_ip_range":"198.18.0.1/16","nameserver":["223.5.5.5"],"dns_configured":true}`)
	if rec.Code != 200 {
		t.Fatalf("valid kernel settings -> %d %s", rec.Code, rec.Body.String())
	}
	// 分组恢复（只传标志 false）仍可用
	rec = auditPut(t, s.handleKernelSettings, `{"dns_configured":false}`)
	if rec.Code != 200 {
		t.Fatalf("group reset -> %d %s", rec.Code, rec.Body.String())
	}
}

// PATCH /configs 参数坏值拒绝且不落盘；好值正常存（端口转 int64）。
func TestPatchConfigsValueValidation(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	patch := func(body string) *httptest.ResponseRecorder {
		rec := httptest.NewRecorder()
		req := httptest.NewRequest(http.MethodPatch, "/api/mihomo/configs", strings.NewReader(body))
		s.handleMihomoProxy(rec, req)
		return rec
	}
	for _, body := range []string{
		`{"mixed-port":"abc"}`,
		`{"mixed-port":99999}`,
		`{"mixed-port":-1}`,
		`{"mixed-port":7890.5}`,
		`{"allow-lan":"yes"}`,
		`{"log-level":"verbose"}`,
	} {
		if rec := patch(body); rec.Code != 400 {
			t.Fatalf("PATCH %s -> %d, want 400: %s", body, rec.Code, rec.Body.String())
		}
	}
	if ov := s.cfgOverrides(); len(ov) != 0 {
		t.Fatalf("invalid cfg overrides persisted: %v", ov)
	}
	if rec := patch(`{"mixed-port":7892,"allow-lan":true,"log-level":"DEBUG"}`); rec.Code != 204 {
		t.Fatalf("valid PATCH -> %d %s", rec.Code, rec.Body.String())
	}
	ov := s.cfgOverrides()
	if ov["mixed-port"] != int64(7892) || ov["allow-lan"] != true || ov["log-level"] != "debug" {
		t.Fatalf("cfg overrides = %v", ov)
	}
	// null 删除恢复跟随配置仍可用
	if rec := patch(`{"mixed-port":null}`); rec.Code != 204 {
		t.Fatalf("null PATCH -> %d", rec.Code)
	}
	if _, ok := s.cfgOverrides()["mixed-port"]; ok {
		t.Fatal("null should delete cfg override")
	}
}

// 导入：链接+内容双填拒绝；{} 空配置拒绝；同名连导不覆盖。
func TestImportGuards(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	isolateResources(t, s)
	post := func(body string) *httptest.ResponseRecorder {
		rec := httptest.NewRecorder()
		s.handleImport(rec, httptest.NewRequest(http.MethodPost, "/api/profiles/import", strings.NewReader(body)))
		return rec
	}
	if rec := post(`{"url":"https://example.com/sub","content":"proxies: []\n"}`); rec.Code != 400 {
		t.Fatalf("url+content -> %d, want 400", rec.Code)
	}
	if rec := post(`{"name":"empty","content":"{}\n"}`); rec.Code != 400 {
		t.Fatalf("empty {} import -> %d, want 400: %s", rec.Code, rec.Body.String())
	}
	// 粘贴 {} 同样拒绝，原文件不动
	before := readProfile(t, path)
	rec := httptest.NewRecorder()
	s.handleRawPut(rec, httptest.NewRequest(http.MethodPut, "/api/profiles/sub/raw",
		strings.NewReader(`{"content":"{}\n"}`)), "sub")
	if rec.Code != 400 || readProfile(t, path) != before {
		t.Fatalf("raw {} -> %d, file changed=%v", rec.Code, readProfile(t, path) != before)
	}
	// 同名导入两次：第二份加后缀，第一份原文不被覆盖
	content := "mixed-port: 7890\nproxies: []\nrules:\n  - MATCH,DIRECT\n"
	name1, _, err := s.addProfile("dup", content, "", nil, "", 0)
	if err != nil {
		t.Fatal(err)
	}
	content2 := "mixed-port: 7899\nproxies: []\nrules:\n  - MATCH,DIRECT\n"
	name2, _, err := s.addProfile("dup", content2, "", nil, "", 0)
	if err != nil {
		t.Fatal(err)
	}
	if name1 == name2 {
		t.Fatalf("duplicate import reused name %q", name1)
	}
	raw1, _ := os.ReadFile(filepath.Join(s.profilesDir, name1+".yaml"))
	if !strings.Contains(string(raw1), "7890") {
		t.Fatalf("first profile overwritten:\n%s", raw1)
	}
}

// 节点链接重名去重连生成名一起查：A、A、A-2 不重名。
func TestNormalizeSubscriptionNameDedup(t *testing.T) {
	link := func(name string) string {
		return "ss://YWVzLTEyOC1nY206cHc@203.0.113.1:8388#" + name
	}
	out := normalizeSubscription(link("A") + "\n" + link("A") + "\n" + link("A-2") + "\n")
	var doc map[string]any
	if err := yaml.Unmarshal([]byte(out), &doc); err != nil {
		t.Fatal(err)
	}
	seen := map[string]bool{}
	for _, p := range doc["proxies"].([]any) {
		name := itemName(p)
		if seen[name] {
			t.Fatalf("duplicate proxy name %q in:\n%s", name, out)
		}
		seen[name] = true
	}
	if len(seen) != 3 {
		t.Fatalf("names = %v", seen)
	}
}

// 配额头负数/溢出钳制。
func TestParseUserInfoClamps(t *testing.T) {
	info := parseUserInfo("upload=-5; download=10; total=100; expire=1893456000")
	if info == nil || info.Upload != 0 || info.Download != 10 {
		t.Fatalf("negative upload not clamped: %+v", info)
	}
	info = parseUserInfo("upload=1e30; download=1e30; total=1e30; expire=1893456000")
	if info == nil || info.Upload > 1<<62 || info.Upload+info.Download < 0 {
		t.Fatalf("overflow not clamped: %+v", info)
	}
	if parseUserInfo("upload=-1; download=-2; total=0; expire=0") != nil {
		t.Fatal("all-negative quota should be nil")
	}
}

// 脚本/图标集拉取：超限拒绝不截断；图标集非 http 拒绝；直连不吃环境代理。
func TestScriptAndIconFetchGuards(t *testing.T) {
	big := strings.Repeat("x", (1<<20)+10)
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(big))
	}))
	defer srv.Close()
	t.Setenv("HTTP_PROXY", "http://127.0.0.1:1")
	t.Setenv("HTTPS_PROXY", "http://127.0.0.1:1")
	s := &appState{}
	rec := httptest.NewRecorder()
	s.handleScriptFetch(rec, httptest.NewRequest(http.MethodPost, "/api/resources/script/fetch",
		strings.NewReader(fmt.Sprintf(`{"url":%q}`, srv.URL+"/big.js"))))
	if rec.Code != 400 || !strings.Contains(rec.Body.String(), "超过 1MB") {
		t.Fatalf("oversized script -> %d %s", rec.Code, rec.Body.String())
	}
	rec = httptest.NewRecorder()
	s.handleIconSetFetch(rec, httptest.NewRequest(http.MethodPost, "/api/resources/icons/fetch",
		strings.NewReader(`{"url":"file:///etc/passwd"}`)))
	if rec.Code != 400 {
		t.Fatalf("file:// icon set -> %d, want 400", rec.Code)
	}
	// 正常小脚本经直连拉取成功（环境代理是死地址）
	okSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("function main(c) { return c; }"))
	}))
	defer okSrv.Close()
	rec = httptest.NewRecorder()
	s.handleScriptFetch(rec, httptest.NewRequest(http.MethodPost, "/api/resources/script/fetch",
		strings.NewReader(fmt.Sprintf(`{"url":%q}`, okSrv.URL+"/ok.js"))))
	if rec.Code != 200 {
		t.Fatalf("script fetch direct -> %d %s", rec.Code, rec.Body.String())
	}
}

// 表单十区逐区原样保存往返：每区单独 PUT GET 回来的草稿都应 200，
// 计数不变（proxy-providers 会被规范化补 proxy:DIRECT，计数仍同）。
func TestStructureTenSectionsRoundtrip(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	isolateResources(t, s)
	for _, section := range structureSections {
		out := structureGet(t, s)
		sections, _ := out["sections"].(map[string]any)
		draft, err := json.Marshal(map[string]any{
			"sections": map[string]any{section: sections[section]},
		})
		if err != nil {
			t.Fatal(err)
		}
		code, resp := structurePut(t, s, string(draft))
		if code != 200 {
			t.Fatalf("PUT section %s unchanged -> %d %v", section, code, resp)
		}
	}
	out := structureGet(t, s)
	counts, _ := out["counts"].(map[string]any)
	want := map[string]float64{
		"global": 5, "dns": 3, "sniffer": 1, "listeners": 1, "proxies": 2,
		"proxy-providers": 1, "proxy-groups": 2, "rules": 3,
		"rule-providers": 1, "sub-rules": 1,
	}
	for section, n := range want {
		if counts[section] != n {
			t.Fatalf("after roundtrip counts[%s] = %v, want %v", section, counts[section], n)
		}
	}
	raw := readProfile(t, path)
	if !strings.Contains(raw, "proxy: DIRECT") {
		t.Fatalf("provider proxy DIRECT normalization missing:\n%s", raw)
	}
	if !strings.Contains(raw, "hk-1") || !strings.Contains(raw, "MATCH,PROXY") {
		t.Fatalf("roundtrip lost content:\n%s", raw)
	}
}

// 空区显式保存语义：dns/sniffer null 删区；proxies 清空但组还引用
// 节点时校验拦截不落盘（空覆盖不静默断网）。
func TestStructureEmptySectionSemantics(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	isolateResources(t, s)
	code, resp := structurePut(t, s, `{"sections":{"dns":null,"sniffer":null}}`)
	if code != 200 {
		t.Fatalf("PUT dns/sniffer null -> %d %v", code, resp)
	}
	raw := readProfile(t, path)
	if strings.Contains(raw, "nameserver:") || strings.Contains(raw, "sniffer:") {
		t.Fatalf("null sections not deleted:\n%s", raw)
	}
	before := raw
	code, resp = structurePut(t, s, `{"sections":{"proxies":[]}}`)
	if code != 400 {
		t.Fatalf("PUT proxies [] with group refs -> %d %v, want 400", code, resp)
	}
	if readProfile(t, path) != before {
		t.Fatal("blocked empty-proxies save still wrote file")
	}
}

// 模式热切换：运行中 PATCH mode 存档 + 热转发内核 PATCH /configs，
// 不重启；坏 mode 拒绝且不落盘；停机只存档。
func TestModeHotSwitch(t *testing.T) {
	// ctlPatchMode 现在 PATCH 后会回读 /configs 校验（0edc227 起），
	// 单槽 atomic.Store 会被紧跟的 GET 覆盖，必须累积请求列表。
	var reqMu sync.Mutex
	var reqs []string
	lastMode := ""
	record := func(s string) { reqMu.Lock(); reqs = append(reqs, s); reqMu.Unlock() }
	allReqs := func() string {
		reqMu.Lock()
		defer reqMu.Unlock()
		return strings.Join(reqs, "\n")
	}
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		body, _ := io.ReadAll(r.Body)
		record(r.Method + " " + r.URL.Path + " " + string(body))
		// ctlPatchMode PATCH 后回读 GET /configs 校验真生效：
		// 返回最近一次 PATCH 的 mode，否则校验失败走重启兜底。
		if r.Method == http.MethodGet && r.URL.Path == "/configs" {
			reqMu.Lock()
			mode := lastMode
			reqMu.Unlock()
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"mode":"` + mode + `"}`))
			return
		}
		if r.Method == http.MethodPatch && r.URL.Path == "/configs" {
			var p struct {
				Mode string `json:"mode"`
			}
			if json.Unmarshal(body, &p) == nil && p.Mode != "" {
				reqMu.Lock()
				lastMode = p.Mode
				reqMu.Unlock()
			}
		}
		w.WriteHeader(204)
	}))
	defer srv.Close()
	oldPort := ctlPort
	u, err := url.Parse(srv.URL)
	if err != nil {
		t.Fatal(err)
	}
	ctlPort, _ = strconv.Atoi(u.Port())
	markCtlUp()
	t.Cleanup(func() { ctlPort = oldPort; markCtlUp() })

	s, _ := structureTestState(t, structureSample)
	cb := &fakeCallbacks{}
	s.cb = cb
	s.setRunning(true)
	patch := func(body string) int {
		rec := httptest.NewRecorder()
		s.handleMihomoProxy(rec, httptest.NewRequest(http.MethodPatch,
			"/api/mihomo/configs", strings.NewReader(body)))
		return rec.Code
	}
	if code := patch(`{"mode":"bogus"}`); code != 400 {
		t.Fatalf("bad mode -> %d, want 400", code)
	}
	if s.savedMode() != "" {
		t.Fatalf("bad mode persisted: %q", s.savedMode())
	}
	if code := patch(`{"mode":"GLOBAL"}`); code != 204 {
		t.Fatalf("mode global -> %d, want 204", code)
	}
	if s.savedMode() != "global" {
		t.Fatalf("savedMode = %q, want global", s.savedMode())
	}
	deadline := time.Now().Add(3 * time.Second)
	for {
		if v := allReqs(); strings.Contains(v, `"mode":"global"`) {
			if !strings.Contains(v, "PATCH /configs ") {
				t.Fatalf("hot patch = %q", v)
			}
			break
		}
		if time.Now().After(deadline) {
			t.Fatalf("kernel never got hot mode patch, got %v", allReqs())
		}
		time.Sleep(10 * time.Millisecond)
	}
	if cb.restarts.Load() != 0 {
		t.Fatalf("mode switch restarted core %d times, want hot switch only", cb.restarts.Load())
	}
	// 停机切模式：只存档不转发不报错
	s.setRunning(false)
	reqMu.Lock()
	reqs = nil
	reqMu.Unlock()
	if code := patch(`{"mode":"direct"}`); code != 204 || s.savedMode() != "direct" {
		t.Fatalf("stopped mode switch code=%d saved=%q", code, s.savedMode())
	}
}
