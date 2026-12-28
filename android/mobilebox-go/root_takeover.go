package mobilebox

import (
	"context"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"strconv"
	"strings"
	"time"
)

// eBPF/TProxy 接管的 root 侧实现。
//
// 之前这两个模式是「假启动」：内核以 App 普通 uid 运行，eBPF 加载必失败
// （只告警），TProxy 入站空听、没人设 iptables 规则，流量全部直连，
// 界面却显示运行中。现在：
//   - 非 TUN 模式一律经 su 以 root 拉起内核（Magisk 授权一次）；
//     没 root/未授权直接启动失败，不再假装运行中。
//   - TProxy 模式由 App 下发/清理 iptables 规则（OUTPUT 打标记 ->
//     本地路由 -> PREROUTING TPROXY 进 7893，DNS 53 重定向到内核 DNS）。
//   - eBPF 模式校验内核日志的加载结果，失败直接报错停机。

const (
	tproxyInboundPort = 7893
	tproxyMark        = "0x2333"
	tproxyTable       = "2333"
	dnsInboundPort    = 1053
)

// cgroup v2 候选挂载点（Android 各版本不同）：/sys/fs/cgroup 是通用
// unified 层级，/dev/cg2_bpf 是 Android 的 BPF cgroup。root 探测时
// 按顺序取第一个存在的下发给内核，用户配置写了 cgroup-path 则不覆盖。
var cgroupCandidates = []string{
	"/sys/fs/cgroup",
	"/dev/cg2_bpf",
	"/sys/fs/cgroup/unified",
	"/dev/cgroup2",
}

var suCandidates = []string{"/system/bin/su", "/system/xbin/su", "su"}

func findSu() string {
	for _, p := range suCandidates {
		if strings.Contains(p, "/") {
			if _, err := os.Stat(p); err == nil {
				return p
			}
			continue
		}
		if path, err := exec.LookPath(p); err == nil {
			return path
		}
	}
	return ""
}

// shellQuote 单引号包裹并转义内部单引号，供 su -c 脚本拼路径用。
func shellQuote(s string) string {
	return "'" + strings.ReplaceAll(s, "'", `'\''`) + "'"
}

type rootProbe struct {
	su     string
	cgroup string // 探测到的 cgroup v2 路径，可能为空（内核用默认值）
}

// probeRoot 经 su 验证 root 可用（首次会弹 Magisk 授权），顺带探测
// cgroup v2 挂载点。失败返回明确原因，调用方直接中止启动。
func probeRoot() (*rootProbe, error) {
	su := findSu()
	if su == "" {
		return nil, errors.New("eBPF/TProxy 需要 root：未检测到 su，请确认已 root（Magisk）")
	}
	var b strings.Builder
	b.WriteString("id; ")
	for _, p := range cgroupCandidates {
		fmt.Fprintf(&b, "[ -d %s ] && echo CGROUP=%s && break; ", shellQuote(p), p)
	}
	b.WriteString("true")
	out, err := runRoot(su, b.String(), 30*time.Second)
	if err != nil {
		return nil, fmt.Errorf("eBPF/TProxy 需要 root：su 执行失败（未授权？）: %v %s", err, strings.TrimSpace(out))
	}
	if !strings.Contains(out, "uid=0") {
		return nil, fmt.Errorf("eBPF/TProxy 需要 root：su 未拿到 root 权限: %s", strings.TrimSpace(out))
	}
	probe := &rootProbe{su: su}
	for _, line := range strings.Split(out, "\n") {
		if v, ok := strings.CutPrefix(strings.TrimSpace(line), "CGROUP="); ok {
			probe.cgroup = v
		}
	}
	return probe, nil
}

// runRoot 以 root 执行一段 sh 脚本，返回合并输出。
func runRoot(su, script string, timeout time.Duration) (string, error) {
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()
	cmd := exec.CommandContext(ctx, su, "-c", script)
	out, err := cmd.CombinedOutput()
	if ctx.Err() == context.DeadlineExceeded {
		return string(out), fmt.Errorf("root 命令超时（%s）", timeout)
	}
	return string(out), err
}

