// Package mobilebox embeds the mihomo core and the Mihomo Box HTTP API so the
// Android application can run everything in a single process. The VpnService
// creates a TUN file descriptor and hands it to CoreStart in TUN takeover
// mode; eBPF/TProxy modes start the core without a TUN fd. This
// package serves the local HTTP API (127.0.0.1) for the native
// Android shell; there is no web UI.
package mobilebox

import (
	"crypto/rand"
	"crypto/sha256"
	"embed"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"gopkg.in/yaml.v3"
)

//go:embed seed.yaml preset
var embedded embed.FS

// ctlPort 是 var 而非常量：单测要把控制接口指向本地桩服务器。
var ctlPort = 19090

const (
	ctlHost  = "127.0.0.1"
	tunAddr4 = "172.19.0.1/30"
	tunAddr6 = "fdfe:dcba:9876::1/126"
	seedName = "默认配置"
	timeFmt  = "2006-01-02 15:04"
	clockFmt = "15:04:05"
	maxLogs  = 1000
	httpHost = "127.0.0.1"
)

// chinaZone is Beijing time (UTC+8, no DST). Go on Android has no zoneinfo
// and falls back to UTC, so every formatted clock in the backend (overlay
// t1/t2, log timestamps, updated_at, carrier request timestamps) ran 8
// hours behind. Pin Local to China time; Unix timestamps are unaffected.
var chinaZone = time.FixedZone("CST", 8*60*60)

func init() {
	time.Local = chinaZone
}

// Callbacks lets the Go backend ask the Android host to bring the VPN up or
// down. Implementations are supplied from Kotlin through SetCallbacks.
type Callbacks interface {
	StartVPN() error
	StopVPN() error
	RestartVPN() error
}

type logEntry struct {
	ID    int    `json:"id"`
	Time  string `json:"time"`
	Level string `json:"level"`
	Msg   string `json:"msg"`
}

type appState struct {
	mu        sync.Mutex
	initMu    sync.Mutex // 串行化 Init，避免并发重复初始化/起第二个 server
	profileMu sync.Mutex // 串行化配置文件操作（activate/remove/rename/refresh/raw）
	// 订阅自动更新（maybeAutoRefreshProfiles，挂 2 分钟 janitor ticker）：
	// busy 防重入，attempt 记录上次尝试时间做失败退避，仅调度 goroutine 访问。
	autoRefreshBusy    atomic.Bool
	autoRefreshAttempt map[string]time.Time
	// quotaFetch 抓 subscription-userinfo 的接缝：nil 走真实 HTTP，
	// 测试注入假响应，避免保存 provider 的用例打外网。
	quotaFetch  func(rawURL, ua string) (*userInfo, error)
	initialized bool
	dataDir     string
	configDir   string
	profilesDir string
	activePath  string
	statePath   string
	indexPath   string
	coresDir    string
	coreIndex   string
	cores       []coreEntry
	presetMu    sync.Mutex
	unicomMu    sync.Mutex
	overlayMu   sync.Mutex
	// 流量通知原版更新状态（overlayMu 保护）：安卓每 15 秒刷新
	// 通知文字，后端按 interval_min（默认 5 分钟）决定是否重查
	// 运营商；失败后最快 60 秒重试，重启流量通知强制查一次。
	overlayLastQueryAt time.Time
	overlayLastFailAt  time.Time
	overlayForceQuery  bool
	overlayBusy        atomic.Bool // 运营商查询单飞：在途时直接回缓存，不排队
	meta               map[string]map[string]any
	profileState       map[string]any
	cb                 Callbacks
	server             *http.Server
	port               int
	secret             string

	coreMu         sync.Mutex
	running        bool
	runningFlag    atomic.Bool
	coreActionBusy atomic.Bool
	coreGen        atomic.Uint64 // 内核进程代次：每次真启动成功 +1，重启校验进程真换了
	restartPending atomic.Bool
	pendingMu      sync.Mutex
	pendingAction  string // 忙时排队的 start/stop/restart，当前动作后补跑
	lastCoreErr    string // 最近一次 core action 失败原因（pendingMu 保护）
	startedAt      time.Time
	lastFD         int
	cpuPID         int // CPU 采样对应的内核 pid，换进程必须重建基线
	cpuTicks       int64
	cpuAt          time.Time
	cpuHist        []float64 // 最近 3 次 CPU 采样（滑动平均，coreMu 保护）

	// overview 控制接口缓存：/configs、/version 30 秒，/connections 汇总 10 秒，
	// 避免 UI 轮询每轮都打内核控制接口。PATCH configs 与内核启停时失效。
	ovMu              sync.Mutex
	ovConfigs         map[string]any
	ovConfigsAt       time.Time
	ovVersion         map[string]any
	ovVersionAt       time.Time
	ovConns           connSummary
	ovConnsAt         time.Time
	pgMu              sync.Mutex // 代理组缓存字段短锁（不持有抓取，见 proxy_groups.go SWR）
	pgFetchMu         sync.Mutex // 代理组抓取单飞：同步/后台刷新共用，一次只打一趟内核
	pgCache           []byte
	pgCacheAt         time.Time
	pgCacheGrps       int            // pgCache 里的组数（空结果不覆盖非空缓存的判据）
	pgCacheMembers    int            // pgCache 里各组成员总数（不完整/缩水结果不覆盖更全缓存的判据）
	pgCacheGroupSizes map[string]int // pgCache 每组成员数：单组变空判缩水，不被总数抵消
	pgCacheIncomplete bool           // pgCache 是不完整结果（有组为空，provider 还在后台填充）
	pgDirty           bool           // 已失效（选节点/切模式/启停）：下次请求同步刷新，不回旧值
	pgGen             uint64         // 失效代次：抓取途中被失效的结果不落缓存
	pgRefreshing      bool           // 后台 SWR 刷新进行中（防重复触发）
	pgEmptyN          int            // 连续抓到空组次数（真空配置的接受判据，见 proxy_groups.go）
	pgEmptySince      time.Time      // 本轮连续空组的首次时间
	pgDiskStale       bool           // pgCache 来自磁盘（进程重启后首显）：先回旧值+后台刷新
	pgDiskHash        string         // 已落盘 payload 的哈希（没变不重复写盘）
	// 订阅列表指纹缓存：文件/meta/active 指纹不变直接回副本，
	// 不再每回解析全部配置找主条目+读修改层（见 listProfiles）。
	listMu    sync.Mutex
	listFP    string
	listCache map[string]any
	// provider 配额缓存：/providers/proxies 30 秒单飞，避免配额
	// 兜底每回打内核；invalidateOvCache（启停/重启/切模式）失效。
	pqMu    sync.Mutex
	pqCache map[string]int64
	pqAt    time.Time
	tsMu    sync.Mutex // 首页实时流量单飞（缓存复用 ovConns，见 trafficSummary）
	ext     extCoreState

	logMu  sync.Mutex
	logs   []logEntry
	logSeq int

	egressMu   sync.Mutex
	egressAt   time.Time
	egressData map[string]any
}

var st = &appState{port: 18080}

// Init prepares the data directory, seeds the default profile, drains mihomo
// logs and starts the local HTTP server. It is safe to call more than once.
func Init(dataDir string) error {
	st.initMu.Lock()
	defer st.initMu.Unlock()
	st.mu.Lock()
	if st.initialized {
		st.mu.Unlock()
		return nil
	}
	if strings.TrimSpace(dataDir) == "" {
		st.mu.Unlock()
		return errors.New("empty data dir")
	}
	st.dataDir = dataDir
	st.configDir = filepath.Join(dataDir, "config")
	st.profilesDir = filepath.Join(dataDir, "profiles")
	st.activePath = filepath.Join(st.configDir, "active.yaml")
	st.statePath = filepath.Join(st.configDir, "state.json")
	st.indexPath = filepath.Join(st.profilesDir, "index.json")
	st.coresDir = filepath.Join(dataDir, "cores")
	st.coreIndex = filepath.Join(st.coresDir, "index.json")
	st.meta = map[string]map[string]any{}
	st.profileState = map[string]any{}
	st.secret = randomSecret()
	st.mu.Unlock()

	for _, dir := range []string{st.configDir, st.profilesDir, st.coresDir} {
		if err := os.MkdirAll(dir, 0o700); err != nil {
			return err
		}
	}
	st.loadState()
	st.initCores()
	st.syncPresetUpdates()
	go st.warmPresets()
	applyMemoryProfile(st.memoryMode())
	st.startMemoryJanitor()
	initResources(st.configDir)
	if _, err := os.Stat(st.activePath); os.IsNotExist(err) {
		if seed, err := embedded.ReadFile("seed.yaml"); err == nil {
			_ = os.WriteFile(st.activePath, seed, 0o600)
		}
	}
	st.initProfiles()
	st.migrateHostToOriginal()

	if err := st.listen(); err != nil {
		return err
	}

	st.mu.Lock()
	st.initialized = true
	st.mu.Unlock()
	return nil
}

