package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/url"
	"strings"
)

const (
	defaultDelayProbeURL = "https://www.gstatic.com/generate_204"
	cnDelayProbeURL      = "https://www.baidu.com"
)

// 国内免流直连节点走国内运营商出口，连不到 gstatic，测速需改用国内地址。
var cnDelayProbeKeywords = []string{
	"百度直连", "钉钉直连", "CNS订阅", "免流订阅", "免流节点",
	"国内出口", "直连出口", "T5",
}

func isCnDelayNode(name string) bool {
	lower := strings.ToLower(name)
	for _, k := range cnDelayProbeKeywords {
		if strings.Contains(lower, strings.ToLower(k)) {
			return true
		}
	}
	return false
}

// customDelayProbeURL 返回用户配置的测速地址；空串表示自动选择。
func (s *appState) customDelayProbeURL() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	v, _ := s.profileState["delay_probe_url"].(string)
	return strings.TrimSpace(v)
}

// rewriteDelayProbe 在转发 /proxies/<name>/delay 时按节点改写 url 参数。
// 兼容完整请求路径（/api/mihomo/proxies/...）、带斜杠路径（/proxies/...）
// 与去掉前缀后的 suffix（proxies/...）。自定义地址优先；否则国内免流节点用百度。
func (s *appState) rewriteDelayProbe(escapedPath, rawQuery string) string {
	clean := strings.TrimPrefix(escapedPath, "/api/mihomo/")
	clean = strings.TrimPrefix(clean, "/")
	const prefix = "proxies/"
	const suffix = "/delay"
	if !strings.HasPrefix(clean, prefix) || !strings.HasSuffix(clean, suffix) {
		return rawQuery
	}
	q, err := url.ParseQuery(rawQuery)
	if err != nil {
		return rawQuery
	}
	rawName := clean[len(prefix) : len(clean)-len(suffix)]
	name, err := url.PathUnescape(rawName)
	if err != nil {
		name = rawName
	}
	target := s.customDelayProbeURL()
	orig := q.Get("url")
	if target == "" {
		if !isCnDelayNode(name) {
			return rawQuery
		}
		target = cnDelayProbeURL
	}
	if target != orig {
		s.appendLog("info", "[app] delay probe: "+name+" -> "+target)
	}
	q.Set("url", target)
	return q.Encode()
}

// handleDelayProbe 提供 GET/PUT /api/delay-probe，供设置页自定义测速地址。
func (s *appState) handleDelayProbe(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		writeJSON(w, 200, map[string]any{
			"url":          s.customDelayProbeURL(),
			"auto_cn":      cnDelayProbeURL,
			"auto_default": defaultDelayProbeURL,
		})
	case http.MethodPut:
		var body struct {
			URL string `json:"url"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		v := strings.TrimSpace(body.URL)
		if v != "" {
			u, err := url.Parse(v)
			if err != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" {
				writeErr(w, 400, "测速地址需为 http:// 或 https:// 开头的完整 URL")
				return
			}
		}
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		s.profileState["delay_probe_url"] = v
		s.saveState()
		s.mu.Unlock()
		writeJSON(w, 200, map[string]any{"url": v})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}
