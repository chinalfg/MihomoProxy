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

const hostFullCoverageSample = `proxies:
  - {name: vless-h2, type: vless, server: 203.0.113.20, port: 443, uuid: 11111111-2222-3333-4444-555555555555, tls: true, network: h2}
  - name: vless-xhttp
    type: vless
    server: 203.0.113.21
    port: 443
    uuid: 11111111-2222-3333-4444-555555555555
    tls: true
    network: xhttp
    xhttp-opts:
      path: /x
      download-settings:
        host: old-dl.example.com
        xhttp-opts: {path: /d}
  - {name: trojan-upgrade, type: trojan, server: 203.0.113.22, port: 443, password: pw, network: httpupgrade}
  - {name: vless-grpc, type: vless, server: 203.0.113.23, port: 443, uuid: 11111111-2222-3333-4444-555555555555, tls: true, network: grpc, servername: old-grpc.example.com, grpc-opts: {grpc-service-name: GunService}}
  - {name: cns-node, type: cns, server: 203.0.113.24, port: 443, password: pw}
  - {name: ss-plugin, type: ss, server: 203.0.113.25, port: 8388, cipher: aes-128-gcm, password: pw, plugin: v2ray-plugin}
  - {name: ss-shadow, type: ss, server: 203.0.113.26, port: 8388, cipher: aes-128-gcm, password: pw, shadow-tls-opts: {password: pw2, host: old-shadow.example.com}}
  - {name: ss-shadow-off, type: ss, server: 203.0.113.27, port: 8388, cipher: aes-128-gcm, password: pw, shadow-tls-opts: {enable: false, password: pw2, host: keep.example.com}}
  - {name: snell-http, type: snell, server: 203.0.113.28, port: 443, psk: pw, obfs-opts: {mode: http, host: old-snell.example.com}}
  - {name: snell-tls, type: snell, server: 203.0.113.29, port: 443, psk: pw, obfs-opts: {mode: tls}}
  - {name: anytls-node, type: anytls, server: 203.0.113.30, port: 443, password: pw, sni: old-any.example.com}
  - {name: hy2-node, type: hysteria2, server: 203.0.113.31, port: 443, password: pw}
  - {name: tuic-node, type: tuic, server: 203.0.113.32, port: 443, uuid: 11111111-2222-3333-4444-555555555555, password: pw}
  - {name: shadowtls-node, type: shadowtls, server: 203.0.113.33, port: 443, password: pw, version: 3}
  - {name: http-delhost, type: http, server: 203.0.113.34, port: 8080, del-host: true}
  - {name: vmess-ws-http, type: vmess, server: 203.0.113.35, port: 443, uuid: 11111111-2222-3333-4444-555555555555, tls: true, network: ws, ws-opts: {path: /ws}, http-opts: {headers: {Host: [old-mix.example.com]}}}
  - {name: ss-plain, type: ss, server: 203.0.113.36, port: 8388, cipher: aes-128-gcm, password: pw}
  - {name: socks-node, type: socks5, server: 203.0.113.37, port: 1080}
proxy-providers:
  airport: {type: http, url: "https://example.com/sub"}
rules:
  - MATCH,DIRECT
`