// SetCallbacks registers the Android VPN host. Passing nil disables the hook.
func SetCallbacks(cb Callbacks) {
	st.mu.Lock()
	st.cb = cb
	st.mu.Unlock()
}

func (s *appState) callbacks() Callbacks {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.cb
}

// Port returns the port the local HTTP server is listening on.
func Port() int {
	st.mu.Lock()
	defer st.mu.Unlock()
	return st.port
}

// Running reports whether the in-process mihomo core is active.
func Running() bool {
	return st.isRunning()
}

// TakeoverMode returns the persisted takeover mode ("tun"/"ebpf"/"tproxy").
// Android host reads this as the single source of truth when deciding
// whether to establish the VPN TUN: the native UI writes the mode only
// to the Go side, so the old SharedPreferences mirror could go stale and
// leave a TUN black hole (or refuse to start) after switching modes.
func TakeoverMode() string {
	return st.takeoverMode()
}

// VpnSettings returns the five VPN switches as JSON for the Android
// host building the TUN (bypass_private/allow_bypass/dns_hijack/
// system_proxy/allow_ipv6) plus mixed_port for the system HTTP proxy.
func VpnSettings() string {
	out := st.vpnSettings()
	port := 7890
	if raw, err := os.ReadFile(st.activePath); err == nil {
		var doc map[string]any
		if yaml.Unmarshal(raw, &doc) == nil {
			if v := int64Or(doc["mixed-port"], 0); v > 0 {
				port = int(v)
			} else if v := int64Or(doc["port"], 0); v > 0 {
				port = int(v)
			}
		}
	}
	out["mixed_port"] = port
	raw, _ := json.Marshal(out)
	return string(raw)
}

// isRunning must never block: the Android host polls it while coreMu may be
// held for seconds during external-core startup, and blocking here used to
// stall VPN start/stop until the UI request timed out.
func (s *appState) isRunning() bool {
	return s.runningFlag.Load()
}

func (s *appState) setRunning(v bool) {
	s.running = v
	s.runningFlag.Store(v)
}

// CoreStart starts mihomo with the supplied TUN file descriptor. The fd is
// owned by the VPN service; mihomo duplicates it for its gVisor stack.
func CoreStart(fd int) error {
	return st.startCore(fd)
}

// CoreStop shuts the mihomo core down.
func CoreStop() {
	st.stopCore()
}

// LogLine appends a message from the Android host to the shared log buffer so
// it is visible in the in-app log viewer.
func LogLine(level, msg string) {
	if level == "" {
		level = "info"
	}
	st.appendLog(level, "[app] "+msg)
}

func randomSecret() string {
	buf := make([]byte, 18)
	if _, err := rand.Read(buf); err != nil {
		return "mihomobox-secret"
	}
	return hex.EncodeToString(buf)
}

// ---------------------------------------------------------------- persistence

func (s *appState) loadState() {
	if raw, err := os.ReadFile(s.indexPath); err == nil {
		meta := map[string]map[string]any{}
		if json.Unmarshal(raw, &meta) == nil {
			s.meta = meta
		}
	}
	if raw, err := os.ReadFile(s.statePath); err == nil {
		state := map[string]any{}
		if json.Unmarshal(raw, &state) == nil {
			s.profileState = state
		}
	}
}

// writeFileAtomic writes via a temp file + rename so a process kill
// mid-write cannot truncate the previous good file (credentials/state
// were silently lost that way). Errors are logged, not swallowed mute.
func (s *appState) writeFileAtomic(path string, raw []byte) {
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, raw, 0o600); err != nil {
		s.appendLog("error", "[app] save "+filepath.Base(path)+" failed: "+err.Error())
		return
	}
	if err := os.Rename(tmp, path); err != nil {
		_ = os.Remove(tmp)
		s.appendLog("error", "[app] save "+filepath.Base(path)+" failed: "+err.Error())
	}
}

func (s *appState) saveMeta() {
	raw, err := json.MarshalIndent(s.meta, "", "  ")
	if err == nil {
		s.writeFileAtomic(s.indexPath, raw)
	}
}

func (s *appState) saveState() {
	raw, err := json.MarshalIndent(s.profileState, "", "  ")
	if err == nil {
		s.writeFileAtomic(s.statePath, raw)
	}
}

// activeName reads profileState under s.mu; unlocked map reads raced
// with writers and could fatal-crash the process (concurrent map
// read/write). Callers already holding s.mu must use activeNameLocked.
func (s *appState) activeName() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.activeNameLocked()
}

func (s *appState) activeNameLocked() string {
	if v, ok := s.profileState["active"].(string); ok {
		return v
	}
	return ""
}

func (s *appState) initProfiles() {
	s.mu.Lock()
	defer s.mu.Unlock()
	if entries, err := os.ReadDir(s.profilesDir); err == nil {
		for _, e := range entries {
			if !e.IsDir() && strings.HasSuffix(e.Name(), ".yaml") {
				return
			}
		}
	}
	if raw, err := os.ReadFile(s.activePath); err == nil {
		_ = os.WriteFile(filepath.Join(s.profilesDir, seedName+".yaml"), raw, 0o600)
	}
	s.meta[seedName] = map[string]any{"source_url": "", "updated_at": time.Now().Format(timeFmt)}
	s.profileState["active"] = seedName
	s.saveMeta()
	s.saveState()
}

// ---------------------------------------------------------------- log capture

func (s *appState) appendLog(level, msg string) {
	if level == "warn" {
		level = "warning"
	}
	s.logMu.Lock()
	defer s.logMu.Unlock()
	s.logSeq++
	s.logs = append(s.logs, logEntry{
		ID:    s.logSeq,
		Time:  time.Now().Format(clockFmt),
		Level: level,
		Msg:   msg,
	})
	if len(s.logs) > maxLogs {
		s.logs = s.logs[len(s.logs)-maxLogs:]
	}
}

// ---------------------------------------------------------------- core control

func (s *appState) startCore(fd int) error {
	s.coreMu.Lock()
	defer s.coreMu.Unlock()
	if s.running {
		return nil
	}
	if fd <= 0 && s.takeoverMode() == "tun" {
		return errors.New("无效的 TUN 文件描述符")
	}
	entry, ok := s.selectedCore()
	if !ok {
		return errors.New("没有可用的内核，请在设置 → 内核管理中导入")
	}
	if err := s.startExternalCore(fd, entry); err != nil {
		return err
	}
	// 首启/重装后 provider 节点后台首拉：不等就绪用户只看到空组
	// 半天没节点。后台等填充（中途主动触发刷新不等 interval），
	// 就绪失效代理组缓存并记日志，超时明示拉取失败。
	go func() {
		if len(s.activeProviderNames()) == 0 {
			return
		}
		s.appendLog("info", "[app] 节点拉取中（provider 首拉/刷新）…")
		if err := s.waitNodesReady(45 * time.Second); err != nil {
			s.appendLog("warn", "[app] 节点拉取未就绪："+err.Error())
			return
		}
		s.invalidateProxyGroupsCache()
		s.appendLog("info", "[app] 节点已就绪")
	}()
	return nil
}

func (s *appState) stopCore() {
	s.coreMu.Lock()
	defer s.coreMu.Unlock()
	if !s.running {
		// 内核已死但 TProxy 规则可能残留（死亡清理失败），停机再清一次，
		// 否则规则指向死端口全机断网。
		if s.ext.rules {
			s.cleanupTproxyRulesLocked()
		}
		return
	}
	if s.ext.cmd != nil {
		s.killExternalCoreLocked()
		s.setRunning(false)
		s.startedAt = time.Time{}
		s.lastFD = 0
		s.cpuPID = 0
		s.cpuTicks = 0
		s.cpuAt = time.Time{}
		s.cpuHist = nil
		s.appendLog("info", "external core stopped")
		go releaseOSMemory()
		return
	}
	s.setRunning(false)
	s.startedAt = time.Time{}
	s.lastFD = 0
	s.cpuPID = 0
	s.cpuTicks = 0
	s.cpuAt = time.Time{}
	s.cpuHist = nil
	s.appendLog("info", "mihomo core stopped")
	go releaseOSMemory()
}

func (s *appState) restartCore(fd int) error {
	s.stopCore()
	time.Sleep(250 * time.Millisecond)
	return s.startCore(fd)
}

// normalizeTakeoverMode maps the persisted choice to a takeover mode:
// "tun" (system VPN TUN), "ebpf" (eBPF redirect into the TProxy inbound) or
// "tproxy" (TProxy inbound only, traffic redirected by iptables). Legacy
// Legacy TUN-stack values ("mips"/"gvisor"/"mixed"/"system") and anything
// unknown mean TUN.
func normalizeTakeoverMode(v any) string {
	raw, _ := v.(string)
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "ebpf":
		return "ebpf"
	case "tproxy":
		return "tproxy"
	default:
		return "tun"
	}
}

// takeoverMode returns the persisted takeover mode. The profileState key
// keeps its legacy name "tun_stack" so old saves migrate in place.
func (s *appState) takeoverMode() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return normalizeTakeoverMode(s.profileState["tun_stack"])
}

