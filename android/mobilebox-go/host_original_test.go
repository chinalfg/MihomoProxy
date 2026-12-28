package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"gopkg.in/yaml.v3"
)

const hostOriginalSample = `# 订阅注释保留
mixed-port: 7890
proxies:
  - {"name":"US 0.01X","type":"vmess","server":"203.0.113.9","port":61386,"uuid":"11111111-2222-3333-4444-555555555555","alterId":0,"cipher":"auto","udp":true,"network":"ws","ws-opts":{"path":"/"}}
  - name: hk-old # 行内注释
    type: vmess
    server: 203.0.113.10
    port: 443
    uuid: 11111111-2222-3333-4444-555555555555
    tls: true
    servername: old-sni.example.com
    network: ws
    ws-opts:
      path: /ws
      headers:
        host: old.example.com
        User-Agent: test
  - name: plain-http
    type: http
    server: 203.0.113.11
    port: 8080
  - name: ss-node
    type: ss
    server: 203.0.113.12
    port: 8388
    cipher: aes-128-gcm
    password: secret
proxy-providers:
  airport:
    type: http
    url: https://example.com/sub
    override:
      override-expr:
        - (.name) = (.name + " x")
rules:
  - MATCH,DIRECT
`

func parseDocMap(t *testing.T, raw []byte) map[string]any {
	t.Helper()
	var doc map[string]any
	if err := yaml.Unmarshal(raw, &doc); err != nil {
		t.Fatalf("parse: %v\n%s", err, raw)
	}
	return doc
}

func proxyByName(t *testing.T, doc map[string]any, name string) map[string]any {
	t.Helper()
	for _, item := range doc["proxies"].([]any) {
		p := item.(map[string]any)
		if p["name"] == name {
			return p
		}
	}
	t.Fatalf("proxy %s not found", name)
	return nil
}

func TestHostWrittenIntoOriginalAndRestored(t *testing.T) {
	out, backup, changed, err := applyHostToOriginal([]byte(hostOriginalSample), "front.example", true, nil, "")
	if err != nil {
		t.Fatal(err)
	}
	if changed != 4 { // US / hk-old / plain-http / provider，ss 不动
		t.Fatalf("changed = %d, want 4\n%s", changed, out)
	}
	text := string(out)
	if !strings.Contains(text, "# 订阅注释保留") || !strings.Contains(text, "# 行内注释") {
		t.Fatalf("comments lost:\n%s", text)
	}
	if !strings.Contains(text, "Host: front.example") && !strings.Contains(text, `"Host": "front.example"`) && !strings.Contains(text, "Host: \"front.example\"") {
		t.Fatalf("Host not visible in original:\n%s", text)
	}
	doc := parseDocMap(t, out)
	us := proxyByName(t, doc, "US 0.01X")
	usHeaders := us["ws-opts"].(map[string]any)["headers"].(map[string]any)
	if usHeaders["Host"] != "front.example" {
		t.Fatalf("US ws Host = %v", usHeaders)
	}
	if us["ws-opts"].(map[string]any)["path"] != "/" {
		t.Fatalf("US path lost: %v", us["ws-opts"])
	}
	hk := proxyByName(t, doc, "hk-old")
	hkHeaders := hk["ws-opts"].(map[string]any)["headers"].(map[string]any)
	if hkHeaders["Host"] != "front.example" {
		t.Fatalf("hk Host = %v", hkHeaders)
	}
	if _, dup := hkHeaders["host"]; dup {
		t.Fatalf("lowercase host duplicate remains: %v", hkHeaders)
	}
	if hkHeaders["User-Agent"] != "test" {
		t.Fatalf("other header lost: %v", hkHeaders)
	}
	if hk["servername"] != "front.example" || hk["sni"] != "front.example" {
		t.Fatalf("SNI not synced in original: %v / %v", hk["servername"], hk["sni"])
	}
	plain := proxyByName(t, doc, "plain-http")
	if plain["headers"].(map[string]any)["Host"] != "front.example" {
		t.Fatalf("plain http Host = %v", plain["headers"])
	}
	ss := proxyByName(t, doc, "ss-node")
	if _, ok := ss["headers"]; ok {
		t.Fatalf("ss polluted: %v", ss)
	}
	provider := doc["proxy-providers"].(map[string]any)["airport"].(map[string]any)
	exprs := provider["override"].(map[string]any)["override-expr"].([]any)
	joined := ""
	for _, e := range exprs {
		joined += e.(string) + "\n"
	}
	if !strings.Contains(joined, `front.example`) || !strings.Contains(joined, `(.name) = (.name + " x")`) {
		t.Fatalf("provider exprs wrong:\n%s", joined)
	}

	// 取消：按备份恢复，旧 Host/SNI 回来、补的摘掉、用户 expr 保留。
	restored, n, err := restoreHostOriginal(out, backup)
	if err != nil {
		t.Fatal(err)
	}
	if n != 4 {
		t.Fatalf("restored count = %d", n)
	}
	rdoc := parseDocMap(t, restored)
	rus := proxyByName(t, rdoc, "US 0.01X")
	if _, ok := rus["ws-opts"].(map[string]any)["headers"]; ok {
		t.Fatalf("US headers should be gone after restore: %v", rus["ws-opts"])
	}
	rhk := proxyByName(t, rdoc, "hk-old")
	rhkHeaders := rhk["ws-opts"].(map[string]any)["headers"].(map[string]any)
	if rhkHeaders["host"] != "old.example.com" {
		t.Fatalf("hk original host not restored: %v", rhkHeaders)
	}
	if rhk["servername"] != "old-sni.example.com" {
		t.Fatalf("hk servername not restored: %v", rhk["servername"])
	}
	if _, ok := rhk["sni"]; ok {
		t.Fatalf("hk sni should be removed: %v", rhk)
	}
	rplain := proxyByName(t, rdoc, "plain-http")
	if _, ok := rplain["headers"]; ok {
		t.Fatalf("plain headers should be gone: %v", rplain)
	}
	rprovider := rdoc["proxy-providers"].(map[string]any)["airport"].(map[string]any)
	rexprs := rprovider["override"].(map[string]any)["override-expr"].([]any)
	if len(rexprs) != 1 || rexprs[0] != `(.name) = (.name + " x")` {
		t.Fatalf("provider exprs not restored: %v", rexprs)
	}
}

