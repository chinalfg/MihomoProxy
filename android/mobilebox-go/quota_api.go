package mobilebox

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
	"time"
)

func (s *appState) providerQuota() map[string]int64 {
	data := s.ctlGet("/providers/proxies")
	if data == nil {
		return nil
	}
	providers, _ := data["providers"].(map[string]any)
	for _, item := range providers {
		entry, _ := item.(map[string]any)
		si, _ := entry["subscriptionInfo"].(map[string]any)
		if si == nil {
			continue
		}
		total := int64Or(si["Total"], 0)
		if total <= 0 {
			continue
		}
		return map[string]int64{
			"upload":   int64Or(si["Upload"], 0),
			"download": int64Or(si["Download"], 0),
			"total":    total,
			"expire":   int64Or(si["Expire"], 0),
		}
	}
	return nil
}

func (s *appState) quotaPayload() map[string]any {
	s.mu.Lock()
	active := s.activeNameLocked()
	entry := s.meta[active]
	var sourceURL, updatedAt string
	var manual, sub map[string]any
	if entry != nil {
		sourceURL = strOr(entry["source_url"], "")
		updatedAt = strOr(entry["updated_at"], "")
		manual, _ = entry["manual_quota"].(map[string]any)
		sub, _ = entry["subscription"].(map[string]any)
	}
	s.mu.Unlock()

	base := map[string]any{
		"active":     active,
		"source_url": sourceURL,
		"updated_at": updatedAt,
	}
	// 所有分支统一输出 used/total/expire（首页配额条）+ remaining，
	// upload/download 无数据时为 0，字段形状保持一致。
	remaining := func(used, total int64) int64 {
		if total-used < 0 {
			return 0
		}
		return total - used
	}
	if manual != nil && int64Or(manual["total"], 0) > 0 {
		used := int64Or(manual["used"], 0)
		if used < 0 {
			used = 0
		}
		total := int64Or(manual["total"], 0)
		base["available"] = true
		base["from"] = "manual"
		base["upload"] = int64(0)
		base["download"] = int64(0)
		base["used"] = used
		base["total"] = total
		base["remaining"] = remaining(used, total)
		base["expire"] = int64Or(manual["expire"], 0)
		return base
	}
	if sub != nil && int64Or(sub["total"], 0) > 0 {
		up := int64Or(sub["upload"], 0)
		down := int64Or(sub["download"], 0)
		total := int64Or(sub["total"], 0)
		base["available"] = true
		base["from"] = "subscription"
		base["upload"] = up
		base["download"] = down
		base["used"] = up + down
		base["total"] = total
		base["remaining"] = remaining(up+down, total)
		base["expire"] = int64Or(sub["expire"], 0)
		return base
	}
	if prov := s.providerQuota(); prov != nil {
		used := prov["upload"] + prov["download"]
		base["available"] = true
		base["from"] = "provider"
		base["upload"] = prov["upload"]
		base["download"] = prov["download"]
		base["used"] = used
		base["total"] = prov["total"]
		base["remaining"] = remaining(used, prov["total"])
		base["expire"] = prov["expire"]
		return base
	}
	base["available"] = false
	base["from"] = nil
	base["upload"] = int64(0)
	base["download"] = int64(0)
	base["used"] = int64(0)
	base["total"] = int64(0)
	base["remaining"] = int64(0)
	base["expire"] = int64(0)
	return base
}