// normalizeTunStackType maps the persisted TUN stack choice to "mips"
// (default), "system" or "mixed". Only used in TUN takeover mode.
// mixed: 内核 TCP+UDP 都进 smoltcp 协议栈；system: TCP 交手机内核终止
// （NAT 改写）、UDP 直通；mips: TCP 进栈、UDP 直通。旧 gvisor 已由
// system 替换，旧保存值直接迁移到 system。
func normalizeTunStackType(v any) string {
	raw, _ := v.(string)
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "gvisor", "system":
		return "system"
	case "mixed":
		return "mixed"
	}
	return "mips"
}

// tunStackType returns the persisted TUN stack ("mips"/"system"/"mixed") chosen on
// the home page. Old saves kept the stack in "tun_stack" itself, so fall back
// to that when the new key is absent.
func (s *appState) tunStackType() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	if v, ok := s.profileState["tun_stack_type"]; ok {
		return normalizeTunStackType(v)
	}
	return normalizeTunStackType(s.profileState["tun_stack"])
}

type patchOptions struct {
	controller string
	secret     string
	mode       string
	overrides  map[string]any
	host       string
	syncSNI    bool
	kernel     map[string]any
	tunStack   string // TUN 接管时的栈：mips（默认）/ system / mixed
	bypassUID  int    // eBPF 绕过 App 自身 uid（防后端流量回环），0=不下发
	ebpfCgroup string // root 探测到的 cgroup v2 路径，用户没写时下发
	// importedCore 表示这次跑的是用户导入的内核（mihomo 系），不是内置
	// Dance RS：mips 是 Dance RS 专有栈名、mihomo 不认，且 mihomo 没有
	// 内置 GeoIP/GeoSite 数据，配置要按它能离线启动的样子下发。
	importedCore bool
	geoipDat     bool   // 配置目录已有 geoip.dat（geodata-mode 可保留）
	probeURL     string // 自定义测速地址，空=内置 1.1.1.1（组/health-check 缺 url 时补）
	dnsHijack    *bool  // VPN 设置 DNS 劫持，nil=默认开（补 any:53）
	allowIpv6    *bool  // VPN 设置允许 IPv6，nil=跟随配置/默认开
}

// patchConfig injects the takeover fields for the given mode ("tun",
// "ebpf" or "tproxy"; legacy stack names mean TUN) into the active profile
// without touching the stored YAML.
func patchConfig(raw []byte, fd int, mode string) ([]byte, error) {
	return patchConfigWith(raw, fd, mode, patchOptions{})
}

// kernelGroupConfigured reports whether one kernel-settings group (DNS or
// sniffer) was saved from the app. New saves carry dns_configured /
// sniffer_configured separately (per-tab merge); old saves only have the
// shared configured flag, which then applies to both groups. With no flag
// at all, a present settings map counts as configured (legacy behaviour).
func kernelGroupConfigured(ks map[string]any, key string) bool {
	if len(ks) == 0 {
		return false
	}
	if v, ok := ks[key].(bool); ok {
		return v
	}
	if v, ok := ks["configured"].(bool); ok {
		return v
	}
	return true
}

// applyKernelSettings overlays the app-level DNS / sniffer settings on a
// config. DNS and sniffer apply independently: a group the user never saved
// (per-tab) leaves the profile's own section untouched.
func applyKernelSettings(doc map[string]any, ks map[string]any) {
	// 选项组只在用户明确保存过时下发：没保存过不拿内置默认
	// （阻止 QUIC/跳过证书）盖配置，有配置必须走配置。
	if kernelGroupConfigured(ks, "options_configured") {
		applyKernelOptions(doc, ks)
	}
	if len(ks) == 0 {
		return
	}
	if kernelGroupConfigured(ks, "dns_configured") {
		applyKernelDNS(doc, ks)
	}
	if kernelGroupConfigured(ks, "sniffer_configured") {
		applyKernelSniffer(doc, ks)
	}
}

func applyKernelDNS(doc map[string]any, ks map[string]any) {
	dns, _ := doc["dns"].(map[string]any)
	if dns == nil {
		dns = map[string]any{}
	}
	if v, ok := ks["dns_enable"].(bool); ok {
		dns["enable"] = v
	}
	if mode, ok := ks["dns_mode"].(string); ok && mode != "" {
		delete(dns, "fake-ip")
		dns["enhanced-mode"] = mode
	}
	if v, ok := ks["fake_ip_range"].(string); ok && strings.TrimSpace(v) != "" {
		dns["fake-ip-range"] = strings.TrimSpace(v)
	}
	if v, ok := ks["fake_ip_range6"].(string); ok && strings.TrimSpace(v) != "" {
		dns["fake-ip-range6"] = strings.TrimSpace(v)
	}
	// 空值不清配置：存档里 nameserver/fallback/filter 为空表、policy
	// 为空 map 多半是界面默认值回填，不是用户要删配置的国外分流。
	// 有配置必须走配置，空存档不覆盖（2027-01-01 国外无网修复）。
	if v, ok := ks["nameserver"].([]any); ok && len(v) > 0 {
		dns["nameserver"] = v
	}
	if v, ok := ks["fallback"].([]any); ok && len(v) > 0 {
		dns["fallback"] = v
	}
	if v, ok := ks["fake_ip_filter"].([]any); ok && len(v) > 0 {
		dns["fake-ip-filter"] = stripFakeIPFilterPrefixes(v)
	}
	if v, ok := ks["respect_rules"].(bool); ok && v {
		dns["respect-rules"] = true
	}
	if policy, ok := ks["nameserver_policy"].(map[string]any); ok && len(policy) > 0 {
		dns["nameserver-policy"] = policy
	}
	doc["dns"] = dns
}

// stripFakeIPFilterPrefixes removes the "+." / "*." wildcard prefixes users
// copy from rules / nameserver-policy: fake-ip-filter entries are plain
// domain suffixes, and the prefixed form never matches in the core.
func stripFakeIPFilterPrefixes(v any) any {
	arr, ok := v.([]any)
	if !ok {
		return v
	}
	out := make([]any, 0, len(arr))
	for _, item := range arr {
		str, ok := item.(string)
		if !ok {
			out = append(out, item)
			continue
		}
		str = strings.TrimSpace(str)
		str = strings.TrimPrefix(str, "+.")
		str = strings.TrimPrefix(str, "*.")
		if str != "" {
			out = append(out, str)
		}
	}
	return out
}

func applyKernelSniffer(doc map[string]any, ks map[string]any) {
	on, ok := ks["sniffer_enable"].(bool)
	if !ok {
		return
	}
	// 合并而非整段替换：配置的 parse-pure-ip / force-dns-mapping /
	// skip-domain / force-domain 等域名项保留，App 设置只覆盖
	// enable / override-destination / sniff 协议端口。
	sniff, _ := doc["sniffer"].(map[string]any)
	if sniff == nil {
		sniff = map[string]any{}
	}
	if !on {
		sniff["enable"] = false
		doc["sniffer"] = sniff
		return
	}
	sniff["enable"] = true
	if v, ok := ks["sniffer_override"].(bool); ok {
		sniff["override-destination"] = v
	}
	ports := map[string]any{}
	if v, _ := ks["sniff_tls"].(bool); v {
		ports["TLS"] = []any{443}
	}
	if v, _ := ks["sniff_http"].(bool); v {
		ports["HTTP"] = []any{80}
	}
	if v, _ := ks["sniff_quic"].(bool); v {
		ports["QUIC"] = []any{443}
	}
	// 始终写 sniff，配置里的旧 sniff 不能复活。但协议全关时不能只写
	// 空 map：Dance RS 把空 sniff 当缺省（TLS 443 / HTTP 80 照嗅），
	// 全关就成了假开关——全关等价于不嗅探，直接关 enable。
	sniff["sniff"] = ports
	if len(ports) == 0 {
		sniff["enable"] = false
	}
	doc["sniffer"] = sniff
}

// applyKernelOptions 下发设置 → 选项：
//   - 跳过服务器证书验证：全部内联节点写 skip-cert-verify，订阅节点经
//     provider override-expr 同步（关时写 false，覆盖订阅自带的 true）。
//   - HTTP/2：开时全部节点 ALPN 置 [h2, http/1.1]；关时不动配置原值。
//   - 阻止 QUIC：规则最前面插 AND,((NETWORK,UDP),(DST-PORT,443)),REJECT
//     （规则模式生效；全局/直连模式内核不走规则）。关时不插，配置自带
//     的同类规则不动。
//   - 本机未信任时也解密：内核没有 MITM，不下发，前端禁用如实标注。
//
// 仅 options_configured 时调用（用户明确开启覆盖）；组内未写项按
// 界面默认值。
func applyKernelOptions(doc map[string]any, ks map[string]any) {
	optBool := func(key string, def bool) bool {
		if v, ok := ks[key].(bool); ok {
			return v
		}
		return def
	}
	skipCert := optBool("opt_skip_cert_verify", false)
	http2 := optBool("opt_http2", false)
	if proxies, ok := doc["proxies"].([]any); ok {
		for _, item := range proxies {
			proxy, ok := item.(map[string]any)
			if !ok {
				continue
			}
			proxy["skip-cert-verify"] = skipCert
			if http2 {
				proxy["alpn"] = []any{"h2", "http/1.1"}
			}
		}
	}
	var exprs []string
	if skipCert {
		exprs = append(exprs, `.["skip-cert-verify"] = true`)
	} else {
		exprs = append(exprs, `.["skip-cert-verify"] = false`)
	}
	if http2 {
		exprs = append(exprs, `.alpn = ["h2", "http/1.1"]`)
	}
	appendProviderOverrideExprs(doc["proxy-providers"], exprs)
	if optBool("opt_block_quic", true) {
		rule := "AND,((NETWORK,UDP),(DST-PORT,443)),REJECT"
		var rules []any
		found := false
		if existing, ok := doc["rules"].([]any); ok {
			for _, r := range existing {
				if str, ok := r.(string); ok && str == rule {
					found = true
				}
				rules = append(rules, r)
			}
		}
		if !found {
			doc["rules"] = append([]any{rule}, rules...)
		}
	}
}

