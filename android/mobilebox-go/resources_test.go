package mobilebox

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"gopkg.in/yaml.v3"
)

func TestResourcesComposeAPI(t *testing.T) {
	// Tests share one process: allow Init to re-seed into this test's temp dir.
	st.mu.Lock()
	st.initialized = false
	st.mu.Unlock()
	dir := t.TempDir()
	if err := Init(dir); err != nil {
		t.Fatalf("Init: %v", err)
	}
	base := "http://127.0.0.1:" + itoa(Port())

	res := ProfileResources{
		AddedRules: []AddedRule{
			{Type: "DOMAIN-SUFFIX", Value: "blocked.example", Target: "REJECT", Position: "prepend"},
			{Type: "IP-CIDR", Value: "10.0.0.0/8", Target: "DIRECT", NoResolve: true, Position: "append"},
		},
		Proxies:     "proxies:\n  - name: my-socks\n    type: socks5\n    server: 127.0.0.1\n    port: 1080\n",
		ProxyGroups: "proxy-groups:\n  - name: my-group\n    type: select\n    proxies:\n      - my-socks\n      - DIRECT\n",
		RuleProviders: []RuleProviderItem{
			{Name: "my-rules", Type: "http", Behavior: "domain", Format: "yaml", URL: "https://example.com/rules.yaml", Interval: 86400},
		},
		Scripts: []ScriptItem{
			{Name: "rename-port", Enabled: true, Content: "function main(config) { config['mixed-port'] = 7891; config.extra = 'from-script'; return config; }"},
		},
		Filters:  []FilterItem{{Label: "香港", Regex: "(?i)hk|香港"}},
		IconSets: []IconSet{{Name: "test-set", Icons: []IconItem{{Name: "香港", URL: "https://example.com/hk.png"}}}},
	}

	// invalid script should be rejected
	bad := res
	bad.Scripts = []ScriptItem{{Name: "bad", Enabled: true, Content: "function main(config) { return config"}}
	if status := putResources(t, base, seedName, bad); status != 400 {
		t.Fatalf("expected 400 for broken script, got %d", status)
	}

	if status := putResources(t, base, seedName, res); status != 200 {
		t.Fatalf("expected 200, got %d", status)
	}

	// GET returns what was saved
	getReq, _ := http.NewRequest(http.MethodGet, base+"/api/resources", nil)
	resp, err := http.DefaultClient.Do(getReq)
	if err != nil {
		t.Fatalf("GET resources: %v", err)
	}
	defer resp.Body.Close()
	var got map[string]any
	if err := json.NewDecoder(resp.Body).Decode(&got); err != nil {
		t.Fatalf("decode resources: %v", err)
	}
	if got["profile"] != seedName {
		t.Fatalf("unexpected profile: %v", got["profile"])
	}
	saved, _ := got["resources"].(map[string]any)
	if len(asSlice(saved["added_rules"])) != 2 {
		t.Fatalf("added_rules not persisted: %v", saved["added_rules"])
	}

	// active.yaml must contain the merged result
	raw, err := os.ReadFile(st.activePath)
	if err != nil {
		t.Fatalf("read active: %v", err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(raw, &doc); err != nil {
		t.Fatalf("active yaml: %v", err)
	}
	if int(numOr(doc["mixed-port"], 0)) != 7891 {
		t.Fatalf("script not applied, mixed-port=%v", doc["mixed-port"])
	}
	if doc["extra"] != "from-script" {
		t.Fatalf("script field missing: %v", doc["extra"])
	}
	rules := asSlice(doc["rules"])
	if len(rules) < 4 {
		t.Fatalf("rules too short: %v", rules)
	}
	if rules[0] != "DOMAIN-SUFFIX,blocked.example,REJECT" {
		t.Fatalf("prepend rule missing: %v", rules[0])
	}
	if rules[len(rules)-1] != "IP-CIDR,10.0.0.0/8,DIRECT,no-resolve" {
		t.Fatalf("append rule missing: %v", rules[len(rules)-1])
	}
	proxies := asSlice(doc["proxies"])
	if len(proxies) != 1 || itemName(proxies[0]) != "my-socks" {
		t.Fatalf("custom proxy missing: %v", proxies)
	}
	groups := asSlice(doc["proxy-groups"])
	if len(groups) != 2 || itemName(groups[0]) != "选择代理" || itemName(groups[1]) != "my-group" {
		t.Fatalf("custom group not merged: %v", groups)
	}
	providers, _ := doc["rule-providers"].(map[string]any)
	def, _ := providers["my-rules"].(map[string]any)
	if def == nil || def["url"] != "https://example.com/rules.yaml" || def["behavior"] != "domain" {
		t.Fatalf("rule provider not merged: %v", providers)
	}
	if def["path"] == "" || !strings.HasPrefix(def["path"].(string), "./ruleset/") {
		t.Fatalf("default provider path missing: %v", def["path"])
	}

	// clearing resources restores the raw profile
	if status := putResources(t, base, seedName, ProfileResources{}); status != 200 {
		t.Fatalf("expected 200 when clearing, got %d", status)
	}
	raw, _ = os.ReadFile(st.activePath)
	doc = map[string]any{}
	if err := yaml.Unmarshal(raw, &doc); err != nil {
		t.Fatalf("active yaml after clear: %v", err)
	}
	if int(numOr(doc["mixed-port"], 0)) != 7890 {
		t.Fatalf("clear should restore raw profile, mixed-port=%v", doc["mixed-port"])
	}
	if _, ok := doc["rule-providers"]; ok {
		t.Fatalf("rule-providers should be gone after clearing")
	}
}

func TestResourcesScriptTimeout(t *testing.T) {
	src := "function main(config) { while (true) {} }"
	if _, err := runJSConfig(src, map[string]any{"mixed-port": 7890}); err == nil {
		t.Fatalf("expected timeout error")
	}
	if err := checkScript("var x = 1;"); err == nil {
		t.Fatalf("script without main should be rejected")
	}
	if err := checkScript(src); err != nil {
		t.Fatalf("syntax-valid script rejected: %v", err)
	}
}

func TestResourcesScriptTopLevelReturn(t *testing.T) {
	// Mihomo Party style scripts may define main(config) and end with a
	// top-level `return config;`. Both must be accepted and main must run.
	src := `function main(config) {
  config["mode"] = "Rule";
  var proxies = config["proxies"] || [];
  proxies.push({ name: "DNS_Hijack", type: "dns" });
  config["proxies"] = proxies;
  config["rules"] = ["DST-PORT,53,DNS_Hijack", "MATCH,DIRECT"];
  return config;
}
return config;
`
	if err := checkScript(src); err != nil {
		t.Fatalf("top-level return rejected: %v", err)
	}
	out, err := runJSConfig(src, map[string]any{"proxies": []any{}})
	if err != nil {
		t.Fatalf("runJSConfig: %v", err)
	}
	if out["mode"] != "Rule" {
		t.Fatalf("main(config) not applied: %v", out)
	}
	ps, _ := out["proxies"].([]any)
	if len(ps) != 1 {
		t.Fatalf("expected DNS_Hijack proxy, got %v", ps)
	}
}

func patchProfile(t *testing.T, base, name string, payload map[string]any) (int, map[string]any) {
	t.Helper()
	body, _ := json.Marshal(payload)
	req, err := http.NewRequest(http.MethodPatch, base+"/api/profiles/"+name, bytes.NewReader(body))
	if err != nil {
		t.Fatalf("new request: %v", err)
	}
	req.Header.Set("Content-Type", "application/json")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("PATCH profile: %v", err)
	}
	defer resp.Body.Close()
	var out map[string]any
	_ = json.NewDecoder(resp.Body).Decode(&out)
	return resp.StatusCode, out
}

func TestProfileUpdateRenameAndURL(t *testing.T) {
	st.mu.Lock()
	st.initialized = false
	st.mu.Unlock()
	if err := Init(t.TempDir()); err != nil {
		t.Fatalf("Init: %v", err)
	}
	base := "http://127.0.0.1:" + itoa(Port())

	// Give the active seed profile a resource overlay so we can verify it moves.
	res := ProfileResources{}
	res.AddedRules = []AddedRule{{Type: "DOMAIN-SUFFIX", Value: "keep.example", Target: "REJECT", Position: "prepend"}}
	if status := putResources(t, base, seedName, res); status != 200 {
		t.Fatalf("seed resources: %d", status)
	}

	// Import a second (inactive) profile.
	impBody, _ := json.Marshal(map[string]any{"name": "second", "content": "mixed-port: 7892\n"})
	impReq, _ := http.NewRequest(http.MethodPost, base+"/api/profiles/import", bytes.NewReader(impBody))
	impReq.Header.Set("Content-Type", "application/json")
	impResp, err := http.DefaultClient.Do(impReq)
	if err != nil {
		t.Fatalf("import: %v", err)
	}
	impResp.Body.Close()

	// Rename the active profile and set a subscription URL.
	status, out := patchProfile(t, base, seedName, map[string]any{"name": "改名配置", "source_url": "https://example.com/sub"})
	if status != 200 || out["name"] != "改名配置" || out["active"] != true {
		t.Fatalf("rename active: status=%d out=%v", status, out)
	}

	list := getJSON(t, base+"/api/profiles")
	if list["active"] != "改名配置" {
		t.Fatalf("active not updated: %v", list["active"])
	}
	var found map[string]any
	for _, raw := range list["profiles"].([]any) {
		item := raw.(map[string]any)
		if item["name"] == "改名配置" {
			found = item
		}
		if item["name"] == seedName {
			t.Fatalf("old profile name still listed")
		}
	}
	if found == nil || found["source_url"] != "https://example.com/sub" || found["active"] != true {
		t.Fatalf("renamed profile metadata wrong: %v", found)
	}

	// Resources and composed active config must follow the new name.
	resOut := getJSON(t, base+"/api/resources?profile="+"改名配置")
	resMap, _ := resOut["resources"].(map[string]any)
	rules := asSlice(resMap["added_rules"])
	if len(rules) != 1 {
		t.Fatalf("resources not migrated: %v", resOut)
	}
	rawActive, err := os.ReadFile(st.activePath)
	if err != nil || !strings.Contains(string(rawActive), "keep.example") {
		t.Fatalf("active config lost resource overlay: %v", err)
	}
	if rules := loadProfileResources(seedName).AddedRules; len(rules) != 0 {
		t.Fatalf("old resource key remained")
	}

	// Invalid updates are rejected.
	if s, _ := patchProfile(t, base, "改名配置", map[string]any{"name": ""}); s != 400 {
		t.Fatalf("empty name should be 400, got %d", s)
	}
	if s, _ := patchProfile(t, base, "改名配置", map[string]any{"name": "second"}); s != 400 {
		t.Fatalf("duplicate name should be 400, got %d", s)
	}
	if s, _ := patchProfile(t, base, "missing", map[string]any{"name": "x"}); s != 400 {
		t.Fatalf("missing profile should be 400, got %d", s)
	}

	// Clearing URL alone keeps the name and drops stale subscription data.
	status, out = patchProfile(t, base, "改名配置", map[string]any{"source_url": ""})
	if status != 200 || out["name"] != "改名配置" {
		t.Fatalf("clear url: status=%d out=%v", status, out)
	}

	// Renaming an inactive profile keeps the active one untouched.
	status, out = patchProfile(t, base, "second", map[string]any{"name": "second-renamed"})
	if status != 200 || out["name"] != "second-renamed" || out["active"] != false {
		t.Fatalf("rename inactive: status=%d out=%v", status, out)
	}
	list = getJSON(t, base+"/api/profiles")
	if list["active"] != "改名配置" {
		t.Fatalf("active changed unexpectedly: %v", list["active"])
	}
}

func putResources(t *testing.T, base, profile string, res ProfileResources) int {
	t.Helper()
	body, _ := json.Marshal(map[string]any{"profile": profile, "resources": res})
	req, err := http.NewRequest(http.MethodPut, base+"/api/resources", bytes.NewReader(body))
	if err != nil {
		t.Fatalf("new request: %v", err)
	}
	req.Header.Set("Content-Type", "application/json")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("PUT resources: %v", err)
	}
	defer resp.Body.Close()
	return resp.StatusCode
}

