package mobilebox

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"strings"
	"time"
)

// 内核直连下载：从 dance-rs 的 GitHub 最新 Release 拉 arm64 内核包，
// 下载完直接安装并选中调用。直连 = 不走代理节点、不走加速域名：
// Transport.Proxy 显式 nil（不读环境代理），且本 App 已被 VPN
// addDisallowedApplication 排除，流量不进 TUN。
const coreDownloadReleaseAPI = "https://api.github.com/repos/chinalfg/dance-rs/releases/latest"

type coreReleaseAsset struct {
	Name               string `json:"name"`
	BrowserDownloadURL string `json:"browser_download_url"`
	Size               int64  `json:"size"`
	Digest             string `json:"digest"`
}

type coreRelease struct {
	TagName string             `json:"tag_name"`
	Assets  []coreReleaseAsset `json:"assets"`
}

func directHTTPClient() *http.Client {
	return &http.Client{
		Transport: &http.Transport{
			Proxy: nil, // 直连：不走任何代理
			DialContext: (&net.Dialer{
				Timeout:   15 * time.Second,
				KeepAlive: 30 * time.Second,
			}).DialContext,
			TLSHandshakeTimeout:   15 * time.Second,
			ResponseHeaderTimeout: 30 * time.Second,
			ForceAttemptHTTP2:     true,
		},
	}
}

// pickCoreAsset 挑 arm64 内核包：优先 dance-rs*arm64*.gz，
// 排除校验文件/APK/运行库。
func pickCoreAsset(assets []coreReleaseAsset) (coreReleaseAsset, bool) {
	best := coreReleaseAsset{}
	bestScore := -1
	for _, a := range assets {
		name := strings.ToLower(a.Name)
		if a.BrowserDownloadURL == "" {
			continue
		}
		if strings.HasSuffix(name, ".sha256") || strings.HasSuffix(name, ".txt") ||
			strings.HasSuffix(name, ".apk") || strings.HasSuffix(name, ".so") ||
			strings.HasSuffix(name, ".md") {
			continue
		}
		if !strings.Contains(name, "arm64") && !strings.Contains(name, "aarch64") {
			continue
		}
		score := 0
		if strings.Contains(name, "dance") {
			score += 4
		}
		if strings.HasSuffix(name, ".gz") {
			score += 2
		}
		if strings.HasSuffix(name, ".zip") || strings.HasSuffix(name, ".tar.gz") {
			score++
		}
		if score > bestScore {
			best, bestScore = a, score
		}
	}
	return best, bestScore >= 0
}

func (s *appState) handleCoreDownload(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	if s.coresDir == "" {
		writeErr(w, 500, "内核目录未初始化")
		return
	}
	client := directHTTPClient()

	// 1) 查最新 Release（直连 GitHub API）。
	ctx, cancel := context.WithTimeout(r.Context(), 30*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, coreDownloadReleaseAPI, nil)
	if err != nil {
		writeErr(w, 500, err.Error())
		return
	}
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("User-Agent", "MihomoProxy")
	// 每次点击都查最新 Release，不用任何缓存。
	req.Header.Set("Cache-Control", "no-cache")
	req.Header.Set("Pragma", "no-cache")
	resp, err := client.Do(req)
	if err != nil {
		writeErr(w, 502, "直连 GitHub 失败（不走代理）: "+err.Error())
		return
	}
	var rel coreRelease
	decErr := json.NewDecoder(io.LimitReader(resp.Body, 4<<20)).Decode(&rel)
	resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		writeErr(w, 502, fmt.Sprintf("GitHub Release 查询失败 (HTTP %d)", resp.StatusCode))
		return
	}
	if decErr != nil {
		writeErr(w, 502, "GitHub Release 解析失败: "+decErr.Error())
		return
	}
	asset, ok := pickCoreAsset(rel.Assets)
	if !ok {
		writeErr(w, 404, "最新 Release（"+rel.TagName+"）里没有 arm64 内核包")
		return
	}
	if asset.Size > maxCoreSize {
		writeErr(w, 413, "内核文件过大（上限 160 MB）")
		return
	}

	// 2) 直连下载内核包到临时文件，边下边算 SHA-256。
	dlCtx, dlCancel := context.WithTimeout(r.Context(), 5*time.Minute)
	defer dlCancel()
	dlReq, err := http.NewRequestWithContext(dlCtx, http.MethodGet, asset.BrowserDownloadURL, nil)
	if err != nil {
		writeErr(w, 500, err.Error())
		return
	}
	dlReq.Header.Set("User-Agent", "MihomoProxy")
	dlReq.Header.Set("Cache-Control", "no-cache")
	dlResp, err := client.Do(dlReq)
	if err != nil {
		writeErr(w, 502, "直连下载失败（不走代理）: "+err.Error())
		return
	}
	defer dlResp.Body.Close()
	if dlResp.StatusCode != http.StatusOK {
		writeErr(w, 502, fmt.Sprintf("直连下载失败 (HTTP %d)", dlResp.StatusCode))
		return
	}
	tmp, err := os.CreateTemp(s.coresDir, "download-*.tmp")
	if err != nil {
		writeErr(w, 500, "无法写入内核目录: "+err.Error())
		return
	}
	tmpPath := tmp.Name()
	hash := sha256.New()
	n, copyErr := io.Copy(io.MultiWriter(tmp, hash), io.LimitReader(dlResp.Body, maxCoreSize+1))
	closeErr := tmp.Close()
	if copyErr != nil || closeErr != nil {
		_ = os.Remove(tmpPath)
		if copyErr != nil {
			writeErr(w, 502, "下载中断: "+copyErr.Error())
		} else {
			writeErr(w, 500, "保存内核失败: "+closeErr.Error())
		}
		return
	}
	if n > maxCoreSize {
		_ = os.Remove(tmpPath)
		writeErr(w, 413, "内核文件过大（上限 160 MB）")
		return
	}
	if asset.Size > 0 && n != asset.Size {
		_ = os.Remove(tmpPath)
		writeErr(w, 502, fmt.Sprintf("下载不完整（%d/%d 字节）", n, asset.Size))
		return
	}
	// GitHub 资产带 digest 时校验 SHA-256，不对不装。
	if strings.HasPrefix(asset.Digest, "sha256:") {
		want := strings.TrimPrefix(asset.Digest, "sha256:")
		got := hex.EncodeToString(hash.Sum(nil))
		if !strings.EqualFold(want, got) {
			_ = os.Remove(tmpPath)
			writeErr(w, 502, "SHA-256 校验不通过，已丢弃")
			return
		}
	}

	// 3) 安装（与手动导入同一条校验/解包路径），装完直接选中调用。
	name := "Dance RS"
	if rel.TagName != "" {
		name = "Dance RS " + rel.TagName
	}
	entry, status, err := s.installCoreUpload(tmpPath, name)
	if err != nil {
		writeErr(w, status, err.Error())
		return
	}
	prev := s.coreID()
	s.mu.Lock()
	if s.profileState == nil {
		s.profileState = map[string]any{}
	}
	s.profileState["core_id"] = entry.ID
	s.saveState()
	s.mu.Unlock()
	restarted := false
	if prev != entry.ID && s.isRunning() {
		restarted = true
		go s.triggerRestart()
	}
	s.appendLog("info", "[app] downloaded core: "+asset.Name+" ("+rel.TagName+") -> current")
	writeJSON(w, 200, map[string]any{
		"ok": true, "core": entry, "current": entry.ID,
		"tag": rel.TagName, "asset": asset.Name,
		"restarted": restarted, "restarting": restarted,
	})
}
