package mobilebox

import (
	"strings"
	"testing"
)

func TestShellQuote(t *testing.T) {
	if got := shellQuote("/data/a b/core"); got != "'/data/a b/core'" {
		t.Fatalf("shellQuote = %s", got)
	}
	if got := shellQuote("a'b"); got != `'a'\''b'` {
		t.Fatalf("shellQuote quote = %s", got)
	}
}

func TestClassifyTakeoverLog(t *testing.T) {
	cases := map[string]string{
		"INFO eBPF redirect active: cgroup=/sys/fs/cgroup -> tproxy :7893": "ebpf-ok",
		"WARN eBPF redirect start failed: map create failed":               "ebpf-fail",
		"WARN tproxy IP_TRANSPARENT failed: Operation not permitted":       "tproxy-fail",
		"WARN tproxy udp IP_TRANSPARENT failed: Operation not permitted":   "tproxy-fail",
		"INFO dance-rs ready": "",
	}
	for line, want := range cases {
		if got := classifyTakeoverLog(line); got != want {
			t.Fatalf("classify(%q) = %q, want %q", line, got, want)
		}
	}
}

func TestTproxySetupScript(t *testing.T) {
	s := tproxySetupScript(10234)
	for _, want := range []string{
		// 先清残留再下发
		"MBOX_CLEAN_OK",
		"ip rule add fwmark 0x2333/0x2333 table 2333",
		"ip route replace local 0.0.0.0/0 dev lo table 2333",
		// DNS 劫持
		"iptables -t nat -A MBOX_DNS -p udp --dport 53 -j REDIRECT --to-ports 1053",
		"iptables -t nat -A MBOX_DNS -p tcp --dport 53 -j REDIRECT --to-ports 1053",
		// 绕过 root 与 App 自身防回环
		"iptables -t mangle -A MBOX_OUT -m owner --uid-owner 0 -j RETURN",
		"iptables -t mangle -A MBOX_OUT -m owner --uid-owner 10234 -j RETURN",
		// 私网绕过
		"iptables -t mangle -A MBOX_OUT -d 192.168.0.0/16 -j RETURN",
		// 打标记 + TPROXY 入站
		"iptables -t mangle -A MBOX_OUT -p tcp -j MARK --set-xmark 0x2333/0x2333",
		"iptables -t mangle -A MBOX_PRE -m mark --mark 0x2333/0x2333 -p tcp -j TPROXY --on-port 7893",
		"iptables -t mangle -A MBOX_PRE -m mark --mark 0x2333/0x2333 -p udp -j TPROXY --on-port 7893",
		"iptables -t mangle -I OUTPUT 1 -j MBOX_OUT",
		"iptables -t mangle -I PREROUTING 1 -j MBOX_PRE",
		// IPv6
		"ip6tables -t mangle -A MBOX_PRE",
		"MBOX_TPROXY_OK",
	} {
		if !strings.Contains(s, want) {
			t.Fatalf("setup script missing %q", want)
		}
	}
	// 清理必须在下发之前
	if strings.Index(s, "MBOX_CLEAN_OK") > strings.Index(s, "ip rule add") {
		t.Fatal("cleanup must run before setup")
	}
}

func TestTproxyCleanupScript(t *testing.T) {
	s := tproxyCleanupScript()
	for _, want := range []string{
		"for IPT in iptables ip6tables",
		"-D OUTPUT -j MBOX_OUT",
		"-D PREROUTING -j MBOX_PRE",
		"-D OUTPUT -j MBOX_DNS",
		"ip rule del fwmark 0x2333/0x2333 table 2333",
		"ip -6 rule del fwmark 0x2333/0x2333 table 2333",
		"MBOX_CLEAN_OK",
	} {
		if !strings.Contains(s, want) {
			t.Fatalf("cleanup script missing %q", want)
		}
	}
}

// eBPF patch：保留用户 cgroup-path/bypass-uid，没写才下发探测值；
// DNS 监听固定 1053。
func TestPatchConfigEbpfPreservesUser(t *testing.T) {
	raw := []byte("mixed-port: 7890\ndns:\n  listen: 0.0.0.0:5353\nebpf:\n  cgroup-path: /custom/cg\n  bypass-uid: 9999\n")
	out, err := patchConfigWith(raw, 0, "ebpf", patchOptions{bypassUID: 10234, ebpfCgroup: "/sys/fs/cgroup"})
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"/custom/cg", "9999", "127.0.0.1:1053"} {
		if !strings.Contains(string(out), want) {
			t.Fatalf("patched missing %q:\n%s", want, out)
		}
	}
	if strings.Contains(string(out), "10234") {
		t.Fatalf("user bypass-uid overwritten:\n%s", out)
	}

	raw = []byte("mixed-port: 7890\n")
	out, err = patchConfigWith(raw, 0, "ebpf", patchOptions{bypassUID: 10234, ebpfCgroup: "/dev/cg2_bpf"})
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"/dev/cg2_bpf", "10234", "7893"} {
		if !strings.Contains(string(out), want) {
			t.Fatalf("patched missing %q:\n%s", want, out)
		}
	}
}