func TestHostFullCoverageOriginalAndRestore(t *testing.T) {
	out, backup, changed, err := applyHostToOriginal([]byte(hostFullCoverageSample), "front.example", true, nil, "")
	if err != nil {
		t.Fatal(err)
	}
	if changed != 16 { // 15 个节点 + provider，ss-plain/socks/禁用 shadow 不动
		t.Fatalf("changed = %d, want 16\n%s", changed, out)
	}
	doc := parseDocMap(t, out)
	get := func(name string) map[string]any { return proxyByName(t, doc, name) }
	h2 := get("vless-h2")["h2-opts"].(map[string]any)
	if v, _ := h2["host"].([]any); len(v) != 1 || v[0] != "front.example" {
		t.Fatalf("h2 host = %v", h2)
	}
	if v, _ := h2["headers"].(map[string]any)["Host"].([]any); len(v) != 1 || v[0] != "front.example" {
		t.Fatalf("h2 headers = %v", h2)
	}
	xhttp := get("vless-xhttp")["xhttp-opts"].(map[string]any)
	if xhttp["host"] != "front.example" || xhttp["headers"].(map[string]any)["Host"] != "front.example" {
		t.Fatalf("xhttp host = %v", xhttp)
	}
	dl := xhttp["download-settings"].(map[string]any)
	if dl["host"] != "front.example" || dl["headers"].(map[string]any)["Host"] != "front.example" ||
		dl["servername"] != "front.example" || dl["sni"] != "front.example" {
		t.Fatalf("xhttp download host = %v", dl)
	}
	nested := dl["xhttp-opts"].(map[string]any)
	if nested["host"] != "front.example" || nested["headers"].(map[string]any)["Host"] != "front.example" || nested["path"] != "/d" {
		t.Fatalf("xhttp nested download host = %v", nested)
	}
	upgrade := get("trojan-upgrade")["http-upgrade-opts"].(map[string]any)
	if upgrade["host"] != "front.example" || upgrade["headers"].(map[string]any)["Host"] != "front.example" {
		t.Fatalf("httpupgrade host = %v", upgrade)
	}
	if get("vless-grpc")["servername"] != "front.example" || get("vless-grpc")["sni"] != "front.example" {
		t.Fatalf("grpc authority SNI not synced: %v", get("vless-grpc"))
	}
	if get("cns-node")["headers"].(map[string]any)["Host"] != "front.example" {
		t.Fatalf("cns Host = %v", get("cns-node"))
	}
	plugin := get("ss-plugin")["plugin-opts"].(map[string]any)
	if plugin["host"] != "front.example" || plugin["headers"].(map[string]any)["Host"] != "front.example" {
		t.Fatalf("ss plugin host = %v", plugin)
	}
	if get("ss-shadow")["shadow-tls-opts"].(map[string]any)["host"] != "front.example" {
		t.Fatalf("shadow-tls-opts host = %v", get("ss-shadow"))
	}
	if get("ss-shadow-off")["shadow-tls-opts"].(map[string]any)["host"] != "keep.example.com" {
		t.Fatalf("disabled shadow-tls-opts polluted: %v", get("ss-shadow-off"))
	}
	if get("snell-http")["obfs-opts"].(map[string]any)["host"] != "front.example" ||
		get("snell-tls")["obfs-opts"].(map[string]any)["host"] != "front.example" {
		t.Fatalf("snell obfs host not stamped")
	}
	if get("anytls-node")["sni"] != "front.example" || get("hy2-node")["sni"] != "front.example" ||
		get("tuic-node")["sni"] != "front.example" {
		t.Fatalf("anytls/hy2/tuic sni not synced")
	}
	if get("shadowtls-node")["host"] != "front.example" || get("shadowtls-node")["sni"] != "front.example" {
		t.Fatalf("shadowtls host/sni not synced: %v", get("shadowtls-node"))
	}
	if get("http-delhost")["del-host"] != false || get("http-delhost")["headers"].(map[string]any)["Host"] != "front.example" {
		t.Fatalf("http del-host not overridden: %v", get("http-delhost"))
	}
	mix := get("vmess-ws-http")
	if mix["ws-opts"].(map[string]any)["headers"].(map[string]any)["Host"] != "front.example" {
		t.Fatalf("vmess ws Host = %v", mix)
	}
	if v, _ := mix["http-opts"].(map[string]any)["headers"].(map[string]any)["Host"].([]any); len(v) != 1 || v[0] != "front.example" {
		t.Fatalf("vmess http-opts Host = %v", mix)
	}
	if _, ok := get("ss-plain")["plugin-opts"]; ok {
		t.Fatalf("plain ss polluted: %v", get("ss-plain"))
	}
	if _, ok := get("socks-node")["headers"]; ok {
		t.Fatalf("socks polluted: %v", get("socks-node"))
	}
	provider := doc["proxy-providers"].(map[string]any)["airport"].(map[string]any)
	exprs := provider["override"].(map[string]any)["override-expr"].([]any)
	joined := ""
	for _, e := range exprs {
		joined += e.(string) + "\n"
	}
	for _, want := range []string{
		`.["h2-opts"].host`, `.["xhttp-opts"].host`, `download-settings`,
		`.["http-upgrade-opts"].host`, `.type == "cns"`, `.plugin == "v2ray-plugin"`,
		`.["obfs-opts"].host`, `.network == "grpc"`, `.type == "anytls"`,
		`.type == "hysteria2"`, `.type == "shadowtls"`, `.["shadow-tls-opts"].host`,
	} {
		if !strings.Contains(joined, want) {
			t.Fatalf("provider exprs missing %q:\n%s", want, joined)
		}
	}

	// 编辑 YAML 重新套用后取消，仍恢复最初原值。
	out2, backup2, _, err := applyHostToOriginal(out, "front.example", true, backup, "front.example")
	if err != nil {
		t.Fatal(err)
	}
	restored, _, err := restoreHostOriginal(out2, backup2)
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(restored), "front.example") {
		t.Fatalf("custom Host remains after restore:\n%s", restored)
	}
	rdoc := parseDocMap(t, restored)
	rget := func(name string) map[string]any { return proxyByName(t, rdoc, name) }
	if _, ok := rget("vless-h2")["h2-opts"]; ok {
		t.Fatalf("h2-opts should be gone: %v", rget("vless-h2"))
	}
	rdl := rget("vless-xhttp")["xhttp-opts"].(map[string]any)["download-settings"].(map[string]any)
	if rdl["host"] != "old-dl.example.com" {
		t.Fatalf("download host not restored: %v", rdl)
	}
	if _, ok := rdl["headers"]; ok {
		t.Fatalf("download headers should be gone: %v", rdl)
	}
	if _, ok := rdl["xhttp-opts"].(map[string]any)["host"]; ok {
		t.Fatalf("nested host should be gone: %v", rdl)
	}
	if rget("vless-grpc")["servername"] != "old-grpc.example.com" {
		t.Fatalf("grpc servername not restored: %v", rget("vless-grpc"))
	}
	if _, ok := rget("cns-node")["headers"]; ok {
		t.Fatalf("cns headers should be gone: %v", rget("cns-node"))
	}
	if _, ok := rget("ss-plugin")["plugin-opts"]; ok {
		t.Fatalf("plugin-opts should be gone: %v", rget("ss-plugin"))
	}
	if rget("snell-http")["obfs-opts"].(map[string]any)["host"] != "old-snell.example.com" {
		t.Fatalf("snell host not restored: %v", rget("snell-http"))
	}
	if rget("anytls-node")["sni"] != "old-any.example.com" {
		t.Fatalf("anytls sni not restored: %v", rget("anytls-node"))
	}
	if rget("http-delhost")["del-host"] != true {
		t.Fatalf("del-host not restored: %v", rget("http-delhost"))
	}
}
