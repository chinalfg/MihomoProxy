package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"gopkg.in/yaml.v3"
)

func TestPatchConfigTunStack(t *testing.T) {
	raw := []byte("mixed-port: 7890\ntun:\n  enable: true\n  stack: system\n")
	cases := []struct {
		in   string
		want string
	}{
		{"", "gvisor"},
		{"gvisor", "gvisor"},
		{"mips", "mips"},
		{"MIPS", "mips"},
		{"unknown", "gvisor"},
	}
	for _, c := range cases {
		out, err := patchConfig(raw, 42, c.in)
		if err != nil {
			t.Fatalf("patchConfig(%q): %v", c.in, err)
		}
		var doc map[string]any
		if err := yaml.Unmarshal(out, &doc); err != nil {
			t.Fatalf("unmarshal: %v", err)
		}
		tun, _ := doc["tun"].(map[string]any)
		if got := tun["stack"]; got != c.want {
			t.Fatalf("stack(%q) = %v, want %s", c.in, got, c.want)
		}
		if fd, _ := tun["file-descriptor"].(int); fd != 42 {
			t.Fatalf("file-descriptor = %v, want 42", tun["file-descriptor"])
		}
	}
}

func TestHandleTunStack(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	rec := httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodGet, "/api/tun-stack", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"gvisor"`) {
		t.Fatalf("GET default: %d %s", rec.Code, rec.Body.String())
	}
	// bad stack rejected
	rec = httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"stack":"lwip"}`)))
	if rec.Code != 400 {
		t.Fatalf("PUT invalid: %d", rec.Code)
	}
	// mips accepted & persisted in profileState
	rec = httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"stack":"mips"}`)))
	if rec.Code != 200 {
		t.Fatalf("PUT mips: %d %s", rec.Code, rec.Body.String())
	}
	var out map[string]any
	_ = json.Unmarshal(rec.Body.Bytes(), &out)
	if out["stack"] != "mips" {
		t.Fatalf("PUT mips body: %s", rec.Body.String())
	}
	if got := s.tunStack(); got != "mips" {
		t.Fatalf("tunStack() = %s, want mips", got)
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
