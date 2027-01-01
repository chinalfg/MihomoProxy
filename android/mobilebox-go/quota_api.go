package mobilebox

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"strings"
	"time"
)

// ---------------------------------------------------------------- 主订阅条目
//
// 配置表单删了订阅区：订阅直接在代理集合（proxy-providers）里加条目，
// 条目就是权威来源。主订阅条目规则：优先名为「订阅链接」的 http
// provider，否则第一个 http provider（按条目顺序）。保存该区后
// profile 的 source_url 跟随主条目 url（更新订阅/配额/自动更新都用
// 它），并抓 subscription-userinfo 存配额供订阅卡片显示；抓不到
// notes 明示，不拦截保存。provider 的 header User-Agent 随抓取带上，
// interval 由内核按条目自动更新，后端不另设。

type mainProvider struct {
	Name      string
	URL       string
	UserAgent string
}

// providerUserAgent reads header.User-Agent from a provider entry.
// Mihomo writes header values as lists, but a plain string is accepted
// too; the header key match is case-insensitive.
func providerUserAgent(entry *orderedMap) string {
	header, ok := toOrdered(entry.vals["header"])
	if !ok {
		return ""
	}
	for _, k := range header.keys {
		if !strings.EqualFold(k, "User-Agent") {
			continue
		}
		switch v := header.vals[k].(type) {
		case string:
			return strings.TrimSpace(v)
		case []any:
			for _, item := range v {
				if s := strings.TrimSpace(strValue(item)); s != "" {
					return s
				}
			}
		}
		return ""
	}
	return ""
}

// mainHTTPProvider picks the main subscription entry from a sections
// view: the http provider named 「订阅链接」 if it qualifies, else the
// first http provider with a non-empty url, in entry order.
func mainHTTPProvider(sections *orderedMap) (mainProvider, bool) {
	providers, ok := toOrdered(sections.vals["proxy-providers"])
	if !ok {
		return mainProvider{}, false
	}
	var first mainProvider
	foundFirst := false
	for _, name := range providers.keys {
		entry, ok := toOrdered(providers.vals[name])
		if !ok {
			continue
		}
		if !strings.EqualFold(strings.TrimSpace(strValue(entry.vals["type"])), "http") {
			continue
		}
		rawURL := strings.TrimSpace(strValue(entry.vals["url"]))
		if rawURL == "" {
			continue
		}
		candidate := mainProvider{Name: name, URL: rawURL, UserAgent: providerUserAgent(entry)}
		if name == syncedProviderName {
			return candidate, true
		}
		if !foundFirst {
			first, foundFirst = candidate, true
		}
	}
	return first, foundFirst
}

// mainProviderForProfile reads the profile file and picks its main
// subscription entry. Used for the provider UA on quota/subscription
// fetches; a missing/unparseable file simply yields no provider.
func (s *appState) mainProviderForProfile(name string) (mainProvider, bool) {
	_, path, err := s.profilePath(name)
	if err != nil {
		return mainProvider{}, false
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		return mainProvider{}, false
	}
	_, root, err := parseProfileDoc(raw)
	if err != nil {
		return mainProvider{}, false
	}
	return mainHTTPProvider(extractAllSections(root))
}

// derivedSource is the subscription URL a profile refresh/quota/card
// should use right now. The proxy-providers main http entry in the
// current profile file is authoritative; meta source_url is only a
// fallback for profiles with no http provider entry (imported by link
// before the entry existed, or the entry was removed). Meta can lag
// behind the entry (entry added/edited outside a structure save, old
// meta from before followMainProvider existed): trusting meta alone
// made single-card refresh disabled/failing while the entry visibly
// had a URL, and refresh-all silently skipped the profile.
type derivedSource struct {
	URL          string
	ProviderName string
	UserAgent    string
	FromProvider bool
}

