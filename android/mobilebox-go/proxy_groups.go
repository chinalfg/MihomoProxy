package mobilebox

import (
	"bytes"
	"encoding/json"
	"fmt"
	"net/http"
	"sort"
	"time"
)

// 代理页专用裁剪接口：旧路把内核 /proxies 全量原样转发（每个节点一个
// 对象，几千节点时几百 KB），前端还要串行等 overview + 全量解析，
// 进代理页要等数秒。这里后端直查内核、只回代理组 + 节点延迟表，
// 并做 2 秒缓存 + 单飞：首页当前节点轮询和代理页加载撞在一起时
// 只打一次内核，后到者直接吃缓存。选节点/启停时失效缓存。
type proxyGroupItem struct {
	Name string   `json:"name"`
	Type string   `json:"type"`
	Now  string   `json:"now"`
	All  []string `json:"all"`
}

var proxyGroupTypes = map[string]bool{
	"Selector": true, "URLTest": true, "Fallback": true,
	"LoadBalance": true, "Smart": true, "Relay": true,
}

func (s *appState) invalidateProxyGroupsCache() {
	s.pgMu.Lock()
	s.pgCache = nil
	s.pgCacheAt = time.Time{}
	s.pgMu.Unlock()
}

func (s *appState) handleProxyGroups(w http.ResponseWriter, r *http.Request) {
	if !s.isRunning() {
		mode := s.savedMode()
		if mode == "" {
			mode = "rule"
		}
		writeJSON(w, 200, map[string]any{
			"running": false, "mode": mode,
			"groups": []any{}, "delays": map[string]int{},
		})
		return
	}
	// 单飞：pgMu 持有期间完成抓取，并发请求等锁后直接命中新缓存，
	// 不会一窝蜂重复打内核 /proxies。
	s.pgMu.Lock()
	defer s.pgMu.Unlock()
	if s.pgCache != nil && time.Since(s.pgCacheAt) < 2*time.Second {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		_, _ = w.Write(s.pgCache)
		return
	}
	if ctlDown() && s.pgCache != nil {
		// 内核控制接口熔断期回旧缓存，页面先显示、稍后刷新恢复
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		_, _ = w.Write(s.pgCache)
		return
	}
	req, err := http.NewRequest(http.MethodGet,
		fmt.Sprintf("http://%s:%d/proxies", ctlHost, ctlPort), nil)
	if err != nil {
		writeErr(w, 502, "内核接口请求失败: "+err.Error())
		return
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	resp, err := ctlHTTPClient.Do(req)
	if err != nil {
		markCtlDown()
		if s.pgCache != nil {
			w.Header().Set("Content-Type", "application/json; charset=utf-8")
			_, _ = w.Write(s.pgCache)
			return
		}
		writeErr(w, 502, "读取代理组超时或失败: "+err.Error())
		return
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		writeErr(w, 502, fmt.Sprintf("内核代理接口返回 %d", resp.StatusCode))
		return
	}
	var raw struct {
		Proxies json.RawMessage `json:"proxies"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&raw); err != nil {
		markCtlDown()
		writeErr(w, 502, "解析代理组失败: "+err.Error())
		return
	}
	markCtlUp()
	groups, delays := trimProxyGroups(raw.Proxies)
	mode := "rule"
	if cfg := s.ctlGetCached("/configs"); cfg != nil {
		if m := strOr(cfg["mode"], ""); m != "" {
			mode = m
		}
	}
	payload, err := json.Marshal(map[string]any{
		"running": true, "mode": mode, "groups": groups, "delays": delays,
	})
	if err != nil {
		writeErr(w, 500, "编码代理组失败")
		return
	}
	s.pgCache = payload
	s.pgCacheAt = time.Now()
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	_, _ = w.Write(payload)
}

// trimProxyGroups 把内核 /proxies 的全量对象裁成组列表 + 延迟表，
// 保留内核返回的键顺序（组顺序与配置一致，不按名称重排；GLOBAL 置顶）。
func trimProxyGroups(raw json.RawMessage) ([]proxyGroupItem, map[string]int) {
	groups := []proxyGroupItem{}
	delays := map[string]int{}
	if len(raw) == 0 {
		return groups, delays
	}
	dec := json.NewDecoder(bytes.NewReader(raw))
	tok, err := dec.Token()
	if err != nil || tok != json.Delim('{') {
		return groups, delays
	}
	for dec.More() {
		keyTok, err := dec.Token()
		if err != nil {
			break
		}
		name, _ := keyTok.(string)
		var p struct {
			Type    string   `json:"type"`
			Now     string   `json:"now"`
			All     []string `json:"all"`
			Hidden  bool     `json:"hidden"`
			History []struct {
				Delay int `json:"delay"`
			} `json:"history"`
		}
		if err := dec.Decode(&p); err != nil {
			break
		}
		if n := len(p.History); n > 0 && p.History[n-1].Delay > 0 {
			delays[name] = p.History[n-1].Delay
		}
		if p.All == nil || p.Hidden || !proxyGroupTypes[p.Type] {
			continue
		}
		groups = append(groups, proxyGroupItem{
			Name: name, Type: p.Type, Now: p.Now, All: p.All,
		})
	}
	sort.SliceStable(groups, func(i, j int) bool {
		return groups[i].Name == "GLOBAL" && groups[j].Name != "GLOBAL"
	})
	return groups, delays
}
