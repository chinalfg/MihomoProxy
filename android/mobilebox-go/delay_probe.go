package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/url"
	"strings"
)

// 内置测速地址统一用 1.1.1.1，不分国内外节点（用户 2026-12-31 指定；
// 此前国内外分流测速有问题，已去掉）。
const defaultDelayProbeURL = "http://1.1.1.1/generate_204"

// customDelayProbeURL 返回用户配置的测速地址；空串表示用内置地址。
func (s *appState) customDelayProbeURL() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	v, _ := s.profileState["delay_probe_url"].(string)
	return strings.TrimSpace(v)
}

// rewriteDelayProbe 在转发测速请求时按节点改写 url 参数。兼容：
//   - 逐节点：proxies/<name>/delay
//   - 整组批量：group/<name>/delay（App 整组测速走这里，内核内部
//     并发测全组，单次请求出全组结果，替代旧的逐节点 4 并发慢链路）
//
// 路径形态兼容完整请求路径（/api/mihomo/...）、带斜杠路径与去掉前缀
// 后的 suffix。自定义地址优先；留空统一改写为内置
// http://1.1.1.1/generate_204，不分国内外节点。
func (s *appState) rewriteDelayProbe(escapedPath, rawQuery string) string {
	clean := strings.TrimPrefix(escapedPath, "/api/mihomo/")
	clean = strings.TrimPrefix(clean, "/")
	const delaySuffix = "/delay"
	var rawName string
	switch {
	case strings.HasPrefix(clean, "proxies/") && strings.HasSuffix(clean, delaySuffix):
		rawName = strings.TrimSuffix(strings.TrimPrefix(clean, "proxies/"), delaySuffix)
	case strings.HasPrefix(clean, "group/") && strings.HasSuffix(clean, delaySuffix):
		rawName = strings.TrimSuffix(strings.TrimPrefix(clean, "group/"), delaySuffix)
	default:
		return rawQuery
	}
	q, err := url.ParseQuery(rawQuery)
	if err != nil {
		return rawQuery
	}
	name, err := url.PathUnescape(rawName)
	if err != nil {
		name = rawName
	}
	target := s.customDelayProbeURL()
	orig := q.Get("url")
	if target == "" {
		target = defaultDelayProbeURL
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
			"url":     s.customDelayProbeURL(),
			"default": defaultDelayProbeURL,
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
