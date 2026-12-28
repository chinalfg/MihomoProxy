package mobilebox

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"strings"
	"time"
)

func (s *appState) fetchWithInfo(rawURL string) (string, *userInfo, error) {
	if u, err := url.Parse(rawURL); err != nil || (u.Scheme != "http" && u.Scheme != "https") {
		return "", nil, errors.New("订阅链接仅支持 http/https")
	}
	req, err := http.NewRequest(http.MethodGet, rawURL, nil)
	if err != nil {
		return "", nil, fmt.Errorf("下载订阅失败: %v", err)
	}
	req.Header.Set("User-Agent", "mihomo/1.19")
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
		Name    string `json:"name"`
		URL     string `json:"url"`
		Content string `json:"content"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 16<<20)).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	content := body.Content
	var info *userInfo
	if body.URL != "" {
		fetched, gotInfo, err := s.fetchWithInfo(body.URL)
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
	name, err := s.addProfile(body.Name, content, body.URL, info)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true, "name": name, "has_quota": info != nil})
}

func (s *appState) addProfile(rawName, content, rawURL string, info *userInfo) (string, error) {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	if strings.TrimSpace(rawName) == "" {
		rawName = "订阅-" + time.Now().Format("0102-1504")
	}
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return "", err
	}
	content = normalizeSubscription(content)
	if err := validateYAML(content); err != nil {
		return "", err
	}
	if _, err := os.Stat(path); err == nil {
		name, path, err = s.profilePath(name + "-" + time.Now().Format("150405"))
		if err != nil {
			return "", err
		}
	}
	// 自定义 Host 启用中：新订阅原文直接带上 Host 再落盘。
	incoming := s.prepareHostIncoming(name, content, false)
	content = incoming.content
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		return "", err
	}
	if incoming.store {
		s.storeHostBackup(name, incoming.backup, incoming.hasBackup)
	}
	s.mu.Lock()
	entry := map[string]any{"source_url": rawURL, "updated_at": time.Now().Format(timeFmt)}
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
	return name, nil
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
		var body struct {
			Name      *string `json:"name"`
			SourceURL *string `json:"source_url"`
		}
		if err := json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		out, err := s.updateProfile(name, body.Name, body.SourceURL)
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
		if err := s.refreshProfile(name); err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	case action == "raw" && r.Method == http.MethodGet:
		s.handleRawGet(w, name)
	case action == "raw" && r.Method == http.MethodPut:
		s.handleRawPut(w, r, name)
	default:
		writeErr(w, 404, "Not Found")
	}
}

// updateProfile renames a profile and/or updates its subscription URL. Renaming
// carries over metadata, per-profile resources and the active selection.
func (s *appState) updateProfile(rawName string, newNamePtr, urlPtr *string) (map[string]any, error) {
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
			finalName = target
			renamed = wasActive
		}
	}
	if urlPtr != nil {
		url := strings.TrimSpace(*urlPtr)
		s.mu.Lock()
		entry := s.meta[finalName]
		if entry == nil {
			entry = map[string]any{}
			s.meta[finalName] = entry
		}
		prev, _ := entry["source_url"].(string)
		if url != prev {
			entry["source_url"] = url
			// A new URL means a new subscription source; drop stale quota headers.
			delete(entry, "subscription")
		}
		s.saveMeta()
		s.mu.Unlock()
	}
	active := s.activeName() == finalName
	restarted := false
	if active && renamed {
		restarted, _ = s.recomposeActive(finalName)
	}
	return map[string]any{"ok": true, "name": finalName, "active": active, "restarted": restarted}, nil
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
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		return err
	}
	s.mu.Lock()
	entry := s.meta[name]
	url := ""
	if entry != nil {
		url = strOr(entry["source_url"], "")
	}
	s.mu.Unlock()
	if url == "" {
		return errors.New("该配置没有订阅链接")
	}
	content, info, err := s.fetchWithInfo(url)
	if err != nil {
		return err
	}
	content = normalizeSubscription(content)
	if err := validateYAML(content); err != nil {
		return err
	}
	// 更新拿到的是新原文：自定义 Host 启用中就重新写进去，
	// 备份按新原文刷新，取消时恢复新原文的原值。
	incoming := s.prepareHostIncoming(name, content, false)
	content = incoming.content
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		return err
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
	active := s.activeNameLocked() == name
	s.mu.Unlock()
	if active {
		merged, warnings := composeConfig(name, []byte(content))
		if err := os.WriteFile(s.activePath, merged, 0o600); err != nil {
			return err
		}
		for _, wmsg := range warnings {
			s.appendLog("warning", wmsg)
		}
		s.triggerRestart()
	}
	return nil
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
