package mobilebox

import (
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"os"
	"reflect"
	"sort"
	"strings"
	"time"

	"gopkg.in/yaml.v3"
)

// handleTunStack serves GET/PUT /api/tun-stack so the UI can pick the
// takeover mode (tun/ebpf/tproxy) and, for TUN mode, the TUN stack
// (mips/system/mixed) without editing YAML. The endpoint and the "stack"
// field keep their legacy names; legacy stack values mips/gvisor/mixed/system
// sent as "stack" are accepted and mean TUN with that stack (gvisor has been
// replaced by system and migrates to it). Changing
// either restarts a running core (via RestartVPN, which re-decides
// whether to establish the VPN TUN).
func (s *appState) handleTunStack(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		writeJSON(w, 200, map[string]any{
			"stack":     s.takeoverMode(),
			"tun_stack": s.tunStackType(),
		})
	case http.MethodPut:
		var body struct {
			Stack    string `json:"stack"`
			TunStack string `json:"tun_stack"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		stack := strings.ToLower(strings.TrimSpace(body.Stack))
		tunStack := strings.ToLower(strings.TrimSpace(body.TunStack))
		if stack == "" && tunStack == "" {
			writeErr(w, 400, "请求格式错误")
			return
		}
		switch stack {
		case "", "tun", "ebpf", "tproxy":
		case "mips", "gvisor", "mixed", "system": // 旧版 TUN 栈选项：TUN 接管 + 该栈（gvisor 迁 system）
			if tunStack == "" {
				tunStack = stack
			}
			stack = "tun"
		default:
			writeErr(w, 400, "不支持的接管方式（仅支持 TUN / eBPF / TProxy）")
			return
		}
		if tunStack == "gvisor" {
			tunStack = "system" // gvisor 已由 system 替换，旧客户端/旧保存值迁移
		}
		if tunStack != "" && tunStack != "mips" && tunStack != "mixed" && tunStack != "system" {
			writeErr(w, 400, "不支持的 TUN 栈（仅支持 mips / system / mixed）")
			return
		}
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		prevMode := normalizeTakeoverMode(s.profileState["tun_stack"])
		prevTunStack := normalizeTunStackType(s.profileState["tun_stack_type"])
		if _, ok := s.profileState["tun_stack_type"]; !ok {
			prevTunStack = normalizeTunStackType(s.profileState["tun_stack"])
		}
		if stack != "" {
			s.profileState["tun_stack"] = stack
		} else {
			stack = prevMode
		}
		if tunStack != "" {
			s.profileState["tun_stack_type"] = tunStack
		} else {
			tunStack = prevTunStack
		}
		s.saveState()
		s.mu.Unlock()
		restarted := false
		restartErr := ""
		if prevMode != stack || prevTunStack != tunStack {
			var rerr error
			restarted, rerr = s.triggerRestartAndWait(45 * time.Second)
			if rerr != nil {
				restartErr = rerr.Error()
			}
		}
		s.appendLog("info", "[app] takeover mode -> "+stack+" tun stack -> "+tunStack)
		writeJSON(w, 200, map[string]any{
			"stack": stack, "tun_stack": tunStack, "restarted": restarted,
			"restart_error": restartErr,
		})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

// handleHostOverride serves GET/PUT /api/host-override: a custom Host
// (optionally synced to TLS SNI) written into every subscription's
// original YAML on save, so 编辑 YAML shows it and it takes effect from
// the original itself. Cancelling restores each node's original
// Host/SNI from the backup (see host_original.go).
func (s *appState) handleHostOverride(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		s.mu.Lock()
		host, _ := s.profileState["custom_host"].(string)
		on, _ := s.profileState["custom_host_on"].(bool)
		syncSNI, ok := s.profileState["custom_host_sni"].(bool)
		s.mu.Unlock()
		writeJSON(w, 200, map[string]any{"host": host, "enabled": on, "sync_sni": !ok || syncSNI})
	case http.MethodPut:
		var body struct {
			Host    string `json:"host"`
			Enabled bool   `json:"enabled"`
			SyncSNI bool   `json:"sync_sni"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		host := strings.TrimSpace(body.Host)
		if strings.ContainsAny(host, " /\\\"'<>#?@\t\r\n") {
			writeErr(w, 400, "Host 格式不正确（只填域名或 IP，不要带协议/路径/空格）")
			return
		}
		enabled := body.Enabled && host != ""
		// 改写订阅原文与导入/更新/编辑串行化，避免互相覆盖。
		s.profileMu.Lock()
		warnings, profilesChanged, nodesChanged := s.rewriteProfilesForHost(host, enabled, body.SyncSNI)
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		s.profileState["custom_host"] = host
		s.profileState["custom_host_on"] = enabled
		s.profileState["custom_host_sni"] = body.SyncSNI
		s.saveState()
		s.mu.Unlock()
		// 原文已改，生效配置重新合成再重启，取消时旧 Host 不残留。
		restarted := false
		restartWarnings := []string{}
		if active := s.activeName(); active != "" {
			restarted, restartWarnings = s.recomposeActive(active)
		} else if s.isRunning() {
			var rerr error
			restarted, rerr = s.triggerRestartAndWait(45 * time.Second)
			if rerr != nil {
				restartWarnings = append(restartWarnings, "内核重启失败："+rerr.Error())
			}
		}
		warnings = append(warnings, restartWarnings...)
		s.profileMu.Unlock()
		for _, warning := range warnings {
			s.appendLog("warning", "[app] "+warning)
		}
		writeJSON(w, 200, map[string]any{
			"host": host, "enabled": enabled, "sync_sni": body.SyncSNI,
			"restarted": restarted, "in_original": true,
			"profiles_changed": profilesChanged, "nodes_changed": nodesChanged,
			"warnings": warnings,
		})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

// Kernel-settings fields split by UI tab: a save merges only the submitted
// fields, and each group gets its own configured flag so saving the DNS tab
// never clobbers (or silently activates) the sniffer tab and vice versa.
var kernelDNSFields = []string{
	"dns_enable", "dns_mode", "fake_ip_range", "fake_ip_range6",
	"nameserver", "fallback", "fake_ip_filter", "respect_rules",
	"nameserver_policy",
}

var kernelSnifferFields = []string{
	"sniffer_enable", "sniffer_override",
	"sniff_http", "sniff_tls", "sniff_quic",
}

// 设置 → 选项（跳过证书验证 / 阻止 QUIC / HTTP/2 / 未信任解密）。
// 解密项内核没有 MITM，只存档回显、前端禁用，不下发配置。
var kernelOptionsFields = []string{
	"opt_skip_cert_verify", "opt_block_quic",
	"opt_http2", "opt_decrypt_untrusted",
}

// defaultKernelSettings is returned before the user has saved anything.
func defaultKernelSettings() map[string]any {
	return map[string]any{
		"configured":         false,
		"dns_configured":     false,
		"sniffer_configured": false,
		"dns_enable":         true,
		"dns_mode":           "fake-ip",
		"fake_ip_range":      "198.18.0.1/16",
		"fake_ip_range6":     "fc00::1/18",
		"nameserver":         []any{"223.5.5.5", "119.29.29.29"},
		"fallback":           []any{"8.8.8.8", "1.1.1.1"},
		"fake_ip_filter":     []any{},
		"respect_rules":      false,
		"nameserver_policy":  map[string]any{},
		"sniffer_enable":     false,
		"sniffer_override":   true,
		"sniff_http":         true,
		"sniff_tls":          true,
		"sniff_quic":         false,
		"options_configured": false,
		// 选项默认值与用户截图一致：阻止 QUIC 开，其余关。
		// 未保存过也按默认值下发（applyKernelOptions），开关不是摆设。
		"opt_skip_cert_verify":  false,
		"opt_block_quic":        true,
		"opt_http2":             false,
		"opt_decrypt_untrusted": false,
	}
}

func (s *appState) kernelSettings() map[string]any {
	s.mu.Lock()
	defer s.mu.Unlock()
	m, _ := s.profileState["kernel_settings"].(map[string]any)
	return m
}

// handleKernelSettings serves GET/PUT/POST /api/kernel-settings: app-level
// DNS and sniffer overrides applied on top of the active profile at core
// start. Saves merge per tab: only submitted fields are written, and
// dns_configured / sniffer_configured track each group separately (the
// legacy shared "configured" flag is still read and echoed for compat).
func (s *appState) handleKernelSettings(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		writeJSON(w, 200, s.kernelSettingsView())
	case http.MethodPut, http.MethodPost:
		var body map[string]any
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		if body == nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		if err := validateKernelSettingsBody(body); err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		if reset, _ := body["reset"].(bool); reset {
			s.mu.Lock()
			delete(s.profileState, "kernel_settings")
			s.saveState()
			s.mu.Unlock()
			restarted, rerr := s.triggerRestartAndWait(45 * time.Second)
			restartErr := ""
			if rerr != nil {
				restartErr = rerr.Error()
			}
			s.appendLog("info", "[app] kernel settings reset")
			writeJSON(w, 200, map[string]any{"ok": true, "restarted": restarted, "restart_error": restartErr})
			return
		}
		// 规范化提交的列表字段（去空白/空项）；类型与取值已在
		// validateKernelSettingsBody 校验，不再静默改写用户提交。
		for _, key := range []string{"nameserver", "fallback", "fake_ip_filter"} {
			if v, ok := body[key]; ok {
				body[key] = cleanStringList(v)
			}
		}
		hasDNS := hasAnyField(body, kernelDNSFields)
		hasSniffer := hasAnyField(body, kernelSnifferFields)
		hasOptions := hasAnyField(body, kernelOptionsFields)
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		merged := map[string]any{}
		if saved, _ := s.profileState["kernel_settings"].(map[string]any); saved != nil {
			for k, v := range saved {
				merged[k] = v
			}
		}
		dnsConfigured := kernelGroupConfigured(merged, "dns_configured")
		snifferConfigured := kernelGroupConfigured(merged, "sniffer_configured")
		optionsConfigured := kernelGroupConfigured(merged, "options_configured")
		// 只合并提交的字段；reset/configured/分组标志不作为数据字段写入，
		// 标志由下面按提交的分组重算。
		for k, v := range body {
			switch k {
			case "reset", "configured", "dns_configured", "sniffer_configured", "options_configured":
				continue
			}
			merged[k] = v
		}
		if hasDNS {
			dnsConfigured = true
		} else if v, ok := body["dns_configured"].(bool); ok && !v {
			// 显式 dns_configured:false 且没提交 DNS 字段 = 该组恢复跟随配置
			dnsConfigured = false
		}
		if hasSniffer {
			snifferConfigured = true
		} else if v, ok := body["sniffer_configured"].(bool); ok && !v {
			snifferConfigured = false
		}
		if hasOptions {
			optionsConfigured = true
		} else if v, ok := body["options_configured"].(bool); ok && !v {
			optionsConfigured = false
		}
		merged["dns_configured"] = dnsConfigured
		merged["sniffer_configured"] = snifferConfigured
		merged["options_configured"] = optionsConfigured
		merged["configured"] = dnsConfigured || snifferConfigured || optionsConfigured
		s.profileState["kernel_settings"] = merged
		s.saveState()
		s.mu.Unlock()
		restarted, rerr := s.triggerRestartAndWait(45 * time.Second)
		restartErr := ""
		if rerr != nil {
			restartErr = rerr.Error()
		}
		s.appendLog("info", "[app] kernel settings updated (dns/sniffer)")
		writeJSON(w, 200, map[string]any{"ok": true, "restarted": restarted, "restart_error": restartErr})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

// validateKernelSettingsBody rejects unknown fields, empty submissions
// and wrong-typed values before anything is saved or the core is
// restarted: previously {} or a typo'd field saved junk into
// kernel_settings and restarted the core for nothing, and a string
// "yes" for a bool switch was stored then silently ignored at patch
// time (dead switch). dns_mode / fake-ip ranges are value-checked so
// a bad CIDR fails at save instead of at core start.
func validateKernelSettingsBody(body map[string]any) error {
	boolFields := map[string]bool{
		"dns_enable": true, "respect_rules": true,
		"sniffer_enable": true, "sniffer_override": true,
		"sniff_http": true, "sniff_tls": true, "sniff_quic": true,
		"opt_skip_cert_verify": true, "opt_block_quic": true,
		"opt_http2": true, "opt_decrypt_untrusted": true,
		"reset": true, "configured": true, "dns_configured": true,
		"sniffer_configured": true, "options_configured": true,
	}
	listFields := map[string]bool{
		"nameserver": true, "fallback": true, "fake_ip_filter": true,
	}
	keys := make([]string, 0, len(body))
	for k := range body {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	recognized := 0
	for _, k := range keys {
		v := body[k]
		switch {
		case boolFields[k]:
			if _, ok := v.(bool); !ok {
				return fmt.Errorf("「%s」必须是布尔值", k)
			}
			recognized++
		case listFields[k]:
			arr, ok := v.([]any)
			if !ok {
				return fmt.Errorf("「%s」必须是字符串列表", k)
			}
			for _, item := range arr {
				if _, ok := item.(string); !ok {
					return fmt.Errorf("「%s」必须是字符串列表", k)
				}
			}
			recognized++
		case k == "dns_mode":
			mode, ok := v.(string)
			if !ok || (mode != "fake-ip" && mode != "redir-host") {
				return fmt.Errorf("「dns_mode」只支持 fake-ip / redir-host")
			}
			recognized++
		case k == "fake_ip_range" || k == "fake_ip_range6":
			s, ok := v.(string)
			if !ok {
				return fmt.Errorf("「%s」必须是 CIDR 字符串", k)
			}
			if strings.TrimSpace(s) != "" {
				if _, _, err := net.ParseCIDR(strings.TrimSpace(s)); err != nil {
					return fmt.Errorf("「%s」不是合法 CIDR：%s", k, s)
				}
			}
			recognized++
		case k == "nameserver_policy":
			policy, ok := v.(map[string]any)
			if !ok {
				return fmt.Errorf("「nameserver_policy」必须是键值对象")
			}
			for pk, pv := range policy {
				switch t := pv.(type) {
				case string:
				case []any:
					for _, item := range t {
						if _, ok := item.(string); !ok {
							return fmt.Errorf("「nameserver_policy.%s」必须是字符串或字符串列表", pk)
						}
					}
				default:
					return fmt.Errorf("「nameserver_policy.%s」必须是字符串或字符串列表", pk)
				}
			}
			recognized++
		default:
			return fmt.Errorf("未知字段「%s」", k)
		}
	}
	if recognized == 0 {
		return fmt.Errorf("没有要保存的设置")
	}
	return nil
}

func hasAnyField(body map[string]any, fields []string) bool {
	for _, f := range fields {
		if _, ok := body[f]; ok {
			return true
		}
	}
	return false
}

// dnsSourceInfo 判定当前生效 DNS 来源，优先级与启动链一致：
// App DNS 设置（dns_configured，patchConfig 最后覆盖）> 覆写
// （compose 时改了 dns 段）> 订阅配置原文。enableForced 表示生效
// 配置写了 enable:false、启动时被强制开（TUN 必需），界面须明示。
func (s *appState) dnsSourceInfo() (source string, overrideDNS, enableForced bool) {
	return s.sectionSourceInfo("dns", "dns_configured")
}

// sectionSourceInfo 同 dnsSourceInfo，泛化到 sniffer 等分区。
func (s *appState) sectionSourceInfo(section, flag string) (source string, overridden, enableForced bool) {
	if kernelGroupConfigured(s.kernelSettings(), flag) {
		return "app", false, false
	}
	name := s.activeName()
	if name == "" {
		return "config", false, false
	}
	_, path, err := s.profilePath(name)
	if err != nil {
		return "config", false, false
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		return "config", false, false
	}
	var rawDoc map[string]any
	_ = yaml.Unmarshal(raw, &rawDoc)
	composed, _ := composeConfig(name, raw)
	var effDoc map[string]any
	_ = yaml.Unmarshal(composed, &effDoc)
	rawDNS, _ := rawDoc[section].(map[string]any)
	effDNS, _ := effDoc[section].(map[string]any)
	if en, ok := effDNS["enable"].(bool); ok && !en {
		enableForced = true
	}
	if !reflect.DeepEqual(rawDNS, effDNS) {
		return "override", true, enableForced
	}
	return "config", false, enableForced
}

// kernelSettingsView builds the GET response: defaults, backfilled from the
// active profile's real dns/sniffer sections for groups the user has not
// configured, overlaid with the saved values for configured groups.
func (s *appState) kernelSettingsView() map[string]any {
	out := defaultKernelSettings()
	saved := s.kernelSettings()
	dnsConfigured := kernelGroupConfigured(saved, "dns_configured")
	snifferConfigured := kernelGroupConfigured(saved, "sniffer_configured")
	optionsConfigured := kernelGroupConfigured(saved, "options_configured")
	if !dnsConfigured || !snifferConfigured {
		s.backfillKernelSettings(out, !dnsConfigured, !snifferConfigured)
	}
	if saved != nil {
		for k, v := range saved {
			// 未配置分组的残留存档字段不覆盖 active 回填值。
			if !dnsConfigured && hasAnyField(map[string]any{k: v}, kernelDNSFields) {
				continue
			}
			if !snifferConfigured && hasAnyField(map[string]any{k: v}, kernelSnifferFields) {
				continue
			}
			if !optionsConfigured && hasAnyField(map[string]any{k: v}, kernelOptionsFields) {
				continue
			}
			out[k] = v
		}
	}
	out["dns_configured"] = dnsConfigured
	out["sniffer_configured"] = snifferConfigured
	out["options_configured"] = optionsConfigured
	out["configured"] = dnsConfigured || snifferConfigured || optionsConfigured
	src, ovDNS, forced := s.dnsSourceInfo()
	out["dns_source"] = src
	out["dns_override"] = ovDNS
	out["dns_enable_forced"] = forced
	snSrc, snOv, _ := s.sectionSourceInfo("sniffer", "sniffer_configured")
	out["sniffer_source"] = snSrc
	out["sniffer_override"] = snOv
	return out
}

// backfillKernelSettings fills out's DNS and/or sniffer fields from
// active.yaml so an unconfigured tab shows what the profile actually runs.
// Any read/parse failure leaves the defaults in place.
func (s *appState) backfillKernelSettings(out map[string]any, dnsGroup, snifferGroup bool) {
	if s.activePath == "" {
		return
	}
	raw, err := os.ReadFile(s.activePath)
	if err != nil {
		return
	}
	var doc map[string]any
	if yaml.Unmarshal(raw, &doc) != nil || doc == nil {
		return
	}
	if dnsGroup {
		if dns, ok := doc["dns"].(map[string]any); ok {
			if v, ok := dns["enable"].(bool); ok {
				out["dns_enable"] = v
			}
			if mode, ok := dns["enhanced-mode"].(string); ok && mode != "" {
				out["dns_mode"] = mode
			} else if v, ok := dns["fake-ip"].(bool); ok && v {
				out["dns_mode"] = "fake-ip"
			}
			if v, ok := dns["fake-ip-range"].(string); ok && v != "" {
				out["fake_ip_range"] = v
			}
			if v, ok := dns["fake-ip-range6"].(string); ok && v != "" {
				out["fake_ip_range6"] = v
			}
			if v, ok := dns["nameserver"]; ok {
				out["nameserver"] = toStringList(v)
			}
			if v, ok := dns["fallback"]; ok {
				out["fallback"] = toStringList(v)
			}
			if v, ok := dns["fake-ip-filter"]; ok {
				out["fake_ip_filter"] = toStringList(v)
			}
			if v, ok := dns["respect-rules"].(bool); ok {
				out["respect_rules"] = v
			}
			if policy, ok := dns["nameserver-policy"].(map[string]any); ok {
				normalized := map[string]any{}
				for k, v := range policy {
					normalized[k] = toStringList(v)
				}
				out["nameserver_policy"] = normalized
			}
		}
	}
	if snifferGroup {
		if sniffer, ok := doc["sniffer"].(map[string]any); ok {
			if v, ok := sniffer["enable"].(bool); ok {
				out["sniffer_enable"] = v
			}
			if v, ok := sniffer["override-destination"].(bool); ok {
				out["sniffer_override"] = v
			}
			if sniff, ok := sniffer["sniff"].(map[string]any); ok {
				// sniff 段存在就按实际协议回填，没写的协议就是关。
				_, out["sniff_tls"] = sniff["TLS"]
				_, out["sniff_http"] = sniff["HTTP"]
				_, out["sniff_quic"] = sniff["QUIC"]
			} else {
				// 有 sniffer 段但没 sniff 段：没有协议在嗅探，
				// 不能用默认的 TLS/HTTP 开来冒充实际值。
				out["sniff_tls"] = false
				out["sniff_http"] = false
				out["sniff_quic"] = false
			}
		}
	}
}

// toStringList normalizes a YAML scalar-or-list value to []any of strings.
func toStringList(v any) []any {
	switch t := v.(type) {
	case []any:
		return cleanStringList(t)
	case string:
		if strings.TrimSpace(t) == "" {
			return []any{}
		}
		return []any{strings.TrimSpace(t)}
	default:
		return []any{}
	}
}

func cleanStringList(v any) []any {
	arr, ok := v.([]any)
	if !ok {
		return []any{}
	}
	out := make([]any, 0, len(arr))
	for _, item := range arr {
		str, ok := item.(string)
		if !ok {
			continue
		}
		str = strings.TrimSpace(str)
		if str != "" {
			out = append(out, str)
		}
	}
	return out
}

// VPN 设置五开关（设置里单一行展开）：默认值与用户截图一致
// 绕过私有网络/允许应用绕过/DNS 劫持/系统代理开，允许 IPv6 关。
// 存 profileState["vpn_settings"]，Java 建 TUN 时经 Mobilebox.vpnSettings()
// 读同一份，DNS 劫持/IPv6 同时下发内核配置（patchOptions）。
var vpnSettingKeys = []string{"bypass_private", "allow_bypass", "dns_hijack", "system_proxy", "allow_ipv6"}

func defaultVpnSettings() map[string]any {
	return map[string]any{
		"bypass_private": true, "allow_bypass": true, "dns_hijack": true,
		"system_proxy": true, "allow_ipv6": false,
	}
}

func (s *appState) vpnSettings() map[string]any {
	out := defaultVpnSettings()
	s.mu.Lock()
	saved, _ := s.profileState["vpn_settings"].(map[string]any)
	s.mu.Unlock()
	for _, k := range vpnSettingKeys {
		if v, ok := saved[k].(bool); ok {
			out[k] = v
		}
	}
	return out
}

func (s *appState) handleVpnSettings(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		writeJSON(w, 200, s.vpnSettings())
	case http.MethodPut:
		var body map[string]any
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil || body == nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		cur := s.vpnSettings()
		changed := false
		for k, v := range body {
			known := false
			for _, key := range vpnSettingKeys {
				if k == key {
					known = true
				}
			}
			if !known {
				writeErr(w, 400, "未知字段「"+k+"」")
				return
			}
			b, ok := v.(bool)
			if !ok {
				writeErr(w, 400, "「"+k+"」必须是布尔值")
				return
			}
			if cur[k] != b {
				changed = true
			}
			cur[k] = b
		}
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		s.profileState["vpn_settings"] = cur
		s.saveState()
		s.mu.Unlock()
		restarted := false
		restartErr := ""
		if changed {
			var rerr error
			restarted, rerr = s.triggerRestartAndWait(45 * time.Second)
			if rerr != nil {
				restartErr = rerr.Error()
			}
		}
		s.appendLog("info", "[app] vpn settings updated")
		cur["restarted"] = restarted
		cur["restart_error"] = restartErr
		writeJSON(w, 200, cur)
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

func boolPtr(v any) *bool {
	b, _ := v.(bool)
	return &b
}
