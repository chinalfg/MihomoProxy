package mobilebox

import (
	"encoding/json"
	"net/http"
	"strings"
)

// handleTunStack serves GET/PUT /api/tun-stack so the web UI can pick the TUN
// stack without editing YAML. Changing the stack restarts a running core so
// the new stack takes effect immediately.
func (s *appState) handleTunStack(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		writeJSON(w, 200, map[string]any{"stack": s.tunStack()})
	case http.MethodPut:
		var body struct {
			Stack string `json:"stack"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		stack := strings.ToLower(strings.TrimSpace(body.Stack))
		if stack != "gvisor" && stack != "mips" {
			writeErr(w, 400, "不支持的 TUN 栈（仅支持 gvisor / mips）")
			return
		}
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		prev, _ := s.profileState["tun_stack"].(string)
		s.profileState["tun_stack"] = stack
		s.saveState()
		s.mu.Unlock()
		restarted := false
		if normalizeTunStack(prev) != stack {
			restarted = s.triggerRestart()
		}
		s.appendLog("info", "[app] tun stack -> "+stack)
		writeJSON(w, 200, map[string]any{"stack": stack, "restarted": restarted})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

// handleHostOverride serves GET/PUT /api/host-override: a custom WebSocket
// Host (optionally synced to TLS SNI) applied to every proxy at core start.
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
		if strings.ContainsAny(host, " /\\") {
			writeErr(w, 400, "Host 格式不正确")
			return
		}
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		s.profileState["custom_host"] = host
		s.profileState["custom_host_on"] = body.Enabled && host != ""
		s.profileState["custom_host_sni"] = body.SyncSNI
		s.saveState()
		s.mu.Unlock()
		restarted := s.triggerRestart()
		writeJSON(w, 200, map[string]any{"host": host, "enabled": body.Enabled && host != "", "sync_sni": body.SyncSNI, "restarted": restarted})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}


// defaultKernelSettings is returned before the user has saved anything.
func defaultKernelSettings() map[string]any {
	return map[string]any{
		"configured":        false,
		"dns_enable":        true,
		"dns_mode":          "fake-ip",
		"fake_ip_range":     "198.18.0.1/16",
		"fake_ip_range6":    "fc00::1/18",
		"nameserver":        []any{"223.5.5.5", "119.29.29.29"},
		"fallback":          []any{"8.8.8.8", "1.1.1.1"},
		"fake_ip_filter":    []any{},
		"respect_rules":     false,
		"nameserver_policy": map[string]any{},
		"sniffer_enable":    false,
		"sniffer_override":  false,
		"sniff_http":        true,
		"sniff_tls":         true,
		"sniff_quic":        false,
	}
}

func (s *appState) kernelSettings() map[string]any {
	s.mu.Lock()
	defer s.mu.Unlock()
	m, _ := s.profileState["kernel_settings"].(map[string]any)
	return m
}

// handleKernelSettings serves GET/PUT /api/kernel-settings: app-level DNS and
// sniffer overrides applied on top of the active profile at core start.
func (s *appState) handleKernelSettings(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		out := defaultKernelSettings()
		if saved := s.kernelSettings(); saved != nil {
			for k, v := range saved {
				out[k] = v
			}
		}
		writeJSON(w, 200, out)
	case http.MethodPut:
		var body map[string]any
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		if body == nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		if reset, _ := body["reset"].(bool); reset {
			s.mu.Lock()
			delete(s.profileState, "kernel_settings")
			s.saveState()
			s.mu.Unlock()
			restarted := s.triggerRestart()
			s.appendLog("info", "[app] kernel settings reset")
			writeJSON(w, 200, map[string]any{"ok": true, "restarted": restarted})
			return
		}
		body["configured"] = true
		// 规范化 URL / 域名策略等字段，避免前端传空值破坏配置。
		for _, key := range []string{"nameserver", "fallback", "fake_ip_filter"} {
			if v, ok := body[key]; ok {
				body[key] = cleanStringList(v)
			}
		}
		if mode, _ := body["dns_mode"].(string); mode != "fake-ip" && mode != "redir-host" {
			body["dns_mode"] = "fake-ip"
		}
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		s.profileState["kernel_settings"] = body
		s.saveState()
		s.mu.Unlock()
		restarted := s.triggerRestart()
		s.appendLog("info", "[app] kernel settings updated (dns/sniffer)")
		writeJSON(w, 200, map[string]any{"ok": true, "restarted": restarted})
	default:
		writeErr(w, 405, "Method Not Allowed")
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