func asSlice(v any) []any {
	if s, ok := v.([]any); ok {
		return s
	}
	return nil
}

func itoa(n int) string {
	digits := ""
	if n == 0 {
		return "0"
	}
	for n > 0 {
		digits = string(rune('0'+n%10)) + digits
		n /= 10
	}
	return digits
}

func TestGlobalRulesAndLogicRule(t *testing.T) {
	st.mu.Lock()
	st.initialized = false
	st.mu.Unlock()
	if err := Init(t.TempDir()); err != nil {
		t.Fatalf("Init: %v", err)
	}
	base := "http://127.0.0.1:" + itoa(Port())

	// AND logic rule: value may contain commas, target/type may not.
	res := ProfileResources{}
	res.AddedRules = []AddedRule{
		{Type: "AND", Value: "((NETWORK,UDP),(DST-PORT,443))", Target: "REJECT-DROP", Position: "prepend"},
		{Type: "DOMAIN-SUFFIX", Value: "x.example", Target: "DIRECT", Position: "append"},
	}
	if status := putResources(t, base, seedName, res); status != 200 {
		t.Fatalf("put resources with AND rule: %d", status)
	}
	bad := ProfileResources{}
	bad.AddedRules = []AddedRule{{Type: "DOMAIN", Value: "a.example", Target: "DIRECT,no-resolve"}}
	if status := putResources(t, base, seedName, bad); status != 400 {
		t.Fatalf("comma in target should be rejected, got %d", status)
	}

	// Save global rules and compose.
	body, _ := json.Marshal(map[string]any{"profile": seedName, "rules": []AddedRule{
		{Type: "GEOSITE", Value: "private", Target: "DIRECT"},
		{Type: "DST-PORT", Value: "853", Target: "REJECT"},
	}})
	req, _ := http.NewRequest(http.MethodPut, base+"/api/global-rules", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("PUT global rules: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != 200 {
		t.Fatalf("PUT global rules status %d", resp.StatusCode)
	}
	raw, _ := os.ReadFile(st.activePath)
	text := string(raw)
	for _, want := range []string{"AND,((NETWORK,UDP),(DST-PORT,443)),REJECT-DROP", "GEOSITE,private,DIRECT", "DST-PORT,853,REJECT", "DOMAIN-SUFFIX,x.example,DIRECT"} {
		if !strings.Contains(text, want) {
			t.Fatalf("active config missing %q:\n%s", want, text)
		}
	}

	// Disable the second global rule for this profile.
	res = loadProfileResources(seedName)
	res.DisabledGlobalRules = []int{1}
	if status := putResources(t, base, seedName, res); status != 200 {
		t.Fatalf("disable global rule: %d", status)
	}
	raw, _ = os.ReadFile(st.activePath)
	text = string(raw)
	if !strings.Contains(text, "GEOSITE,private,DIRECT") {
		t.Fatalf("enabled global rule missing:\n%s", text)
	}
	if strings.Contains(text, "DST-PORT,853,REJECT") {
		t.Fatalf("disabled global rule still present:\n%s", text)
	}

	// GET returns rules + disabled indexes.
	got := getJSON(t, base+"/api/global-rules?profile="+seedName)
	if len(asSlice(got["rules"])) != 2 {
		t.Fatalf("global rules not returned: %v", got)
	}
	dis, _ := got["disabled"].([]any)
	if len(dis) != 1 || dis[0].(float64) != 1 {
		t.Fatalf("disabled indexes not returned: %v", got)
	}
}

func TestResourcesScriptFetchAPI(t *testing.T) {
	st.mu.Lock()
	st.initialized = false
	st.mu.Unlock()
	dir := t.TempDir()
	if err := Init(dir); err != nil {
		t.Fatalf("Init: %v", err)
	}
	base := "http://127.0.0.1:" + itoa(Port())
	script := "function main(config) { config['mixed-port'] = 7892; return config; }\n"
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/dance-overlay.js" {
			_, _ = w.Write([]byte(script))
			return
		}
		http.NotFound(w, r)
	}))
	defer srv.Close()

	body, _ := json.Marshal(map[string]string{"url": srv.URL + "/dance-overlay.js"})
	fetchReq, _ := http.NewRequest(http.MethodPost, base+"/api/resources/script/fetch", bytes.NewReader(body))
	fetchReq.Header.Set("Content-Type", "application/json")
	resp, err := http.DefaultClient.Do(fetchReq)
	if err != nil {
		t.Fatalf("POST script/fetch: %v", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		t.Fatalf("expected 200, got %d", resp.StatusCode)
	}
	var got map[string]any
	if err := json.NewDecoder(resp.Body).Decode(&got); err != nil {
		t.Fatal(err)
	}
	if got["content"] != script || got["name"] != "dance-overlay" {
		t.Fatalf("unexpected fetch result: %v", got)
	}

	bad, _ := json.Marshal(map[string]string{"url": "file:///etc/passwd"})
	badReq, _ := http.NewRequest(http.MethodPost, base+"/api/resources/script/fetch", bytes.NewReader(bad))
	badReq.Header.Set("Content-Type", "application/json")
	resp2, err := http.DefaultClient.Do(badReq)
	if err != nil {
		t.Fatalf("POST bad url: %v", err)
	}
	defer resp2.Body.Close()
	if resp2.StatusCode != 400 {
		t.Fatalf("expected 400 for file:// url, got %d", resp2.StatusCode)
	}
}

