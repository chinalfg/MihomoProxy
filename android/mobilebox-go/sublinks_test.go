package mobilebox

import (
	"encoding/base64"
	"strings"
	"testing"
)

func TestNormalizeBase64Subscription(t *testing.T) {
	vmess := "vmess://" + base64.StdEncoding.EncodeToString([]byte(
		`{"v":"2","ps":"香港01","add":"hk.example.com","port":"443","id":"11111111-2222-3333-4444-555555555555","aid":"0","net":"ws","host":"cdn.example.com","path":"/ws","tls":"tls"}`))
	links := strings.Join([]string{
		vmess,
		"vless://11111111-2222-3333-4444-555555555555@jp.example.com:443?security=reality&sni=www.microsoft.com&pbk=abc&sid=01&flow=xtls-rprx-vision#日本01",
		"ss://" + base64.StdEncoding.EncodeToString([]byte("aes-256-gcm:secret")) + "@sg.example.com:8388#新加坡01",
		"trojan://pass@us.example.com:443?sni=us.example.com#美国01",
	}, "\n")
	sub := base64.StdEncoding.EncodeToString([]byte(links))
	out := normalizeSubscription(sub)
	if err := validateYAML(out); err != nil {
		t.Fatalf("validate: %v\n%s", err, out)
	}
	for _, want := range []string{"香港01", "日本01", "新加坡01", "美国01", "reality-opts", "国外代理"} {
		if !strings.Contains(out, want) {
			t.Fatalf("missing %q in:\n%s", want, out)
		}
	}
}

func TestNormalizeKeepsYAML(t *testing.T) {
	yamlText := "proxies: []\nrules:\n  - MATCH,DIRECT\n"
	if got := normalizeSubscription(yamlText); got != yamlText {
		t.Fatalf("yaml changed: %q", got)
	}
}