// appendProviderOverrideExprs 给每个 proxy-provider 追加 override-expr
// （已有规则保留、我们的在最后，同条不重复）。
func appendProviderOverrideExprs(providersRaw any, exprs []string) {
	if len(exprs) == 0 {
		return
	}
	providers, ok := providersRaw.(map[string]any)
	if !ok {
		return
	}
	for _, item := range providers {
		provider, ok := item.(map[string]any)
		if !ok {
			continue
		}
		override, _ := provider["override"].(map[string]any)
		if override == nil {
			override = map[string]any{}
			provider["override"] = override
		}
		var merged []any
		seen := map[string]bool{}
		switch existing := override["override-expr"].(type) {
		case string:
			if strings.TrimSpace(existing) != "" {
				merged = append(merged, existing)
				seen[existing] = true
			}
		case []any:
			for _, e := range existing {
				merged = append(merged, e)
				if str, ok := e.(string); ok {
					seen[str] = true
				}
			}
		}
		for _, e := range exprs {
			if !seen[e] {
				merged = append(merged, e)
			}
		}
		override["override-expr"] = merged
	}
}

// hostNodeShape is the transport/type shape both Host passes (runtime
// patch over map[string]any and write-into-original over yaml.Node)
// classify a node by, so the two never drift apart on coverage.
type hostNodeShape struct {
	Type, Network, Plugin, ObfsMode  string
	TLS, Reality                     bool
	HasWS, HasHTTP, HasH2            bool
	HasGRPC, HasXHTTP, HasUpgrade    bool
	HasDownload, HasNestedDownload   bool
	HasShadowTLSOpts                 bool
	ShadowTLSEnabled                 bool
	HasDelHost, HasDelHostUnderscore bool
}

// hostTarget is one field the custom Host stamps: a key path from the
// node root, the value to write, and whether the leaf key matches
// case-insensitively (headers.Host vs headers.host).
type hostTarget struct {
	Path  []string
	Value any
	CI    bool
	// OnlyIfAbsent marks defaults (http-opts path/method) that must not
	// overwrite a value the subscription already carries.
	OnlyIfAbsent bool
}

func normalizeHostNetwork(network string) string {
	switch strings.ToLower(strings.TrimSpace(network)) {
	case "ws", "websocket":
		return "ws"
	case "http":
		return "http"
	case "h2", "http2":
		return "h2"
	case "grpc", "gun":
		return "grpc"
	case "httpupgrade", "http-upgrade", "http_upgrade":
		return "httpupgrade"
	case "xhttp", "splithttp":
		return "xhttp"
	case "tcp", "raw", "none", "":
		return "tcp"
	default:
		return "unknown"
	}
}

// customHostTargets lists every Host/authority field the kernel actually
// reads for this node shape. Coverage: ws/http/h2/xhttp/httpupgrade
// transports (incl. xhttp download leg), plain http/cns top headers,
// ss v2ray-plugin, snell http obfs; with syncSNI also every SNI field
// (grpc authority rides on servername, anytls/hy2/tuic/hysteria sni,
// shadow-tls host/sni in all its spellings). Nodes with no Host concept
// (bare ss/socks5/wireguard/ssh/mieru/direct/dns) get nothing.
func customHostTargets(shape hostNodeShape, host string, syncSNI bool) []hostTarget {
	host = strings.TrimSpace(host)
	if host == "" {
		return nil
	}
	typ := strings.ToLower(strings.TrimSpace(shape.Type))
	network := normalizeHostNetwork(shape.Network)
	var out []hostTarget
	add := func(value any, ci bool, path ...string) {
		out = append(out, hostTarget{Path: path, Value: value, CI: ci})
	}
	addHost := func(path ...string) { add(host, true, path...) }
	addHostList := func(path ...string) { add([]any{host}, true, path...) }
	syncTop := false

	switch typ {
	case "http", "cns":
		addHost("headers", "Host")
		if typ == "http" {
			if shape.HasDelHost {
				add(false, false, "del-host")
			}
			if shape.HasDelHostUnderscore {
				add(false, false, "del_host")
			}
		}
		syncTop = syncSNI
	case "vmess", "vless", "trojan":
		// Explicit network wins over residual opts of another transport
		// (kernel only reads the selected one); absent/tcp network means
		// the opts present are the transport, so stamp every present one.
		transports := map[string]bool{}
		if network != "tcp" && network != "unknown" {
			transports[network] = true
		} else {
			if shape.HasWS {
				transports["ws"] = true
			}
			if shape.HasHTTP {
				transports["http"] = true
			}
			if shape.HasH2 {
				transports["h2"] = true
			}
			if shape.HasXHTTP {
				transports["xhttp"] = true
			}
			if shape.HasUpgrade {
				transports["httpupgrade"] = true
			}
			if shape.HasGRPC {
				transports["grpc"] = true
			}
		}
		// VMess sends the http masquerade request whenever http-opts is
		// present, even under ws; stamp it too or that Host stays old.
		if typ == "vmess" && shape.HasHTTP {
			transports["http"] = true
		}
		if transports["ws"] {
			addHost("ws-opts", "headers", "Host")
		}
		if transports["http"] && typ != "trojan" {
			out = append(out,
				hostTarget{Path: []string{"http-opts", "path"}, Value: []any{"/"}, OnlyIfAbsent: true},
				hostTarget{Path: []string{"http-opts", "method"}, Value: "GET", OnlyIfAbsent: true},
			)
			addHostList("http-opts", "headers", "Host")
		}
		if transports["h2"] {
			add([]any{host}, false, "h2-opts", "host")
			addHostList("h2-opts", "headers", "Host")
		}
		if transports["xhttp"] {
			add(host, false, "xhttp-opts", "host")
			addHost("xhttp-opts", "headers", "Host")
			if shape.HasDownload {
				add(host, false, "xhttp-opts", "download-settings", "host")
				addHost("xhttp-opts", "download-settings", "headers", "Host")
				if shape.HasNestedDownload {
					add(host, false, "xhttp-opts", "download-settings", "xhttp-opts", "host")
					addHost("xhttp-opts", "download-settings", "xhttp-opts", "headers", "Host")
				}
				if syncSNI {
					add(host, false, "xhttp-opts", "download-settings", "servername")
					add(host, false, "xhttp-opts", "download-settings", "sni")
				}
			}
		}
		if transports["httpupgrade"] {
			add(host, false, "http-upgrade-opts", "host")
			addHost("http-upgrade-opts", "headers", "Host")
		}
		syncTop = syncSNI && (len(transports) > 0 || shape.TLS || shape.Reality || typ == "trojan")
	case "ss", "shadowsocks":
		switch strings.ToLower(strings.TrimSpace(shape.Plugin)) {
		case "v2ray-plugin":
			add(host, false, "plugin-opts", "host")
			addHost("plugin-opts", "headers", "Host")
		case "shadow-tls", "shadowtls":
			if syncSNI {
				add(host, false, "plugin-opts", "host")
			}
		}
	case "snell":
		if shape.ObfsMode == "http" || (syncSNI && (shape.ObfsMode == "tls" || shape.ObfsMode == "shadow-tls" || shape.ObfsMode == "shadowtls")) {
			add(host, false, "obfs-opts", "host")
		}
	case "anytls":
		syncTop = syncSNI
	case "shadowtls", "shadow-tls":
		if syncSNI {
			add(host, false, "host")
			add(host, false, "sni")
		}
	case "hysteria2", "hy2", "hysteria", "tuic":
		if syncSNI {
			add(host, false, "sni")
		}
	}
	if shape.HasShadowTLSOpts && shape.ShadowTLSEnabled && syncSNI {
		add(host, false, "shadow-tls-opts", "host")
		add(host, false, "shadow-tls-opts", "sni")
	}
	if syncTop {
		add(host, false, "servername")
		add(host, false, "sni")
	}
	return out
}