func TestMergeSubscriptionNodesIntoFullConfig(t *testing.T) {
	full := "mixed-port: 7890\nproxies:\n  - {name: DNS_Hijack, type: dns}\nproxy-providers:\n  免流订阅: {type: http, url: \"https://example.com/ml\"}\nproxy-groups:\n  - {name: 国外代理, type: select, include-all: true}\nrules: [MATCH,国外代理]\n"
	sub := []byte("proxies:\n  - {name: DNS_Hijack, type: direct}\n  - {name: 香港01, type: ss, server: hk.example.com, port: 443}\nproxy-providers:\n  免流订阅: {type: http, url: \"https://example.com/other\"}\n  订阅集: {type: http, url: \"https://example.com/sub\"}\n")
	out, warnings := mergeSubscriptionNodes(full, sub)
	if len(warnings) != 0 {
		t.Fatalf("warnings: %v", warnings)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatal(err)
	}
	proxies, _ := doc["proxies"].([]any)
	if len(proxies) != 2 {
		t.Fatalf("proxies = %v, want DNS_Hijack + 香港01", proxies)
	}
	if itemName(proxies[0]) != "DNS_Hijack" || itemName(proxies[1]) != "香港01" {
		t.Fatalf("proxy names = %v", proxies)
	}
	providers, _ := doc["proxy-providers"].(map[string]any)
	if len(providers) != 2 {
		t.Fatalf("providers = %v", providers)
	}
	ml, _ := providers["免流订阅"].(map[string]any)
	if ml["url"] != "https://example.com/ml" {
		t.Fatalf("existing provider overwritten: %v", ml)
	}
	// no subscription nodes -> verbatim
	out2, _ := mergeSubscriptionNodes(full, []byte("mixed-port: 7891\n"))
	if string(out2) != full {
		t.Fatalf("expected verbatim, got %s", out2)
	}
}

