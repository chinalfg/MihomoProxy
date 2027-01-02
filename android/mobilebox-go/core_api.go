package mobilebox

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"runtime"
	"sort"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"gopkg.in/yaml.v3"
)

// handleCoreAction starts/stops/restarts the core in the background and
// answers immediately. VPN bring-up can take seconds (and used to block this
// request until the UI aborted it, looking like a frozen page); the UI
// polls /api/overview for the resulting state.
func (s *appState) handleCoreAction(w http.ResponseWriter, action string) {
	switch action {
	case "start", "stop", "restart":
	default:
		writeErr(w, 404, "未知操作")
		return
	}
	if !s.coreActionBusy.CompareAndSwap(false, true) {
		// 忙时排队而不是丢弃：启动中点停止，旧版直接吞掉停止指令
		s.pendingMu.Lock()
		s.pendingAction = action
		s.pendingMu.Unlock()
		writeJSON(w, 200, map[string]any{"ok": true, "pending": true, "running": s.isRunning()})
		return
	}
	go s.runCoreAction(action)
	writeJSON(w, 200, map[string]any{"ok": true, "pending": true, "running": s.isRunning()})
}

// runCoreAction executes one start/stop/restart; caller must hold
// coreActionBusy (CAS). A restart requested while busy (restartPending,
// set by triggerRestart) runs right after, so config changes made during
// a slow VPN bring-up are not lost and never race a second RestartVPN.
func (s *appState) runCoreAction(action string) {
	for {
		s.pendingMu.Lock()
		s.lastCoreErr = ""
		s.pendingMu.Unlock()
		var err error
		if cb := s.callbacks(); cb != nil {
			switch action {
			case "start":
				err = cb.StartVPN()
			case "stop":
				err = cb.StopVPN()
			case "restart":
				err = cb.RestartVPN()
			}
		} else {
			switch action {
			case "start":
				if fd := s.lastFDNumber(); fd > 0 || s.takeoverMode() != "tun" {
					err = s.startCore(fd)
				} else {
					err = errors.New("当前环境没有可用的 VPN 通道")
				}
			case "stop":
				s.stopCore()
			case "restart":
				if fd := s.lastFDNumber(); fd > 0 || s.takeoverMode() != "tun" {
					err = s.restartCore(fd)
				}
			}
		}
		s.invalidateOvCache()
		if err != nil {
			s.pendingMu.Lock()
			s.lastCoreErr = err.Error()
			s.pendingMu.Unlock()
			s.appendLog("error", "[app] core "+action+" failed: "+err.Error())
		}
		if s.restartPending.CompareAndSwap(true, false) && s.isRunning() {
			action = "restart"
			continue
		}
		s.pendingMu.Lock()
		next := s.pendingAction
		s.pendingAction = ""
		s.pendingMu.Unlock()
		if next != "" && next != action {
			action = next
			continue
		}
		break
	}
	s.coreActionBusy.Store(false)
	// A triggerRestart may have set restartPending between the check above
	// and clearing busy; pick it up instead of dropping it.
	if s.restartPending.Load() && s.coreActionBusy.CompareAndSwap(false, true) {
		s.runCoreAction("restart")
	}
}

func (s *appState) lastFDNumber() int {
	s.coreMu.Lock()
	defer s.coreMu.Unlock()
	return s.lastFD
}

func (s *appState) triggerRestart() bool {
	// 统一失效 overview 缓存：所有调用方（参数/DNS/嗅探/Host/TUN 栈/配置
	// 切换等）重启后下轮轮询都读新值，不必各自记得 invalidate。
	s.invalidateOvCache()
	if !s.isRunning() {
		return false
	}
	// 异步重启：RestartVPN 同步等停止(≤5s)+启动(≤8s)，在请求线程里跑会
	// 超过前端 10 秒超时（选覆写卡屏根因），且与电源键的 core action
	// 并发竞态。忙时只记 pending，当前动作结束后补跑一次。
	if !s.coreActionBusy.CompareAndSwap(false, true) {
		s.restartPending.Store(true)
		return true
	}
	go s.runCoreAction("restart")
	return true
}

// ctlHTTPClient is shared by every controller call so the UI's frequent
// overview polling reuses one keep-alive connection instead of allocating a
// new client, transport and TCP connection per request.
var ctlHTTPClient = &http.Client{
	Timeout: 3 * time.Second,
	Transport: &http.Transport{
		MaxIdleConns:        8,
		MaxIdleConnsPerHost: 8,
		IdleConnTimeout:     60 * time.Second,
	},
}

