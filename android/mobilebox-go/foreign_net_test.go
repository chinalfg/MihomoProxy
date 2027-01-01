package mobilebox

import (
	"strings"
	"testing"
)

// 国外无网修复（2027-01-01）：稀疏 DNS 段补 fake-ip/上游、存档空值
// 不清配置、空组报错。假配置复现截图形状：单 nameserver、嗅探开、
// 国外组 use 同步 provider、首条 DST-PORT,53,DNS_Hijack。
func TestPatchSparseDNSFillsFakeIP(t *testing.T) {
	raw := []byte(`
mixed-port: 7890
mode: rule
dns:
  enable: true
  nameserver: [223.5.5.5]
sniffer:
  enable: true
proxies:
  - {name: DNS_Hijack, type: dns}
proxy-providers:
  订阅链接: {type: http, url: "https://example.com/sub"}
proxy-groups:
  - {name: 国外代理, type: select, use: [订阅链接]}
  - {name: 国内直连, type: select, proxies: [DIRECT]}
rules:
  - DST-PORT,53,DNS_Hijack
  - MATCH,国外代理
`)
	out, err := patchConfigWith(raw, 3, "tun", patchOptions{})
	if err != nil {
		t.Fatal(err)
	}
	s := string(out)
	for _, want := range []string{"enhanced-mode: fake-ip", "198.18.0.1/16", "8.8.8.8", "override-destination: true", "订阅链接", "国外代理"} {
		if !strings.Contains(s, want) {
			t.Errorf("core-run 缺 %q:\n%s", want, s)
		}
	}
}

func TestPatchExplicitRedirHostRespected(t *testing.T) {
	raw := []byte("dns:\n  enhanced-mode: redir-host\n  nameserver: [223.5.5.5]\nproxies: []\nproxy-groups: []\nrules: [MATCH,DIRECT]\n")
	out, err := patchConfigWith(raw, 3, "tun", patchOptions{})
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(out), "enhanced-mode: fake-ip") {
		t.Errorf("显式 redir-host 被盖:\n%s", out)
	}
}

func TestKernelDNSArchiveEmptyDoesNotClearConfig(t *testing.T) {
	doc := map[string]any{"dns": map[string]any{
		"nameserver":        []any{"223.5.5.5"},
		"fallback":          []any{"8.8.8.8"},
		"respect-rules":     true,
		"nameserver-policy": map[string]any{"+.example.com": []any{"8.8.8.8"}},
	}}
	ks := map[string]any{
		"dns_configured":   true,
		"dns_enable":       false,
		"nameserver":       []any{},
		"fallback":         []any{},
		"fake_ip_filter":   []any{},
		"respect_rules":    false,
		"nameserver_policy": map[string]any{},
	}
	applyKernelSettings(doc, ks)
	dns := doc["dns"].(map[string]any)
	if len(dns["nameserver"].([]any)) != 1 || len(dns["fallback"].([]any)) != 1 {
		t.Errorf("空存档清了配置上游: %v", dns)
	}
	if dns["respect-rules"] != true {
		t.Errorf("respect-rules 被 false 存档盖掉: %v", dns)
	}
	if _, ok := dns["nameserver-policy"]; !ok {
		t.Errorf("nameserver-policy 被空存档删掉: %v", dns)
	}
}

func TestValidateEmptyGroupReported(t *testing.T) {
	_, root, err := parseProfileDoc([]byte("proxy-groups:\n  - {name: 国外代理, type: select}\nrules:\n  - MATCH,国外代理\n"))
	if err != nil {
		t.Fatal(err)
	}
	problems := validateStructure(root)
	found := false
	for _, p := range problems {
		if strings.Contains(p, "国外代理") && strings.Contains(p, "没有成员") {
			found = true
		}
	}
	if !found {
		t.Errorf("空组未报错: %v", problems)
	}
}