func hostShapeFromMap(proxy map[string]any) hostNodeShape {
	str := func(key string) string {
		v, _ := proxy[key].(string)
		return v
	}
	has := func(key string) bool {
		_, ok := proxy[key]
		return ok
	}
	shape := hostNodeShape{
		Type: str("type"), Network: str("network"), Plugin: str("plugin"),
		TLS: proxy["tls"] == true, Reality: has("reality-opts"),
		HasWS: has("ws-opts"), HasHTTP: has("http-opts"), HasH2: has("h2-opts"),
		HasGRPC: has("grpc-opts"), HasXHTTP: has("xhttp-opts"), HasUpgrade: has("http-upgrade-opts"),
		HasShadowTLSOpts: has("shadow-tls-opts"), ShadowTLSEnabled: true,
		HasDelHost: has("del-host"), HasDelHostUnderscore: has("del_host"),
	}
	if xhttp, ok := proxy["xhttp-opts"].(map[string]any); ok {
		if ds, ok := xhttp["download-settings"].(map[string]any); ok {
			shape.HasDownload = true
			_, shape.HasNestedDownload = ds["xhttp-opts"]
		} else if _, ok := xhttp["download-settings"]; ok {
			shape.HasDownload = true
		}
	}
	if obfs, ok := proxy["obfs-opts"].(map[string]any); ok {
		shape.ObfsMode, _ = obfs["mode"].(string)
		shape.ObfsMode = strings.TrimSpace(shape.ObfsMode)
	}
	if shadow, ok := proxy["shadow-tls-opts"].(map[string]any); ok {
		if enable, ok := shadow["enable"].(bool); ok && !enable {
			shape.ShadowTLSEnabled = false
		}
	}
	return shape
}

// customHostProviderExprs is the override-expr set that stamps the custom
// Host (and optionally SNI) onto provider nodes, mirroring
// customHostTargets. Shared by the runtime patch and the
// write-into-original pass so both write identical rules. Assignments
// sharing one select condition are chained with | into a single expr so
// the original does not grow a hundred lines per provider.
func customHostProviderExprs(host string, syncSNI bool) []string {
	q := strconv.Quote(strings.TrimSpace(host))
	var exprs []string
	// group emits one chained expr: (select(cond) | path) = value | ...
	group := func(cond string, assigns ...[2]string) {
		parts := make([]string, 0, len(assigns))
		for _, a := range assigns {
			parts = append(parts, `(select(`+cond+`) | `+a[0]+`) = `+a[1])
		}
		exprs = append(exprs, strings.Join(parts, " | "))
	}
	// Kernel matching of network/type/plugin is case-insensitive and
	// alias-aware; override-expr select is exact, so spell the common
	// variants out or those nodes get no Host inside a provider.
	networkConds := func(names ...string) []string {
		conds := make([]string, 0, len(names))
		for _, n := range names {
			conds = append(conds, `.network == "`+n+`"`)
		}
		return conds
	}
	transport := func(optsKey string, names []string, assigns ...[2]string) {
		for _, cond := range networkConds(names...) {
			group(cond, assigns...)
		}
		group(`.["`+optsKey+`"]`, assigns...)
	}
	transport("ws-opts", []string{"ws", "WS", "websocket", "WebSocket"},
		[2]string{`.["ws-opts"].headers.Host`, q},
		[2]string{`.["ws-opts"].headers.host`, q})
	transport("http-opts", []string{"http", "HTTP"},
		[2]string{`.["http-opts"].headers.Host`, `[` + q + `]`},
		[2]string{`.["http-opts"].headers.host`, `[` + q + `]`})
	transport("h2-opts", []string{"h2", "H2", "http2", "HTTP2"},
		[2]string{`.["h2-opts"].host`, `[` + q + `]`},
		[2]string{`.["h2-opts"].headers.Host`, `[` + q + `]`},
		[2]string{`.["h2-opts"].headers.host`, `[` + q + `]`})
	xhttpAssigns := [][2]string{
		{`.["xhttp-opts"].host`, q},
		{`.["xhttp-opts"].headers.Host`, q},
		{`.["xhttp-opts"].headers.host`, q},
	}
	transport("xhttp-opts", []string{"xhttp", "XHTTP", "splithttp", "SplitHTTP"}, xhttpAssigns...)
	// Download leg only when the node already carries one; creating it
	// would change the leg topology.
	group(`.["xhttp-opts"]["download-settings"]`,
		[2]string{`.["xhttp-opts"]["download-settings"].host`, q},
		[2]string{`.["xhttp-opts"]["download-settings"].headers.Host`, q},
		[2]string{`.["xhttp-opts"]["download-settings"].headers.host`, q})
	group(`.["xhttp-opts"]["download-settings"]["xhttp-opts"]`,
		[2]string{`.["xhttp-opts"]["download-settings"]["xhttp-opts"].host`, q},
		[2]string{`.["xhttp-opts"]["download-settings"]["xhttp-opts"].headers.Host`, q},
		[2]string{`.["xhttp-opts"]["download-settings"]["xhttp-opts"].headers.host`, q})
	transport("http-upgrade-opts", []string{"httpupgrade", "HttpUpgrade", "HTTPUpgrade", "http-upgrade", "http_upgrade"},
		[2]string{`.["http-upgrade-opts"].host`, q},
		[2]string{`.["http-upgrade-opts"].headers.Host`, q},
		[2]string{`.["http-upgrade-opts"].headers.host`, q})
	for _, typ := range []string{"http", "HTTP", "cns", "CNS"} {
		group(`.type == "`+typ+`"`,
			[2]string{`.headers.Host`, q},
			[2]string{`.headers.host`, q})
	}
	group(`.["del-host"]`, [2]string{`.["del-host"]`, `false`})
	group(`.del_host`, [2]string{`.del_host`, `false`})
	for _, plugin := range []string{"v2ray-plugin", "V2ray-Plugin"} {
		group(`.plugin == "`+plugin+`"`,
			[2]string{`.["plugin-opts"].host`, q},
			[2]string{`.["plugin-opts"].headers.Host`, q},
			[2]string{`.["plugin-opts"].headers.host`, q})
	}
	group(`.type == "snell" and .["obfs-opts"].mode == "http"`,
		[2]string{`.["obfs-opts"].host`, q})
	if syncSNI {
		cond := `.network == "ws" or .network == "WS" or .network == "websocket" or .network == "WebSocket"` +
			` or .network == "http" or .network == "HTTP" or .network == "h2" or .network == "H2" or .network == "http2"` +
			` or .network == "grpc" or .network == "GRPC" or .network == "gun" or .network == "GUN"` +
			` or .network == "xhttp" or .network == "XHTTP" or .network == "splithttp"` +
			` or .network == "httpupgrade" or .network == "HttpUpgrade" or .network == "http-upgrade" or .network == "http_upgrade"` +
			` or .type == "http" or .type == "HTTP" or .type == "cns" or .type == "CNS"` +
			` or .type == "trojan" or .type == "anytls" or .tls == true`
		group(cond,
			[2]string{`.servername`, q},
			[2]string{`.sni`, q})
		for _, optsKey := range []string{"ws-opts", "http-opts", "h2-opts", "xhttp-opts", "http-upgrade-opts", "grpc-opts", "reality-opts"} {
			group(`.["`+optsKey+`"]`,
				[2]string{`.servername`, q},
				[2]string{`.sni`, q})
		}
		group(`.["xhttp-opts"]["download-settings"]`,
			[2]string{`.["xhttp-opts"]["download-settings"].servername`, q},
			[2]string{`.["xhttp-opts"]["download-settings"].sni`, q})
		for _, typ := range []string{"hysteria2", "hy2", "hysteria", "tuic"} {
			group(`.type == "`+typ+`"`, [2]string{`.sni`, q})
		}
		for _, typ := range []string{"shadowtls", "shadow-tls"} {
			group(`.type == "`+typ+`"`,
				[2]string{`.host`, q},
				[2]string{`.sni`, q})
		}
		group(`.["shadow-tls-opts"] and .["shadow-tls-opts"].enable != false`,
			[2]string{`.["shadow-tls-opts"].host`, q},
			[2]string{`.["shadow-tls-opts"].sni`, q})
		for _, plugin := range []string{"shadow-tls", "shadowtls"} {
			group(`.plugin == "`+plugin+`"`,
				[2]string{`.["plugin-opts"].host`, q})
		}
		group(`.type == "snell" and .["obfs-opts"].mode == "tls"`,
			[2]string{`.["obfs-opts"].host`, q})
		group(`.type == "snell" and .["obfs-opts"].mode == "shadow-tls"`,
			[2]string{`.["obfs-opts"].host`, q})
		group(`.type == "snell" and .["obfs-opts"].mode == "shadowtls"`,
			[2]string{`.["obfs-opts"].host`, q})
	}
	return exprs
}