func (s *appState) refreshQuota(rawName string) (*userInfo, error) {
	name, _, err := s.profilePath(rawName)
	if err != nil {
		return nil, err
	}
	s.mu.Lock()
	entry := s.meta[name]
	url := ""
	if entry != nil {
		url = strOr(entry["source_url"], "")
	}
	s.mu.Unlock()
	if url == "" {
		return nil, errors.New("该配置没有订阅链接")
	}
	req, err := http.NewRequest(http.MethodGet, url, nil)
	if err != nil {
		return nil, fmt.Errorf("获取订阅信息失败: %v", err)
	}
	req.Header.Set("User-Agent", s.profileUA(name))
	resp, err := (&http.Client{Timeout: 20 * time.Second}).Do(req)
	if err != nil {
		return nil, fmt.Errorf("获取订阅信息失败: %v", err)
	}
	defer resp.Body.Close()
	_, _ = io.Copy(io.Discard, io.LimitReader(resp.Body, 64<<10))
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, fmt.Errorf("获取订阅信息失败: HTTP %d", resp.StatusCode)
	}
	info := parseUserInfo(resp.Header.Get("subscription-userinfo"))
	if info == nil {
		return nil, errors.New("订阅响应中没有 subscription-userinfo 流量信息")
	}
	s.mu.Lock()
	if s.meta[name] == nil {
		s.meta[name] = map[string]any{}
	}
	s.meta[name]["subscription"] = userInfoMap(info)
	s.saveMeta()
	s.mu.Unlock()
	return info, nil
}

func (s *appState) handleQuotaRefresh(w http.ResponseWriter) {
	active := s.activeName()
	s.mu.Lock()
	entry := s.meta[active]
	hasURL := false
	if entry != nil {
		hasURL = strOr(entry["source_url"], "") != ""
	}
	s.mu.Unlock()
	if hasURL {
		if _, err := s.refreshQuota(active); err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
		return
	}
	if prov := s.providerQuota(); prov != nil {
		writeJSON(w, 200, map[string]any{"ok": true, "from": "provider"})
		return
	}
	writeErr(w, 400, "当前配置没有订阅链接，无法刷新配额")
}

