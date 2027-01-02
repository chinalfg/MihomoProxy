package mobilebox

import (
	"strings"
	"testing"
)

func TestVpnSettingsDefaults(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	v := s.vpnSettings()
	for _, k := range []string{"bypass_private", "allow_bypass", "dns_hijack", "system_proxy"} {
		if v[k] != true {
			t.Fatalf("%s default = %v, want true", k, v[k])
		}
	}
	if v["allow_ipv6"] != false {
		t.Fatalf("allow_ipv6 default = %v, want false", v["allow_ipv6"])
	}
}

func TestPatchVpnDnsHijackIpv6Off(t *testing.T) {
	off := false
	out, err := patchConfigWith([]byte("mixed-port: 7890\n"), 7, "tun",
		patchOptions{dnsHijack: &off, allowIpv6: &off})
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(out), "dns-hijack") {
		t.Fatalf("dns-hijack should be removed:\n%s", out)
	}
	if strings.Contains(string(out), "inet6-address") {
		t.Fatalf("inet6-address should be removed:\n%s", out)
	}
	if !strings.Contains(string(out), "ipv6: false") {
		t.Fatalf("ipv6 false missing:\n%s", out)
	}
}