func TestLegacyOverrideMigration(t *testing.T) {
	// User-edited override that merely shares the builtin name must survive restart.
	dir := t.TempDir()
	raw := `{"version":1,"profiles":{},"global_override":{"name":"免流","enabled":true,"kind":"js","content":"function main(config){ config.custom='mine'; return config; }"}}`
	if err := os.WriteFile(filepath.Join(dir, "resources.json"), []byte(raw), 0o600); err != nil {
		t.Fatal(err)
	}
	initResources(dir)
	ov := loadGlobalOverride()
	if ov == nil || ov.Kind != "js" || !strings.Contains(ov.Content, "config.custom") {
		t.Fatalf("user override was clobbered: %+v", ov)
	}

	// The real legacy builtin JS override is now cleared on load: 内置
	// 免流/不免流配置已删除，迁移目标不复存在，残留的旧内置脚本
	// （按内容头识别）清掉，当前订阅原文生效。
	dir2 := t.TempDir()
	legacy := "// Mihomo 覆写脚本（2026-12-25 全量版）\nfunction main(config) {\n  const providersBase = {};\n  return config;\n}\n"
	payload, _ := json.Marshal(map[string]any{
		"version":  1,
		"profiles": map[string]any{},
		"global_override": map[string]any{
			"name": "免流", "enabled": true, "kind": "js", "content": legacy,
		},
	})
	if err := os.WriteFile(filepath.Join(dir2, "resources.json"), payload, 0o600); err != nil {
		t.Fatal(err)
	}
	initResources(dir2)
	ov = loadGlobalOverride()
	if ov != nil {
		t.Fatalf("legacy builtin was not cleared: %+v", ov)
	}
	// Cleared state is persisted so later starts never migrate again.
	var stored resourcesFile
	storedRaw, err := os.ReadFile(filepath.Join(dir2, "resources.json"))
	if err != nil {
		t.Fatalf("read persisted file: %v", err)
	}
	if err := json.Unmarshal(storedRaw, &stored); err != nil {
		t.Fatalf("decode persisted file: %v", err)
	}
	if stored.Version != resourcesVersion {
		t.Fatalf("stored version=%d, want %d", stored.Version, resourcesVersion)
	}
	if stored.GlobalOverride != nil {
		t.Fatalf("cleared override leaked into stored file: %+v", stored.GlobalOverride)
	}
}

