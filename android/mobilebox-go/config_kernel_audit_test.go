package mobilebox

import (
	"strings"
	"testing"

	"gopkg.in/yaml.v3"
)

// 配置/内核路自检（2027-01-01）：精简骨架+代理集合+include-all 组
// 经 compose 后 patch 下发，测速/health-check/provider 直连/DNS/
// sniffer/TUN 栈/eBPF/TProxy 的缺省补齐与互斥清理。

const auditSkeleton = `
mixed-port: 7890
mode: rule
proxies:
  - {name: DNS_Hijack, type: dns}
proxy-providers:
  活人:
    type: http
    url: "http://127.0.0.1:9/sub"
    path: ./providers/huoren.yaml
    interval: 3600
    health-check: {enable: true, interval: 300, lazy: true}
  备用:
    type: http
    url: "http://127.0.0.1:9/sub2"
    proxy: 国外代理
proxy-groups:
  - {name: 国外代理, type: select, include-all: true, exclude-type: "dns"}
  - {name: 自动, type: url-test, include-all-providers: true}
  - {name: 兜底, type: fallback, use: [活人]}
  - {name: 智能, type: smart, include-all: true, url: "http://www.gstatic.com/generate_204"}
dns:
  enable: true
sniffer:
  enable: true
rules:
  - MATCH,国外代理
`

