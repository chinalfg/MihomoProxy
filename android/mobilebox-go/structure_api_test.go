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
	"time"
)

var errQuotaStub = errors.New("订阅响应中没有 subscription-userinfo 流量信息")

const structureSample = `# 订阅原文注释
mixed-port: 7890
allow-lan: false
mode: rule
log-level: info
tun:
  enable: true
  stack: system
dns:
  enable: true
  listen: :1053
  nameserver:
    - 223.5.5.5
sniffer:
  enable: true
listeners:
  - name: in-socks
    type: socks
    port: 10808
proxies:
  - name: hk-1 # 香港节点注释
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
  - name: jp-1
    type: ss
    server: 203.0.113.2
    port: 8388
    cipher: aes-128-gcm
    password: secret2
    dialer-proxy: hk-1
proxy-providers:
  airport:
    type: http
    url: https://example.com/sub
    interval: 3600
proxy-groups:
  - name: PROXY
    type: select
    proxies:
      - hk-1
      - jp-1
      - DIRECT
  - name: AUTO
    type: url-test
    use:
      - airport
    url: http://www.gstatic.com/generate_204
    interval: 300
rules:
  - DOMAIN-SUFFIX,example.com,PROXY
  - RULE-SET,cn,DIRECT
  - MATCH,PROXY
rule-providers:
  cn:
    type: http
    behavior: domain
    url: https://example.com/cn.yaml
    interval: 86400
sub-rules:
  sub1:
    - DOMAIN,sub.example.com,hk-1
    - MATCH,DIRECT
`

func structureTestState(t *testing.T, content string) (*appState, string) {
	t.Helper()
	dir := t.TempDir()
	profilesDir := filepath.Join(dir, "profiles")
	configDir := filepath.Join(dir, "config")
	for _, d := range []string{profilesDir, configDir} {
		if err := os.MkdirAll(d, 0o700); err != nil {
			t.Fatal(err)
		}
	}
	profilePath := filepath.Join(profilesDir, "sub.yaml")
	if err := os.WriteFile(profilePath, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
	// 重置全局资源状态：前面的测试可能在 resData 里留了覆写，
	// 不重置会污染本用例的 recompose（active.yaml 混入别人的覆写）。
	initResources(configDir)
	s := &appState{
		profilesDir:  profilesDir,
		configDir:    configDir,
		activePath:   filepath.Join(configDir, "active.yaml"),
		statePath:    filepath.Join(configDir, "state.json"),
		indexPath:    filepath.Join(profilesDir, "index.json"),
		meta:         map[string]map[string]any{"sub": {"source_url": "", "updated_at": "2027-01-01 00:00"}},
		profileState: map[string]any{"active": "sub"},
		// 保存 provider 会抓配额：默认 stub 掉，免得 example.com
		// 用例打外网；真抓的用例把 quotaFetch 置 nil 走 httptest。
		quotaFetch: func(rawURL, ua string) (*userInfo, error) {
			return nil, errQuotaStub
		},
	}
	return s, profilePath
}

func structureGet(t *testing.T, s *appState) map[string]any {
	t.Helper()
	rec := httptest.NewRecorder()
	s.handleStructureGet(rec, "sub")
	if rec.Code != 200 {
		t.Fatalf("GET structure -> %d %s", rec.Code, rec.Body.String())
	}
	var out map[string]any
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	return out
}

func structurePut(t *testing.T, s *appState, body string) (int, map[string]any) {
	t.Helper()
	req := httptest.NewRequest(http.MethodPut, "/api/profiles/sub/structure", strings.NewReader(body))
	rec := httptest.NewRecorder()
	s.handleStructurePut(rec, req, "sub")
	var out map[string]any
	_ = json.Unmarshal(rec.Body.Bytes(), &out)
	return rec.Code, out
}

func readProfile(t *testing.T, path string) string {
	t.Helper()
	raw, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	return string(raw)
}

func TestStructureGetTenSectionsAndCounts(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	out := structureGet(t, s)
	counts, _ := out["counts"].(map[string]any)
	want := map[string]float64{
		"global": 5, "dns": 3, "sniffer": 1, "listeners": 1, "proxies": 2,
		"proxy-providers": 1, "proxy-groups": 2, "rules": 3,
		"rule-providers": 1, "sub-rules": 1,
	}
	for section, n := range want {
		if counts[section] != n {
			t.Fatalf("counts[%s] = %v, want %v (all: %v)", section, counts[section], n, counts)
		}
	}
	sections, _ := out["sections"].(map[string]any)
	global, _ := sections["global"].(map[string]any)
	if global["mixed-port"] != float64(7890) || global["mode"] != "rule" {
		t.Fatalf("global = %v", global)
	}
	// 非标量顶层键也在 global 区（目录里 tun 是 object 字段）
	tun, _ := global["tun"].(map[string]any)
	if tun["enable"] != true || tun["stack"] != "system" {
		t.Fatalf("global tun = %v (global: %v)", tun, global)
	}
	if _, hasDNS := global["dns"]; hasDNS {
		t.Fatalf("section key dns leaked into global: %v", global)
	}
	proxies, _ := sections["proxies"].([]any)
	if len(proxies) != 2 || proxies[0].(map[string]any)["name"] != "hk-1" {
		t.Fatalf("proxies = %v", proxies)
	}
	if notes, _ := out["notes"].(map[string]any); notes["proxies"] == nil {
		t.Fatalf("missing proxies count note: %v", out)
	}
}

func TestStructurePutRoundtripPreservesCommentsAndOrder(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	code, out := structurePut(t, s, `{"sections":{
		"global":{"mixed-port":7891,"allow-lan":true,"mode":"rule","log-level":"info","tun":{"enable":true,"stack":"system"}},
		"dns":{"enable":true,"listen":":1053","nameserver":["223.5.5.5","8.8.8.8"]}
	}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	for _, want := range []string{"# 订阅原文注释", "# 香港节点注释", "mixed-port: 7891", "8.8.8.8", "stack: system"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("saved profile missing %q:\n%s", want, raw)
		}
	}
	// 键序：proxies 在 proxy-groups 前、rules 在 rule-providers 前
	if strings.Index(raw, "proxies:") > strings.Index(raw, "proxy-groups:") ||
		strings.Index(raw, "rules:") > strings.Index(raw, "rule-providers:") {
		t.Fatalf("key order changed:\n%s", raw)
	}
	// 当前配置已重新合成到 active.yaml
	if active := readProfile(t, s.activePath); !strings.Contains(active, "7891") {
		t.Fatalf("active.yaml not recomposed:\n%s", active)
	}
	// 修改层记下了 global+dns
	edits, _ := out["local_edits"].(map[string]any)
	if edits["present"] != true {
		t.Fatalf("local_edits = %v", edits)
	}
}

func TestStructureRenameSyncsReferences(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	// 只提交 proxies，把 hk-1 改名（其余字段不变，自动识别改名）
	code, out := structurePut(t, s, `{"sections":{"proxies":[
		{"name":"hk-renamed","type":"ss","server":"203.0.113.1","port":8388,"cipher":"aes-128-gcm","password":"secret1"},
		{"name":"jp-1","type":"ss","server":"203.0.113.2","port":8388,"cipher":"aes-128-gcm","password":"secret2","dialer-proxy":"hk-1"}
	]}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	if strings.Contains(raw, "hk-1") {
		t.Fatalf("old name remains:\n%s", raw)
	}
	// 组引用、dialer-proxy、sub-rules 目标都跟上；节点注释保留
	for _, want := range []string{"- hk-renamed", "dialer-proxy: hk-renamed", "DOMAIN,sub.example.com,hk-renamed", "# 香港节点注释"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("missing %q:\n%s", want, raw)
		}
	}
}

func TestStructureDeleteNodeCleansGroupRefs(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	// 删 jp-1（组里引用它）；sub-rules 引的是 hk-1，不受影响
	code, out := structurePut(t, s, `{"sections":{"proxies":[
		{"name":"hk-1","type":"ss","server":"203.0.113.1","port":8388,"cipher":"aes-128-gcm","password":"secret1"}
	]}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	if strings.Contains(raw, "jp-1") {
		t.Fatalf("deleted node or its group ref remains:\n%s", raw)
	}
	warnings, _ := out["warnings"].([]any)
	if len(warnings) == 0 {
		t.Fatalf("expected cleanup warning, got %v", out)
	}
}

func TestStructureValidationBlocksAndDoesNotWrite(t *testing.T) {
	cases := []struct {
		name string
		body string
		want string
	}{
		{"group ref", `{"sections":{"proxy-groups":[{"name":"PROXY","type":"select","proxies":["no-such"]}]}}`, "不存在的节点/组"},
		{"dup proxy", `{"sections":{"proxies":[
			{"name":"hk-1","type":"ss","server":"203.0.113.1","port":8388,"cipher":"aes-128-gcm","password":"x"},
			{"name":"hk-1","type":"ss","server":"203.0.113.9","port":8388,"cipher":"aes-128-gcm","password":"y"}]}}`, "节点重名"},
		{"rule target", `{"sections":{"rules":["MATCH,no-such"]}}`, "规则目标不存在"},
		{"rule-set ref", `{"sections":{"rules":["RULE-SET,nope,DIRECT","MATCH,PROXY"]}}`, "rule-provider"},
		{"port conflict", `{"sections":{"global":{"mixed-port":10808,"allow-lan":false,"mode":"rule","log-level":"info","tun":{"enable":true,"stack":"system"}}}}`, "端口冲突"},
		{"port range", `{"sections":{"global":{"mixed-port":70000,"allow-lan":false,"mode":"rule","log-level":"info","tun":{"enable":true,"stack":"system"}}}}`, "超出范围"},
		{"unknown section", `{"sections":{"nope":{}}}`, "未知分区"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			s, path := structureTestState(t, structureSample)
			code, out := structurePut(t, s, tc.body)
			if code != 400 {
				t.Fatalf("PUT -> %d %v, want 400", code, out)
			}
			if detail, _ := out["detail"].(string); !strings.Contains(detail, tc.want) {
				t.Fatalf("detail %q missing %q", detail, tc.want)
			}
			if raw := readProfile(t, path); raw != structureSample {
				t.Fatalf("file written despite validation failure:\n%s", raw)
			}
		})
	}
}

func TestStructureUndo(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	// 没保存过时撤销 -> 400
	rec := httptest.NewRecorder()
	s.handleStructureUndo(rec, "sub")
	if rec.Code != 400 {
		t.Fatalf("undo without backup -> %d", rec.Code)
	}
	code, _ := structurePut(t, s, `{"sections":{"dns":{"enable":false,"listen":":1053","nameserver":["223.5.5.5"]}}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d", code)
	}
	rec = httptest.NewRecorder()
	s.handleStructureUndo(rec, "sub")
	if rec.Code != 200 {
		t.Fatalf("undo -> %d %s", rec.Code, rec.Body.String())
	}
	if raw := readProfile(t, path); raw != structureSample {
		t.Fatalf("undo did not restore original:\n%s", raw)
	}
	// 修改层随撤销清空
	out := structureGet(t, s)
	if edits, _ := out["local_edits"].(map[string]any); edits["present"] != false {
		t.Fatalf("local_edits after undo = %v", edits)
	}
}

const structureSampleV2 = `mixed-port: 7890
allow-lan: false
mode: rule
log-level: info
dns:
  enable: true
  listen: :1053
  nameserver:
    - 114.114.114.114
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.99
    port: 8388
    cipher: aes-128-gcm
    password: secret1
  - name: us-1
    type: ss
    server: 203.0.113.3
    port: 8388
    cipher: aes-128-gcm
    password: secret3
proxy-groups:
  - name: PROXY
    type: select
    proxies:
      - hk-1
      - us-1
      - DIRECT
rules:
  - DOMAIN-SUFFIX,other.com,PROXY
  - MATCH,PROXY
`

func subServer(t *testing.T, content string, hits *atomic.Int32, lastUA *atomic.Value) *httptest.Server {
	t.Helper()
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if hits != nil {
			hits.Add(1)
		}
		if lastUA != nil {
			lastUA.Store(r.UserAgent())
		}
		_, _ = w.Write([]byte(content))
	}))
	t.Cleanup(srv.Close)
	return srv
}

