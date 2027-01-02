package mobilebox

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"sort"
	"strings"
	"time"

	"gopkg.in/yaml.v3"
)

// defaultSubUA is sent when a profile has no custom user_agent.
const defaultSubUA = "mihomo/1.19"

// minUpdateIntervalMin floors per-profile auto-update intervals so a
// mis-typed small value cannot hammer the subscription server.
const minUpdateIntervalMin = 15

func clampUpdateIntervalMin(v int) int {
	if v <= 0 {
		return 0
	}
	if v < minUpdateIntervalMin {
		return minUpdateIntervalMin
	}
	return v
}

func validateUserAgent(ua string) error {
	if len(ua) > 256 {
		return errors.New("User-Agent 太长（最多 256 字符）")
	}
	for _, c := range ua {
		if c < 0x20 || c == 0x7f {
			return errors.New("User-Agent 含非法字符")
		}
	}
	return nil
}

// profileUA returns the profile's custom UA or the default.
func (s *appState) profileUA(name string) string {
	s.mu.Lock()
	defer s.mu.Unlock()
	if entry := s.meta[name]; entry != nil {
		if ua := strings.TrimSpace(strOr(entry["user_agent"], "")); ua != "" {
			return ua
		}
	}
	return defaultSubUA
}

// validateSubscriptionURL rejects anything that is not a complete
// http/https link, so a typo'd scheme or bare host is refused at save
// time instead of silently syncing an unusable provider entry.
func validateSubscriptionURL(raw string) error {
	u, err := url.Parse(raw)
	if err != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" {
		return errors.New("订阅链接仅支持 http/https 完整链接，请检查链接")
	}
	return nil
}

// directHTTPClient 锁死本地直连：显式禁用环境变量代理，
// 没挂代理时拉订阅/配额/导入不被 HTTP_PROXY 带偏。
func directHTTPClient(timeout time.Duration) *http.Client {
	return &http.Client{Timeout: timeout, Transport: &http.Transport{Proxy: nil}}
}