// fillProbeAndProviderDirect 补齐运行时下发的测速/拉取缺省：
//   - url-test/fallback/load-balance/smart 组与 provider health-check
//     缺 url 时补测速地址（自定义优先，否则内置 1.1.1.1）：不补则
//     Dance RS 缺省走 gstatic，与 App 测速口径不一致、国内还常测不通。
//     配置显式写了 url 不动（有配置走配置）。
//   - http proxy-provider 缺 proxy 时显式写 DIRECT：结构保存路径已
//     这样规范化，原文粘贴/完整覆写进来的骨架绕过了保存路径；内核
//     缺省本就是直连，显式写明与 App 口径一致、导入内核也一样。
func fillProbeAndProviderDirect(doc map[string]any, probeURL string) {
	probe := strings.TrimSpace(probeURL)
	if probe == "" {
		probe = defaultDelayProbeURL
	}
	if groups, ok := doc["proxy-groups"].([]any); ok {
		for _, item := range groups {
			group, ok := item.(map[string]any)
			if !ok {
				continue
			}
			switch strings.ToLower(strings.TrimSpace(fmt.Sprint(group["type"]))) {
			case "url-test", "fallback", "load-balance", "smart":
			default:
				continue
			}
			if url, _ := group["url"].(string); strings.TrimSpace(url) == "" {
				group["url"] = probe
			}
		}
	}
	providers, _ := doc["proxy-providers"].(map[string]any)
	for pname, item := range providers {
		provider, ok := item.(map[string]any)
		if !ok {
			continue
		}
		if health, ok := provider["health-check"].(map[string]any); ok {
			if on, _ := health["enable"].(bool); on {
				if url, _ := health["url"].(string); strings.TrimSpace(url) == "" {
					health["url"] = probe
				}
			}
		}
		if strings.EqualFold(strings.TrimSpace(fmt.Sprint(provider["type"])), "http") {
			if raw, present := provider["proxy"]; !present || raw == nil {
				provider["proxy"] = "DIRECT"
			} else if proxy, isStr := raw.(string); isStr && strings.TrimSpace(proxy) == "" {
				provider["proxy"] = "DIRECT"
			}
			// 无 path 永不落缓存：每次重启/重装从零首拉，拉失败
			// 等 interval。补默认缓存路径（写了 path 尊重原值），
			// 拉成功写盘，下次先用缓存秒填充、后台再刷新。
			if raw, present := provider["path"]; !present || raw == nil ||
				strings.TrimSpace(fmt.Sprint(raw)) == "" {
				sum := sha256.Sum256([]byte(pname))
				provider["path"] = "./providers/" + hex.EncodeToString(sum[:6]) + ".yaml"
			}
			// 无 interval 首拉失败永不自动重试；补 1 小时兜底
			// （显式写了 interval 尊重原值）。
			if raw, present := provider["interval"]; !present || raw == nil {
				provider["interval"] = 3600
			}
		}
	}
}

// patchConfigWith is patchConfig plus optional controller/mode fields used
// when the profile is handed to an external core process.
func patchConfigWith(raw []byte, fd int, mode string, opts patchOptions) ([]byte, error) {
	var doc map[string]any
	if err := yaml.Unmarshal(raw, &doc); err != nil {
		return nil, fmt.Errorf("YAML 解析失败: %w", err)
	}
	if doc == nil {
		return nil, errors.New("配置根节点必须是键值映射")
	}
	if _, ok := doc["mixed-port"]; !ok {
		doc["mixed-port"] = 7890
	}
	if _, ok := doc["allow-lan"]; !ok {
		doc["allow-lan"] = false
	}
	if _, ok := doc["ipv6"]; !ok {
		doc["ipv6"] = true
	}
	// TUN 模式下 DNS 必须走内核，否则系统发往 172.19.0.2 / fdfe:dcba:9876::2 的查询无人应答。
	dns, _ := doc["dns"].(map[string]any)
	if dns == nil {
		dns = map[string]any{}
	}
	// DNS 跟随配置：nameserver/enhanced-mode/fake-ip-range 等原样下发，
	// 只强制 TUN 必需的 enable=true（配置写 enable:false 也强制开，
	// 界面经 dns_enable_forced 明示，不静默）与缺省 listen。
	// 不再注入内置 enhanced-mode/fake-ip 网段盖住配置。
	dns["enable"] = true
	if _, ok := dns["listen"]; !ok {
		dns["listen"] = "127.0.0.1:1053"
	}
	doc["dns"] = dns
	for k, v := range opts.overrides {
		doc[k] = v
	}
	// log-level 跟随配置（含 silent）；配置没写才补 info 让日志页有输出。
	if _, set := opts.overrides["log-level"]; !set {
		if lv, _ := doc["log-level"].(string); strings.TrimSpace(lv) == "" {
			doc["log-level"] = "info"
		}
	}
	applyKernelSettings(doc, opts.kernel)
	// DNS 缺省补齐（有配置走配置、没写才补）：配置只写 enable+单个
	// nameserver 时，内核默认 redir-host 真实解析，国外域名被国内
	// DNS 污染、国内正常（2027-01-01 真机国外无网）。缺 enhanced-mode
	// 补 fake-ip（配置显式 redir-host/fake-ip:false 尊重不补），缺
	// nameserver 补国内双上游，缺 fallback 补国外双上游。存档
	// dns_enable:false 也不能关掉 TUN 必需的 DNS，最后强制开。
	dns, _ = doc["dns"].(map[string]any)
	if dns == nil {
		dns = map[string]any{}
	}
	dns["enable"] = true
	if _, ok := dns["listen"]; !ok {
		dns["listen"] = "127.0.0.1:1053"
	}
	// 字符串写法的上游列表规范化成列表保留用户值：内核 nameserver
	// 等字段只认列表，字符串原样下发整份配置解析失败；旧逻辑把
	// 字符串当缺失覆盖成内置上游，用户写的上游被静默换掉。
	for _, key := range []string{
		"nameserver", "fallback", "default-nameserver",
		"proxy-server-nameserver", "direct-nameserver", "fake-ip-filter",
	} {
		if v, ok := dns[key].(string); ok && strings.TrimSpace(v) != "" {
			dns[key] = []any{strings.TrimSpace(v)}
		}
	}
	// 配置自带 fake-ip-filter 的 "+."/"*." 前缀同样剥掉（内核只认
	// 裸后缀，带前缀永不命中；此前只剥 App 设置存档那份）。
	if _, ok := dns["fake-ip-filter"]; ok {
		dns["fake-ip-filter"] = stripFakeIPFilterPrefixes(dns["fake-ip-filter"])
	}
	if mode, _ := dns["enhanced-mode"].(string); strings.TrimSpace(mode) == "" {
		if fakeIP, ok := dns["fake-ip"].(bool); !ok || fakeIP {
			dns["enhanced-mode"] = "fake-ip"
		}
	}
	// enhanced-mode 与 fake-ip 并存时以 mode 为准：redir-host 还留着
	// fake-ip:true，Dance RS normalize 只置 true 不清，fake-ip 关不掉。
	if mode, _ := dns["enhanced-mode"].(string); strings.EqualFold(strings.TrimSpace(mode), "redir-host") {
		delete(dns, "fake-ip")
	}
	if mode, _ := dns["enhanced-mode"].(string); strings.EqualFold(strings.TrimSpace(mode), "fake-ip") {
		if _, ok := dns["fake-ip-range"]; !ok {
			dns["fake-ip-range"] = "198.18.0.1/16"
		}
		if _, ok := dns["fake-ip-range6"]; !ok {
			dns["fake-ip-range6"] = "fc00::1/18"
		}
	}
	if ns, ok := dns["nameserver"].([]any); !ok || len(ns) == 0 {
		dns["nameserver"] = []any{"223.5.5.5", "119.29.29.29"}
	}
	if fb, ok := dns["fallback"].([]any); !ok || len(fb) == 0 {
		dns["fallback"] = []any{"8.8.8.8", "1.1.1.1"}
	}
	doc["dns"] = dns
	// 嗅探开启但没写 override-destination 时补 true：只匹配规则不
	// 覆盖目标，连接仍用污染 IP，国外照样死。配置显式 false 尊重。
	if sniff, ok := doc["sniffer"].(map[string]any); ok {
		if on, _ := sniff["enable"].(bool); on {
			if _, ok := sniff["override-destination"]; !ok {
				sniff["override-destination"] = true
			}
		}
	}
	if on, _ := doc["allow-lan"].(bool); on {
		// allow-lan 开且配置没写 bind-address 才补 *；配置写了就走配置。
		if _, ok := doc["bind-address"]; !ok {
			doc["bind-address"] = "*"
		}
	}
	if opts.controller != "" {
		doc["external-controller"] = opts.controller
	}
	if opts.secret != "" {
		doc["secret"] = opts.secret
	}
	if opts.mode != "" {
		doc["mode"] = opts.mode
	}
	if opts.importedCore {
		// 导入的 mihomo 系内核没有内置 Geo 数据：启动时若配置目录缺
		// country.mmdb / geosite.dat，它会去 GitHub 下载，国内直连下
		// 不动就 fatal 退出（日志停在 "Can't find MMDB, start
		// download"）。App 已随包带了这两份数据并在启动前落到配置
		// 目录，这里再把配置对齐到能用上它们：
		// - 没有 geoip.dat 时关 geodata-mode，GEOIP 走 country.mmdb，
		//   否则它还会去下 geoip.dat；
		// - geoip-format 只认随包的 mmdb，metadb 没带；
		// - geox-url 没写时给 jsdelivr 镜像，剩下要下载的（ASN、
		//   自动更新）不走 GitHub 直连。
		if !opts.geoipDat {
			doc["geodata-mode"] = false
		}
		if f, _ := doc["geoip-format"].(string); strings.EqualFold(strings.TrimSpace(f), "metadb") {
			doc["geoip-format"] = "mmdb"
		}
		if _, ok := doc["geox-url"]; !ok {
			doc["geox-url"] = map[string]any{
				"geoip":   "https://cdn.jsdelivr.net/gh/MetaCubeX/meta-rules-dat@release/geoip.dat",
				"geosite": "https://cdn.jsdelivr.net/gh/MetaCubeX/meta-rules-dat@release/geosite.dat",
				"mmdb":    "https://cdn.jsdelivr.net/gh/MetaCubeX/meta-rules-dat@release/country.mmdb",
				"asn":     "https://cdn.jsdelivr.net/gh/MetaCubeX/meta-rules-dat@release/GeoLite2-ASN.mmdb",
			}
		}
	}

	applyCustomHost(doc["proxies"], opts.host, opts.syncSNI)
	applyCustomHostProviders(doc["proxy-providers"], opts.host, opts.syncSNI)
	fillProbeAndProviderDirect(doc, opts.probeURL)
	// 接管方式三选一，互斥下发，配置里原有的其它接管字段一律关掉，
	// 否则选了 eBPF 还残留 tproxy/ebpf 旧值会双重接管。
	tun, _ := doc["tun"].(map[string]any)
	if tun == nil {
		tun = map[string]any{}
	}
	switch normalizeTakeoverMode(mode) {
	case "ebpf":
		// 内核认 tun.stack=ebpf（等价 ebpf.enable）：cgroup 重定向把流量
		// 送进 tproxy 入站。不能带 file-descriptor，否则内核还会 attach
		// VPN TUN 双重接管。内核经 su 以 root 运行，加载失败 App 直接报错。
		// 用户写的 cgroup-path/bypass-uid 保留；没写则下发探测路径与
		// App 自身 uid 绕过（后端订阅下载等不进代理防回环）。
		tun["enable"] = true
		tun["stack"] = "ebpf"
		delete(tun, "file-descriptor")
		// 配置残留的 TUN 路由字段一并关掉：导入内核看到
		// auto-route:true 会自己建 TUN 设备，与 eBPF 双重接管。
		tun["auto-route"] = false
		tun["auto-detect-interface"] = false
		tun["strict-route"] = false
		ebpfCfg, _ := doc["ebpf"].(map[string]any)
		if ebpfCfg == nil {
			ebpfCfg = map[string]any{}
		}
		ebpfCfg["enable"] = true
		if _, ok := ebpfCfg["cgroup-path"]; !ok {
			if _, ok := ebpfCfg["cgroup_path"]; !ok && opts.ebpfCgroup != "" {
				ebpfCfg["cgroup-path"] = opts.ebpfCgroup
			}
		}
		if _, ok := ebpfCfg["bypass-uid"]; !ok {
			if _, ok := ebpfCfg["bypass_uid"]; !ok && opts.bypassUID > 0 {
				ebpfCfg["bypass-uid"] = opts.bypassUID
			}
		}
		doc["ebpf"] = ebpfCfg
		doc["tproxy-port"] = tproxyInboundPort
		// DNS 劫持目标固定 1053（TProxy nat 重定向 / eBPF 53 进内核），
		// 配置写了别的监听端口会让劫持落空。
		dns["listen"] = "127.0.0.1:1053"
	case "tproxy":
		// 透明入站 + App 经 su 下发 iptables 规则把流量送进来。
		// TUN 关掉，不建 VPN。
		tun["enable"] = false
		delete(tun, "stack")
		delete(tun, "file-descriptor")
		tun["auto-route"] = false
		tun["auto-detect-interface"] = false
		tun["strict-route"] = false
		doc["ebpf"] = map[string]any{"enable": false}
		doc["tproxy-port"] = tproxyInboundPort
		dns["listen"] = "127.0.0.1:1053"
	default: // tun：系统 VPN TUN，栈由主页选（mips 默认 / system / mixed）
		tun["enable"] = true
		stack := normalizeTunStackType(opts.tunStack)
		if opts.importedCore && stack == "mips" {
			// mips 是 Dance RS 专有栈名，mihomo 只认 system/gvisor/
			// mixed，写 mips 它解析配置直接报错退出。导入内核时映射
			// 成 mixed（导入的是 Dance RS 也认 mixed）。
			stack = "mixed"
		}
		tun["stack"] = stack
		tun["file-descriptor"] = fd
		tun["auto-route"] = false
		tun["auto-detect-interface"] = false
		tun["strict-route"] = false
		tun["inet4-address"] = []any{tunAddr4}
		if opts.allowIpv6 != nil && !*opts.allowIpv6 {
			delete(tun, "inet6-address")
			doc["ipv6"] = false
		} else {
			tun["inet6-address"] = []any{tunAddr6}
			if opts.allowIpv6 != nil {
				doc["ipv6"] = true
			}
		}
		if opts.dnsHijack != nil && !*opts.dnsHijack {
			delete(tun, "dns-hijack")
		} else if _, ok := tun["dns-hijack"]; !ok {
			tun["dns-hijack"] = []any{"any:53"}
		}
		if _, ok := tun["mtu"]; !ok {
			tun["mtu"] = 9000
		}
		doc["ebpf"] = map[string]any{"enable": false}
		doc["tproxy-port"] = 0
	}
	doc["tun"] = tun
	return yaml.Marshal(doc)
}