// pointMainProviderAt 把夹具里主条目 airport 的 url 指向假服务器：
// 更新订阅以条目 url 为准（meta 兜底），只改 meta 不改条目时
// 刷新会按条目去拉 example.com，与用例意图不符。
func pointMainProviderAt(t *testing.T, path, url string) {
	t.Helper()
	raw := readProfile(t, path)
	if !strings.Contains(raw, "https://example.com/sub") {
		t.Fatalf("fixture has no main provider url to point:\n%s", raw)
	}
	raw = strings.Replace(raw, "https://example.com/sub", url, 1)
	if err := os.WriteFile(path, []byte(raw), 0o600); err != nil {
		t.Fatal(err)
	}
}

func TestStructureLocalEditsSurviveRefresh(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	// 本地改三处：DNS 加 nameserver、组里去掉 DIRECT、规则顶部加一条
	code, out := structurePut(t, s, `{"sections":{
		"dns":{"enable":true,"listen":":1053","nameserver":["223.5.5.5","8.8.8.8"]},
		"proxy-groups":[
			{"name":"PROXY","type":"select","proxies":["jp-1","hk-1"]},
			{"name":"AUTO","type":"url-test","use":["airport"],"url":"http://www.gstatic.com/generate_204","interval":300}
		],
		"rules":["DOMAIN,local.example.com,DIRECT","DOMAIN-SUFFIX,example.com,PROXY","RULE-SET,cn,DIRECT","MATCH,PROXY"]
	}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	var hits atomic.Int32
	srv := subServer(t, structureSampleV2, &hits, nil)
	pointMainProviderAt(t, path, srv.URL)
	s.meta["sub"]["source_url"] = srv.URL
	_, warnings, err := s.refreshProfileInternal("sub")
	if err != nil {
		t.Fatalf("refresh: %v", err)
	}
	if len(warnings) == 0 || !strings.Contains(warnings[0], "已重放本地修改") {
		t.Fatalf("warnings = %v", warnings)
	}
	raw := readProfile(t, path)
	// 本地 DNS 保留 + 订阅新 nameserver 跟随
	if !strings.Contains(raw, "8.8.8.8") || !strings.Contains(raw, "114.114.114.114") {
		t.Fatalf("dns merge wrong:\n%s", raw)
	}
	// 本地规则在顶部，订阅新规则也在
	localIdx := strings.Index(raw, "local.example.com")
	otherIdx := strings.Index(raw, "other.com")
	if localIdx < 0 || otherIdx < 0 || localIdx > otherIdx {
		t.Fatalf("rules merge wrong:\n%s", raw)
	}
	// 订阅新节点 us-1 进了组；本地删掉的 DIRECT 不回来；jp-1 随订阅消失
	doc := parseDocMap(t, []byte(raw))
	groups, _ := doc["proxy-groups"].([]any)
	proxies, _ := groups[0].(map[string]any)["proxies"].([]any)
	joined := ""
	for _, p := range proxies {
		joined += p.(string) + ","
	}
	if !strings.Contains(joined, "us-1") || strings.Contains(joined, "DIRECT") || strings.Contains(joined, "jp-1") {
		t.Fatalf("group proxies after replay = %s\n%s", joined, raw)
	}
	// 节点 server 跟随订阅更新（本地没改 proxies 区）
	if !strings.Contains(raw, "203.0.113.99") {
		t.Fatalf("proxy not updated from subscription:\n%s", raw)
	}
}

func TestStructureReplayFailureKeepsFreshAndWarns(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	// 本地加一条指向 jp-1 的规则；新订阅把 jp-1 删了 -> 重放引入坏引用
	code, out := structurePut(t, s, `{"sections":{"rules":[
		"DOMAIN,local.example.com,jp-1",
		"DOMAIN-SUFFIX,example.com,PROXY","RULE-SET,cn,DIRECT","MATCH,PROXY"
	]}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	srv := subServer(t, structureSampleV2, nil, nil)
	pointMainProviderAt(t, path, srv.URL)
	s.meta["sub"]["source_url"] = srv.URL
	_, warnings, err := s.refreshProfileInternal("sub")
	if err != nil {
		t.Fatalf("refresh: %v", err)
	}
	raw := readProfile(t, path)
	// 重放失败保留订阅新原文（本地规则不进）；refresh 不再按 meta
	// 链接补「订阅链接」条目：新原文的节点在、本地规则不在、无补条目。
	if !strings.Contains(raw, "us-1") || strings.Contains(raw, "local.example.com") ||
		strings.Contains(raw, "订阅链接:") {
		t.Fatalf("fresh subscription not kept (no auto-added provider):\n%s", raw)
	}
	if len(warnings) == 0 || !strings.Contains(warnings[0], "重放失败") {
		t.Fatalf("warnings = %v", warnings)
	}
	// warning 可查：GET structure + listProfiles
	got := structureGet(t, s)
	if edits, _ := got["local_edits"].(map[string]any); !strings.Contains(edits["warning"].(string), "重放失败") {
		t.Fatalf("local_edits = %v", edits)
	}
	list := s.listProfiles()
	item := list["profiles"].([]map[string]any)[0]
	if !strings.Contains(item["structure_warning"].(string), "重放失败") {
		t.Fatalf("listProfiles item = %v", item)
	}
}

func TestProfileMetaUAAndInterval(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	ua := "clash-verge/2.0"
	interval := 5 // 小于下限，应被抬到 15
	out, err := s.updateProfile("sub", profilePatch{UserAgent: &ua, UpdateIntervalMin: &interval})
	if err != nil {
		t.Fatal(err)
	}
	if out["user_agent"] != ua || out["update_interval_min"] != minUpdateIntervalMin {
		t.Fatalf("patch out = %v", out)
	}
	item := s.listProfiles()["profiles"].([]map[string]any)[0]
	if item["user_agent"] != ua || item["update_interval_min"] != minUpdateIntervalMin {
		t.Fatalf("listProfiles item = %v", item)
	}
	// 刷新时用 per-profile UA
	var lastUA atomic.Value
	srv := subServer(t, structureSampleV2, nil, &lastUA)
	pointMainProviderAt(t, path, srv.URL)
	s.meta["sub"]["source_url"] = srv.URL
	if err := s.refreshProfile("sub"); err != nil {
		t.Fatal(err)
	}
	if lastUA.Load() != ua {
		t.Fatalf("UA sent = %v, want %v", lastUA.Load(), ua)
	}
	// 清空 UA / 关自动更新
	empty, zero := "", 0
	out, err = s.updateProfile("sub", profilePatch{UserAgent: &empty, UpdateIntervalMin: &zero})
	if err != nil {
		t.Fatal(err)
	}
	if out["user_agent"] != "" || out["update_interval_min"] != 0 {
		t.Fatalf("cleared patch out = %v", out)
	}
	if s.profileUA("sub") != defaultSubUA {
		t.Fatalf("profileUA after clear = %q", s.profileUA("sub"))
	}
	// 非法 UA 拒绝
	bad := "evil\r\nInjected: 1"
	if _, err := s.updateProfile("sub", profilePatch{UserAgent: &bad}); err == nil {
		t.Fatal("CRLF UA accepted")
	}
}

func TestRefreshAllSummary(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	// 第二个配置没有订阅链接（无 http 条目、meta 也空），应被 skipped
	if err := os.WriteFile(filepath.Join(s.profilesDir, "local.yaml"),
		[]byte("mixed-port: 7890\nproxies: []\nproxy-groups:\n  - name: PROXY\n    type: select\n    proxies: [DIRECT]\nrules:\n  - MATCH,PROXY\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	s.meta["local"] = map[string]any{"source_url": ""}
	srv := subServer(t, structureSampleV2, nil, nil)
	pointMainProviderAt(t, path, srv.URL)
	s.meta["sub"]["source_url"] = srv.URL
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
	if out["total"] != float64(2) || out["success"] != float64(1) || out["skipped"] != float64(1) || out["failed"] != float64(0) {
		t.Fatalf("summary = %v", out)
	}
}

func TestAutoRefreshDueAndBackoff(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	var hits atomic.Int32
	srv := subServer(t, structureSampleV2, &hits, nil)
	pointMainProviderAt(t, path, srv.URL)
	now := time.Date(2027, 1, 1, 12, 0, 0, 0, chinaZone)
	s.meta["sub"] = map[string]any{
		"source_url":          srv.URL,
		"updated_at":          now.Add(-time.Hour).Format(timeFmt),
		"update_interval_min": 30,
	}
	s.maybeAutoRefreshProfiles(now)
	if hits.Load() != 1 {
		t.Fatalf("due profile not refreshed, hits=%d", hits.Load())
	}
	// 刚更新过，未到期不再刷
	s.maybeAutoRefreshProfiles(now.Add(10 * time.Minute))
	if hits.Load() != 1 {
		t.Fatalf("refreshed before due, hits=%d", hits.Load())
	}
	// 失败退避：链接坏掉且已到期，15 分钟内只试一次
	s.meta["sub"]["source_url"] = "http://127.0.0.1:1/sub"
	s.meta["sub"]["updated_at"] = now.Add(-2 * time.Hour).Format(timeFmt)
	s.autoRefreshAttempt = map[string]time.Time{}
	s.maybeAutoRefreshProfiles(now)
	s.maybeAutoRefreshProfiles(now.Add(2 * time.Minute))
	// 两次调用只应有一次尝试记录（第二次被退避挡下）
	if got := s.autoRefreshAttempt["sub"]; !got.Equal(now) {
		t.Fatalf("attempt = %v, want %v (backoff)", got, now)
	}
}

func TestStructureLayerFollowsRenameAndDelete(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	code, _ := structurePut(t, s, `{"sections":{"dns":{"enable":false,"listen":":1053","nameserver":["223.5.5.5"]}}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d", code)
	}
	// 改名（sub 是 active，先切走才能删；改名本身可以）
	newName := "renamed"
	if _, err := s.updateProfile("sub", profilePatch{Name: &newName}); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(s.structureLayerPath("renamed")); err != nil {
		t.Fatalf("layer did not follow rename: %v", err)
	}
	if _, err := os.Stat(s.structureBakPath("renamed")); err != nil {
		t.Fatalf("bak did not follow rename: %v", err)
	}
	s.mu.Lock()
	s.profileState["active"] = "other"
	s.mu.Unlock()
	if err := s.removeProfile("renamed"); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(s.structureLayerPath("renamed")); !os.IsNotExist(err) {
		t.Fatalf("layer not cleaned on delete: %v", err)
	}
	if _, err := os.Stat(s.structureBakPath("renamed")); !os.IsNotExist(err) {
		t.Fatalf("bak not cleaned on delete: %v", err)
	}
}

// isolateResources points the process-wide resources store at this test's
// config dir (empty) and restores the previous store afterwards, so
// override/resources fixtures neither leak in nor out.
func isolateResources(t *testing.T, s *appState) {
	t.Helper()
	resMu.Lock()
	prevPath, prevData := resPath, resData
	resMu.Unlock()
	initResources(s.configDir)
	t.Cleanup(func() {
		resMu.Lock()
		resPath, resData = prevPath, prevData
		resMu.Unlock()
	})
}

func effSection(t *testing.T, out map[string]any, key string) map[string]any {
	t.Helper()
	eff, _ := out["effective"].(map[string]any)
	if eff == nil {
		t.Fatalf("missing effective in %v", out)
	}
	section, _ := eff[key].(map[string]any)
	if section == nil {
		t.Fatalf("effective.%s missing/not object: %v", key, eff)
	}
	return section
}

func effNames(list []any) []string {
	names := []string{}
	for _, item := range list {
		if m, ok := item.(map[string]any); ok {
			names = append(names, m["name"].(string)+"/"+m["type"].(string))
		}
	}
	return names
}

const structureRawOneNode = `mixed-port: 7890
mode: rule
proxies:
  - name: sub-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret-sub
proxy-groups:
  - name: PROXY
    type: select
    proxies: [sub-1, DIRECT]
rules:
  - MATCH,PROXY
`

const structureFullOverride = `mixed-port: 7890
mode: rule
listeners:
  - name: in-mixed
    type: mixed
    port: 7891
proxies:
  - name: DNS_Hijack
    type: dns
proxy-providers:
  airport:
    type: http
    url: https://example.com/sub?token=secret-token
    interval: 3600
proxy-groups:
  - name: 节点选择
    type: select
    include-all: true
    proxies: [DIRECT]
  - name: 自动选择
    type: url-test
    use: [airport]
    url: http://www.gstatic.com/generate_204
    interval: 300
rules:
  - DOMAIN-SUFFIX,example.com,节点选择
  - RULE-SET,cn,DIRECT
  - MATCH,节点选择
rule-providers:
  cn:
    type: http
    behavior: domain
    url: https://example.com/cn.yaml
`

func TestStructureEffectiveFullOverride(t *testing.T) {
	s, _ := structureTestState(t, structureRawOneNode)
	isolateResources(t, s)
	if err := saveGlobalOverride(&GlobalOverride{
		Name: "我的完整配置", Enabled: true, Kind: "full", Content: structureFullOverride,
	}); err != nil {
		t.Fatal(err)
	}
	// 内核运行时缓存（active=sub）：组名本身不算节点
	s.pgMu.Lock()
	s.pgCache = []byte(`{"running":true,"mode":"rule","groups":[
		{"name":"GLOBAL","type":"Selector","now":"节点选择","all":["节点选择","自动选择","DIRECT"]},
		{"name":"节点选择","type":"Selector","now":"sub-1","all":["sub-1","hk-9","DIRECT"]},
		{"name":"自动选择","type":"URLTest","now":"hk-9","all":["hk-9","jp-9"]}
	],"delays":{}}`)
	s.pgMu.Unlock()

	out := structureGet(t, s)
	// 原文计数不变：出站1/集合0/组1
	rawCounts, _ := out["counts"].(map[string]any)
	if rawCounts["proxies"] != float64(1) || rawCounts["proxy-providers"] != float64(0) ||
		rawCounts["proxy-groups"] != float64(1) {
		t.Fatalf("raw counts = %v", rawCounts)
	}
	effCounts := effSection(t, out, "counts")
	wantCounts := map[string]float64{
		"global": 2, "listeners": 1, "proxies": 2, "proxy-providers": 1,
		"proxy-groups": 2, "rules": 3, "rule-providers": 1,
	}
	for section, n := range wantCounts {
		if effCounts[section] != n {
			t.Fatalf("effective counts[%s] = %v, want %v (all: %v)", section, effCounts[section], n, effCounts)
		}
	}
	ov := effSection(t, out, "override")
	if ov["present"] != true || ov["enabled"] != true || ov["kind"] != "full" || ov["name"] != "我的完整配置" {
		t.Fatalf("override = %v", ov)
	}
	eff, _ := out["effective"].(map[string]any)
	if eff["resources_present"] != false {
		t.Fatalf("resources_present = %v", eff["resources_present"])
	}
	if warnings, _ := eff["warnings"].([]any); len(warnings) != 0 {
		t.Fatalf("warnings = %v", warnings)
	}

	injected := effSection(t, out, "injected")
	// sub-1 是原文节点（被合并进完整配置），不算注入；只有 DNS_Hijack
	if got := effNames(injected["proxies"].([]any)); len(got) != 1 || got[0] != "DNS_Hijack/dns" {
		t.Fatalf("injected proxies = %v", got)
	}
	if got := effNames(injected["proxy-providers"].([]any)); len(got) != 1 || got[0] != "airport/http" {
		t.Fatalf("injected proxy-providers = %v", got)
	}
	if got := effNames(injected["rule-providers"].([]any)); len(got) != 1 || got[0] != "cn/http" {
		t.Fatalf("injected rule-providers = %v", got)
	}
	if got := effNames(injected["listeners"].([]any)); len(got) != 1 || got[0] != "in-mixed/mixed" {
		t.Fatalf("injected listeners = %v", got)
	}
	groups, _ := injected["proxy-groups"].([]any)
	if len(groups) != 2 {
		t.Fatalf("injected proxy-groups = %v", groups)
	}
	g0, _ := groups[0].(map[string]any)
	g1, _ := groups[1].(map[string]any)
	if g0["name"] != "节点选择" || g0["type"] != "select" || g0["members"] != float64(1) || g0["include_all"] != true {
		t.Fatalf("injected group[0] = %v", g0)
	}
	if g1["name"] != "自动选择" || g1["type"] != "url-test" || g1["members"] != float64(1) || g1["include_all"] != false {
		t.Fatalf("injected group[1] = %v", g1)
	}
	rules, _ := injected["rules"].(map[string]any)
	if rules["raw"] != float64(1) || rules["effective"] != float64(3) {
		t.Fatalf("injected rules = %v", rules)
	}
	// 注入项只回 name/type：url/password/token 不得出现
	effJSON, _ := json.Marshal(eff)
	for _, secret := range []string{"secret-token", "secret-sub", "example.com", `"url":`, `"password":`} {
		if strings.Contains(string(effJSON), secret) {
			t.Fatalf("effective leaked %q: %s", secret, effJSON)
		}
	}

	runtime := effSection(t, out, "runtime")
	if runtime["present"] != true || runtime["node_count"] != float64(4) {
		t.Fatalf("runtime = %v", runtime)
	}
	nodes, _ := runtime["nodes"].([]any)
	wantNodes := []string{"DIRECT", "sub-1", "hk-9", "jp-9"}
	if len(nodes) != len(wantNodes) {
		t.Fatalf("runtime nodes = %v", nodes)
	}
	for i, want := range wantNodes {
		if nodes[i] != want {
			t.Fatalf("runtime nodes[%d] = %v, want %v (all: %v)", i, nodes[i], want, nodes)
		}
	}
	rtGroups, _ := runtime["groups"].([]any)
	if len(rtGroups) != 3 {
		t.Fatalf("runtime groups = %v", rtGroups)
	}
	rg0, _ := rtGroups[0].(map[string]any)
	rg2, _ := rtGroups[2].(map[string]any)
	if rg0["name"] != "GLOBAL" || rg0["type"] != "Selector" || rg0["members"] != float64(3) ||
		rg2["name"] != "自动选择" || rg2["type"] != "URLTest" || rg2["members"] != float64(2) {
		t.Fatalf("runtime groups = %v", rtGroups)
	}
}

func TestStructureEffectiveNoOverride(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	isolateResources(t, s)
	out := structureGet(t, s)
	rawCounts, _ := out["counts"].(map[string]any)
	effCounts := effSection(t, out, "counts")
	if len(effCounts) != len(rawCounts) {
		t.Fatalf("effective counts = %v, raw = %v", effCounts, rawCounts)
	}
	for section, n := range rawCounts {
		if effCounts[section] != n {
			t.Fatalf("effective counts[%s] = %v, raw %v", section, effCounts[section], n)
		}
	}
	ov := effSection(t, out, "override")
	if ov["present"] != false || ov["enabled"] != false || ov["kind"] != "" || ov["name"] != "" {
		t.Fatalf("override = %v", ov)
	}
	eff, _ := out["effective"].(map[string]any)
	if eff["resources_present"] != false {
		t.Fatalf("resources_present = %v", eff["resources_present"])
	}
	if warnings, _ := eff["warnings"].([]any); len(warnings) != 0 {
		t.Fatalf("warnings = %v", warnings)
	}
	injected := effSection(t, out, "injected")
	for _, section := range []string{"proxies", "proxy-providers", "proxy-groups", "rule-providers", "listeners"} {
		if list, _ := injected[section].([]any); len(list) != 0 {
			t.Fatalf("injected[%s] = %v, want empty", section, list)
		}
	}
	rules, _ := injected["rules"].(map[string]any)
	if rules["raw"] != float64(3) || rules["effective"] != float64(3) {
		t.Fatalf("injected rules = %v", rules)
	}
	// 无内核缓存：runtime 不 present
	runtime := effSection(t, out, "runtime")
	if runtime["present"] != false || runtime["node_count"] != float64(0) {
		t.Fatalf("runtime = %v", runtime)
	}
	if nodes, _ := runtime["nodes"].([]any); len(nodes) != 0 {
		t.Fatalf("runtime nodes = %v", nodes)
	}

	// 有 profile resources（加一条规则）：resources_present=true，生效规则+1
	if err := saveProfileResources("sub", ProfileResources{
		AddedRules: []AddedRule{{Type: "DOMAIN", Value: "local.example", Target: "DIRECT", Position: "prepend"}},
	}); err != nil {
		t.Fatal(err)
	}
	out = structureGet(t, s)
	eff, _ = out["effective"].(map[string]any)
	if eff["resources_present"] != true {
		t.Fatalf("resources_present after save = %v", eff["resources_present"])
	}
	if got := effSection(t, out, "counts")["rules"]; got != float64(4) {
		t.Fatalf("effective rules count = %v, want 4", got)
	}
	rules, _ = effSection(t, out, "injected")["rules"].(map[string]any)
	if rules["raw"] != float64(3) || rules["effective"] != float64(4) {
		t.Fatalf("injected rules with resources = %v", rules)
	}
}

func TestStructureEffectiveComposeFailureFallsBackToRaw(t *testing.T) {
	s, _ := structureTestState(t, structureRawOneNode)
	isolateResources(t, s)
	if err := saveGlobalOverride(&GlobalOverride{
		Name: "坏完整配置", Enabled: true, Kind: "full", Content: "proxies: [unclosed",
	}); err != nil {
		t.Fatal(err)
	}
	out := structureGet(t, s)
	effCounts := effSection(t, out, "counts")
	if effCounts["proxies"] != float64(1) || effCounts["proxy-groups"] != float64(1) {
		t.Fatalf("effective counts on compose failure = %v, want raw counts", effCounts)
	}
	eff, _ := out["effective"].(map[string]any)
	warnings, _ := eff["warnings"].([]any)
	joined := ""
	for _, w := range warnings {
		joined += w.(string) + "\n"
	}
	if !strings.Contains(joined, "解析失败") {
		t.Fatalf("warnings = %v, want parse-failure note", warnings)
	}
	injected := effSection(t, out, "injected")
	if list, _ := injected["proxies"].([]any); len(list) != 0 {
		t.Fatalf("injected proxies on failure = %v, want empty", list)
	}
}

func TestStructureEffectiveRuntimeCapAndInactive(t *testing.T) {
	s, _ := structureTestState(t, structureRawOneNode)
	isolateResources(t, s)
	all := []string{"PROXY"} // 组名本身不算节点
	for i := 0; i < 350; i++ {
		all = append(all, "node-"+itoa(i))
	}
	cache, _ := json.Marshal(map[string]any{
		"running": true, "mode": "rule",
		"groups": []proxyGroupItem{{Name: "PROXY", Type: "Selector", Now: "node-0", All: all}},
		"delays": map[string]int{},
	})
	s.pgMu.Lock()
	s.pgCache = cache
	s.pgMu.Unlock()

	runtime := effSection(t, structureGet(t, s), "runtime")
	if runtime["present"] != true || runtime["node_count"] != float64(350) {
		t.Fatalf("runtime = present %v node_count %v", runtime["present"], runtime["node_count"])
	}
	if nodes, _ := runtime["nodes"].([]any); len(nodes) != 300 {
		t.Fatalf("runtime nodes len = %d, want cap 300", len(nodes))
	}

	// 非 active 配置不回运行时（缓存属于当前 active 配置）
	s.mu.Lock()
	s.profileState["active"] = "other"
	s.mu.Unlock()
	runtime = effSection(t, structureGet(t, s), "runtime")
	if runtime["present"] != false {
		t.Fatalf("runtime for inactive profile = %v", runtime)
	}
}

func TestStructurePutDNSSwitchesToFollowConfig(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	s.profileState["kernel_settings"] = map[string]any{
		"dns_configured": true, "configured": true,
		"nameserver": []any{"223.5.5.5"},
	}
	code, out := structurePut(t, s, `{"sections":{"dns":{"enable":true,"listen":":1053","nameserver":["9.9.9.9"]}}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	if out["dns_follow_config"] != true {
		t.Fatalf("dns_follow_config = %v, want true", out["dns_follow_config"])
	}
	ks, _ := s.profileState["kernel_settings"].(map[string]any)
	if ks["dns_configured"] != false {
		t.Fatalf("dns_configured = %v, want false after form save", ks["dns_configured"])
	}
	if ks["nameserver"] == nil {
		t.Fatalf("app DNS archive should be kept, got %v", ks)
	}
	// GET effective.dns 来源应为 config
	got := structureGet(t, s)
	eff, _ := got["effective"].(map[string]any)
	dnsInfo, _ := eff["dns"].(map[string]any)
	if dnsInfo["source"] != "config" || dnsInfo["app_configured"] != false {
		t.Fatalf("effective.dns = %v, want source=config", dnsInfo)
	}
}

func TestStructureEffectiveDNSSourceOverride(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	isolateResources(t, s)
	if err := saveGlobalOverride(&GlobalOverride{
		Name: "覆写", Enabled: true, Kind: "yaml",
		Content: "dns:\n  enable: true\n  nameserver:\n    - 1.1.1.1\n",
	}); err != nil {
		t.Fatal(err)
	}
	out := structureGet(t, s)
	eff, _ := out["effective"].(map[string]any)
	dnsInfo, _ := eff["dns"].(map[string]any)
	if dnsInfo["source"] != "override" || dnsInfo["override_dns"] != true {
		t.Fatalf("effective.dns = %v, want source=override", dnsInfo)
	}
	// App 设置开启时优先级最高
	s.profileState["kernel_settings"] = map[string]any{"dns_configured": true}
	out = structureGet(t, s)
	eff, _ = out["effective"].(map[string]any)
	dnsInfo, _ = eff["dns"].(map[string]any)
	if dnsInfo["source"] != "app" {
		t.Fatalf("effective.dns = %v, want source=app", dnsInfo)
	}
}

func TestStructurePutSnifferSwitchesToFollowConfig(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	s.profileState["kernel_settings"] = map[string]any{
		"sniffer_configured": true, "configured": true, "sniffer_enable": false,
	}
	code, out := structurePut(t, s, `{"sections":{"sniffer":{"enable":true,"parse-pure-ip":true,"skip-domain":["+.example.com"]}}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	if out["sniffer_follow_config"] != true {
		t.Fatalf("sniffer_follow_config = %v, want true", out["sniffer_follow_config"])
	}
	ks, _ := s.profileState["kernel_settings"].(map[string]any)
	if ks["sniffer_configured"] != false {
		t.Fatalf("sniffer_configured = %v, want false", ks["sniffer_configured"])
	}
	got := structureGet(t, s)
	eff, _ := got["effective"].(map[string]any)
	snInfo, _ := eff["sniffer"].(map[string]any)
	if snInfo["source"] != "config" {
		t.Fatalf("effective.sniffer = %v, want source=config", snInfo)
	}
}

const structureProviderFullSample = `mixed-port: 7890
mode: rule
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-providers:
  # 机场集合注释
  airport: # 条目注释
    type: http
    url: https://example.com/sub?token=fake
    path: ./providers/airport.yaml
    interval: 3600
    proxy: hk-1
    filter: "HK|JP"
    exclude-filter: "expired"
    exclude-type: "ss|trojan"
    header:
      User-Agent:
        - "fake-agent/1.0"
      X-Custom:
        - "fake-value"
    health-check:
      enable: true
      url: https://example.com/generate_204
      interval: 300
      timeout: 5000
      lazy: true
      expected-status: 204
    override:
      additional-prefix: "[airport] "
      skip-cert-verify: true
      udp: true
      custom-override-key: keep-me
    skip-cert-verify: false
    udp: true
    x-custom-key: anything
    x-custom-obj:
      nested: [1, 2]
proxy-groups:
  - name: AUTO
    type: url-test
    use: [airport]
    url: http://www.gstatic.com/generate_204
    interval: 300
rules:
  - MATCH,AUTO
`

// provider 全字段往返：通用字段表单拿到什么就回什么，未知键/嵌套对象
// 一个不能丢，注释保留。
func TestStructureProviderFullFieldsRoundtrip(t *testing.T) {
	s, path := structureTestState(t, structureProviderFullSample)
	out := structureGet(t, s)
	sections, _ := out["sections"].(map[string]any)
	providers, _ := sections["proxy-providers"].(map[string]any)
	airport, _ := providers["airport"].(map[string]any)
	override, _ := airport["override"].(map[string]any)
	if override["additional-prefix"] != "[airport] " || override["custom-override-key"] != "keep-me" {
		t.Fatalf("GET override = %v", override)
	}
	if airport["x-custom-key"] != "anything" {
		t.Fatalf("GET unknown key lost: %v", airport)
	}
	// 只改 interval，其余原样回传（模拟通用字段表单保存）
	airport["interval"] = 7200
	body, _ := json.Marshal(map[string]any{"sections": map[string]any{"proxy-providers": providers}})
	code, putOut := structurePut(t, s, string(body))
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, putOut)
	}
	raw := readProfile(t, path)
	for _, want := range []string{
		"# 机场集合注释", "# 条目注释",
		"type: http", "path: ./providers/airport.yaml", "interval: 7200",
		"proxy: hk-1", "HK|JP", "exclude-filter:", "expired",
		"exclude-type:", "ss|trojan",
		"header:", "User-Agent:", "fake-agent/1.0", "X-Custom:", "fake-value",
		"health-check:", "timeout: 5000", "lazy: true", "expected-status: 204",
		"override:", "additional-prefix:", "[airport]",
		"skip-cert-verify: true", "udp: true",
		"custom-override-key: keep-me", "skip-cert-verify: false",
		"x-custom-key: anything", "x-custom-obj:", "nested:",
		"use: [airport]",
	} {
		if !strings.Contains(raw, want) {
			t.Fatalf("saved profile missing %q:\n%s", want, raw)
		}
	}
}

const structureSameNameSample = `mixed-port: 7890
mode: rule
proxies:
  - name: shared
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
  - name: hk-1
    type: ss
    server: 203.0.113.2
    port: 8388
    cipher: aes-128-gcm
    password: secret2
proxy-providers:
  # 集合注释
  shared:
    type: http
    url: https://example.com/sub?token=fake
    interval: 3600
proxy-groups:
  - name: PROXY
    type: select
    proxies: [shared, hk-1]
  - name: AUTO
    type: url-test
    use: [shared]
    url: http://www.gstatic.com/generate_204
    interval: 300
rules:
  - DOMAIN-SUFFIX,example.com,shared
  - MATCH,PROXY
`

// provider 改名只同步组 use；同名节点的组引用/规则目标不动。
func TestStructureProviderRenameSyncsUseOnly(t *testing.T) {
	s, path := structureTestState(t, structureSameNameSample)
	code, out := structurePut(t, s, `{"sections":{"proxy-providers":{
		"shared-renamed":{"type":"http","url":"https://example.com/sub?token=fake","interval":3600}
	}},"renames":{"shared":"shared-renamed"}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	if !strings.Contains(raw, "# 集合注释") || !strings.Contains(raw, "shared-renamed:") {
		t.Fatalf("provider rename/comment lost:\n%s", raw)
	}
	doc := parseDocMap(t, []byte(raw))
	groups, _ := doc["proxy-groups"].([]any)
	proxies, _ := groups[0].(map[string]any)["proxies"].([]any)
	if len(proxies) != 2 || proxies[0] != "shared" {
		t.Fatalf("node ref in group proxies was rewritten: %v\n%s", proxies, raw)
	}
	use, _ := groups[1].(map[string]any)["use"].([]any)
	if len(use) != 1 || use[0] != "shared-renamed" {
		t.Fatalf("group use not synced: %v\n%s", use, raw)
	}
	rules, _ := doc["rules"].([]any)
	if rules[0] != "DOMAIN-SUFFIX,example.com,shared" {
		t.Fatalf("rule target was rewritten: %v", rules)
	}
	if !strings.Contains(raw, "name: shared") {
		t.Fatalf("same-named node renamed:\n%s", raw)
	}

	// 只给 renames、不提交分区且同名跨命名空间：不猜，报错且不写文件。
	s2, path2 := structureTestState(t, structureSameNameSample)
	code, out = structurePut(t, s2, `{"renames":{"shared":"shared2"}}`)
	if code != 400 {
		t.Fatalf("ambiguous rename PUT -> %d %v, want 400", code, out)
	}
	if detail, _ := out["detail"].(string); !strings.Contains(detail, "不明确") {
		t.Fatalf("detail = %q", detail)
	}
	if raw := readProfile(t, path2); raw != structureSameNameSample {
		t.Fatalf("file written despite ambiguous rename:\n%s", raw)
	}

	// 只给 renames 且名字只在一个命名空间：原地改名并同步 use。
	s3, path3 := structureTestState(t, structureSample)
	code, out = structurePut(t, s3, `{"renames":{"airport":"airport2"}}`)
	if code != 200 {
		t.Fatalf("explicit-only provider rename -> %d %v", code, out)
	}
	raw = readProfile(t, path3)
	if !strings.Contains(raw, "airport2:") || !strings.Contains(raw, "- airport2") || strings.Contains(raw, "airport\n") {
		t.Fatalf("explicit-only rename not synced:\n%s", raw)
	}
}

const structureRuleRefsSample = `mixed-port: 7890
mode: rule
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1, DIRECT]
rules:
  - RULE-SET,cn,PROXY
  - SUB-RULE,(NETWORK,UDP),sub1
  - SUB-RULE,sub1
  - MATCH,PROXY
rule-providers:
  cn:
    type: http
    behavior: domain
    url: https://example.com/cn.yaml
    interval: 86400
  other:
    type: http
    behavior: domain
    url: https://example.com/other.yaml
    interval: 86400
sub-rules:
  sub1:
    - RULE-SET,cn,DIRECT
    - MATCH,DIRECT
  sub2:
    - SUB-RULE,(DOMAIN,example.com),sub1
    - MATCH,DIRECT
`

func TestStructureRuleProviderRenameSyncsRuleSet(t *testing.T) {
	s, path := structureTestState(t, structureRuleRefsSample)
	code, out := structurePut(t, s, `{"sections":{"rule-providers":{
		"cn-renamed":{"type":"http","behavior":"domain","url":"https://example.com/cn.yaml","interval":86400},
		"other":{"type":"http","behavior":"domain","url":"https://example.com/other.yaml","interval":86400}
	}},"renames":{"cn":"cn-renamed"}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	for _, want := range []string{"cn-renamed:", "RULE-SET,cn-renamed,PROXY", "RULE-SET,cn-renamed,DIRECT"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("missing %q:\n%s", want, raw)
		}
	}
	if strings.Contains(raw, "RULE-SET,cn,") {
		t.Fatalf("old RULE-SET ref remains:\n%s", raw)
	}
}

func TestStructureSubRulesRenameSyncsSubRule(t *testing.T) {
	s, path := structureTestState(t, structureRuleRefsSample)
	code, out := structurePut(t, s, `{"sections":{"sub-rules":{
		"sub1-renamed":["RULE-SET,cn,DIRECT","MATCH,DIRECT"],
		"sub2":["SUB-RULE,(DOMAIN,example.com),sub1","MATCH,DIRECT"]
	}},"renames":{"sub1":"sub1-renamed"}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	for _, want := range []string{
		"sub1-renamed:",
		"SUB-RULE,(NETWORK,UDP),sub1-renamed",
		"SUB-RULE,sub1-renamed",
		"SUB-RULE,(DOMAIN,example.com),sub1-renamed",
	} {
		if !strings.Contains(raw, want) {
			t.Fatalf("missing %q:\n%s", want, raw)
		}
	}
	if strings.Contains(raw, ",sub1\n") || strings.Contains(raw, "  sub1:") {
		t.Fatalf("old SUB-RULE ref remains:\n%s", raw)
	}
}

// 删除语义与删节点一致：provider 删了清组 use；rule-provider /
// sub-rules 的引用在规则字符串里，不自动删规则，校验拦截。
func TestStructureDeleteProviderAndRuleRefs(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	code, out := structurePut(t, s, `{"sections":{"proxy-providers":{}}}`)
	if code != 200 {
		t.Fatalf("delete provider PUT -> %d %v", code, out)
	}
	if raw := readProfile(t, path); strings.Contains(raw, "airport") {
		t.Fatalf("deleted provider or its use ref remains:\n%s", raw)
	}

	s2, path2 := structureTestState(t, structureSample)
	code, out = structurePut(t, s2, `{"sections":{"rule-providers":{}}}`)
	if code != 400 {
		t.Fatalf("delete rule-provider PUT -> %d %v, want 400", code, out)
	}
	if detail, _ := out["detail"].(string); !strings.Contains(detail, "rule-provider") {
		t.Fatalf("detail = %q", detail)
	}
	if raw := readProfile(t, path2); raw != structureSample {
		t.Fatalf("file written despite validation failure:\n%s", raw)
	}

	s3, path3 := structureTestState(t, structureRuleRefsSample)
	code, out = structurePut(t, s3, `{"sections":{"sub-rules":{
		"sub2":["SUB-RULE,(DOMAIN,example.com),sub1","MATCH,DIRECT"]
	}}}`)
	if code != 400 {
		t.Fatalf("delete sub-rules PUT -> %d %v, want 400", code, out)
	}
	if detail, _ := out["detail"].(string); !strings.Contains(detail, "子规则集") {
		t.Fatalf("detail = %q", detail)
	}
	if raw := readProfile(t, path3); raw != structureRuleRefsSample {
		t.Fatalf("file written despite validation failure:\n%s", raw)
	}
}

// global 区含非标量顶层键（字段目录里 tun/profile/ntp/tls/geox-url/
// external-controller-cors 是 object、hosts 是 map、lan-allowed-ips/
// authentication 是 list）：GET 要读得到、PUT 要写得回，草稿缺失的
// 键要真删，分区键混进 global 仍拒绝。
const structureGlobalSample = `mixed-port: 7890
mode: rule
tun: # TUN 注释
  enable: true
  stack: system # 栈注释
  mtu: 9000
hosts:
  nas.home.arpa: 192.168.1.2
  multi.home.arpa: [192.168.1.3, 192.168.1.4]
profile:
  store-selected: true
ntp:
  enable: true
  server: time.apple.com
geox-url:
  geoip: https://example.com/geoip.dat
external-controller-cors:
  allow-origins: ['*']
lan-allowed-ips:
  - 192.168.0.0/16
authentication:
  - alice:secret1
tls:
  certificate: /tmp/cert.pem
dns:
  enable: true
  listen: :1053
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1, DIRECT]
rules:
  - MATCH,PROXY
`

// 订阅新版：tun.mtu/hosts 被订阅改了、profile 新增 store-fake-ip。
const structureGlobalSampleV2 = `mixed-port: 7890
mode: rule
tun:
  enable: true
  stack: system
  mtu: 1280
hosts:
  nas.home.arpa: 192.168.1.99
profile:
  store-selected: true
  store-fake-ip: true
ntp:
  enable: true
  server: time.apple.com
geox-url:
  geoip: https://example.com/geoip.dat
external-controller-cors:
  allow-origins: ['*']
lan-allowed-ips:
  - 192.168.0.0/16
authentication:
  - alice:secret1
tls:
  certificate: /tmp/cert.pem
dns:
  enable: true
  listen: :1053
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1, DIRECT]
rules:
  - MATCH,PROXY
`

func globalDraft(t *testing.T, s *appState) map[string]any {
	t.Helper()
	out := structureGet(t, s)
	sections, _ := out["sections"].(map[string]any)
	global, _ := sections["global"].(map[string]any)
	if global == nil {
		t.Fatalf("global missing in GET: %v", out)
	}
	return global
}

func putGlobalDraft(t *testing.T, s *appState, global map[string]any) (int, map[string]any) {
	t.Helper()
	body, err := json.Marshal(map[string]any{"sections": map[string]any{"global": global}})
	if err != nil {
		t.Fatal(err)
	}
	return structurePut(t, s, string(body))
}

func TestStructureGlobalNonScalarRoundtrip(t *testing.T) {
	s, path := structureTestState(t, structureGlobalSample)
	out := structureGet(t, s)
	counts, _ := out["counts"].(map[string]any)
	if counts["global"] != float64(11) {
		t.Fatalf("counts[global] = %v, want 11 (all: %v)", counts["global"], counts)
	}
	global := globalDraft(t, s)
	tun, _ := global["tun"].(map[string]any)
	if tun["enable"] != true || tun["stack"] != "system" || tun["mtu"] != float64(9000) {
		t.Fatalf("global tun = %v", tun)
	}
	hosts, _ := global["hosts"].(map[string]any)
	if hosts["nas.home.arpa"] != "192.168.1.2" {
		t.Fatalf("global hosts = %v", hosts)
	}
	if multi, _ := hosts["multi.home.arpa"].([]any); len(multi) != 2 {
		t.Fatalf("global hosts multi = %v", hosts["multi.home.arpa"])
	}
	for _, key := range []string{"profile", "ntp", "geox-url", "external-controller-cors", "tls"} {
		if _, isObj := global[key].(map[string]any); !isObj {
			t.Fatalf("global[%s] = %v, want object", key, global[key])
		}
	}
	for _, key := range []string{"lan-allowed-ips", "authentication"} {
		if list, isList := global[key].([]any); !isList || len(list) != 1 {
			t.Fatalf("global[%s] = %v, want 1-item list", key, global[key])
		}
	}
	for _, key := range []string{"dns", "proxies", "proxy-groups", "rules"} {
		if _, leaked := global[key]; leaked {
			t.Fatalf("section key %s leaked into global: %v", key, global)
		}
	}
	if notes, _ := out["notes"].(map[string]any); !strings.Contains(notes["global"].(string), "tun") {
		t.Fatalf("notes.global = %v", notes["global"])
	}

	// 原样往返保存：非标量键与注释都在
	code, putOut := putGlobalDraft(t, s, global)
	if code != 200 {
		t.Fatalf("roundtrip PUT -> %d %v", code, putOut)
	}
	raw := readProfile(t, path)
	for _, want := range []string{
		"# TUN 注释", "# 栈注释", "mtu: 9000", "nas.home.arpa",
		"store-selected: true", "time.apple.com", "geoip.dat",
		"192.168.0.0/16", "alice:secret1", "/tmp/cert.pem",
	} {
		if !strings.Contains(raw, want) {
			t.Fatalf("roundtrip saved profile missing %q:\n%s", want, raw)
		}
	}
}

func TestStructureGlobalEditTunMtuAndAddListKey(t *testing.T) {
	s, path := structureTestState(t, structureGlobalSample)
	global := globalDraft(t, s)
	global["tun"].(map[string]any)["mtu"] = float64(1400)
	global["skip-auth-prefixes"] = []any{"127.0.0.1/8"}
	code, out := putGlobalDraft(t, s, global)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	for _, want := range []string{"mtu: 1400", "# 栈注释", "skip-auth-prefixes", "127.0.0.1/8", "nas.home.arpa"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("saved profile missing %q:\n%s", want, raw)
		}
	}
	if strings.Contains(raw, "mtu: 9000") {
		t.Fatalf("old mtu remains:\n%s", raw)
	}
	if tun, _ := globalDraft(t, s)["tun"].(map[string]any); tun["mtu"] != float64(1400) {
		t.Fatalf("tun after save = %v", tun)
	}
}

func TestStructureGlobalDeleteHostsKey(t *testing.T) {
	s, path := structureTestState(t, structureGlobalSample)
	global := globalDraft(t, s)
	delete(global, "hosts")
	code, out := putGlobalDraft(t, s, global)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	if strings.Contains(raw, "hosts:") || strings.Contains(raw, "nas.home.arpa") {
		t.Fatalf("hosts not deleted:\n%s", raw)
	}
	// 其余非标量键不受影响
	for _, want := range []string{"tun:", "mtu: 9000", "profile:", "authentication:"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("saved profile missing %q:\n%s", want, raw)
		}
	}
	if _, has := globalDraft(t, s)["hosts"]; has {
		t.Fatal("hosts back in GET after delete")
	}
}

func TestStructureGlobalRejectsSectionKeys(t *testing.T) {
	for _, key := range []string{"dns", "sniffer", "proxies", "proxy-groups", "rules", "rule-providers"} {
		t.Run(key, func(t *testing.T) {
			s, path := structureTestState(t, structureGlobalSample)
			global := globalDraft(t, s)
			global[key] = map[string]any{"enable": true}
			code, out := putGlobalDraft(t, s, global)
			if code != 400 {
				t.Fatalf("PUT global with %s -> %d %v, want 400", key, code, out)
			}
			if detail, _ := out["detail"].(string); !strings.Contains(detail, "独立分区") {
				t.Fatalf("detail = %q", detail)
			}
			if raw := readProfile(t, path); raw != structureGlobalSample {
				t.Fatalf("file written despite rejection:\n%s", raw)
			}
		})
	}
}

func TestStructureGlobalDeleteWholeSection(t *testing.T) {
	s, path := structureTestState(t, structureGlobalSample)
	code, out := structurePut(t, s, `{"sections":{"global":null}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	for _, gone := range []string{"mixed-port:", "tun:", "hosts:", "profile:", "authentication:"} {
		if strings.Contains(raw, gone) {
			t.Fatalf("%q remains after global delete:\n%s", gone, raw)
		}
	}
	for _, want := range []string{"dns:", "proxies:", "proxy-groups:", "rules:"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("section %q lost after global delete:\n%s", want, raw)
		}
	}
}

// 本地改 tun.mtu + 删 hosts 后订阅更新：本地改动保留、本地没碰的
// profile 跟随新订阅。
func TestStructureGlobalLocalEditsSurviveRefresh(t *testing.T) {
	s, path := structureTestState(t, structureGlobalSample)
	global := globalDraft(t, s)
	global["tun"].(map[string]any)["mtu"] = float64(1400)
	delete(global, "hosts")
	code, out := putGlobalDraft(t, s, global)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	srv := subServer(t, structureGlobalSampleV2, nil, nil)
	s.meta["sub"]["source_url"] = srv.URL
	if _, _, err := s.refreshProfileInternal("sub"); err != nil {
		t.Fatalf("refresh: %v", err)
	}
	raw := readProfile(t, path)
	if !strings.Contains(raw, "mtu: 1400") || strings.Contains(raw, "mtu: 1280") {
		t.Fatalf("local tun.mtu not kept after refresh:\n%s", raw)
	}
	if strings.Contains(raw, "hosts:") || strings.Contains(raw, "nas.home.arpa") {
		t.Fatalf("locally deleted hosts came back after refresh:\n%s", raw)
	}
	if !strings.Contains(raw, "store-fake-ip: true") {
		t.Fatalf("untouched profile did not follow subscription:\n%s", raw)
	}
}