// tproxyCleanupScript 幂等清理本 App 下发的全部 TProxy 规则（v4+v6）。
// 启动前先清残留（上次 App 被杀规则还在），停机/内核死亡时也清，
// 避免规则指向已死的 7893 端口造成断网。
func tproxyCleanupScript() string {
	var b strings.Builder
	b.WriteString("for IPT in iptables ip6tables; do\n")
	for _, spec := range []struct{ table, chain, hook string }{
		{"mangle", "MBOX_OUT", "OUTPUT"},
		{"mangle", "MBOX_PRE", "PREROUTING"},
		{"nat", "MBOX_DNS", "OUTPUT"},
	} {
		fmt.Fprintf(&b, "while $IPT -t %s -C %s -j %s 2>/dev/null; do $IPT -t %s -D %s -j %s 2>/dev/null || break; done\n",
			spec.table, spec.hook, spec.chain, spec.table, spec.hook, spec.chain)
		fmt.Fprintf(&b, "$IPT -t %s -F %s 2>/dev/null; $IPT -t %s -X %s 2>/dev/null\n",
			spec.table, spec.chain, spec.table, spec.chain)
	}
	b.WriteString("done\n")
	fmt.Fprintf(&b, "while ip rule del fwmark %s/%s table %s 2>/dev/null; do :; done\n", tproxyMark, tproxyMark, tproxyTable)
	fmt.Fprintf(&b, "ip route del local 0.0.0.0/0 dev lo table %s 2>/dev/null\n", tproxyTable)
	fmt.Fprintf(&b, "while ip -6 rule del fwmark %s/%s table %s 2>/dev/null; do :; done\n", tproxyMark, tproxyMark, tproxyTable)
	fmt.Fprintf(&b, "ip -6 route del local ::/0 dev lo table %s 2>/dev/null\n", tproxyTable)
	b.WriteString("echo MBOX_CLEAN_OK\n")
	return b.String()
}