// applyCustomHost stamps every Host/authority field the kernel reads
// (see customHostTargets) onto inline nodes, creating missing structure
// so nodes shipped without any Host still carry it. Existing Host keys
// are removed case-insensitively so lowercase `host` cannot shadow the
// override or produce duplicate Host headers on the wire.
func applyCustomHost(proxiesRaw any, host string, syncSNI bool) {
	host = strings.TrimSpace(host)
	if host == "" {
		return
	}
	proxies, ok := proxiesRaw.([]any)
	if !ok {
		return
	}
	for _, item := range proxies {
		proxy, ok := item.(map[string]any)
		if !ok {
			continue
		}
		for _, target := range customHostTargets(hostShapeFromMap(proxy), host, syncSNI) {
			setHostTargetMap(proxy, target)
		}
	}
}

func setHostTargetMap(proxy map[string]any, target hostTarget) {
	cur := proxy
	for _, key := range target.Path[:len(target.Path)-1] {
		next, _ := cur[key].(map[string]any)
		if next == nil {
			next = map[string]any{}
			cur[key] = next
		}
		cur = next
	}
	leaf := target.Path[len(target.Path)-1]
	if target.OnlyIfAbsent {
		if _, ok := cur[leaf]; !ok {
			cur[leaf] = target.Value
		}
		return
	}
	if target.CI {
		setHeaderHostCI(cur, target.Value)
		return
	}
	cur[leaf] = target.Value
}

// applyCustomHostProviders covers nodes that only exist inside
// proxy-providers (the usual airport subscription shape): they never appear
// in doc["proxies"], so the inline pass above cannot reach them. Instead
// each provider gets override-expr rules appended (existing user rules are
// kept, ours run last) that add the custom Host to every transport/type
// carrying one, even when the subscription ships nodes without any Host.
// Lowercase `host`
// is written with the same value because override-expr cannot delete keys
// and the kernel picks a Host header case-insensitively.
func applyCustomHostProviders(providersRaw any, host string, syncSNI bool) {
	host = strings.TrimSpace(host)
	if host == "" {
		return
	}
	providers, ok := providersRaw.(map[string]any)
	if !ok {
		return
	}
	exprs := customHostProviderExprs(host, syncSNI)
	for _, item := range providers {
		provider, ok := item.(map[string]any)
		if !ok {
			continue
		}
		override, _ := provider["override"].(map[string]any)
		if override == nil {
			override = map[string]any{}
			provider["override"] = override
		}
		var merged []any
		seen := map[string]bool{}
		switch existing := override["override-expr"].(type) {
		case string:
			if strings.TrimSpace(existing) != "" {
				merged = append(merged, existing)
				seen[existing] = true
			}
		case []any:
			for _, e := range existing {
				merged = append(merged, e)
				if s, ok := e.(string); ok {
					seen[s] = true
				}
			}
		}
		for _, e := range exprs {
			if !seen[e] {
				merged = append(merged, e)
			}
		}
		override["override-expr"] = merged
	}
}

func setHeaderHostCI(headers map[string]any, value any) {
	for k := range headers {
		if strings.EqualFold(k, "Host") {
			delete(headers, k)
		}
	}
	headers["Host"] = value
}

// ---------------------------------------------------------------- store helpers

