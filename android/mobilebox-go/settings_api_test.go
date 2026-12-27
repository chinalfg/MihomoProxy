package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"gopkg.in/yaml.v3"
)

func TestPatchConfigTakeoverMode(t *testing.T) {
	raw := []byte("mixed-port: 7890\ntproxy-port: 7893\nebpf:\n  enable: true\ntun:\n  enable: true\n  stack: system\n")
	// TUN（含旧 mips/gvisor/未知值归一）：栈固定 mips、带 fd、关 eBPF/TProxy
	for _, in := range []string{"", "tun", "mips", "gvisor", "MIPS", "unknown"} {
		out, err := patchConfig(raw, 42, in)
		if err != nil {
			t.Fatalf("patchConfig(%q): %v", in, err)
		}
		var doc map[string]any
		if err := yaml.Unmarshal(out, &doc); err != nil {
			t.Fatalf("unmarshal: %v", err)
		}
		tun, _ := doc["tun"].(map[string]any)
		if tun["stack"] != "mips" || tun["enable"] != true {
			t.Fatalf("tun(%q) = %v, want enable+mips", in, tun)
		}
		if fd, _ := tun["file-descriptor"].(int); fd != 42 {
			t.Fatalf("file-descriptor = %v, want 42", tun["file-descriptor"])
		}
		if doc["tproxy-port"] != 0 {
			t.Fatalf("tproxy-port(%q) = %v, want 0", in, doc["tproxy-port"])
		}
		if ebpf, _ := doc["ebpf"].(map[string]any); ebpf["enable"] != false {
			t.Fatalf("ebpf(%q) = %v, want disabled", in, ebpf)
		}
	}
	// eBPF：tun.stack=ebpf 触发重定向、无 fd、tproxy 入站 7893
	out, err := patchConfig(raw, 0, "ebpf")
	if err != nil {
		t.Fatalf("patchConfig(ebpf): %v", err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	tun, _ := doc["tun"].(map[string]any)
	if tun["stack"] != "ebpf" || tun["enable"] != true {
		t.Fatalf("ebpf tun = %v, want enable+stack ebpf", tun)
	}
	if _, ok := tun["file-descriptor"]; ok {
		t.Fatalf("ebpf must not carry file-descriptor: %v", tun)
	}
	if ebpf, _ := doc["ebpf"].(map[string]any); ebpf["enable"] != true {
		t.Fatalf("ebpf = %v, want enabled", ebpf)
	}
	if doc["tproxy-port"] != 7893 {
		t.Fatalf("tproxy-port = %v, want 7893", doc["tproxy-port"])
	}
	// TProxy：关 TUN、关 eBPF、只起透明入站
	out, err = patchConfig(raw, 0, "tproxy")
	if err != nil {
		t.Fatalf("patchConfig(tproxy): %v", err)
	}
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	tun, _ = doc["tun"].(map[string]any)
	if tun["enable"] != false {
		t.Fatalf("tproxy tun = %v, want disabled", tun)
	}
	if _, ok := tun["file-descriptor"]; ok {
		t.Fatalf("tproxy must not carry file-descriptor: %v", tun)
	}
	if ebpf, _ := doc["ebpf"].(map[string]any); ebpf["enable"] != false {
		t.Fatalf("ebpf = %v, want disabled", ebpf)
	}
	if doc["tproxy-port"] != 7893 {
		t.Fatalf("tproxy-port = %v, want 7893", doc["tproxy-port"])
	}
}

func TestHandleTunStack(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	rec := httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodGet, "/api/tun-stack", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"tun"`) {
		t.Fatalf("GET default: %d %s", rec.Code, rec.Body.String())
	}
	// bad stack rejected
	rec = httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"stack":"lwip"}`)))
	if rec.Code != 400 {
		t.Fatalf("PUT invalid: %d", rec.Code)
	}
	// ebpf accepted & persisted in profileState
	rec = httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"stack":"ebpf"}`)))
	if rec.Code != 200 {
		t.Fatalf("PUT ebpf: %d %s", rec.Code, rec.Body.String())
	}
	var out map[string]any
	_ = json.Unmarshal(rec.Body.Bytes(), &out)
	if out["stack"] != "ebpf" {
		t.Fatalf("PUT ebpf body: %s", rec.Body.String())
	}
	if got := s.takeoverMode(); got != "ebpf" {
		t.Fatalf("takeoverMode() = %s, want ebpf", got)
	}
	// TUN 栈单独保存：PUT tun_stack 不动接管方式，GET 回显
	rec = httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"tun_stack":"gvisor"}`)))
	if rec.Code != 200 || s.tunStackType() != "gvisor" || s.takeoverMode() != "ebpf" {
		t.Fatalf("PUT tun_stack gvisor: %d type=%s mode=%s", rec.Code, s.tunStackType(), s.takeoverMode())
	}
	rec = httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"tun_stack":"lwip"}`)))
	if rec.Code != 400 {
		t.Fatalf("PUT tun_stack invalid: %d", rec.Code)
	}
	// patch 下发选中的栈
	out2, err := patchConfigWith([]byte("mixed-port: 7890\n"), 9, "tun", patchOptions{tunStack: "gvisor"})
	if err != nil {
		t.Fatalf("patchConfigWith gvisor: %v", err)
	}
	var doc2 map[string]any
	if err := yaml.Unmarshal(out2, &doc2); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	if tun2, _ := doc2["tun"].(map[string]any); tun2["stack"] != "gvisor" {
		t.Fatalf("tun stack = %v, want gvisor", tun2["stack"])
	}
	// legacy mips/gvisor normalize to tun
	for _, legacy := range []string{"mips", "gvisor"} {
		rec = httptest.NewRecorder()
		s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"stack":"`+legacy+`"}`)))
		if rec.Code != 200 || s.takeoverMode() != "tun" {
			t.Fatalf("PUT %s: %d mode=%s", legacy, rec.Code, s.takeoverMode())
		}
	}
}