func (s *appState) handleQuotaManual(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Used   float64 `json:"used"`
		Total  float64 `json:"total"`
		Expire int64   `json:"expire"`
		Clear  bool    `json:"clear"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	active := s.activeName()
	if active == "" {
		writeErr(w, 400, "当前没有启用配置")
		return
	}
	s.mu.Lock()
	if s.meta[active] == nil {
		s.meta[active] = map[string]any{}
	}
	if body.Clear {
		delete(s.meta[active], "manual_quota")
		s.saveMeta()
		s.mu.Unlock()
		writeJSON(w, 200, map[string]any{"ok": true})
		return
	}
	if body.Total <= 0 {
		s.mu.Unlock()
		writeErr(w, 400, "总流量必须大于 0")
		return
	}
	used := int64(body.Used)
	if used < 0 {
		used = 0
	}
	s.meta[active]["manual_quota"] = map[string]any{
		"used":   used,
		"total":  int64(body.Total),
		"expire": body.Expire,
	}
	s.saveMeta()
	s.mu.Unlock()
	writeJSON(w, 200, map[string]any{"ok": true})
}

func (s *appState) handleMihomoProxy(w http.ResponseWriter, r *http.Request) {
	prefix := "/api/mihomo/"
	suffix := strings.TrimPrefix(r.URL.EscapedPath(), prefix)
	target := fmt.Sprintf("http://%s:%d/%s", ctlHost, ctlPort, suffix)
	rawQuery := r.URL.RawQuery
	// 测速地址改写：转发 /proxies/<name>/delay 时统一改用内置
	// http://1.1.1.1/generate_204（不分国内外），自定义地址优先。
	// delay_probe.go 写好后一直没接进转发层，测速全超时就是这个。
	if r.Method == http.MethodGet {
		rawQuery = s.rewriteDelayProbe(suffix, rawQuery)
	}
	if rawQuery != "" {
		target += "?" + rawQuery
	}
	body, _ := io.ReadAll(io.LimitReader(r.Body, (8<<20)+1))
	if len(body) > 8<<20 {
		writeErr(w, 413, "请求体过大")
		return
	}
	// PATCH /configs 的保存分支必须在 isRunning 检查之前：停机时也要能存
	// cfg_overrides / mode（下次启动由 patchConfigWith 注入），只是不重启。
	// The cmfa build tag puts mihomo's controller into embed mode, which
	// rejects PATCH /configs with 405, so these keys are never forwarded.
	if r.Method == http.MethodPatch && strings.Trim(strings.TrimSuffix(suffix, "/"), "/") == "configs" {
		var payload map[string]any
		if json.Unmarshal(body, &payload) == nil && len(payload) > 0 {
			cfgKeys := []string{"allow-lan", "ipv6", "log-level", "mixed-port", "socks-port", "port"}
			_, hasMode := payload["mode"]
			hasCfg := false
			for _, k := range cfgKeys {
				if _, ok := payload[k]; ok {
					hasCfg = true
					break
				}
			}
			if hasCfg || hasMode {
				// 先校验 mode 再落盘，避免一半保存一半报错。
				mode := ""
				modeSet := false
				if hasMode && payload["mode"] != nil {
					raw, ok := payload["mode"].(string)
					if !ok || strings.TrimSpace(raw) == "" {
						writeErr(w, 400, "无效的代理模式")
						return
					}
					mode = strings.ToLower(strings.TrimSpace(raw))
					if mode != "rule" && mode != "global" && mode != "direct" {
						writeErr(w, 400, "无效的代理模式: "+raw)
						return
					}
					modeSet = true
				}
				s.mu.Lock()
				if s.profileState == nil {
					s.profileState = map[string]any{}
				}
				if hasCfg {
					ov, _ := s.profileState["cfg_overrides"].(map[string]any)
					if ov == nil {
						ov = map[string]any{}
					}
					for _, k := range cfgKeys {
						if v, ok := payload[k]; ok {
							if v == nil {
								// null = 删存档键，恢复跟随配置文件
								delete(ov, k)
							} else {
								ov[k] = v
							}
						}
					}
					s.profileState["cfg_overrides"] = ov
				}
				if hasMode {
					if modeSet {
						s.profileState["mode"] = mode
					} else {
						delete(s.profileState, "mode")
					}
				}
				s.saveState()
				s.mu.Unlock()
				// 模式/参数变更后 overview 缓存失效，下轮轮询读新值
				s.invalidateOvCache()
				if modeSet {
					s.appendLog("info", "proxy mode changed to "+mode)
				}
				if hasCfg {
					// 运行中重启内核使参数生效；停机只存档，不重启。
					// mode 不走这里：前端切模式时自行重启，存完直接 204，
					// 不转发内核（embed 模式会 405，且与存档不一致）。
					s.triggerRestart()
				}
				w.WriteHeader(http.StatusNoContent)
				return
			}
		}
	}
	if !s.isRunning() {
		writeErr(w, 503, "内核未运行")
		return
	}
	if r.Method == http.MethodGet && ctlDown() {
		writeErr(w, 503, "内核控制接口响应超时，请稍后重试")
		return
	}
	req, err := http.NewRequest(r.Method, target, bytes.NewReader(body))
	if err != nil {
		writeErr(w, 502, "内核接口请求失败: "+err.Error())
		return
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	if ct := r.Header.Get("Content-Type"); ct != "" {
		req.Header.Set("Content-Type", ct)
	}
	// 内核控制接口卡顿时别让 /proxies 全量请求长时间占住连接。
	proxyList := r.Method == http.MethodGet && strings.Trim(strings.TrimSuffix(suffix, "/"), "/") == "proxies"
	timeout := 25 * time.Second
	if proxyList {
		timeout = 8 * time.Second
	}
	resp, err := (&http.Client{Timeout: timeout}).Do(req)
	if err != nil {
		if proxyList {
			markCtlDown()
		}
		writeErr(w, 502, "内核接口请求失败: "+err.Error())
		return
	}
	defer resp.Body.Close()
	if proxyList {
		if resp.StatusCode >= 200 && resp.StatusCode < 300 {
			markCtlUp()
		} else {
			markCtlDown()
		}
	}
	if resp.StatusCode >= 200 && resp.StatusCode < 300 &&
		(r.Method == http.MethodPut || r.Method == http.MethodPost) &&
		strings.HasPrefix(suffix, "proxies/") {
		s.invalidateProxyGroupsCache()
	}
	if ct := resp.Header.Get("Content-Type"); ct != "" {
		w.Header().Set("Content-Type", ct)
	}
	w.WriteHeader(resp.StatusCode)
	_, _ = io.Copy(w, io.LimitReader(resp.Body, 32<<20))
}