func TestLegacyOverrideMigrationIgnoresVersionGate(t *testing.T) {
	// 旧版曾把 version 写成任意值却留下旧内置 JS（或 kind 为空/YAML）：
	// 只要内容仍被识别为旧内置脚本，就必须清掉——内置配置已删除，
	// 脚本引用的内置节点/组不复存在，留着只会让覆写悄悄不生效。
	cases := []struct {
		name string
		kind string
	}{
		{"js", "js"},
		{"empty", ""},
		{"yaml", "yaml"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			dir := t.TempDir()
			legacy := "// Mihomo 覆写脚本（2026-12-25 全量版）\nfunction main(config) {\n  const providersBase = {};\n  return config;\n}\n"
			payload, _ := json.Marshal(map[string]any{
				"version":  resourcesVersion,
				"profiles": map[string]any{},
				"global_override": map[string]any{
					"name": "免流", "enabled": true, "kind": tc.kind, "content": legacy,
				},
			})
			if err := os.WriteFile(filepath.Join(dir, "resources.json"), payload, 0o600); err != nil {
				t.Fatal(err)
			}
			initResources(dir)
			ov := loadGlobalOverride()
			if ov != nil {
				t.Fatalf("legacy builtin was not cleared: %+v", ov)
			}
		})
	}

	// 同名 YAML 覆写（不是旧内置 JS）绝不能被替换。
	dir := t.TempDir()
	payload, _ := json.Marshal(map[string]any{
		"version":  resourcesVersion,
		"profiles": map[string]any{},
		"global_override": map[string]any{
			"name": "免流", "enabled": true, "kind": "yaml", "content": "mixed-port: 7899\n",
		},
	})
	if err := os.WriteFile(filepath.Join(dir, "resources.json"), payload, 0o600); err != nil {
		t.Fatal(err)
	}
	initResources(dir)
	ov := loadGlobalOverride()
	if ov == nil || ov.Kind != "yaml" || !strings.Contains(ov.Content, "7899") {
		t.Fatalf("yaml override was clobbered: %+v", ov)
	}
}