func TestHostOriginalReapplyKeepsBackup(t *testing.T) {
	// 编辑 YAML 保存：原文已带自定义 Host 时重新套用，
	// 备份仍是最初原值，取消还能恢复。
	out, backup, _, err := applyHostToOriginal([]byte(hostOriginalSample), "front.example", true, nil, "")
	if err != nil {
		t.Fatal(err)
	}
	out2, backup2, _, err := applyHostToOriginal(out, "front.example", true, backup, "front.example")
	if err != nil {
		t.Fatal(err)
	}
	restored, _, err := restoreHostOriginal(out2, backup2)
	if err != nil {
		t.Fatal(err)
	}
	doc := parseDocMap(t, restored)
	hk := proxyByName(t, doc, "hk-old")
	if hk["ws-opts"].(map[string]any)["headers"].(map[string]any)["host"] != "old.example.com" {
		t.Fatalf("backup polluted by reapply: %v", hk)
	}
	us := proxyByName(t, doc, "US 0.01X")
	if _, ok := us["ws-opts"].(map[string]any)["headers"]; ok {
		t.Fatalf("US headers should be gone: %v", us)
	}
}

func TestHostOverrideHandlerWritesOriginal(t *testing.T) {
	dir := t.TempDir()
	profilesDir := filepath.Join(dir, "profiles")
	configDir := filepath.Join(dir, "config")
	for _, d := range []string{profilesDir, configDir} {
		if err := os.MkdirAll(d, 0o700); err != nil {
			t.Fatal(err)
		}
	}
	profilePath := filepath.Join(profilesDir, "sub.yaml")
	if err := os.WriteFile(profilePath, []byte(hostOriginalSample), 0o600); err != nil {
		t.Fatal(err)
	}
	s := &appState{
		profilesDir:  profilesDir,
		activePath:   filepath.Join(configDir, "active.yaml"),
		statePath:    filepath.Join(configDir, "state.json"),
		indexPath:    filepath.Join(profilesDir, "index.json"),
		meta:         map[string]map[string]any{},
		profileState: map[string]any{"active": "sub"},
	}
	put := func(body string) map[string]any {
		req := httptest.NewRequest(http.MethodPut, "/api/host-override", strings.NewReader(body))
		rec := httptest.NewRecorder()
		s.handleHostOverride(rec, req)
		if rec.Code != 200 {
			t.Fatalf("PUT %s -> %d %s", body, rec.Code, rec.Body.String())
		}
		var out map[string]any
		if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
			t.Fatal(err)
		}
		return out
	}

	resp := put(`{"host":"front.example","enabled":true,"sync_sni":true}`)
	if resp["in_original"] != true || resp["profiles_changed"] != float64(1) {
		t.Fatalf("resp = %v", resp)
	}
	raw, _ := os.ReadFile(profilePath)
	if !strings.Contains(string(raw), "front.example") {
		t.Fatalf("original not written:\n%s", raw)
	}
	// 编辑 YAML 读到的就是这份原文。
	rec := httptest.NewRecorder()
	s.handleRawGet(rec, "sub")
	if !strings.Contains(rec.Body.String(), "front.example") {
		t.Fatalf("raw GET does not show Host: %s", rec.Body.String())
	}
	// 生效配置也已重新合成带 Host。
	active, _ := os.ReadFile(s.activePath)
	if !strings.Contains(string(active), "front.example") {
		t.Fatalf("active.yaml missing Host:\n%s", active)
	}

	put(`{"host":"front.example","enabled":false,"sync_sni":true}`)
	raw, _ = os.ReadFile(profilePath)
	doc := parseDocMap(t, raw)
	hk := proxyByName(t, doc, "hk-old")
	if hk["ws-opts"].(map[string]any)["headers"].(map[string]any)["host"] != "old.example.com" {
		t.Fatalf("cancel did not restore original: %v", hk)
	}
	if strings.Contains(string(raw), "front.example") {
		t.Fatalf("custom Host remains after cancel:\n%s", raw)
	}
	active, _ = os.ReadFile(s.activePath)
	if strings.Contains(string(active), "front.example") {
		t.Fatalf("active.yaml still has custom Host after cancel:\n%s", active)
	}
}
