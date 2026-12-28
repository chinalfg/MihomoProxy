package mobilebox

import (
	"encoding/json"
	"net/http"
)

// uiPrefsKeys 是两壳共享的 UI 偏好白名单：Web 壳 localStorage 与原生壳
// SharedPreferences 各存一份会互相覆盖，统一存后端 state.json 的
// ui_prefs，两边启动时读、修改时写。只收标量，背景图本体不进这里
// （Web 存 dataURL、原生存文件，体积大且格式不同）。
var uiPrefsKeys = map[string]bool{
	"theme_mode":    true, // light/dark/auto
	"accent":        true, // 主题色 hex
	"pure_black":    true, // bool
	"text_scale":    true, // sm/md/lg
	"bg_opacity":    true, // 20-100
	"delay_timeout": true, // ms
	"carrier":       true, // unicom/telecom（与 overlay.carrier 同步由前端负责）
}

// handleUIPrefs serves GET/PUT /api/ui-prefs: shared UI preferences for
// the web shell and the native shell. PUT merges whitelisted scalar keys
// only; unknown keys and nested values are dropped, never stored.
func (s *appState) handleUIPrefs(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		s.mu.Lock()
		out := map[string]any{}
		if saved, _ := s.profileState["ui_prefs"].(map[string]any); saved != nil {
			for k, v := range saved {
				if uiPrefsKeys[k] {
					out[k] = v
				}
			}
		}
		s.mu.Unlock()
		writeJSON(w, 200, out)
	case http.MethodPut, http.MethodPost:
		var body map[string]any
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil || body == nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		merged := map[string]any{}
		if saved, _ := s.profileState["ui_prefs"].(map[string]any); saved != nil {
			for k, v := range saved {
				merged[k] = v
			}
		}
		for k, v := range body {
			if !uiPrefsKeys[k] {
				continue
			}
			switch v.(type) {
			case string, bool, float64:
				merged[k] = v
			case nil:
				delete(merged, k)
			}
		}
		s.profileState["ui_prefs"] = merged
		s.saveState()
		s.mu.Unlock()
		writeJSON(w, 200, map[string]any{"ok": true})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}
