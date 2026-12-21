package mobilebox

import (
	"bytes"
	"encoding/json"
	"net/http"
	"os"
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
	resp, err := http.Get(base + "/api/resources")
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