func (s *appState) derivedSourceURL(name string) derivedSource {
	if main, ok := s.mainProviderForProfile(name); ok && main.URL != "" {
		return derivedSource{
			URL: main.URL, ProviderName: main.Name,
			UserAgent: main.UserAgent, FromProvider: true,
		}
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if entry := s.meta[name]; entry != nil {
		return derivedSource{URL: strOr(entry["source_url"], "")}
	}
	return derivedSource{}
}

// syncDerivedSourceURL writes a provider-derived URL back to meta so
// every meta reader (auto-update gate, quota, old clients) converges
// on the entry. A changed URL invalidates stored quota from the old
// source, same as followMainProvider. No-op for meta fallback.
func (s *appState) syncDerivedSourceURL(name string, d derivedSource) {
	if !d.FromProvider || d.URL == "" {
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.meta[name] == nil {
		s.meta[name] = map[string]any{}
	}
	if strOr(s.meta[name]["source_url"], "") == d.URL {
		return
	}
	s.meta[name]["source_url"] = d.URL
	delete(s.meta[name], "subscription")
	s.saveMeta()
}

// fetchSubscriptionUserInfo GETs the subscription url and parses the
// subscription-userinfo header. The body is discarded (only the header
// matters); a missing header is an explicit error, not empty quota.
func fetchSubscriptionUserInfo(rawURL, ua string) (*userInfo, error) {
	if err := validateSubscriptionURL(rawURL); err != nil {
		return nil, err
	}
	req, err := http.NewRequest(http.MethodGet, rawURL, nil)
	if err != nil {
		return nil, fmt.Errorf("获取订阅信息失败: %v", err)
	}
	if strings.TrimSpace(ua) == "" {
		ua = defaultSubUA
	}
	req.Header.Set("User-Agent", ua)
	resp, err := directHTTPClient(20 * time.Second).Do(req)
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
	return info, nil
}

func (s *appState) fetchQuota(rawURL, ua string) (*userInfo, error) {
	if s.quotaFetch != nil {
		return s.quotaFetch(rawURL, ua)
	}
	return fetchSubscriptionUserInfo(rawURL, ua)
}

// providerFollowResult is what a provider-section save reports back:
// notes for the UI, whether quota is now stored, which entry is the
// main subscription and the source_url the profile now follows.
type providerFollowResult struct {
	Notes        []string
	HasQuota     bool
	ProviderName string
	SourceURL    string
}

// followMainProvider makes the profile meta follow the main provider
// after a proxy-providers save (structure form or raw YAML paste):
// source_url syncs to the main entry's url and quota is fetched when
// the main entry is new/changed, when the profile adopts a different
// url, or when no quota is stored yet — so re-saving the section
// retries a previously failed fetch, while interval/filter-only saves
// with quota already stored do not refetch. No http provider clears
// source_url and stored quota. Fetch failure only adds a note; the
// save itself has already landed. Caller holds profileMu.
func (s *appState) followMainProvider(name string, oldSections, newSections *orderedMap, sectionSubmitted bool) providerFollowResult {
	oldMain, oldOK := mainHTTPProvider(oldSections)
	newMain, newOK := mainHTTPProvider(newSections)

	s.mu.Lock()
	metaURL, hasQuota := "", false
	if entry := s.meta[name]; entry != nil {
		metaURL = strOr(entry["source_url"], "")
		if sub, _ := entry["subscription"].(map[string]any); sub != nil &&
			(int64Or(sub["total"], 0) > 0 || int64Or(sub["expire"], 0) > 0) {
			hasQuota = true
		}
	}
	s.mu.Unlock()

	if !newOK {
		if metaURL == "" && !hasQuota {
			return providerFollowResult{}
		}
		s.mu.Lock()
		if s.meta[name] == nil {
			s.meta[name] = map[string]any{}
		}
		s.meta[name]["source_url"] = ""
		delete(s.meta[name], "subscription")
		s.saveMeta()
		s.mu.Unlock()
		return providerFollowResult{Notes: []string{
			"代理集合里没有 http 订阅条目，订阅链接与配额已清空（更新订阅/卡片配额不再可用）",
		}}
	}

	result := providerFollowResult{ProviderName: newMain.Name, SourceURL: newMain.URL, HasQuota: hasQuota}
	metaChanged := metaURL != newMain.URL
	if metaChanged {
		s.mu.Lock()
		if s.meta[name] == nil {
			s.meta[name] = map[string]any{}
		}
		s.meta[name]["source_url"] = newMain.URL
		// 换了订阅来源，旧配额作废，等下面抓新的。
		delete(s.meta[name], "subscription")
		s.saveMeta()
		s.mu.Unlock()
		result.HasQuota = false
		hasQuota = false
		result.Notes = append(result.Notes,
			"订阅链接已跟随代理集合「"+newMain.Name+"」，更新订阅与配额以该条目为准")
	}

	mainChanged := !oldOK || oldMain.URL != newMain.URL || oldMain.UserAgent != newMain.UserAgent
	if !mainChanged && !metaChanged && !(sectionSubmitted && !hasQuota) {
		return result
	}
	ua := newMain.UserAgent
	if ua == "" {
		ua = s.profileUA(name)
	}
	info, err := s.fetchQuota(newMain.URL, ua)
	if err != nil {
		result.Notes = append(result.Notes,
			"配额获取失败："+err.Error()+"（条目已保存，订阅卡片暂无法显示已用/到期）")
		return result
	}
	s.mu.Lock()
	if s.meta[name] == nil {
		s.meta[name] = map[string]any{}
	}
	s.meta[name]["subscription"] = userInfoMap(info)
	s.saveMeta()
	s.mu.Unlock()
	result.HasQuota = true
	result.Notes = append(result.Notes,
		"配额已更新（代理集合「"+newMain.Name+"」），订阅卡片可显示已用/总量/到期")
	return result
}

// providerQuota 是配额兜底（内核 provider 的 subscriptionInfo）：
// 30 秒进程缓存 + 单飞（pqMu 持有抓取，并发调用等同一份结果），
// 不再每回 /api/quota 都打内核 /providers/proxies 全量。启停/重启/
// 切模式经 invalidateOvCache 失效；抓不到回旧缓存（可能为 nil）。
func (s *appState) providerQuota() map[string]int64 {
	s.pqMu.Lock()
	defer s.pqMu.Unlock()
	if s.pqCache != nil && time.Since(s.pqAt) < 30*time.Second {
		out := make(map[string]int64, len(s.pqCache))
		for k, v := range s.pqCache {
			out[k] = v
		}
		return out
	}
	fresh := s.providerQuotaUncached()
	if fresh == nil {
		return s.pqCache
	}
	s.pqCache = fresh
	s.pqAt = time.Now()
	out := make(map[string]int64, len(fresh))
	for k, v := range fresh {
		out[k] = v
	}
	return out
}

func (s *appState) providerQuotaUncached() map[string]int64 {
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
		if total <= 0 && int64Or(si["Expire"], 0) <= 0 {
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
	// 与卡片/更新同口径派生显示（主条目优先），meta 滞后不回空。
	if derived := s.derivedSourceURL(active); derived.URL != "" {
		sourceURL = derived.URL
	}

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
	if sub != nil && (int64Or(sub["total"], 0) > 0 || int64Or(sub["expire"], 0) > 0) {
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
	// 与更新订阅同口径：主 http 条目优先，meta 兜底并同步回 meta。
	derived := s.derivedSourceURL(name)
	url := derived.URL
	if url == "" {
		return nil, errors.New("该配置没有订阅链接（在代理集合里加 http 条目并保存后自动跟随）")
	}
	s.syncDerivedSourceURL(name, derived)
	// UA 以主订阅条目的 header User-Agent 为准，没填才用 profile 的。
	ua := s.profileUA(name)
	if derived.UserAgent != "" {
		ua = derived.UserAgent
	}
	info, err := s.fetchQuota(url, ua)
	if err != nil {
		return nil, err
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
	if s.derivedSourceURL(active).URL != "" {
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
	writeErr(w, 400, "当前配置没有订阅链接，无法刷新配额（在代理集合里加 http 条目并保存后自动跟随）")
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
				// 先校验参数值再落盘：坏端口/类型存进去要等重启
				// 内核才爆，且存档会一直盖住配置里的好值。
				for _, k := range cfgKeys {
					v, ok := payload[k]
					if !ok || v == nil {
						continue
					}
					switch k {
					case "allow-lan", "ipv6":
						if _, isBool := v.(bool); !isBool {
							writeErr(w, 400, "「"+k+"」必须是布尔值")
							return
						}
					case "log-level":
						lv, isStr := v.(string)
						switch strings.ToLower(strings.TrimSpace(lv)) {
						case "silent", "error", "warning", "info", "debug":
							if isStr {
								payload[k] = strings.ToLower(strings.TrimSpace(lv))
							}
						default:
							writeErr(w, 400, "无效的 log-level: "+fmt.Sprint(v))
							return
						}
					default: // 端口类
						port, isNum := v.(float64)
						if !isNum || port != float64(int64(port)) || port < 0 || port > 65535 {
							writeErr(w, 400, "「"+k+"」端口不合法（0-65535）: "+fmt.Sprint(v))
							return
						}
						payload[k] = int64(port)
					}
				}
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
				if modeSet && s.isRunning() {
					s.appendLog("info", "proxy mode changed to "+mode)
					// 同步热转发+回读校验；失败真重启兜底，仍失败
					// 明示报错让前端回滚，不再假成功。
					if err := s.ctlPatchMode(mode); err != nil {
						s.appendLog("warn", "[app] 模式热切换失败，重启内核兜底: "+err.Error())
						if _, rerr := s.triggerRestartAndWait(45 * time.Second); rerr != nil {
							writeErr(w, 502, "模式切换未生效："+rerr.Error())
							return
						}
					}
				}
				if hasCfg && s.isRunning() {
					if _, rerr := s.triggerRestartAndWait(45 * time.Second); rerr != nil {
						writeErr(w, 502, "参数已保存但内核重启未生效："+rerr.Error())
						return
					}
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
