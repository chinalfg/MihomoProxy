package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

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
	s := &appState{
		profilesDir:  profilesDir,
		configDir:    configDir,
		activePath:   filepath.Join(configDir, "active.yaml"),
		statePath:    filepath.Join(configDir, "state.json"),
		indexPath:    filepath.Join(profilesDir, "index.json"),
		meta:         map[string]map[string]any{"sub": {"source_url": "", "updated_at": "2027-01-01 00:00"}},
		profileState: map[string]any{"active": "sub"},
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
		"global": 4, "dns": 3, "sniffer": 1, "listeners": 1, "proxies": 2,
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
	if _, hasTun := global["tun"]; hasTun {
		t.Fatalf("tun (non-scalar) leaked into global: %v", global)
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
		"global":{"mixed-port":7891,"allow-lan":true,"mode":"rule","log-level":"info"},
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
		{"port conflict", `{"sections":{"global":{"mixed-port":10808,"allow-lan":false,"mode":"rule","log-level":"info"}}}`, "端口冲突"},
		{"port range", `{"sections":{"global":{"mixed-port":70000,"allow-lan":false,"mode":"rule","log-level":"info"}}}`, "超出范围"},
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
	s.meta["sub"]["source_url"] = srv.URL
	_, warnings, err := s.refreshProfileInternal("sub")
	if err != nil {
		t.Fatalf("refresh: %v", err)
	}
	raw := readProfile(t, path)
	if raw != structureSampleV2 {
		t.Fatalf("fresh subscription not kept verbatim:\n%s", raw)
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
	s, _ := structureTestState(t, structureSample)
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
	s, _ := structureTestState(t, structureSample)
	// 第二个配置没有订阅链接，应被 skipped
	if err := os.WriteFile(filepath.Join(s.profilesDir, "local.yaml"), []byte(structureSample), 0o600); err != nil {
		t.Fatal(err)
	}
	s.meta["local"] = map[string]any{"source_url": ""}
	srv := subServer(t, structureSampleV2, nil, nil)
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
	s, _ := structureTestState(t, structureSample)
	var hits atomic.Int32
	srv := subServer(t, structureSampleV2, &hits, nil)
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