func (s *appState) profilePath(rawName string) (string, string, error) {
	name := strings.TrimSpace(rawName)
	name = strings.TrimSuffix(name, ".yaml")
	if name == "" || name == "." || name == ".." || strings.ContainsAny(name, `/\`) || strings.HasPrefix(name, ".") {
		return "", "", errors.New("非法配置名称")
	}
	return name, filepath.Join(s.profilesDir, name+".yaml"), nil
}

func validateYAML(text string) error {
	var doc map[string]any
	if err := yaml.Unmarshal([]byte(text), &doc); err != nil {
		return fmt.Errorf("YAML 解析失败: %v", err)
	}
	if doc == nil {
		return errors.New("配置根节点必须是键值映射")
	}
	if len(doc) == 0 {
		// {} 是空覆盖：导入/粘贴保存会把配置洗成空壳，内核起来
		// 也没有节点/规则，明示拒绝而不是假装保存成功。
		return errors.New("配置内容为空（没有任何配置项），未保存")
	}
	return nil
}

// listFingerprint 是订阅列表缓存的失效指纹：配置/修改层文件
// size+mtime、meta 内容哈希、active。保存/更新/改名/删/配额变化
// 任一发生指纹必变，下次列表自动重建，不用各保存路径手动失效，
// 也不会保存后还要手动刷新才看到新值。
func (s *appState) listFingerprint(metaSnap map[string]map[string]any, active string) string {
	h := sha256.New()
	metaJSON, _ := json.Marshal(metaSnap)
	h.Write(metaJSON)
	h.Write([]byte{0})
	h.Write([]byte(active))
	entries, _ := os.ReadDir(s.profilesDir)
	names := make([]string, 0, len(entries))
	for _, e := range entries {
		if !e.IsDir() && strings.HasSuffix(e.Name(), ".yaml") {
			names = append(names, strings.TrimSuffix(e.Name(), ".yaml"))
		}
	}
	sort.Strings(names)
	for _, name := range names {
		fmt.Fprintf(h, "\x00%s", name)
		for _, p := range []string{
			filepath.Join(s.profilesDir, name+".yaml"),
			s.structureLayerPath(name),
		} {
			if st, err := os.Stat(p); err == nil {
				fmt.Fprintf(h, ":%d:%d", st.Size(), st.ModTime().UnixNano())
			} else {
				h.Write([]byte(":-"))
			}
		}
	}
	return hex.EncodeToString(h.Sum(nil))
}

func copyListProfiles(payload map[string]any) map[string]any {
	out := make(map[string]any, len(payload))
	for k, v := range payload {
		out[k] = v
	}
	if items, ok := payload["profiles"].([]map[string]any); ok {
		cp := make([]map[string]any, len(items))
		for i, item := range items {
			m := make(map[string]any, len(item))
			for k, v := range item {
				m[k] = v
			}
			cp[i] = m
		}
		out["profiles"] = cp
	}
	return out
}

func (s *appState) listProfiles() map[string]any {
	// 指纹缓存 + 单飞：并发/重复进订阅页只建一次列表（建列表要
	// 解析全部配置找主条目+读修改层）；指纹不变回副本。
	s.listMu.Lock()
	defer s.listMu.Unlock()
	snapshot := func() (map[string]map[string]any, string) {
		s.mu.Lock()
		defer s.mu.Unlock()
		metaSnap := make(map[string]map[string]any, len(s.meta))
		for k, v := range s.meta {
			metaSnap[k] = v
		}
		return metaSnap, s.activeNameLocked()
	}
	metaSnap, activeSnap := snapshot()
	if s.listCache != nil &&
		s.listFingerprint(metaSnap, activeSnap) == s.listFP {
		return copyListProfiles(s.listCache)
	}
	payload := s.buildListProfiles(metaSnap, activeSnap)
	// 构建中派生同步可能改了 meta：按构建后的 meta 存指纹，
	// 下一回直接命中，不多重建一轮。
	metaAfter, activeAfter := snapshot()
	s.listFP = s.listFingerprint(metaAfter, activeAfter)
	s.listCache = copyListProfiles(payload)
	return payload
}

func (s *appState) buildListProfiles(metaSnap map[string]map[string]any, activeSnap string) map[string]any {
	entries, _ := os.ReadDir(s.profilesDir)
	names := make([]string, 0, len(entries))
	for _, e := range entries {
		if !e.IsDir() && strings.HasSuffix(e.Name(), ".yaml") {
			names = append(names, strings.TrimSuffix(e.Name(), ".yaml"))
		}
	}
	sort.Strings(names)
	items := make([]map[string]any, 0, len(names))
	for _, name := range names {
		info := metaSnap[name]
		item := map[string]any{
			"name":                name,
			"active":              activeSnap == name,
			"source_url":          "",
			"updated_at":          "",
			"size":                int64(0),
			"user_agent":          "",
			"update_interval_min": 0,
			"has_local_edits":     false,
		}
		if len(s.loadStructureLayer(name).Sections) > 0 {
			item["has_local_edits"] = true
		}
		if st, err := os.Stat(filepath.Join(s.profilesDir, name+".yaml")); err == nil {
			item["size"] = st.Size()
		}
		// 卡片订阅链接与更新同口径：主 http 条目优先派生，meta 兜底，
		// 并把派生值同步回 meta 自愈。meta 滞后为空时卡片更新按钮
		// 不再被禁用、复制链接也不再是空的。
		derived := s.derivedSourceURL(name)
		if derived.URL != "" {
			item["source_url"] = derived.URL
			s.syncDerivedSourceURL(name, derived)
		} else if info != nil {
			if v, ok := info["source_url"].(string); ok {
				item["source_url"] = v
			}
		}
		if info != nil {
			if v, ok := info["updated_at"].(string); ok {
				item["updated_at"] = v
			}
			if v, ok := info["user_agent"].(string); ok {
				item["user_agent"] = v
			}
			item["update_interval_min"] = int(int64Or(info["update_interval_min"], 0))
			if v, ok := info["structure_warning"].(string); ok && v != "" {
				item["structure_warning"] = v
			}
			// 配额随订阅条目一起下发（导入时已存 subscription-userinfo），
			// 前端直接显示在该条订阅里，不再单独成卡。手动配额优先。
			if manual, _ := info["manual_quota"].(map[string]any); manual != nil &&
				int64Or(manual["total"], 0) > 0 {
				item["quota_used"] = int64Or(manual["used"], 0)
				item["quota_total"] = int64Or(manual["total"], 0)
				item["quota_expire"] = int64Or(manual["expire"], 0)
				item["quota_from"] = "manual"
			} else if sub, _ := info["subscription"].(map[string]any); sub != nil &&
				(int64Or(sub["total"], 0) > 0 || int64Or(sub["expire"], 0) > 0) {
				item["quota_used"] = int64Or(sub["upload"], 0) + int64Or(sub["download"], 0)
				item["quota_total"] = int64Or(sub["total"], 0)
				item["quota_expire"] = int64Or(sub["expire"], 0)
				item["quota_from"] = "subscription"
			}
		}
		items = append(items, item)
	}
	return map[string]any{"active": activeSnap, "profiles": items}
}

type userInfo struct {
	Upload   int64 `json:"upload"`
	Download int64 `json:"download"`
	Total    int64 `json:"total"`
	Expire   int64 `json:"expire"`
}

func parseUserInfo(header string) *userInfo {
	if strings.TrimSpace(header) == "" {
		return nil
	}
	data := userInfo{}
	clean := strings.ToLower(strings.ReplaceAll(header, " ", ""))
	for _, part := range strings.Split(clean, ";") {
		kv := strings.SplitN(part, "=", 2)
		if len(kv) != 2 {
			continue
		}
		val, err := strconv.ParseFloat(strings.TrimSpace(kv[1]), 64)
		if err != nil || val < 0 {
			continue // 负配额是脏数据，不让卡片显示负已用
		}
		if val > 1<<61 {
			val = 1 << 61 // 防 float->int64 溢出与 used 相加溢出
		}
		switch kv[0] {
		case "upload":
			data.Upload = int64(val)
		case "download":
			data.Download = int64(val)
		case "total":
			data.Total = int64(val)
		case "expire":
			data.Expire = int64(val)
		}
	}
	// total=0 可能是无限流量套餐：只要有到期/已用也保留，
	// 卡片至少能显示到期时间，不整条丢弃。
	if data.Total <= 0 && data.Expire <= 0 && data.Upload+data.Download <= 0 {
		return nil
	}
	return &data
}

func (s *appState) hostOverride() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	if on, _ := s.profileState["custom_host_on"].(bool); !on {
		return ""
	}
	host, _ := s.profileState["custom_host"].(string)
	return host
}

func (s *appState) hostSyncSNI() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	v, ok := s.profileState["custom_host_sni"].(bool)
	return !ok || v
}

func (s *appState) cfgOverrides() map[string]any {
	s.mu.Lock()
	defer s.mu.Unlock()
	m, _ := s.profileState["cfg_overrides"].(map[string]any)
	out := map[string]any{}
	for k, v := range m {
		out[k] = v
	}
	return out
}
