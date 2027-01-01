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

func (s *appState) fetchWithInfo(rawURL, ua string) (string, *userInfo, error) {
	if u, err := url.Parse(rawURL); err != nil || (u.Scheme != "http" && u.Scheme != "https") {
		return "", nil, errors.New("订阅链接仅支持 http/https")
	}
	req, err := http.NewRequest(http.MethodGet, rawURL, nil)
	if err != nil {
		return "", nil, fmt.Errorf("下载订阅失败: %v", err)
	}
	if strings.TrimSpace(ua) == "" {
		ua = defaultSubUA
	}
	req.Header.Set("User-Agent", ua)
	resp, err := (&http.Client{Timeout: 20 * time.Second}).Do(req)
	if err != nil {
		return "", nil, fmt.Errorf("下载订阅失败: %v", err)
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
		name, path, err = s.profilePath(name + "-" + time.Now().Format("150405"))
		if err != nil {
			return "", nil, err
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
		if err := s.activateProfile(name); err != nil {
			writeErr(w, 404, err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true, "active": s.activeName()})
	case action == "refresh" && r.Method == http.MethodPost:
		restarted, warnings, err := s.refreshProfileInternal(name)
		if err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		if warnings == nil {
			warnings = []string{}
		}
		writeJSON(w, 200, map[string]any{"ok": true, "restarted": restarted, "warnings": warnings})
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
		"source_url": sourceURL, "notes": notes,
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

func (s *appState) activateProfile(rawName string) error {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return err
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		return errors.New("配置不存在")
	}
	if err := validateYAML(string(raw)); err != nil {
		return err
	}
	merged, warnings := composeConfig(name, raw)
	if err := os.WriteFile(s.activePath, merged, 0o600); err != nil {
		return err
	}
	s.mu.Lock()
	s.profileState["active"] = name
	s.saveState()
	s.mu.Unlock()
	for _, wmsg := range warnings {
		s.appendLog("warning", wmsg)
	}
	s.triggerRestart()
	return nil
}

func (s *appState) refreshProfile(rawName string) error {
	_, _, err := s.refreshProfileInternal(rawName)
	return err
}

// refreshProfileInternal fetches the subscription with the profile's UA,
// re-stamps the custom Host, replays the local edit layer on top, and
// recomposes/restarts when the profile is active. Warnings (replay
// result, compose problems) go back to the caller, not only the log.
func (s *appState) refreshProfileInternal(rawName string) (bool, []string, error) {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return false, nil, err
	}
	s.mu.Lock()
	entry := s.meta[name]
	url := ""
	if entry != nil {
		url = strOr(entry["source_url"], "")
	}
	s.mu.Unlock()
	if url == "" {
		return false, nil, errors.New("该配置没有订阅链接")
	}
	content, info, err := s.fetchWithInfo(url, s.profileUA(name))
	if err != nil {
		return false, nil, err
	}
	content = normalizeSubscription(content)
	if err := validateYAML(content); err != nil {
		return false, nil, err
	}
	// 更新拿到的是新原文：自定义 Host 启用中就重新写进去，
	// 备份按新原文刷新，取消时恢复新原文的原值。本地修改层在
	// Host 重套之后重放，失败则保留新原文并记录 warning。
	incoming := s.prepareHostIncoming(name, content, false)
	content = incoming.content
	content, warnings := s.replayStructureLayer(name, content)
	// 同步条目走修改层重放保留；重放失败保留新原文时也要按 meta
	// 链接重新同步，不然刷新一次代理集合里的订阅节点就没了。
	if synced, syncNotes, _, _, syncErr := syncSyncedProviderContent(content, url); syncErr != nil {
		warnings = append(warnings, "订阅链接同步到代理集合失败："+syncErr.Error())
	} else {
		content = synced
		warnings = append(warnings, syncNotes...)
	}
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
	s.meta[name]["updated_at"] = time.Now().Format(timeFmt)
	if info != nil {
		s.meta[name]["subscription"] = userInfoMap(info)
	}
	s.saveMeta()
	s.mu.Unlock()
	restarted, composeWarnings := s.recomposeIfActive(name, []byte(content))
	warnings = append(warnings, composeWarnings...)
	return restarted, warnings, nil
}

// handleRefreshAll refreshes every profile that has a subscription URL,
// serially, and reports each result. Profiles without a URL are skipped.
func (s *appState) handleRefreshAll(w http.ResponseWriter, r *http.Request) {
	names := s.profileNames()
	sort.Strings(names)
	type result struct {
		Name      string   `json:"name"`
		OK        bool     `json:"ok"`
		Skipped   bool     `json:"skipped,omitempty"`
		Restarted bool     `json:"restarted,omitempty"`
		Error     string   `json:"error,omitempty"`
		Warnings  []string `json:"warnings,omitempty"`
	}
	results := []result{}
	success, failed, skipped := 0, 0, 0
	for _, name := range names {
		s.mu.Lock()
		url := ""
		if entry := s.meta[name]; entry != nil {
			url = strOr(entry["source_url"], "")
		}
		s.mu.Unlock()
		if url == "" {
			skipped++
			results = append(results, result{Name: name, Skipped: true, Error: "没有订阅链接"})
			continue
		}
		restarted, warnings, err := s.refreshProfileInternal(name)
		if err != nil {
			failed++
			results = append(results, result{Name: name, Error: err.Error(), Warnings: warnings})
			continue
		}
		success++
		results = append(results, result{Name: name, OK: true, Restarted: restarted, Warnings: warnings})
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
		url, updatedAt := "", ""
		interval := 0
		if entry != nil {
			url = strOr(entry["source_url"], "")
			updatedAt = strOr(entry["updated_at"], "")
			interval = clampUpdateIntervalMin(int(int64Or(entry["update_interval_min"], 0)))
		}
		s.mu.Unlock()
		if url == "" || interval == 0 {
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
// 基本信息里填的订阅链接同步成 proxy-providers 里的固定条目
// 「订阅链接」，不然链接只是个更新地址、代理集合里选不到。同步只
// 认这个固定名：条目不存在就按默认字段创建，已存在只改 url（用户
// 手改的 filter/header/override 等一律保留）；清空链接则删条目并
// 清组 use 引用。组侧保证能选到：已有 include-all(-providers) 组
// 自动包含，否则加进第一个 select 组的 use（无 select 组用第一个
// 组，无组新建 select 组「订阅」）。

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
// actual changes.
func syncSubscriptionProvider(root *yaml.Node, url string) []string {
	var notes []string
	providers := derefMapping(mapGet(root, "proxy-providers"))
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
		return notes
	}
	if providers == nil {
		if existing := mapGet(root, "proxy-providers"); existing != nil {
			return []string{"「proxy-providers」格式异常，未能同步订阅链接到代理集合，请在配置表单里检查该分区"}
		}
		providers = &yaml.Node{Kind: yaml.MappingNode, Tag: "!!map"}
		mapSet(root, "proxy-providers", providers)
	} else {
		mapSet(root, "proxy-providers", providers)
	}
	entry := derefMapping(mapGet(providers, syncedProviderName))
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
	return notes
}

// syncSyncedProviderContent applies syncSubscriptionProvider to raw
// profile content. Unchanged content comes back verbatim (no re-encode
// churn); a sync that would introduce a semantic problem is refused.
// Old/new sections are returned for local-layer recording.
func syncSyncedProviderContent(content, url string) (string, []string, *orderedMap, *orderedMap, error) {
	doc, root, err := parseProfileDoc([]byte(content))
	if err != nil {
		return content, nil, nil, nil, err
	}
	oldSections := extractAllSections(root)
	before := validateStructure(root)
	notes := syncSubscriptionProvider(root, url)
	newSections := extractAllSections(root)
	if deepEqualAny(oldSections, newSections) {
		return content, nil, oldSections, newSections, nil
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
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	if _, err := os.Stat(path); err != nil {
		writeErr(w, 404, "配置不存在")
		return
	}
	if err := validateYAML(body.Content); err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	// 编辑保存同样把自定义 Host 套回原文（备份保留最初原值）。
	incoming := s.prepareHostIncoming(name, body.Content, true)
	body.Content = incoming.content
	if err := os.WriteFile(path, []byte(body.Content), 0o600); err != nil {
		writeErr(w, 500, err.Error())
		return
	}
	if incoming.store {
		s.storeHostBackup(name, incoming.backup, incoming.hasBackup)
	}
	// 已跟踪分区的原文手改同步进本地修改层，免得下次更新重放时被回滚。
	s.syncLayerDesiredFromContent(name, body.Content)
	restarted := false
	if s.activeName() == name {
		merged, warnings := composeConfig(name, []byte(body.Content))
		for _, wmsg := range warnings {
			s.appendLog("warning", wmsg)
		}
		if err := os.WriteFile(s.activePath, merged, 0o600); err == nil {
			restarted = s.triggerRestart()
		}
	}
	writeJSON(w, 200, map[string]any{"ok": true, "restarted": restarted})
}