func auditPatch(t *testing.T, raw, mode string, opts patchOptions) map[string]any {
	t.Helper()
	out, err := patchConfigWith([]byte(raw), 42, mode, opts)
	if err != nil {
		t.Fatalf("patch %s: %v", mode, err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatalf("patched yaml: %v\n%s", err, out)
	}
	return doc
}

func TestAuditSkeletonComposePatchProbeAndDirect(t *testing.T) {
	initResources(t.TempDir())
	merged, warnings := composeConfig("骨架", []byte(auditSkeleton))
	if len(warnings) != 0 || string(merged) != auditSkeleton {
		t.Fatalf("compose identity broken warnings=%v", warnings)
	}
	doc := auditPatch(t, string(merged), "tun", patchOptions{tunStack: "mips"})
	groups := map[string]map[string]any{}
	for _, item := range doc["proxy-groups"].([]any) {
		g := item.(map[string]any)
		groups[g["name"].(string)] = g
	}
	// 缺 url 的测速组补内置 1.1.1.1，显式写的 gstatic 不动，select 不补。
	if groups["自动"]["url"] != defaultDelayProbeURL || groups["兜底"]["url"] != defaultDelayProbeURL {
		t.Fatalf("group probe url not filled: %v %v", groups["自动"]["url"], groups["兜底"]["url"])
	}
	if groups["智能"]["url"] != "http://www.gstatic.com/generate_204" {
		t.Fatalf("explicit group url overwritten: %v", groups["智能"]["url"])
	}
	if _, ok := groups["国外代理"]["url"]; ok {
		t.Fatalf("select group got probe url: %v", groups["国外代理"])
	}
	if groups["国外代理"]["include-all"] != true || groups["自动"]["include-all-providers"] != true {
		t.Fatalf("include-all flags lost: %v %v", groups["国外代理"], groups["自动"])
	}
	providers := doc["proxy-providers"].(map[string]any)
	huoren := providers["活人"].(map[string]any)
	if huoren["proxy"] != "DIRECT" {
		t.Fatalf("provider without proxy not explicit DIRECT: %v", huoren["proxy"])
	}
	if health := huoren["health-check"].(map[string]any); health["url"] != defaultDelayProbeURL {
		t.Fatalf("health-check url not filled: %v", health)
	}
	if providers["备用"].(map[string]any)["proxy"] != "国外代理" {
		t.Fatalf("explicit provider proxy overwritten")
	}
	dns := doc["dns"].(map[string]any)
	if dns["enhanced-mode"] != "fake-ip" || dns["fake-ip-range"] != "198.18.0.1/16" {
		t.Fatalf("sparse dns not filled: %v", dns)
	}
	if sniff := doc["sniffer"].(map[string]any); sniff["override-destination"] != true {
		t.Fatalf("sniffer override not filled: %v", sniff)
	}
	// 组缺 url 按组名分派：普通组 gstatic，国内特征组名走国内地址。
	doc = auditPatch(t, auditSkeleton, "tun", patchOptions{tunStack: "mips"})
	for _, item := range doc["proxy-groups"].([]any) {
		g := item.(map[string]any)
		if g["name"] == "自动" && g["url"] != defaultDelayProbeURL {
			t.Fatalf("default probe url not used: %v", g["url"])
		}
	}
	doc = map[string]any{"proxy-groups": []any{
		map[string]any{"name": "免流直连", "type": "url-test", "proxies": []any{"a"}},
		map[string]any{"name": "🚀 自动", "type": "url-test", "proxies": []any{"a"}},
	}}
	fillProbeAndProviderDirect(doc)
	gs := doc["proxy-groups"].([]any)
	if got := gs[0].(map[string]any)["url"]; got != domesticDelayProbeURL {
		t.Fatalf("domestic group url = %v", got)
	}
	if got := gs[1].(map[string]any)["url"]; got != defaultDelayProbeURL {
		t.Fatalf("foreign group url = %v", got)
	}
}

func TestAuditTakeoverStacksAndLeftoverCleanup(t *testing.T) {
	raw := "dns: {enable: true, listen: 127.0.0.1:5353}\n" +
		"tun: {enable: true, stack: mixed, file-descriptor: 7, auto-route: true, strict-route: true, dns-hijack: ['any:53']}\n" +
		"rules: [MATCH,DIRECT]\n"
	for stack, want := range map[string]string{"mips": "mips", "system": "system", "mixed": "mixed", "gvisor": "system", "": "mips"} {
		doc := auditPatch(t, raw, "tun", patchOptions{tunStack: stack})
		tun := doc["tun"].(map[string]any)
		if tun["stack"] != want || tun["file-descriptor"] != 42 ||
			tun["auto-route"] != false || tun["strict-route"] != false ||
			doc["tproxy-port"] != 0 {
			t.Fatalf("tun stack %q: tun=%v tproxy=%v", stack, tun, doc["tproxy-port"])
		}
	}
	doc := auditPatch(t, raw, "tun", patchOptions{tunStack: "mips", importedCore: true})
	if doc["tun"].(map[string]any)["stack"] != "mixed" {
		t.Fatalf("imported core mips not mapped: %v", doc["tun"])
	}
	doc = auditPatch(t, raw, "ebpf", patchOptions{bypassUID: 10123, ebpfCgroup: "/sys/fs/cgroup"})
	tun := doc["tun"].(map[string]any)
	ebpf := doc["ebpf"].(map[string]any)
	if tun["stack"] != "ebpf" || tun["auto-route"] != false {
		t.Fatalf("ebpf tun leftover: %v", tun)
	}
	if _, ok := tun["file-descriptor"]; ok {
		t.Fatalf("ebpf kept file-descriptor: %v", tun)
	}
	if ebpf["enable"] != true || ebpf["bypass-uid"] != 10123 || ebpf["cgroup-path"] != "/sys/fs/cgroup" ||
		doc["tproxy-port"] != tproxyInboundPort ||
		doc["dns"].(map[string]any)["listen"] != "127.0.0.1:1053" {
		t.Fatalf("ebpf patch: ebpf=%v tproxy=%v dns=%v", ebpf, doc["tproxy-port"], doc["dns"])
	}
	doc = auditPatch(t, raw, "tproxy", patchOptions{})
	tun = doc["tun"].(map[string]any)
	if tun["enable"] != false || tun["auto-route"] != false ||
		doc["ebpf"].(map[string]any)["enable"] != false ||
		doc["tproxy-port"] != tproxyInboundPort {
		t.Fatalf("tproxy patch: tun=%v ebpf=%v tproxy=%v", tun, doc["ebpf"], doc["tproxy-port"])
	}
}

func TestAuditDNSStringListsAndRedirHost(t *testing.T) {
	doc := auditPatch(t,
		"dns: {enable: true, nameserver: 9.9.9.9, fallback: 8.8.4.4, fake-ip-filter: '+.example.com'}\nrules: [MATCH,DIRECT]\n",
		"tun", patchOptions{tunStack: "mips"})
	dns := doc["dns"].(map[string]any)
	if ns := dns["nameserver"].([]any); len(ns) != 1 || ns[0] != "9.9.9.9" {
		t.Fatalf("string nameserver not preserved as list: %v", dns["nameserver"])
	}
	if fb := dns["fallback"].([]any); len(fb) != 1 || fb[0] != "8.8.4.4" {
		t.Fatalf("string fallback not preserved: %v", dns["fallback"])
	}
	if f := dns["fake-ip-filter"].([]any); len(f) != 1 || f[0] != "example.com" {
		t.Fatalf("fake-ip-filter prefix not stripped: %v", dns["fake-ip-filter"])
	}
	doc = auditPatch(t,
		"dns: {enable: true, enhanced-mode: redir-host, fake-ip: true, nameserver: [9.9.9.9]}\nrules: [MATCH,DIRECT]\n",
		"tun", patchOptions{tunStack: "mips"})
	dns = doc["dns"].(map[string]any)
	if _, ok := dns["fake-ip"]; ok || dns["enhanced-mode"] != "redir-host" {
		t.Fatalf("redir-host kept fake-ip: %v", dns)
	}
}

func TestAuditSnifferAllProtocolsOffReallyOff(t *testing.T) {
	doc := map[string]any{"sniffer": map[string]any{"enable": true, "sniff": map[string]any{"TLS": []any{443}}}}
	applyKernelSniffer(doc, map[string]any{
		"sniffer_enable": true, "sniff_tls": false, "sniff_http": false, "sniff_quic": false,
	})
	sniff := doc["sniffer"].(map[string]any)
	if sniff["enable"] != false {
		t.Fatalf("all protocols off but sniffer still enabled (kernel empty sniff = default): %v", sniff)
	}
	doc = map[string]any{}
	applyKernelSniffer(doc, map[string]any{
		"sniffer_enable": true, "sniff_tls": true, "sniff_http": false, "sniff_quic": false,
	})
	sniff = doc["sniffer"].(map[string]any)
	ports := sniff["sniff"].(map[string]any)
	if sniff["enable"] != true || len(ports) != 1 || ports["TLS"] == nil {
		t.Fatalf("tls-only sniffer wrong: %v", sniff)
	}
	if !strings.Contains(defaultDelayProbeURL, "gstatic") {
		t.Fatalf("default probe url drifted: %s", defaultDelayProbeURL)
	}
}