// tproxySetupScript 下发 TProxy 接管规则：
//   - DNS：nat OUTPUT 把 53 重定向到内核 DNS（1053），私网 DNS 服务器也覆盖；
//   - 本机流量：mangle OUTPUT 打标记（绕过 root/App 自身与私网段），
//     策略路由送 lo，再由 mangle PREROUTING 的 TPROXY 送进 7893；
//   - IPv6 同理尽力而为，失败在输出里标 V6_FAIL（不阻断 v4）。
//
// 内核以 root 运行，其出站靠 uid 0 绕过防回环；App 后端（订阅下载等）
// 靠 appUID 绕过。分应用代理在 TProxy 下不生效（仅 TUN）。
func tproxySetupScript(appUID int) string {
	var b strings.Builder
	b.WriteString(tproxyCleanupScript())
	b.WriteString("set -e\n")
	// ---- IPv4 ----
	fmt.Fprintf(&b, "ip rule add fwmark %s/%s table %s pref 9000\n", tproxyMark, tproxyMark, tproxyTable)
	fmt.Fprintf(&b, "ip route replace local 0.0.0.0/0 dev lo table %s\n", tproxyTable)
	b.WriteString("iptables -t mangle -N MBOX_OUT\n")
	b.WriteString("iptables -t mangle -N MBOX_PRE\n")
	b.WriteString("iptables -t nat -N MBOX_DNS\n")
	// DNS 劫持（在私网绕过之前，路由器 DNS 也进内核 fake-ip）
	fmt.Fprintf(&b, "iptables -t nat -A MBOX_DNS -m owner --uid-owner 0 -j RETURN\n")
	if appUID > 0 {
		fmt.Fprintf(&b, "iptables -t nat -A MBOX_DNS -m owner --uid-owner %d -j RETURN\n", appUID)
	}
	fmt.Fprintf(&b, "iptables -t nat -A MBOX_DNS -p udp --dport 53 -j REDIRECT --to-ports %d\n", dnsInboundPort)
	fmt.Fprintf(&b, "iptables -t nat -A MBOX_DNS -p tcp --dport 53 -j REDIRECT --to-ports %d\n", dnsInboundPort)
	b.WriteString("iptables -t nat -I OUTPUT 1 -j MBOX_DNS\n")
	// OUTPUT 打标记
	b.WriteString("iptables -t mangle -A MBOX_OUT -m owner --uid-owner 0 -j RETURN\n")
	if appUID > 0 {
		fmt.Fprintf(&b, "iptables -t mangle -A MBOX_OUT -m owner --uid-owner %d -j RETURN\n", appUID)
	}
	for _, cidr := range []string{
		"0.0.0.0/8", "10.0.0.0/8", "127.0.0.0/8", "169.254.0.0/16",
		"172.16.0.0/12", "192.168.0.0/16", "224.0.0.0/4", "240.0.0.0/4",
	} {
		fmt.Fprintf(&b, "iptables -t mangle -A MBOX_OUT -d %s -j RETURN\n", cidr)
	}
	fmt.Fprintf(&b, "iptables -t mangle -A MBOX_OUT -p tcp -j MARK --set-xmark %s/%s\n", tproxyMark, tproxyMark)
	fmt.Fprintf(&b, "iptables -t mangle -A MBOX_OUT -p udp -j MARK --set-xmark %s/%s\n", tproxyMark, tproxyMark)
	b.WriteString("iptables -t mangle -I OUTPUT 1 -j MBOX_OUT\n")
	// PREROUTING 透明代理
	fmt.Fprintf(&b, "iptables -t mangle -A MBOX_PRE -m mark --mark %s/%s -p tcp -j TPROXY --on-port %d --tproxy-mark %s/%s\n",
		tproxyMark, tproxyMark, tproxyInboundPort, tproxyMark, tproxyMark)
	fmt.Fprintf(&b, "iptables -t mangle -A MBOX_PRE -m mark --mark %s/%s -p udp -j TPROXY --on-port %d --tproxy-mark %s/%s\n",
		tproxyMark, tproxyMark, tproxyInboundPort, tproxyMark, tproxyMark)
	b.WriteString("iptables -t mangle -I PREROUTING 1 -j MBOX_PRE\n")
	// ---- IPv6（尽力而为）----
	b.WriteString("set +e\n")
	b.WriteString("V6_OK=1\n")
	fmt.Fprintf(&b, "ip -6 rule add fwmark %s/%s table %s pref 9000 || V6_OK=0\n", tproxyMark, tproxyMark, tproxyTable)
	fmt.Fprintf(&b, "ip -6 route replace local ::/0 dev lo table %s || V6_OK=0\n", tproxyTable)
	b.WriteString("ip6tables -t mangle -N MBOX_OUT 2>/dev/null || V6_OK=0\n")
	b.WriteString("ip6tables -t mangle -N MBOX_PRE 2>/dev/null || V6_OK=0\n")
	b.WriteString("ip6tables -t nat -N MBOX_DNS 2>/dev/null\n")
	b.WriteString("ip6tables -t nat -A MBOX_DNS -m owner --uid-owner 0 -j RETURN 2>/dev/null\n")
	if appUID > 0 {
		fmt.Fprintf(&b, "ip6tables -t nat -A MBOX_DNS -m owner --uid-owner %d -j RETURN 2>/dev/null\n", appUID)
	}
	fmt.Fprintf(&b, "ip6tables -t nat -A MBOX_DNS -p udp --dport 53 -j REDIRECT --to-ports %d 2>/dev/null\n", dnsInboundPort)
	fmt.Fprintf(&b, "ip6tables -t nat -A MBOX_DNS -p tcp --dport 53 -j REDIRECT --to-ports %d 2>/dev/null\n", dnsInboundPort)
	b.WriteString("ip6tables -t nat -I OUTPUT 1 -j MBOX_DNS 2>/dev/null\n")
	b.WriteString("ip6tables -t mangle -A MBOX_OUT -m owner --uid-owner 0 -j RETURN || V6_OK=0\n")
	if appUID > 0 {
		fmt.Fprintf(&b, "ip6tables -t mangle -A MBOX_OUT -m owner --uid-owner %d -j RETURN || V6_OK=0\n", appUID)
	}
	for _, cidr := range []string{"::1/128", "fe80::/10", "fc00::/7", "ff00::/8"} {
		fmt.Fprintf(&b, "ip6tables -t mangle -A MBOX_OUT -d %s -j RETURN || V6_OK=0\n", cidr)
	}
	fmt.Fprintf(&b, "ip6tables -t mangle -A MBOX_OUT -p tcp -j MARK --set-xmark %s/%s || V6_OK=0\n", tproxyMark, tproxyMark)
	fmt.Fprintf(&b, "ip6tables -t mangle -A MBOX_OUT -p udp -j MARK --set-xmark %s/%s || V6_OK=0\n", tproxyMark, tproxyMark)
	b.WriteString("ip6tables -t mangle -I OUTPUT 1 -j MBOX_OUT || V6_OK=0\n")
	fmt.Fprintf(&b, "ip6tables -t mangle -A MBOX_PRE -m mark --mark %s/%s -p tcp -j TPROXY --on-port %d --tproxy-mark %s/%s || V6_OK=0\n",
		tproxyMark, tproxyMark, tproxyInboundPort, tproxyMark, tproxyMark)
	fmt.Fprintf(&b, "ip6tables -t mangle -A MBOX_PRE -m mark --mark %s/%s -p udp -j TPROXY --on-port %d --tproxy-mark %s/%s || V6_OK=0\n",
		tproxyMark, tproxyMark, tproxyInboundPort, tproxyMark, tproxyMark)
	b.WriteString("ip6tables -t mangle -I PREROUTING 1 -j MBOX_PRE || V6_OK=0\n")
	b.WriteString("[ \"$V6_OK\" = 1 ] || echo V6_FAIL\n")
	b.WriteString("echo MBOX_TPROXY_OK\n")
	return b.String()
}

// classifyTakeoverLog 从内核日志行判定接管是否真生效。
// 返回 "ebpf-ok" / "ebpf-fail" / "tproxy-fail" / ""。
func classifyTakeoverLog(line string) string {
	switch {
	case strings.Contains(line, "eBPF redirect active"):
		return "ebpf-ok"
	case strings.Contains(line, "eBPF redirect start failed"):
		return "ebpf-fail"
	case strings.Contains(line, "IP_TRANSPARENT failed"):
		return "tproxy-fail"
	}
	return ""
}

// readPidFile 读取 su 拉起内核时 shell 写下的 pid（exec 后即内核 pid）。
func readPidFile(path string) int {
	raw, err := os.ReadFile(path)
	if err != nil {
		return 0
	}
	pid, _ := strconv.Atoi(strings.TrimSpace(string(raw)))
	if pid < 0 {
		return 0
	}
	return pid
}
