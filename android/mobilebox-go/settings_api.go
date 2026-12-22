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