func (s *appState) fetchWithInfo(rawURL, ua string) (string, *userInfo, error) {
	if err := validateSubscriptionURL(rawURL); err != nil {
		return "", nil, err
	}
	req, err := http.NewRequest(http.MethodGet, rawURL, nil)
	if err != nil {
		return "", nil, fmt.Errorf("下载订阅失败: %v", err)
	}
	if strings.TrimSpace(ua) == "" {
		ua = defaultSubUA
	}
	req.Header.Set("User-Agent", ua)
	resp, err := directHTTPClient(45 * time.Second).Do(req)
	if err != nil {
		// 直连慢/超时自动重试一次（冷启动常见），仍直连不擅自走代理
		req2, _ := http.NewRequest(http.MethodGet, rawURL, nil)
		req2.Header.Set("User-Agent", ua)
		resp, err = directHTTPClient(45 * time.Second).Do(req2)
	}
	if err != nil {
		return "", nil, fmt.Errorf("下载订阅失败（本地直连超时，已重试一次）: %v；可先挂代理再点更新重试，或换优选入口域名", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return "", nil, fmt.Errorf("下载订阅失败: HTTP %d", resp.StatusCode)
	}
	body, err := io.ReadAll(io.LimitReader(resp.Body, (8<<20)+1))
	if err != nil {
		return "", nil, fmt.Errorf("下载订阅失败: %v", err)
	}
	if len(body) > 8<<20 {
		return "", nil, errors.New("订阅内容超过 8MB，已拒绝导入")
	}
	return string(body), parseUserInfo(resp.Header.Get("subscription-userinfo")), nil
}

func userInfoMap(u *userInfo) map[string]any {
	return map[string]any{"upload": u.Upload, "download": u.Download, "total": u.Total, "expire": u.Expire}
}

func (s *appState) handleImport(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Name              string `json:"name"`
		URL               string `json:"url"`
		Content           string `json:"content"`
		UserAgent         string `json:"user_agent"`
		UpdateIntervalMin int    `json:"update_interval_min"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 16<<20)).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	body.URL = strings.TrimSpace(body.URL)
	body.UserAgent = strings.TrimSpace(body.UserAgent)
	if err := validateUserAgent(body.UserAgent); err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	if body.URL != "" && strings.TrimSpace(body.Content) != "" {
		// 链接与内容都填时以前静默丢内容只用链接，用户以为粘贴
		// 的 YAML 导入了。明示二选一。
		writeErr(w, 400, "订阅链接和 YAML 内容只能填一个")
		return
	}
	content := body.Content
	var info *userInfo
	if body.URL != "" {
		fetched, gotInfo, err := s.fetchWithInfo(body.URL, body.UserAgent)
		if err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		content, info = fetched, gotInfo
	}
	if content == "" {
		writeErr(w, 400, "请提供订阅链接或 YAML 内容")
		return
	}
	name, notes, err := s.addProfile(body.Name, content, body.URL, info, body.UserAgent, body.UpdateIntervalMin)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	if notes == nil {
		notes = []string{}
	}
	writeJSON(w, 200, map[string]any{"ok": true, "name": name, "has_quota": info != nil, "notes": notes})
}

func (s *appState) addProfile(rawName, content, rawURL string, info *userInfo, ua string, updateIntervalMin int) (string, []string, error) {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	if strings.TrimSpace(rawName) == "" {
		rawName = "订阅-" + time.Now().Format("0102-1504")
	}
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return "", nil, err
	}
	content = normalizeSubscription(content)
	if err := validateYAML(content); err != nil {
		return "", nil, err
	}
	if _, err := os.Stat(path); err == nil {
		// 同名加时间后缀；后缀也撞（同秒连导）继续加序号，
		// 绝不覆盖已有配置原文/meta。
		base := name + "-" + time.Now().Format("150405")
		for i := 1; ; i++ {
			candidate := base
			if i > 1 {
				candidate = fmt.Sprintf("%s-%d", base, i)
			}
			name, path, err = s.profilePath(candidate)
			if err != nil {
				return "", nil, err
			}
			if _, err := os.Stat(path); os.IsNotExist(err) {
				break
			}
		}
	}
	// 全新配置不继承同名残留的本地修改层/撤销备份。
	_ = os.Remove(s.structureLayerPath(name))
	_ = os.Remove(s.structureBakPath(name))
	// 自定义 Host 启用中：新订阅原文直接带上 Host 再落盘。
	incoming := s.prepareHostIncoming(name, content, false)
	content = incoming.content
	// 带订阅链接导入：同步成代理集合「订阅链接」再落盘，组里能选到。
	notes := []string{}
	var syncOldSections, syncNewSections *orderedMap
	if rawURL = strings.TrimSpace(rawURL); rawURL != "" {
		synced, syncNotes, oldSections, newSections, syncErr := syncSyncedProviderContent(content, rawURL)
		if syncErr != nil {
			notes = append(notes, "订阅链接同步到代理集合失败："+syncErr.Error())
		} else {
			content, notes = synced, append(notes, syncNotes...)
			syncOldSections, syncNewSections = oldSections, newSections
		}
	}
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		return "", nil, err
	}
	if syncOldSections != nil {
		if err := s.recordLayerAfterSave(name, syncOldSections, syncNewSections); err != nil {
			notes = append(notes, "本地修改层记录失败，下次更新订阅可能覆盖同步条目: "+err.Error())
		}
	}
	if incoming.store {
		s.storeHostBackup(name, incoming.backup, incoming.hasBackup)
	}
	s.mu.Lock()
	entry := map[string]any{"source_url": rawURL, "updated_at": time.Now().Format(timeFmt)}
	if ua = strings.TrimSpace(ua); ua != "" {
		entry["user_agent"] = ua
	}
	if iv := clampUpdateIntervalMin(updateIntervalMin); iv > 0 {
		entry["update_interval_min"] = iv
	}
	if info != nil {
		entry["subscription"] = userInfoMap(info)
	}
	s.meta[name] = entry
	s.saveMeta()
	needActivate := s.activeNameLocked() == ""
	s.mu.Unlock()
	if needActivate {
		// compose 可能跑脚本数秒，不能持 s.mu 堵住所有接口
		if raw, err := os.ReadFile(path); err == nil {
			merged, warnings := composeConfig(name, raw)
			_ = os.WriteFile(s.activePath, merged, 0o600)
			s.mu.Lock()
			if s.activeNameLocked() == "" {
				s.profileState["active"] = name
				s.saveState()
			}
			s.mu.Unlock()
			for _, wmsg := range warnings {
				s.appendLog("warning", wmsg)
			}
		}
	}
	return name, notes, nil
}

func (s *appState) handleProfile(w http.ResponseWriter, r *http.Request) {
	rest := strings.TrimPrefix(r.URL.Path, "/api/profiles/")
	parts := strings.SplitN(rest, "/", 2)
	name := parts[0]
	action := ""
	if len(parts) == 2 {
		action = parts[1]
	}
	switch {
	case action == "" && r.Method == http.MethodDelete:
		if err := s.removeProfile(name); err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	case action == "" && r.Method == http.MethodPatch:
		var body profilePatch
		if err := json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		out, err := s.updateProfile(name, body)
		if err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		writeJSON(w, 200, out)
	case action == "activate" && r.Method == http.MethodPost:
		restarted, warnings, err := s.activateProfile(name)
		if err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		if warnings == nil {
			warnings = []string{}
		}
		writeJSON(w, 200, map[string]any{
			"ok": true, "active": s.activeName(),
			"restarted": restarted, "warnings": warnings,
		})
	case action == "quota/refresh" && r.Method == http.MethodPost:
		info, err := s.refreshQuota(name)
		if err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{
			"ok": true, "quota_used": info.Upload + info.Download,
			"quota_total": info.Total, "quota_expire": info.Expire,
		})
	case action == "refresh" && r.Method == http.MethodPost:
		restarted, warnings, err := s.refreshProfileInternal(name)
		if err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		if warnings == nil {
			warnings = []string{}
		}
		normName, _, _ := s.profilePath(name)
		writeJSON(w, 200, map[string]any{
			"ok": true, "restarted": restarted, "warnings": warnings,
			"active": s.activeName() == normName, "kernel_running": s.isRunning(),
		})
	case action == "structure" && r.Method == http.MethodGet:
		s.handleStructureGet(w, name)
	case action == "structure" && r.Method == http.MethodPut:
		s.handleStructurePut(w, r, name)
	case action == "structure/undo" && r.Method == http.MethodPost:
		s.handleStructureUndo(w, name)
	case action == "raw" && r.Method == http.MethodGet:
		s.handleRawGet(w, name)
	case action == "raw" && r.Method == http.MethodPut:
		s.handleRawPut(w, r, name)
	default:
		writeErr(w, 404, "Not Found")
	}
}

// profilePatch is the PATCH /api/profiles/{name} body. Pointer fields
// distinguish "not sent" from "set to empty/zero" (clear UA, disable
// auto-update).
type profilePatch struct {
	Name              *string `json:"name"`
	SourceURL         *string `json:"source_url"`
	UserAgent         *string `json:"user_agent"`
	UpdateIntervalMin *int    `json:"update_interval_min"`
}

// updateProfile renames a profile and/or updates its subscription URL,
// custom UA and auto-update interval. Renaming carries over metadata,
// per-profile resources, the local edit layer and the active selection.
func (s *appState) updateProfile(rawName string, patch profilePatch) (map[string]any, error) {
	newNamePtr, urlPtr := patch.Name, patch.SourceURL
	if patch.UserAgent != nil {
		if err := validateUserAgent(strings.TrimSpace(*patch.UserAgent)); err != nil {
			return nil, err
		}
	}
	// 链接先校验再动任何状态（改名/meta/同步条目）：非 http/https
	// 直接报错，不存一个刷新和 provider 都用不了的链接。
	if patch.SourceURL != nil {
		if u := strings.TrimSpace(*patch.SourceURL); u != "" {
			if err := validateSubscriptionURL(u); err != nil {
				return nil, err
			}
		}
	}
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return nil, err
	}
	if _, err := os.Stat(path); err != nil {
		return nil, errors.New("配置不存在")
	}
	finalName := name
	renamed := false
	if newNamePtr != nil {
		candidate := strings.TrimSpace(*newNamePtr)
		if candidate == "" {
			return nil, errors.New("配置名称不能为空")
		}
		target, targetPath, err := s.profilePath(candidate)
		if err != nil {
			return nil, err
		}
		if target != name {
			if _, err := os.Stat(targetPath); err == nil {
				return nil, errors.New("已存在同名配置")
			}
			if err := os.Rename(path, targetPath); err != nil {
				return nil, fmt.Errorf("重命名失败: %v", err)
			}
			s.mu.Lock()
			entry := s.meta[name]
			if entry == nil {
				entry = map[string]any{}
			}
			s.meta[target] = entry
			delete(s.meta, name)
			// 自定义 Host 原文备份跟着订阅改名走。
			if backups := s.hostBackupMapLocked(); backups != nil {
				if b, ok := backups[name]; ok {
					backups[target] = b
					delete(backups, name)
					s.setHostBackupMapLocked(backups)
					s.saveState()
				}
			}
			wasActive := s.activeNameLocked() == name
			if wasActive {
				s.profileState["active"] = target
				s.saveState()
			}
			s.saveMeta()
			s.mu.Unlock()
			renameProfileResources(name, target)
			// 本地修改层与 structure 撤销备份跟着改名走。
			_ = os.Rename(s.structureLayerPath(name), s.structureLayerPath(target))
			_ = os.Rename(s.structureBakPath(name), s.structureBakPath(target))
			finalName = target
			renamed = wasActive
		}
	}
	notes := []string{}
	syncRestarted := false
	if urlPtr != nil {
		url := strings.TrimSpace(*urlPtr)
		s.mu.Lock()
		prev := ""
		if entry := s.meta[finalName]; entry != nil {
			prev, _ = entry["source_url"].(string)
		}
		s.mu.Unlock()
		// 填了链接就同步进代理集合（同链接重存也自愈补条目/组 use）；
		// 清空链接删同步条目。同步失败则整次保存报错、meta 不动，
		// 免得链接存了但代理集合里没有（白填）。
		if url != "" || prev != "" {
			_, finalPath, err := s.profilePath(finalName)
			if err != nil {
				return nil, err
			}
			syncNotes, restarted, err := s.applySyncedProviderToProfile(finalName, finalPath, url)
			if err != nil {
				return nil, err
			}
			notes = append(notes, syncNotes...)
			syncRestarted = restarted
		}
		s.mu.Lock()
		entry := s.meta[finalName]
		if entry == nil {
			entry = map[string]any{}
			s.meta[finalName] = entry
		}
		if url != prev {
			entry["source_url"] = url
			// A new URL means a new subscription source; drop stale quota headers.
			delete(entry, "subscription")
		}
		s.saveMeta()
		s.mu.Unlock()
	}
	if patch.UserAgent != nil || patch.UpdateIntervalMin != nil {
		s.mu.Lock()
		entry := s.meta[finalName]
		if entry == nil {
			entry = map[string]any{}
			s.meta[finalName] = entry
		}
		if patch.UserAgent != nil {
			if ua := strings.TrimSpace(*patch.UserAgent); ua == "" {
				delete(entry, "user_agent")
			} else {
				entry["user_agent"] = ua
			}
		}
		if patch.UpdateIntervalMin != nil {
			if iv := clampUpdateIntervalMin(*patch.UpdateIntervalMin); iv == 0 {
				delete(entry, "update_interval_min")
			} else {
				entry["update_interval_min"] = iv
			}
		}
		s.saveMeta()
		s.mu.Unlock()
	}
	// 表单订阅区保存/改链接后自动抓配额：以前只删旧配额不抓新的，
	// 卡片永远「未获取到配额」。抓不到把原因写进 notes 明示。
	hasQuota := false
	if urlPtr != nil && strings.TrimSpace(*urlPtr) != "" {
		if info, qerr := s.refreshQuota(finalName); qerr != nil {
			notes = append(notes, "配额获取失败："+qerr.Error())
		} else {
			hasQuota = true
			notes = append(notes, "配额已更新，订阅卡片可显示已用/总量/到期")
			_ = info
		}
	}
	active := s.activeName() == finalName
	restarted := syncRestarted
	if active && renamed {
		recomposed, _ := s.recomposeActive(finalName)
		restarted = restarted || recomposed
	}
	s.mu.Lock()
	entry := s.meta[finalName]
	ua, interval, sourceURL := "", 0, ""
	if entry != nil {
		ua = strOr(entry["user_agent"], "")
		interval = int(int64Or(entry["update_interval_min"], 0))
		sourceURL = strOr(entry["source_url"], "")
	}
	s.mu.Unlock()
	return map[string]any{
		"ok": true, "name": finalName, "active": active, "restarted": restarted,
		"user_agent": ua, "update_interval_min": interval,
		"source_url": sourceURL, "notes": notes, "has_quota": hasQuota,
	}, nil
}

func (s *appState) removeProfile(rawName string) error {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return err
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.activeNameLocked() == name {
		return errors.New("不能删除正在使用的配置")
	}
	if _, err := os.Stat(path); err != nil {
		return errors.New("配置不存在")
	}
	if err := os.Remove(path); err != nil && !os.IsNotExist(err) {
		return err
	}
	delete(s.meta, name)
	if backups := s.hostBackupMapLocked(); backups != nil {
		if _, ok := backups[name]; ok {
			delete(backups, name)
			s.setHostBackupMapLocked(backups)
			s.saveState()
		}
	}
	forgetProfileResources(name)
	_ = os.Remove(s.structureLayerPath(name))
	_ = os.Remove(s.structureBakPath(name))
	s.saveMeta()
	return nil
}

func (s *appState) activateProfile(rawName string) (bool, []string, error) {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return false, nil, err
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		return false, nil, errors.New("配置不存在")
	}
	if err := validateYAML(string(raw)); err != nil {
		return false, nil, err
	}
	merged, warnings := composeConfig(name, raw)
	if err := os.WriteFile(s.activePath, merged, 0o600); err != nil {
		return false, nil, err
	}
	s.mu.Lock()
	s.profileState["active"] = name
	s.saveState()
	s.mu.Unlock()
	for _, wmsg := range warnings {
		s.appendLog("warning", wmsg)
	}
	// 内核运行中：等重启完成才回报，失败明示不假装切好。
	restarted, rerr := s.triggerRestartAndWait(45 * time.Second)
	if rerr != nil {
		return restarted, warnings, rerr
	}
	return restarted, warnings, nil
}

// isProviderSkeleton 判断骨架配置：组靠 include-all(-providers) 或
// use 主条目收 provider 节点，且原文没有真节点（只有 dns/direct/
// reject 占位）。这类配置更新不能拿节点订阅覆盖原文；旧式整份订阅
// 配置（原文带真节点）走原三方合并。
func (s *appState) isProviderSkeleton(path, providerName string) bool {
	raw, err := os.ReadFile(path)
	if err != nil {
		return false
	}
	_, root, err := parseProfileDoc(raw)
	if err != nil {
		return false
	}
	sections := extractAllSections(root)
	if proxies, ok := sections.vals["proxies"].([]any); ok {
		for _, p := range proxies {
			pm, ok := toOrdered(p)
			if !ok {
				continue
			}
			switch strings.ToLower(strValue(pm.vals["type"])) {
			case "dns", "direct", "reject", "reject-drop", "pass", "":
			default:
				return false // 原文带真节点：整份订阅配置
			}
		}
	}
	groups, _ := sections.vals["proxy-groups"].([]any)
	for _, g := range groups {
		gm, ok := toOrdered(g)
		if !ok {
			continue
		}
		// 与 structure 空组校验同口径：include-all-proxies 组同样
		// 靠骨架收节点，节点订阅覆盖原文一样会把组打空。
		if boolValue(gm.vals["include-all"]) || boolValue(gm.vals["include-all-providers"]) ||
			boolValue(gm.vals["include-all-proxies"]) {
			return true
		}
		if use, ok := gm.vals["use"].([]any); ok {
			for _, u := range use {
				if strValue(u) == providerName {
					return true
				}
			}
		}
	}
	return false
}

// incomingLacksProviders 拉回内容没有 proxy-providers 段：它是节点
// 订阅不是整份配置，覆盖原文必丢条目，一律走保留原文路径。
func incomingLacksProviders(content string) bool {
	_, root, err := parseProfileDoc([]byte(content))
	if err != nil {
		return false
	}
	sections := extractAllSections(root)
	providers, ok := toOrdered(sections.vals["proxy-providers"])
	return !ok || len(providers.keys) == 0
}

func (s *appState) refreshProfile(rawName string) error {
	_, _, err := s.refreshProfileInternal(rawName)
	return err
}

// refreshProfileInternal fetches the subscription with the profile's UA,
// re-stamps the custom Host, replays the local edit layer on top, and
// recomposes/restarts when the profile is active. Warnings (replay
// result, compose problems) go back to the caller, not only the log.
// The URL comes from the current file's main http provider entry
// first (meta source_url fallback, synced back when derived), and the
// fetch itself is always direct (directHTTPClient, no env proxy, no
// kernel proxy group): updating must work with no proxy running.
func (s *appState) refreshProfileInternal(rawName string) (bool, []string, error) {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return false, nil, err
	}
	derived := s.derivedSourceURL(name)
	url := derived.URL
	if url == "" {
		return false, nil, errors.New("该配置没有订阅链接（在代理集合里加 http 条目并保存后自动跟随）")
	}
	s.syncDerivedSourceURL(name, derived)
	// UA 以主订阅条目的 header User-Agent 为准，没填才用 profile 的。
	ua := s.profileUA(name)
	if derived.UserAgent != "" {
		ua = derived.UserAgent
	}
	content, info, err := s.fetchWithInfo(url, ua)
	if err != nil {
		return false, nil, err
	}
	content = normalizeSubscription(content)
	if err := validateYAML(content); err != nil {
		return false, nil, err
	}
	if derived.FromProvider && s.isProviderSkeleton(path, derived.ProviderName) && incomingLacksProviders(content) {
		// 骨架模式（include-all 组收节点、条目不在任何组 use 里）：
		// 条目 url 拉到的是节点订阅，不是整份配置。
		// 绝不能拿它覆盖骨架原文——旧链路覆盖后靠修改层三方合并，
		// incoming 无 proxy-providers 时条目被合并丢掉，include-all
		// 组变 0 节点（2027-01-01 真机回归）。这里只验直连可达+抓
		// 配额，原文原样保留，重启内核让内核按条目 proxy:DIRECT
		// 重新拉 provider，节点进 include-all/use 组。
		raw, rerr := os.ReadFile(path)
		if rerr != nil {
			return false, nil, rerr
		}
		var warnings []string
		s.mu.Lock()
		if s.meta[name] == nil {
			s.meta[name] = map[string]any{}
		}
		s.meta[name]["source_url"] = url
		s.meta[name]["updated_at"] = time.Now().Format(timeFmt)
		if info != nil {
			s.meta[name]["subscription"] = userInfoMap(info)
		} else {
			warnings = append(warnings, "配额未获取：订阅响应没有 subscription-userinfo 流量信息，卡片无法显示已用/到期")
		}
		s.saveMeta()
		s.mu.Unlock()
		s.invalidateProxyGroupsCache()
		restarted, composeWarnings := s.recomposeIfActive(name, raw)
		warnings = append(warnings, composeWarnings...)
		return restarted, warnings, nil
	}
	// 更新拿到的是新原文：自定义 Host 启用中就重新写进去，
	// 备份按新原文刷新，取消时恢复新原文的原值。本地修改层在
	// Host 重套之后重放，失败则保留新原文并记录 warning。
	incoming := s.prepareHostIncoming(name, content, false)
	content = incoming.content
	// 代理集合条目以用户保存的为准，靠修改层重放保留；更新订阅不再
	// 按 meta 链接补/复活「订阅链接」条目（订阅区已删，条目权威）。
	content, warnings := s.replayStructureLayer(name, content)
	if err := writeFileAtomicErr(path, []byte(content)); err != nil {
		return false, warnings, err
	}
	if incoming.store {
		s.storeHostBackup(name, incoming.backup, incoming.hasBackup)
	}
	s.mu.Lock()
	if s.meta[name] == nil {
		s.meta[name] = map[string]any{}
	}
	s.meta[name]["source_url"] = url
	s.meta[name]["updated_at"] = time.Now().Format(timeFmt)
	if info != nil {
		s.meta[name]["subscription"] = userInfoMap(info)
	} else {
		warnings = append(warnings, "配额未获取：订阅响应没有 subscription-userinfo 流量信息，卡片无法显示已用/到期")
	}
	s.saveMeta()
	s.mu.Unlock()
	restarted, composeWarnings := s.recomposeIfActive(name, []byte(content))
	warnings = append(warnings, composeWarnings...)
	return restarted, warnings, nil
}

// handleRefreshAll refreshes every profile that has a subscription URL,
// serially, and reports each result. Profiles without a URL are skipped.
// "Has a URL" uses the same derivation as single refresh (main http
// provider entry first, meta fallback): a profile whose meta lagged
// empty is refreshed, not silently skipped.
func (s *appState) handleRefreshAll(w http.ResponseWriter, r *http.Request) {
	names := s.profileNames()
	sort.Strings(names)
	type result struct {
		Name          string   `json:"name"`
		OK            bool     `json:"ok"`
		Skipped       bool     `json:"skipped,omitempty"`
		Restarted     bool     `json:"restarted,omitempty"`
		Active        bool     `json:"active,omitempty"`
		KernelRunning bool     `json:"kernel_running,omitempty"`
		Error         string   `json:"error,omitempty"`
		Warnings      []string `json:"warnings,omitempty"`
	}
	results := []result{}
	success, failed, skipped := 0, 0, 0
	for _, name := range names {
		if s.derivedSourceURL(name).URL == "" {
			skipped++
			results = append(results, result{Name: name, Skipped: true, Error: "没有订阅链接"})
			continue
		}
		restarted, warnings, err := s.refreshProfileInternal(name)
		active := s.activeName() == name
		if err != nil {
			failed++
			results = append(results, result{
				Name: name, Active: active, KernelRunning: s.isRunning(),
				Error: err.Error(), Warnings: warnings,
			})
			continue
		}
		success++
		results = append(results, result{
			Name: name, OK: true, Restarted: restarted,
			Active: active, KernelRunning: s.isRunning(), Warnings: warnings,
		})
	}
	writeJSON(w, 200, map[string]any{
		"ok":      failed == 0,
		"total":   len(names),
		"success": success,
		"failed":  failed,
		"skipped": skipped,
		"results": results,
	})
}

// maybeAutoRefreshProfiles runs on the existing 2-minute janitor ticker
// (no new polling loop): profiles whose update_interval_min has elapsed
// since updated_at refresh serially. A failed attempt backs off at
// least minUpdateIntervalMin before retrying. Only the scheduler
// goroutine touches autoRefreshAttempt.
func (s *appState) maybeAutoRefreshProfiles(now time.Time) {
	if !s.autoRefreshBusy.CompareAndSwap(false, true) {
		return
	}
	defer s.autoRefreshBusy.Store(false)
	if s.autoRefreshAttempt == nil {
		s.autoRefreshAttempt = map[string]time.Time{}
	}
	names := s.profileNames()
	sort.Strings(names)
	for _, name := range names {
		s.mu.Lock()
		entry := s.meta[name]
		updatedAt := ""
		interval := 0
		if entry != nil {
			updatedAt = strOr(entry["updated_at"], "")
			interval = clampUpdateIntervalMin(int(int64Or(entry["update_interval_min"], 0)))
		}
		s.mu.Unlock()
		// 门控与手动更新同口径：条目有链接、meta 滞后为空也要自动更新。
		if interval == 0 || s.derivedSourceURL(name).URL == "" {
			continue
		}
		if last, ok := s.autoRefreshAttempt[name]; ok && now.Sub(last) < minUpdateIntervalMin*time.Minute {
			continue
		}
		if updated, err := time.ParseInLocation(timeFmt, updatedAt, chinaZone); err == nil {
			if now.Before(updated.Add(time.Duration(interval) * time.Minute)) {
				continue
			}
		}
		s.autoRefreshAttempt[name] = now
		s.appendLog("info", "[app] 自动更新订阅「"+name+"」（间隔 "+fmt.Sprint(interval)+" 分钟）")
		restarted, warnings, err := s.refreshProfileInternal(name)
		for _, wmsg := range warnings {
			s.appendLog("warning", "[app] 自动更新订阅「"+name+"」: "+wmsg)
		}
		if err != nil {
			s.appendLog("warning", "[app] 自动更新订阅「"+name+"」失败: "+err.Error())
			continue
		}
		if restarted {
			s.appendLog("info", "[app] 自动更新订阅「"+name+"」完成，已重启内核")
		} else {
			s.appendLog("info", "[app] 自动更新订阅「"+name+"」完成")
		}
	}
}

// ---------------------------------------------------------------- synced subscription provider
//
// 旧同步机制，仅剩导入带链接与 PATCH source_url 两条兼容路径在用：
// 链接同步成 proxy-providers 里的固定条目「订阅链接」。配置表单的
// 订阅区已删，日常订阅直接在代理集合加条目、profile 链接跟随主
// 条目（见 quota_api.go followMainProvider），structure 保存与粘贴
// YAML 都不再走这里补条目。同步只认这个固定名：条目不存在就按默认
// 字段创建，已存在只改 url（用户手改的 filter/header/override 等
// 一律保留）；清空链接则删条目并清组 use 引用。组侧保证能选到：
// 已有 include-all(-providers) 组自动包含，否则加进第一个 select
// 组的 use（无 select 组用第一个组，无组新建 select 组「订阅」）。

func isNullNode(n *yaml.Node) bool {
	return n != nil && n.Kind == yaml.ScalarNode &&
		(n.Tag == "!!null" || n.Value == "~" || n.Value == "null" || n.Value == "")
}

const syncedProviderName = "订阅链接"
const syncedProviderPath = "./providers/订阅链接.yaml"
const syncedGroupName = "订阅"

func syncedProviderDefault(url string) *orderedMap {
	health := newOrderedMap()
	health.set("enable", true)
	health.set("url", "http://1.1.1.1/generate_204")
	health.set("interval", int64(300))
	health.set("lazy", true)
	entry := newOrderedMap()
	entry.set("type", "http")
	entry.set("url", url)
	entry.set("path", syncedProviderPath)
	entry.set("interval", int64(3600))
	// 内核拉这个集合也走本地直连：没挂代理时经代理组拉不下，
	// 与表单新增条目的默认一致；用户可在条目里改回代理组。
	entry.set("proxy", "DIRECT")
	entry.set("health-check", health)
	return entry
}

func groupIncludesAllProviders(group *yaml.Node) bool {
	for _, key := range []string{"include-all", "include-all-providers"} {
		if v := mapGet(group, key); v != nil && strings.EqualFold(strings.TrimSpace(v.Value), "true") {
			return true
		}
	}
	return false
}

func groupUseContains(group *yaml.Node, name string) bool {
	use := mapGet(group, "use")
	if use == nil {
		return false
	}
	if use.Kind == yaml.SequenceNode {
		for _, item := range use.Content {
			if item.Kind == yaml.ScalarNode && item.Value == name {
				return true
			}
		}
		return false
	}
	return use.Kind == yaml.ScalarNode && use.Value == name
}

// ensureSyncedProviderUsable makes some group able to select the synced
// provider, returning a note when it had to change a group.
func ensureSyncedProviderUsable(root *yaml.Node) []string {
	groups := seqItemMaps(root, "proxy-groups")
	for _, group := range groups {
		if groupIncludesAllProviders(group) || groupUseContains(group, syncedProviderName) {
			return nil
		}
	}
	if len(groups) == 0 {
		if existing := mapGet(root, "proxy-groups"); existing != nil && existing.Kind != yaml.SequenceNode {
			return []string{"「proxy-groups」格式异常，未能把「" + syncedProviderName + "」加入任何代理组，请在配置表单里手动添加 use"}
		}
		group := newOrderedMap()
		group.set("name", syncedGroupName)
		group.set("type", "select")
		group.set("use", []any{syncedProviderName})
		seq := mapGet(root, "proxy-groups")
		if seq == nil {
			seq = &yaml.Node{Kind: yaml.SequenceNode, Tag: "!!seq"}
			mapSet(root, "proxy-groups", seq)
		}
		seq.Content = append(seq.Content, mergeNode(nil, group))
		return []string{"没有代理组，已新建 select 组「" + syncedGroupName + "」并 use「" + syncedProviderName + "」"}
	}
	target := groups[0]
	for _, group := range groups {
		if scalarString(group, "type") == "select" {
			target = group
			break
		}
	}
	use := mapGet(target, "use")
	switch {
	case use == nil:
		mapSet(target, "use", &yaml.Node{
			Kind: yaml.SequenceNode, Tag: "!!seq",
			Content: []*yaml.Node{scalarNode(syncedProviderName)},
		})
	case use.Kind == yaml.SequenceNode:
		use.Content = append(use.Content, scalarNode(syncedProviderName))
	case use.Kind == yaml.ScalarNode:
		mapSet(target, "use", &yaml.Node{
			Kind: yaml.SequenceNode, Tag: "!!seq",
			Content: []*yaml.Node{use, scalarNode(syncedProviderName)},
		})
	default:
		mapSet(target, "use", &yaml.Node{
			Kind: yaml.SequenceNode, Tag: "!!seq",
			Content: []*yaml.Node{scalarNode(syncedProviderName)},
		})
	}
	name := scalarString(target, "name")
	if name == "" {
		name = "（未命名组）"
	}
	return []string{"已把「" + syncedProviderName + "」加入代理组「" + name + "」的 use，可在该组里选到订阅节点"}
}

// syncSubscriptionProvider folds the subscription URL into the document:
// non-empty creates/updates the synced entry and makes it selectable,
// empty removes the entry and its use references. Notes describe only
// actual changes. A proxy-providers section (or synced entry) that is
// present but not a mapping is an error, not a note: the caller must
// refuse the save instead of storing a link that never took effect.
func syncSubscriptionProvider(root *yaml.Node, url string) ([]string, error) {
	var notes []string
	providers := derefMapping(mapGet(root, "proxy-providers"))
	if providers == nil {
		// 空值（proxy-providers:）按缺失处理可安全补建；标量/列表
		// 等非映射形态报错，免得链接存了却没同步（白填）。
		if existing := mapGet(root, "proxy-providers"); existing != nil && !isNullNode(existing) {
			return nil, errors.New("「proxy-providers」格式异常（不是键值映射），未能同步订阅链接到代理集合，请先在 YAML 里修正该分区")
		}
	}
	if url == "" {
		removed := false
		if providers != nil {
			if mapGet(providers, syncedProviderName) != nil {
				mapDelete(providers, syncedProviderName)
				removed = true
				if len(providers.Content) == 0 {
					mapDelete(root, "proxy-providers")
				} else {
					mapSet(root, "proxy-providers", providers)
				}
			}
		}
		cleaned := 0
		for _, group := range seqItemMaps(root, "proxy-groups") {
			use := mapGet(group, "use")
			if use == nil {
				continue
			}
			if use.Kind == yaml.SequenceNode {
				content := use.Content[:0]
				for _, item := range use.Content {
					if item.Kind == yaml.ScalarNode && item.Value == syncedProviderName {
						cleaned++
						continue
					}
					content = append(content, item)
				}
				use.Content = content
			} else if use.Kind == yaml.ScalarNode && use.Value == syncedProviderName {
				mapDelete(group, "use")
				cleaned++
			}
		}
		if removed || cleaned > 0 {
			notes = append(notes, fmt.Sprintf("已删除同步的代理集合「%s」并清除 %d 处组 use 引用", syncedProviderName, cleaned))
		}
		return notes, nil
	}
	if providers == nil {
		providers = &yaml.Node{Kind: yaml.MappingNode, Tag: "!!map"}
		mapSet(root, "proxy-providers", providers)
	} else {
		mapSet(root, "proxy-providers", providers)
	}
	entry := derefMapping(mapGet(providers, syncedProviderName))
	if entry == nil {
		if existing := mapGet(providers, syncedProviderName); existing != nil && !isNullNode(existing) {
			return nil, errors.New("代理集合「" + syncedProviderName + "」条目格式异常（不是键值映射），未能同步订阅链接，请先在 YAML 里修正该条目")
		}
	}
	if entry == nil {
		mapSet(providers, syncedProviderName, mergeNode(nil, syncedProviderDefault(url)))
		notes = append(notes, "已把订阅链接同步为代理集合「"+syncedProviderName+"」")
	} else {
		mapSet(providers, syncedProviderName, entry)
		if scalarString(entry, "url") != url {
			mapSet(entry, "url", scalarNode(url))
			notes = append(notes, "已更新代理集合「"+syncedProviderName+"」的订阅链接（其余字段保留）")
		}
	}
	notes = append(notes, ensureSyncedProviderUsable(root)...)
	return notes, nil
}

// syncSyncedProviderContent applies syncSubscriptionProvider to raw
// profile content. Unchanged content comes back verbatim (no re-encode
// churn) but notes are still returned (e.g. group-use could not be
// wired); a sync that would introduce a semantic problem is refused.
// Old/new sections are returned for local-layer recording.
func syncSyncedProviderContent(content, url string) (string, []string, *orderedMap, *orderedMap, error) {
	doc, root, err := parseProfileDoc([]byte(content))
	if err != nil {
		return content, nil, nil, nil, err
	}
	oldSections := extractAllSections(root)
	before := validateStructure(root)
	notes, err := syncSubscriptionProvider(root, url)
	if err != nil {
		return content, nil, nil, nil, err
	}
	newSections := extractAllSections(root)
	if deepEqualAny(oldSections, newSections) {
		return content, notes, oldSections, newSections, nil
	}
	if introduced, _ := introducedProblems(before, validateStructure(root)); len(introduced) > 0 {
		return content, nil, nil, nil, errors.New(strings.Join(introduced, "；"))
	}
	out, err := encodeProfileDoc(doc)
	if err != nil {
		return content, nil, nil, nil, err
	}
	return string(out), notes, oldSections, newSections, nil
}

// applySyncedProviderToProfile syncs the URL into the profile file on
// disk, records the change in the local edit layer (so subscription
// refresh replay keeps it) and recomposes when active. Caller holds
// profileMu.
func (s *appState) applySyncedProviderToProfile(name, path, url string) ([]string, bool, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return nil, false, err
	}
	content, notes, oldSections, newSections, err := syncSyncedProviderContent(string(raw), url)
	if err != nil {
		return nil, false, fmt.Errorf("同步订阅链接到代理集合失败，未保存: %v", err)
	}
	if content == string(raw) {
		return notes, false, nil
	}
	if err := writeFileAtomicErr(path, []byte(content)); err != nil {
		return nil, false, err
	}
	if err := s.recordLayerAfterSave(name, oldSections, newSections); err != nil {
		notes = append(notes, "本地修改层记录失败，下次更新订阅可能覆盖同步条目: "+err.Error())
	}
	restarted, composeWarnings := s.recomposeIfActive(name, []byte(content))
	notes = append(notes, composeWarnings...)
	return notes, restarted, nil
}

func (s *appState) handleRawGet(w http.ResponseWriter, rawName string) {
	name, path, err := s.profilePath(rawName)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		writeErr(w, 404, "配置不存在")
		return
	}
	writeJSON(w, 200, map[string]any{"name": name, "content": string(raw)})
}

// handleRawPut saves a whole pasted/edited YAML document as-is: the
// paste is authoritative, so no 「订阅链接」 entry is auto-added and
// an existing entry in the paste is kept verbatim (never overwritten
// by the profile link). After the save the profile link/quota follow
// the paste's main provider entry, same as a structure save of the
// proxy-providers section; a paste with no http provider clears them.
//
// Semantic problems in the paste do not block the save; they come back
// as warnings. The paste is folded into the local edit layer (all
// sections) so a subscription refresh merges instead of overwriting it.
func (s *appState) handleRawPut(w http.ResponseWriter, r *http.Request, rawName string) {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	var body struct {
		Content string `json:"content"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 16<<20)).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	oldRaw, err := os.ReadFile(path)
	if err != nil {
		writeErr(w, 404, "配置不存在")
		return
	}
	if err := validateYAML(body.Content); err != nil {
		writeJSON(w, 400, map[string]any{
			"detail": err.Error(), "errors": []string{err.Error()},
		})
		return
	}
	// 编辑保存同样把自定义 Host 套回原文（备份保留最初原值）。
	incoming := s.prepareHostIncoming(name, body.Content, true)
	content := incoming.content

	notes := []string{}
	warnings := []string{}

	_, root, err := parseProfileDoc([]byte(content))
	if err != nil {
		writeJSON(w, 400, map[string]any{
			"detail": err.Error(), "errors": []string{err.Error()},
		})
		return
	}
	newSections := extractAllSections(root)
	// 语义校验只提示不拦截：粘贴的整份配置可能带原文已有问题，
	// 拦下会让用户连保存修正的机会都没有；问题逐条回传界面。
	for _, p := range validateStructure(root) {
		warnings = append(warnings, "语义校验（已保存，请检查）："+p)
	}

	oldSections := newOrderedMap()
	if _, oldRoot, oldErr := parseProfileDoc(oldRaw); oldErr != nil {
		for _, section := range structureSections {
			oldSections.set(section, nil)
		}
		warnings = append(warnings, "原配置解析失败，本地修改层以空基线记录，下次更新订阅时请留意合并结果")
	} else {
		oldSections = extractAllSections(oldRoot)
	}

	// 先备份再原子写：写坏/粘错可用 structure undo 一步恢复。
	if err := writeFileAtomicErr(s.structureBakPath(name), oldRaw); err != nil {
		writeErr(w, 500, "备份原文失败，未保存: "+err.Error())
		return
	}
	if err := writeFileAtomicErr(path, []byte(content)); err != nil {
		writeErr(w, 500, "写入配置失败: "+err.Error())
		return
	}
	if incoming.store {
		s.storeHostBackup(name, incoming.backup, incoming.hasBackup)
	}

	// 整份粘贴全分区入层，refresh 三方合并 不冲粘贴内容。
	// 记录失败明示，不静默。
	if err := s.recordRawPasteLayer(name, oldSections, newSections); err != nil {
		warnings = append(warnings, "本地修改层记录失败，下次更新订阅可能覆盖本次粘贴内容: "+err.Error())
	}

	restarted, composeWarnings := s.recomposeIfActive(name, []byte(content))
	warnings = append(warnings, composeWarnings...)

	// 订阅链接/配额跟随粘贴里的主条目（抓不到只进 notes）。
	follow := s.followMainProvider(name, oldSections, newSections, true)
	notes = append(notes, follow.Notes...)
	writeJSON(w, 200, map[string]any{
		"ok": true, "restarted": restarted,
		"active": s.activeName() == name, "kernel_running": s.isRunning(),
		"notes": notes, "warnings": warnings, "source_url": follow.SourceURL,
		"has_quota": follow.HasQuota, "quota_provider": follow.ProviderName,
	})
}