func TestPatchConfigKernelSettings(t *testing.T) {
	raw := []byte("mixed-port: 7890\ndns:\n  enable: true\n  enhanced-mode: fake-ip\n")
	ks := map[string]any{
		"configured":        true,
		"dns_enable":        true,
		"dns_mode":          "redir-host",
		"fake_ip_range":     "198.18.0.1/16",
		"fake_ip_range6":    "fc00::1/18",
		"nameserver":        []any{"https://dns.example/dns-query"},
		"fallback":          []any{"1.1.1.1"},
		"respect_rules":     true,
		"nameserver_policy": map[string]any{"+.example.com": []any{"1.1.1.1"}},
		"sniffer_enable":    true,
		"sniffer_override":  true,
		"sniff_tls":         true,
		"sniff_http":        true,
	}
	out, err := patchConfigWith(raw, 3, "gvisor", patchOptions{kernel: ks})
	if err != nil {
		t.Fatalf("patchConfigWith: %v", err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	dns, _ := doc["dns"].(map[string]any)
	if dns["enhanced-mode"] != "redir-host" {
		t.Fatalf("enhanced-mode = %v", dns["enhanced-mode"])
	}
	if _, ok := dns["fake-ip"]; ok {
		t.Fatalf("fake-ip key should be removed when mode changes: %v", dns["fake-ip"])
	}
	if dns["respect-rules"] != true {
		t.Fatalf("respect-rules = %v", dns["respect-rules"])
	}
	if _, ok := dns["nameserver-policy"]; !ok {
		t.Fatalf("nameserver-policy missing")
	}
	sniffer, _ := doc["sniffer"].(map[string]any)
	if sniffer["enable"] != true || sniffer["override-destination"] != true {
		t.Fatalf("sniffer = %v", sniffer)
	}
	if _, ok := sniffer["sniff"]; !ok {
		t.Fatalf("sniffer ports missing")
	}
}

func TestPatchConfigKernelOptions(t *testing.T) {
	raw := []byte("mixed-port: 7890\nproxies:\n  - name: a\n    type: trojan\n    server: example.com\n    port: 443\n    password: x\n    skip-cert-verify: true\nproxy-providers:\n  sub:\n    type: http\n    url: https://example.com/sub\nrules:\n  - MATCH,DIRECT\n")
	// 默认：阻止 QUIC 开、跳过证书关（覆盖节点自带 true）
	out, err := patchConfigWith(raw, 3, "tun", patchOptions{})
	if err != nil {
		t.Fatalf("patchConfigWith: %v", err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	rules, _ := doc["rules"].([]any)
	if len(rules) != 2 || rules[0] != "AND,((NETWORK,UDP),(DST-PORT,443)),REJECT" {
		t.Fatalf("rules = %v", rules)
	}
	proxies, _ := doc["proxies"].([]any)
	if p0, _ := proxies[0].(map[string]any); p0["skip-cert-verify"] != false {
		t.Fatalf("skip-cert-verify = %v, want false", p0["skip-cert-verify"])
	}
	// 全开：证书跳过 + HTTP/2，QUIC 关则不插规则
	ks := map[string]any{"options_configured": true, "opt_skip_cert_verify": true, "opt_block_quic": false, "opt_http2": true}
	out, err = patchConfigWith(raw, 3, "tun", patchOptions{kernel: ks})
	if err != nil {
		t.Fatalf("patchConfigWith options: %v", err)
	}
	doc = nil
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatalf("unmarshal: %v", err)
	}
	rules, _ = doc["rules"].([]any)
	if len(rules) != 1 {
		t.Fatalf("rules with quic off = %v", rules)
	}
	proxies, _ = doc["proxies"].([]any)
	p0, _ := proxies[0].(map[string]any)
	if p0["skip-cert-verify"] != true {
		t.Fatalf("skip-cert-verify = %v, want true", p0["skip-cert-verify"])
	}
	if alpn, _ := p0["alpn"].([]any); len(alpn) != 2 || alpn[0] != "h2" {
		t.Fatalf("alpn = %v", p0["alpn"])
	}
	providers, _ := doc["proxy-providers"].(map[string]any)
	sub, _ := providers["sub"].(map[string]any)
	override, _ := sub["override"].(map[string]any)
	exprs, _ := override["override-expr"].([]any)
	if len(exprs) != 2 {
		t.Fatalf("override-expr = %v", exprs)
	}
}