// 内核控制接口短暂的熔断窗口：控制接口被内核（如加载大量 provider）卡住时，
// 每次页面轮询都等满 3 秒会占满本机 HTTP 的并发连接，导致日志/流量监控等
// 独立接口也排队超时。失败后 3 秒内直接快速返回，让页面保持可用并在之后
// 自动重试恢复。
var ctlDownUntil atomic.Int64

const ctlRetryAfter = 3 * time.Second

func ctlDown() bool {
	return time.Now().UnixNano() < ctlDownUntil.Load()
}

func markCtlDown() {
	ctlDownUntil.Store(time.Now().Add(ctlRetryAfter).UnixNano())
}

func markCtlUp() {
	ctlDownUntil.Store(0)
}

func (s *appState) ctlGet(path string) map[string]any {
	if ctlDown() {
		return nil
	}
	req, err := http.NewRequest(http.MethodGet, fmt.Sprintf("http://%s:%d%s", ctlHost, ctlPort, path), nil)
	if err != nil {
		return nil
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	resp, err := ctlHTTPClient.Do(req)
	if err != nil {
		markCtlDown()
		return nil
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil
	}
	var out map[string]any
	if json.NewDecoder(resp.Body).Decode(&out) != nil {
		markCtlDown()
		return nil
	}
	markCtlUp()
	return out
}

// ctlPatchMode 热切内核运行模式（PATCH /configs {"mode":...}）并回读
// /configs 校验真生效。以前异步发送、失败静默、不查状态码，界面
// 乐观高亮+存档回显，用户以为切了其实内核还是旧模式。
func (s *appState) ctlPatchMode(mode string) error {
	body, _ := json.Marshal(map[string]string{"mode": mode})
	req, err := http.NewRequest(http.MethodPatch,
		fmt.Sprintf("http://%s:%d/configs", ctlHost, ctlPort), bytes.NewReader(body))
	if err != nil {
		return err
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	req.Header.Set("Content-Type", "application/json")
	resp, err := ctlHTTPClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	_, _ = io.Copy(io.Discard, resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return fmt.Errorf("内核拒绝切换模式（HTTP %d）", resp.StatusCode)
	}
	s.invalidateOvCache()
	cfg := s.ctlGet("/configs")
	got, _ := cfg["mode"].(string)
	if !strings.EqualFold(got, mode) {
		return fmt.Errorf("内核模式未生效（当前 %q，期望 %q）", got, mode)
	}
	return nil
}

type connSummary struct {
	downloadTotal float64
	uploadTotal   float64
	count         int
}

// ctlGetConnSummary reads /connections without building the full map/any
// tree: overview only needs totals and the connection count, so decoding into
// a tiny typed struct avoids allocating metadata maps on every poll.
func (s *appState) ctlGetConnSummary() connSummary {
	var zero connSummary
	if ctlDown() {
		return zero
	}
	req, err := http.NewRequest(http.MethodGet, fmt.Sprintf("http://%s:%d/connections", ctlHost, ctlPort), nil)
	if err != nil {
		return zero
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	resp, err := ctlHTTPClient.Do(req)
	if err != nil {
		markCtlDown()
		return zero
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return zero
	}
	var out struct {
		DownloadTotal float64    `json:"downloadTotal"`
		UploadTotal   float64    `json:"uploadTotal"`
		Connections   []struct{} `json:"connections"`
	}
	if json.NewDecoder(resp.Body).Decode(&out) != nil {
		markCtlDown()
		return zero
	}
	markCtlUp()
	return connSummary{downloadTotal: out.DownloadTotal, uploadTotal: out.UploadTotal, count: len(out.Connections)}
}

// flexString accepts both "443" and 443 (mihomo sends ports as strings,
// some cores as numbers).
type flexString string

func (f *flexString) UnmarshalJSON(data []byte) error {
	if len(data) == 0 || string(data) == "null" {
		*f = ""
		return nil
	}
	if data[0] == '"' {
		var v string
		if err := json.Unmarshal(data, &v); err != nil {
			return err
		}
		*f = flexString(v)
		return nil
	}
	*f = flexString(string(data))
	return nil
}

type connItem struct {
	ID          string   `json:"id"`
	Upload      float64  `json:"upload"`
	Download    float64  `json:"download"`
	Start       any      `json:"start,omitempty"`
	Chains      []string `json:"chains,omitempty"`
	Rule        string   `json:"rule,omitempty"`
	RulePayload string   `json:"rulePayload,omitempty"`
	Metadata    struct {
		Network           string     `json:"network,omitempty"`
		Type              string     `json:"type,omitempty"`
		SourceIP          string     `json:"sourceIP,omitempty"`
		SourcePort        flexString `json:"sourcePort,omitempty"`
		DestinationIP     string     `json:"destinationIP,omitempty"`
		DestinationPort   flexString `json:"destinationPort,omitempty"`
		Host              string     `json:"host,omitempty"`
		Process           string     `json:"process,omitempty"`
		ProcessPath       string     `json:"processPath,omitempty"`
		DNSMode           string     `json:"dnsMode,omitempty"`
		SniffHost         string     `json:"sniffHost,omitempty"`
		InboundName       string     `json:"inboundName,omitempty"`
		RemoteDestination string     `json:"remoteDestination,omitempty"`
	} `json:"metadata"`
}

// handleConnections serves the active-connection list trimmed to the fields
// the UI renders, capped and sorted server-side. Forwarding the core's raw
// /connections payload through /api/mihomo/* made the modal hang until the
// frontend's 20s abort when the core held many sessions (the list is also
// re-polled every 2s, so slow responses piled up). Here the core call uses
// the shared 3s-timeout client and failures return fast with a reason.
func (s *appState) handleConnections(w http.ResponseWriter, r *http.Request) {
	if !s.isRunning() {
		writeJSON(w, 200, map[string]any{"connections": []any{}, "total": 0, "running": false})
		return
	}
	if ctlDown() {
		writeErr(w, 503, "内核控制接口响应超时，请稍后重试")
		return
	}
	req, err := http.NewRequest(http.MethodGet, fmt.Sprintf("http://%s:%d/connections", ctlHost, ctlPort), nil)
	if err != nil {
		writeErr(w, 502, "内核接口请求失败: "+err.Error())
		return
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	resp, err := ctlHTTPClient.Do(req)
	if err != nil {
		markCtlDown()
		writeErr(w, 502, "读取活跃连接超时或失败: "+err.Error())
		return
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		writeErr(w, 502, fmt.Sprintf("内核连接接口返回 %d", resp.StatusCode))
		return
	}
	var out struct {
		DownloadTotal float64    `json:"downloadTotal"`
		UploadTotal   float64    `json:"uploadTotal"`
		Connections   []connItem `json:"connections"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&out); err != nil {
		markCtlDown()
		writeErr(w, 502, "解析活跃连接失败: "+err.Error())
		return
	}
	markCtlUp()
	sort.Slice(out.Connections, func(i, j int) bool {
		return out.Connections[i].Download > out.Connections[j].Download
	})
	total := len(out.Connections)
	const maxConns = 200
	if total > maxConns {
		out.Connections = out.Connections[:maxConns]
	}
	if out.Connections == nil {
		out.Connections = []connItem{}
	}
	writeJSON(w, 200, map[string]any{
		"connections":   out.Connections,
		"total":         total,
		"running":       true,
		"downloadTotal": out.DownloadTotal,
		"uploadTotal":   out.UploadTotal,
	})
}

// invalidateOvCache drops the overview controller caches. Called after a
// PATCH /configs (mode switch etc.) and after core start/stop/restart so the
// next overview poll reads fresh values instead of waiting out the TTL.
func (s *appState) invalidateOvCache() {
	s.invalidateProxyGroupsCache()
	s.pqMu.Lock()
	s.pqCache = nil
	s.pqAt = time.Time{}
	s.pqMu.Unlock()
	s.ovMu.Lock()
	s.ovConfigs = nil
	s.ovConfigsAt = time.Time{}
	s.ovVersion = nil
	s.ovVersionAt = time.Time{}
	s.ovConns = connSummary{}
	s.ovConnsAt = time.Time{}
	s.ovMu.Unlock()
}

// ctlGetCached serves /configs and /version from a 30s cache: they change
// rarely (mode switch invalidates), but overview polling used to hit the
// core controller for both on every round.
func (s *appState) ctlGetCached(path string) map[string]any {
	s.ovMu.Lock()
	var cached map[string]any
	var at time.Time
	if path == "/configs" {
		cached, at = s.ovConfigs, s.ovConfigsAt
	} else {
		cached, at = s.ovVersion, s.ovVersionAt
	}
	s.ovMu.Unlock()
	if cached != nil && time.Since(at) < 30*time.Second {
		return cached
	}
	fresh := s.ctlGet(path)
	if fresh == nil {
		return cached // 内核未就绪时回退旧值（可能为 nil，调用方兜底）
	}
	s.ovMu.Lock()
	if path == "/configs" {
		s.ovConfigs, s.ovConfigsAt = fresh, time.Now()
	} else {
		s.ovVersion, s.ovVersionAt = fresh, time.Now()
	}
	s.ovMu.Unlock()
	return fresh
}

// trafficSummary serves the home page's per-second traffic poll.
// Totals + connection count only exist on the core's /connections,
// which serializes every live connection — there is no lighter totals
// source (/traffic streams per-second rates only, no totals/count, and
// dance-rs compatibility is unverified). So coalesce instead: a 900ms
// cache shared with overview's ovConns plus singleflight (tsMu held
// across the fetch, waiters then hit the fresh cache). The home poll
// (1s) plus overview (2s) plus any second client now cause at most
// ~1 core /connections fetch per 900ms instead of one per request,
// and a fetch also refreshes overview's 10s cache. 900ms < the 1s
// poll period, so the displayed rate stays per-second fresh.
func (s *appState) trafficSummary() connSummary {
	s.tsMu.Lock()
	defer s.tsMu.Unlock()
	s.ovMu.Lock()
	cached, at := s.ovConns, s.ovConnsAt
	s.ovMu.Unlock()
	if !at.IsZero() && time.Since(at) < 900*time.Millisecond {
		return cached
	}
	fresh := s.ctlGetConnSummary()
	if !s.isRunning() {
		return fresh
	}
	// 内核卡顿时 ctl 失败回零值：回退旧缓存，别让流量/连接数闪 0；
	// 不更新时间戳，下一轮重试（ctlDown 冷却期内不打网络）。
	if fresh.count == 0 && fresh.downloadTotal == 0 && fresh.uploadTotal == 0 &&
		(cached.count != 0 || cached.downloadTotal != 0 || cached.uploadTotal != 0) {
		return cached
	}
	s.ovMu.Lock()
	s.ovConns, s.ovConnsAt = fresh, time.Now()
	s.ovMu.Unlock()
	return fresh
}

// connSummaryCached serves the /connections totals from a 10s cache.
func (s *appState) connSummaryCached() connSummary {
	s.ovMu.Lock()
	cached, at := s.ovConns, s.ovConnsAt
	s.ovMu.Unlock()
	if !at.IsZero() && time.Since(at) < 10*time.Second {
		return cached
	}
	fresh := s.ctlGetConnSummary()
	if !s.isRunning() {
		return fresh
	}
	// 内核卡顿时 ctl 失败回零值：回退旧缓存，别让连接数/流量闪 0 十秒
	if fresh.count == 0 && fresh.downloadTotal == 0 && fresh.uploadTotal == 0 &&
		(cached.count != 0 || cached.downloadTotal != 0 || cached.uploadTotal != 0) {
		return cached
	}
	s.ovMu.Lock()
	s.ovConns, s.ovConnsAt = fresh, time.Now()
	s.ovMu.Unlock()
	return fresh
}

func (s *appState) overview() map[string]any {
	var configs, version map[string]any
	var conns connSummary
	var wg sync.WaitGroup
	wg.Add(3)
	go func() { defer wg.Done(); configs = s.ctlGetCached("/configs") }()
	go func() { defer wg.Done(); conns = s.connSummaryCached() }()
	go func() { defer wg.Done(); version = s.ctlGetCached("/version") }()
	wg.Wait()
	if configs == nil {
		configs = map[string]any{}
	}
	if version == nil {
		version = map[string]any{}
	}
	running := s.isRunning()
	cpu := 0.0
	mem := int64(0)
	uptime := 0
	pid := any(nil)
	if running {
		cpu, mem = s.stats()
		pid = s.corePID()
		s.coreMu.Lock()
		started := s.startedAt
		s.coreMu.Unlock()
		if !started.IsZero() {
			uptime = int(time.Since(started).Seconds())
		}
	}
	outConfigs := map[string]any{}
	keys := []string{"mode", "mixed-port", "port", "socks-port", "allow-lan", "log-level", "ipv6", "tun", "bind-address"}
	for _, key := range keys {
		if v, ok := configs[key]; ok {
			outConfigs[key] = v
		}
	}
	if !running {
		// 停机时内核接口读不到（或只有旧缓存），回显存档值：cfg_overrides
		// 与保存的 mode 覆盖到 configs 输出，设置页停机也能看到已存参数。
		for k, v := range s.cfgOverrides() {
			outConfigs[k] = v
		}
		if mode := s.savedMode(); mode != "" {
			outConfigs["mode"] = mode
		}
	}
	return map[string]any{
		"cpu":           cpu,
		"mem_mib":       mem,
		"running":       running,
		"pid":           pid,
		"uptime":        uptime,
		"version":       strOr(version["version"], ""),
		"active":        s.activeName(),
		"core":          s.currentCoreInfo(),
		"configs":       outConfigs,
		"downloadTotal": conns.downloadTotal,
		"uploadTotal":   conns.uploadTotal,
		"connections":   conns.count,
	}
}

// cpuPercentWhole 把内核子进程的 CPU tick 差换算成整机百分比。
// /proc/<pid>/stat 的 utime+stime 以 USER_HZ=100 计，算出来是单核口径
// （多线程忙时能到几百 %）；除以核数才是整机占用，空闲时不会再显 7% 这种
// 单核数字。结果封顶 100。
func cpuPercentWhole(deltaTicks int64, elapsed time.Duration, numCPU int) float64 {
	if deltaTicks <= 0 || elapsed <= 0 {
		return 0
	}
	if numCPU < 1 {
		numCPU = 1
	}
	cpu := float64(deltaTicks) / 100.0 / elapsed.Seconds() * 100.0 / float64(numCPU)
	if cpu > 100 {
		cpu = 100
	}
	return cpu
}

// stats 返回内核子进程的整机 CPU% 与 RSS(MiB)。内核永远是外部子进程
// （内置包也是解压后子进程调用），ext.pid 为 0 说明内核没在跑或正重启，
// 这时回 0，不能拿 Go 后端自身进程冒充内核采样（旧版就这么干，重启瞬间
// 数字乱跳、基线还被后端 tick 污染）。
func (s *appState) stats() (float64, int64) {
	s.coreMu.Lock()
	defer s.coreMu.Unlock()
	pid := s.ext.pid
	if pid <= 0 {
		s.cpuPID = 0
		s.cpuTicks = 0
		s.cpuAt = time.Time{}
		s.cpuHist = nil
		return 0, 0
	}
	ticks := procTicks(pid)
	rssKB := procRSSKB(pid)
	if rssKB <= 0 {
		// 进程已退出/读不到：清基线回 0，避免拿 0 tick 当基线，
		// 下一轮差值爆炸出一个假尖峰。
		s.cpuPID = 0
		s.cpuTicks = 0
		s.cpuAt = time.Time{}
		s.cpuHist = nil
		return 0, 0
	}
	now := time.Now()
	if s.cpuPID != pid || s.cpuAt.IsZero() || now.Sub(s.cpuAt) > 10*time.Second {
		// 换了进程（重启）、首轮、或后台久了采样间隔太长：只重建基线，
		// 这一轮 CPU 回 0，下一轮（2 秒后）就是真实值。
		s.cpuPID = pid
		s.cpuTicks = ticks
		s.cpuAt = now
		s.cpuHist = nil
		return 0, rssKB / 1024
	}
	if elapsed := now.Sub(s.cpuAt); elapsed >= 900*time.Millisecond {
		// 间隔太短（回前台+轮询撞一起）不采样：tick 分辨率 10ms，
		// 短窗口差值全是噪声尖峰。基线不消费，等满间隔再算。
		if ticks >= s.cpuTicks {
			s.cpuHist = append(s.cpuHist, cpuPercentWhole(ticks-s.cpuTicks, elapsed, runtime.NumCPU()))
			if len(s.cpuHist) > 3 {
				s.cpuHist = s.cpuHist[len(s.cpuHist)-3:]
			}
		}
		s.cpuTicks = ticks
		s.cpuAt = now
	}
	cpu := 0.0
	if len(s.cpuHist) > 0 {
		sum := 0.0
		for _, v := range s.cpuHist {
			sum += v
		}
		cpu = sum / float64(len(s.cpuHist))
	}
	cpu = float64(int(cpu*10+0.5)) / 10
	return cpu, rssKB / 1024
}

// corePID returns the pid shown in the UI: the external core child pid,
// or 0 when no core process exists (UI shows —). Never this process.
func (s *appState) corePID() int {
	s.coreMu.Lock()
	defer s.coreMu.Unlock()
	return s.ext.pid
}

func selfTicks() int64 { return procTicks(os.Getpid()) }

func selfRSSKB() int64 { return procRSSKB(os.Getpid()) }

func procTicks(pid int) int64 {
	raw, err := os.ReadFile(fmt.Sprintf("/proc/%d/stat", pid))
	if err != nil {
		return 0
	}
	text := string(raw)
	idx := strings.LastIndex(text, ")")
	if idx < 0 || idx+2 >= len(text) {
		return 0
	}
	fields := strings.Fields(text[idx+2:])
	if len(fields) < 13 {
		return 0
	}
	utime, _ := strconv.ParseInt(fields[11], 10, 64)
	stime, _ := strconv.ParseInt(fields[12], 10, 64)
	return utime + stime
}

func procRSSKB(pid int) int64 {
	raw, err := os.ReadFile(fmt.Sprintf("/proc/%d/status", pid))
	if err != nil {
		return 0
	}
	for _, line := range strings.Split(string(raw), "\n") {
		if strings.HasPrefix(line, "VmRSS:") {
			fields := strings.Fields(line)
			if len(fields) >= 2 {
				if v, err := strconv.ParseInt(fields[1], 10, 64); err == nil {
					return v
				}
			}
		}
	}
	return 0
}

func strOr(v any, def string) string {
	if s, ok := v.(string); ok {
		return s
	}
	return def
}

func numOr(v any, def float64) float64 {
	switch t := v.(type) {
	case float64:
		return t
	case int:
		return float64(t)
	case int64:
		return float64(t)
	}
	return def
}

func int64Or(v any, def int64) int64 {
	return int64(numOr(v, float64(def)))
}

func (s *appState) handleLogs(w http.ResponseWriter, r *http.Request) {
	after, _ := strconv.Atoi(r.URL.Query().Get("after"))
	limit, _ := strconv.Atoi(r.URL.Query().Get("limit"))
	if limit <= 0 {
		limit = 200
	}
	s.logMu.Lock()
	items := make([]logEntry, 0, len(s.logs))
	for _, e := range s.logs {
		if after > 0 && e.ID <= after {
			continue
		}
		items = append(items, e)
	}
	s.logMu.Unlock()
	if len(items) > limit {
		items = items[len(items)-limit:]
	}
	writeJSON(w, 200, map[string]any{"logs": items})
}

func (s *appState) lookupIP(proxy string) map[string]any {
	client := &http.Client{Timeout: 4 * time.Second}
	if proxy != "" {
		if u, err := url.Parse(proxy); err == nil {
			tr := &http.Transport{Proxy: http.ProxyURL(u), DisableKeepAlives: true}
			defer tr.CloseIdleConnections()
			client.Transport = tr
		}
	}
	get := func(target string) (map[string]any, error) {
		req, err := http.NewRequest(http.MethodGet, target, nil)
		if err != nil {
			return nil, err
		}
		req.Header.Set("User-Agent", "Mozilla/5.0 (Linux; Android 14) MihomoBox")
		resp, err := client.Do(req)
		if err != nil {
			return nil, err
		}
		defer resp.Body.Close()
		var data map[string]any
		if err := json.NewDecoder(resp.Body).Decode(&data); err != nil {
			return nil, err
		}
		return data, nil
	}
	// 结构化字段供首页状态卡用：country_code 画国旗、org 显示组织、
	// ip_type 按 hosting/proxy 判定（住宅/机房，拿不到留空前端隐藏）、
	// latency_ms 是本次查询耗时，前端据此给优/良标签。
	started := time.Now()
	if data, err := get("http://ip-api.com/json/?fields=status,country,countryCode,regionName,city,isp,org,proxy,hosting,mobile,query,lat,lon&lang=zh-CN"); err == nil {
		if strOr(data["status"], "") == "success" {
			parts := make([]string, 0, 4)
			for _, v := range []any{data["country"], data["regionName"], data["city"], data["isp"]} {
				if part := strOr(v, ""); part != "" {
					parts = append(parts, part)
				}
			}
			ipType := "住宅"
			if hosting, _ := data["hosting"].(bool); hosting {
				ipType = "机房"
			} else if proxyFlag, _ := data["proxy"].(bool); proxyFlag {
				ipType = "代理"
			} else if mobile, _ := data["mobile"].(bool); mobile {
				ipType = "移动"
			}
			org := strOr(data["org"], "")
			if org == "" {
				org = strOr(data["isp"], "")
			}
			// 地球标签要英文地名：中文 label 照旧供状态卡，另查一份英文
			// country/region/city 放 *_en，查不到留空前端暂显 Local/Proxy。
			countryEn, regionEn, cityEn := "", "", ""
			if en, err := get("http://ip-api.com/json/?fields=status,country,regionName,city&lang=en"); err == nil && strOr(en["status"], "") == "success" {
				countryEn = strOr(en["country"], "")
				regionEn = strOr(en["regionName"], "")
				cityEn = strOr(en["city"], "")
			}
			return map[string]any{
				"ip":           strOr(data["query"], ""),
				"label":        strings.Join(parts, " "),
				"country_code": strOr(data["countryCode"], ""),
				"country":      strOr(data["country"], ""),
				"region":       strOr(data["regionName"], ""),
				"city":         strOr(data["city"], ""),
				"country_en":   countryEn,
				"region_en":    regionEn,
				"city_en":      cityEn,
				"org":          org,
				"isp":          strOr(data["isp"], ""),
				"ip_type":      ipType,
				"latency_ms":   time.Since(started).Milliseconds(),
				"lat":          numOr(data["lat"], 0),
				"lon":          numOr(data["lon"], 0),
			}
		}
	}
	if data, err := get("https://ipwho.is/"); err == nil {
		if ok, _ := data["success"].(bool); ok {
			conn, _ := data["connection"].(map[string]any)
			parts := make([]string, 0, 4)
			for _, v := range []any{data["country"], data["region"], data["city"], conn["isp"], conn["org"]} {
				if part := strOr(v, ""); part != "" {
					parts = append(parts, part)
				}
			}
			ipType := ""
			if sec, ok := data["security"].(map[string]any); ok {
				if hosting, _ := sec["hosting"].(bool); hosting {
					ipType = "机房"
				} else if proxyFlag, _ := sec["proxy"].(bool); proxyFlag {
					ipType = "代理"
				} else {
					ipType = "住宅"
				}
			}
			org := strOr(conn["org"], "")
			if org == "" {
				org = strOr(conn["isp"], "")
			}
			return map[string]any{
				"ip":           strOr(data["ip"], ""),
				"label":        strings.Join(parts, " "),
				"country_code": strOr(data["country_code"], ""),
				"country":      strOr(data["country"], ""),
				"region":       strOr(data["region"], ""),
				"city":         strOr(data["city"], ""),
				// ipwho.is 本来就回英文地名，*_en 直接同值。
				"country_en": strOr(data["country"], ""),
				"region_en":  strOr(data["region"], ""),
				"city_en":    strOr(data["city"], ""),
				"org":        org,
				"isp":        strOr(conn["isp"], ""),
				"ip_type":    ipType,
				"latency_ms": time.Since(started).Milliseconds(),
				"lat":        numOr(data["latitude"], 0),
				"lon":        numOr(data["longitude"], 0),
			}
		}
	}
	return nil
}

func (s *appState) egress(refresh bool) map[string]any {
	s.egressMu.Lock()
	if !refresh && s.egressData != nil && time.Since(s.egressAt) < 300*time.Second {
		data := s.egressData
		s.egressMu.Unlock()
		return data
	}
	s.egressMu.Unlock()

	configs := s.ctlGet("/configs")
	if configs == nil {
		configs = map[string]any{}
	}
	port := int64Or(configs["mixed-port"], 0)
	if port == 0 {
		port = int64Or(configs["port"], 7890)
	}
	if port == 0 {
		port = 7890
	}
	// 直连/代理两路并发查，最长约 8 秒而不是串行 16 秒
	var proxied, direct any
	done := make(chan struct{}, 2)
	go func() {
		if s.isRunning() {
			if v := s.lookupIP(fmt.Sprintf("http://127.0.0.1:%d", port)); v != nil {
				proxied = v
			}
		}
		done <- struct{}{}
	}()
	go func() {
		if v := s.lookupIP(""); v != nil {
			direct = v
		}
		done <- struct{}{}
	}()
	<-done
	<-done
	data := map[string]any{"direct": direct, "proxied": proxied}
	// 失败结果不缓存 5 分钟：瞬时抖动后下次打开应能重试
	if direct != nil || proxied != nil {
		s.egressMu.Lock()
		s.egressAt = time.Now()
		s.egressData = data
		s.egressMu.Unlock()
	}
	return data
}

// triggerRestartAndWait 重启并等动作完成：以前只看 busy 标志，
// RestartVPN 若被服务竞态吞掉（旧进程没换）也报成功，保存/切配置
// 后新配置不生效、必须手动关开。现在校验内核代次/pid 真变了，
// 没变自动再重启一次，仍没变明示失败。内核未运行只切换不启动。
func (s *appState) triggerRestartAndWait(timeout time.Duration) (bool, error) {
	if !s.isRunning() {
		return false, nil
	}
	for attempt := 0; attempt < 2; attempt++ {
		genBefore := s.coreGen.Load()
		pidBefore := s.corePID()
		s.triggerRestart()
		deadline := time.Now().Add(timeout)
		for time.Now().Before(deadline) {
			if !s.coreActionBusy.Load() && !s.restartPending.Load() {
				s.pendingMu.Lock()
				lastErr := s.lastCoreErr
				s.pendingMu.Unlock()
				if lastErr != "" {
					return true, errors.New("内核重启失败: " + lastErr)
				}
				if !s.isRunning() {
					return true, errors.New("内核重启后未运行，请查看日志")
				}
				// 真进程校验：pid>0 说明是外部内核子进程，代次与
				// pid 都没变 = 重启被吞、还在跑旧配置。
				if pidBefore > 0 && s.coreGen.Load() == genBefore && s.corePID() == pidBefore {
					break
				}
				// 进程换了不等于节点就绪：dance-rs controller 先起、
				// http provider 后台逐个填充，重启立刻报成功时国外组
				// 可能还是 0 节点/选中节点不存在，流量进空组全超时，
				// 手动关开因间隔+provider 缓存热了才正常。等节点填充
				// 确认（或超时明示）才报重启成功。
				if err := s.waitNodesReady(nodesReadyWait); err != nil {
					return true, err
				}
				s.invalidateProxyGroupsCache()
				return true, nil
			}
			time.Sleep(100 * time.Millisecond)
		}
		if time.Now().After(deadline) {
			return true, errors.New("内核重启超时，请查看日志")
		}
		s.appendLog("warn", "[app] 重启未换进程（旧配置仍在跑），自动重试一次")
	}
	return true, errors.New("内核重启未生效（进程未更换，新配置未加载），请手动停止再启动")
}

// nodesReadyWait 重启后等 provider 节点填充的上限。var 便于单测缩短。
var nodesReadyWait = 20 * time.Second

// activeProviderNames 读当前配置的 proxy-providers 名单。无 provider
// 的配置（纯内联节点）重启后节点立即可用，不必等。
func (s *appState) activeProviderNames() []string {
	raw, err := os.ReadFile(s.activePath)
	if err != nil {
		return nil
	}
	var doc map[string]any
	if yaml.Unmarshal(raw, &doc) != nil || doc == nil {
		return nil
	}
	providers, _ := doc["proxy-providers"].(map[string]any)
	names := make([]string, 0, len(providers))
	for name := range providers {
		names = append(names, name)
	}
	sort.Strings(names)
	return names
}

// nodesReady 判定代理组是否已填充：有 provider 时任一非 GLOBAL 组
// 为空、或选中节点不在成员里，都算未就绪（流量进空组必超时）。
// GLOBAL 是合成组、成员含全部组名，不参与判定。
func nodesReady(groups []proxyGroupItem, hasProviders bool) bool {
	if !hasProviders || len(groups) == 0 {
		return true
	}
	for _, g := range groups {
		if g.Name == "GLOBAL" {
			continue
		}
		if len(g.All) == 0 {
			return false
		}
		if g.Now != "" {
			found := false
			for _, m := range g.All {
				if m == g.Now {
					found = true
					break
				}
			}
			if !found {
				return false
			}
		}
	}
	return true
}

// waitNodesReady 轮询内核 /proxies 等 provider 填充完成；中途主动
// PUT /providers/proxies/{name} 触发一次刷新（provider 首拉失败
// 时不等 interval 干等）。控制接口始终无响应时不误报失败——
// controller 就绪已由启动路径校验，这里只管节点填充。
func (s *appState) waitNodesReady(timeout time.Duration) error {
	providers := s.activeProviderNames()
	if len(providers) == 0 {
		return nil
	}
	deadline := time.Now().Add(timeout)
	nextRefresh := time.Now().Add(2 * time.Second)
	sawProxies := false
	for {
		if resp := s.ctlGet("/proxies"); resp != nil {
			sawProxies = true
			if raw, err := json.Marshal(resp["proxies"]); err == nil {
				groups, _ := trimProxyGroups(raw)
				if nodesReady(groups, true) {
					return nil
				}
			}
		}
		if time.Now().After(deadline) {
			if !sawProxies {
				return nil
			}
			return errors.New("内核已重启但节点未就绪（provider 未填充，代理组为空），请稍后刷新订阅或查看日志")
		}
		// 首拉失败不等 interval：每 8 秒主动触发一次刷新重试，
		// 直到填充或超时（旧逻辑只触发一次，失败就干等）。
		if time.Now().After(nextRefresh) {
			nextRefresh = time.Now().Add(8 * time.Second)
			for _, name := range providers {
				s.ctlPutProviderRefresh(name)
			}
		}
		time.Sleep(500 * time.Millisecond)
	}
}

func (s *appState) ctlPutProviderRefresh(name string) {
	req, err := http.NewRequest(http.MethodPut,
		fmt.Sprintf("http://%s:%d/providers/proxies/%s", ctlHost, ctlPort, url.PathEscape(name)), nil)
	if err != nil {
		return
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	resp, err := ctlHTTPClient.Do(req)
	if err == nil {
		_, _ = io.Copy(io.Discard, resp.Body)
		resp.Body.Close()
	}
}
