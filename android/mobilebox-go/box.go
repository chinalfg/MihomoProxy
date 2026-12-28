// Package mobilebox embeds the mihomo core and the Mihomo Box HTTP API so the
// Android application can run everything in a single process. The VpnService
// creates a TUN file descriptor and hands it to CoreStart in TUN takeover
// mode; eBPF/TProxy modes start the core without a TUN fd. This
// package serves the web UI on
// 127.0.0.1.
package mobilebox

import (
	"crypto/rand"
	"embed"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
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

//go:embed web seed.yaml preset
var embedded embed.FS

const (
	ctlHost   = "127.0.0.1"
	ctlPort   = 19090
	tunAddr4  = "172.19.0.1/30"
	tunAddr6  = "fdfe:dcba:9876::1/126"
	seedName  = "默认配置"
	timeFmt   = "2006-01-02 15:04"
	clockFmt  = "15:04:05"
	maxLogs   = 1000
	httpHost  = "127.0.0.1"
	webPrefix = "web"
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
	mu          sync.Mutex
	initMu      sync.Mutex // 串行化 Init，避免并发重复初始化/起第二个 server
	profileMu   sync.Mutex // 串行化配置文件操作（activate/remove/rename/refresh/raw）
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
	// 悬浮窗上次尝试查询运营商的时间（unix 秒，overlayMu 保护）：
	// 查询失败时 QueriedAt 不更新，靠它节流，避免 15 秒轮询反复打运营商。
	overlayTryUnicom  int64
	overlayTryTelecom int64
	webFS             fs.FS
	meta              map[string]map[string]any
	profileState      map[string]any
	cb                Callbacks
	server            *http.Server
	port              int
	secret            string

	coreMu         sync.Mutex
	running        bool
	runningFlag    atomic.Bool
	coreActionBusy atomic.Bool
	restartPending atomic.Bool
	pendingMu      sync.Mutex
	pendingAction  string // 忙时排队的 start/stop/restart，当前动作后补跑
	startedAt      time.Time
	lastFD         int
	cpuPID         int // CPU 采样对应的内核 pid，换进程必须重建基线
	cpuTicks       int64
	cpuAt          time.Time
	cpuHist        []float64 // 最近 3 次 CPU 采样（滑动平均，coreMu 保护）

	// overview 控制接口缓存：/configs、/version 30 秒，/connections 汇总 10 秒，
	// 避免 UI 轮询每轮都打内核控制接口。PATCH configs 与内核启停时失效。
	ovMu        sync.Mutex
	ovConfigs   map[string]any
	ovConfigsAt time.Time
	ovVersion   map[string]any
	ovVersionAt time.Time
	ovConns     connSummary
	ovConnsAt   time.Time
	ext         extCoreState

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
	webFS, err := fs.Sub(embedded, webPrefix)
	if err != nil {
		return err
	}
	st.webFS = webFS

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
// whether to establish the VPN TUN: the web UI writes the mode only to
// the Go side, so the old SharedPreferences mirror could go stale and
// leave a TUN black hole (or refuse to start) after switching in web.
func TakeoverMode() string {
	return st.takeoverMode()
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
	return s.startExternalCore(fd, entry)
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
// TUN-stack values ("mips"/"gvisor") and anything unknown mean TUN.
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
// (default) or "gvisor". Only used in TUN takeover mode.
func normalizeTunStackType(v any) string {
	raw, _ := v.(string)
	if strings.ToLower(strings.TrimSpace(raw)) == "gvisor" {
		return "gvisor"
	}
	return "mips"
}

// tunStackType returns the persisted TUN stack ("mips"/"gvisor") chosen in
// 设置-通用. Old saves kept the stack in "tun_stack" itself, so fall back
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
	tunStack   string // TUN 接管时的栈：mips（默认）/ gvisor
	bypassUID  int    // eBPF 绕过 App 自身 uid（防后端流量回环），0=不下发
	ebpfCgroup string // root 探测到的 cgroup v2 路径，用户没写时下发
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
	// 选项组带默认值（阻止 QUIC 开），没保存过也下发，ks 为空同样走。
	applyKernelOptions(doc, ks)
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
	if v, ok := ks["nameserver"]; ok {
		dns["nameserver"] = v
	}
	if v, ok := ks["fallback"]; ok {
		dns["fallback"] = v
	}
	if v, ok := ks["fake_ip_filter"]; ok {
		dns["fake-ip-filter"] = stripFakeIPFilterPrefixes(v)
	}
	if v, ok := ks["respect_rules"].(bool); ok {
		dns["respect-rules"] = v
	}
	if policy, ok := ks["nameserver_policy"].(map[string]any); ok {
		if len(policy) == 0 {
			delete(dns, "nameserver-policy")
		} else {
			dns["nameserver-policy"] = policy
		}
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
	if !on {
		doc["sniffer"] = map[string]any{"enable": false}
		return
	}
	sniff := map[string]any{"enable": true}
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
	// 始终写 sniff（全关时为空 map）：缺省 sniff 时内核可能按默认协议
	// 嗅探，配置里的旧 sniff 也可能复活，开关就成了假开关。
	sniff["sniff"] = ports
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
// 未保存过按默认值：阻止 QUIC 开、其余关。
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

// customHostProviderExprs is the override-expr set that stamps the custom
// Host (and optionally SNI) onto provider nodes. Shared by the runtime
// patch and the write-into-original pass so both write identical rules.
func customHostProviderExprs(host string, syncSNI bool) []string {
	q := strconv.Quote(strings.TrimSpace(host))
	exprs := []string{
		`(select(.network == "ws") | .["ws-opts"].headers.Host) = ` + q,
		`(select(.network == "ws") | .["ws-opts"].headers.host) = ` + q,
		`(select(.["ws-opts"]) | .["ws-opts"].headers.Host) = ` + q,
		`(select(.["ws-opts"]) | .["ws-opts"].headers.host) = ` + q,
		`(select(.network == "http") | .["http-opts"].headers.Host) = [` + q + `]`,
		`(select(.network == "http") | .["http-opts"].headers.host) = [` + q + `]`,
		`(select(.["http-opts"]) | .["http-opts"].headers.Host) = [` + q + `]`,
		`(select(.["http-opts"]) | .["http-opts"].headers.host) = [` + q + `]`,
		`(select(.type == "http") | .headers.Host) = ` + q,
		`(select(.type == "http") | .headers.host) = ` + q,
		// 内核对 network/type 大小写不敏感且认 websocket 别名，
		// override-expr 的 select 是精确匹配，变体逐个补上，否则这类
		// 无 Host 节点在 provider 里补不到。
		`(select(.network == "websocket") | .["ws-opts"].headers.Host) = ` + q,
		`(select(.network == "websocket") | .["ws-opts"].headers.host) = ` + q,
		`(select(.network == "WS") | .["ws-opts"].headers.Host) = ` + q,
		`(select(.network == "WS") | .["ws-opts"].headers.host) = ` + q,
		`(select(.network == "WebSocket") | .["ws-opts"].headers.Host) = ` + q,
		`(select(.network == "WebSocket") | .["ws-opts"].headers.host) = ` + q,
		`(select(.network == "HTTP") | .["http-opts"].headers.Host) = [` + q + `]`,
		`(select(.network == "HTTP") | .["http-opts"].headers.host) = [` + q + `]`,
		`(select(.type == "HTTP") | .headers.Host) = ` + q,
		`(select(.type == "HTTP") | .headers.host) = ` + q,
	}
	if syncSNI {
		cond := `.network == "ws" or .network == "WS" or .network == "websocket" or .network == "WebSocket" or .network == "http" or .network == "HTTP" or .type == "http" or .type == "HTTP" or .type == "trojan" or .tls == true`
		exprs = append(exprs,
			`(select(`+cond+`) | .servername) = `+q,
			`(select(`+cond+`) | .sni) = `+q,
			`(select(.["ws-opts"]) | .servername) = `+q,
			`(select(.["ws-opts"]) | .sni) = `+q,
			`(select(.["http-opts"]) | .servername) = `+q,
			`(select(.["http-opts"]) | .sni) = `+q,
		)
	}
	return exprs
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
	doc["allow-lan"] = false
	if _, ok := doc["ipv6"]; !ok {
		doc["ipv6"] = true
	}
	// TUN 模式下 DNS 必须走内核，否则系统发往 172.19.0.2 / fdfe:dcba:9876::2 的查询无人应答。
	dns, _ := doc["dns"].(map[string]any)
	if dns == nil {
		dns = map[string]any{}
	}
	dns["enable"] = true
	if _, ok := dns["listen"]; !ok {
		dns["listen"] = "127.0.0.1:1053"
	}
	if _, ok := dns["enhanced-mode"]; !ok {
		if _, ok2 := dns["fake-ip"]; !ok2 {
			dns["enhanced-mode"] = "fake-ip"
		}
	}
	if _, ok := dns["fake-ip-range"]; !ok {
		dns["fake-ip-range"] = "198.18.0.1/16"
	}
	if _, ok := dns["fake-ip-range6"]; !ok {
		dns["fake-ip-range6"] = "fc00::1/18"
	}
	doc["dns"] = dns
	for k, v := range opts.overrides {
		doc[k] = v
	}
	// 内置完整配置默认 log-level: silent/空会让日志页永远抓不到内核输出；
	// 用户自己通过设置改过日志等级则保留。
	if _, set := opts.overrides["log-level"]; !set {
		if lv, _ := doc["log-level"].(string); strings.TrimSpace(lv) == "" || strings.EqualFold(strings.TrimSpace(lv), "silent") {
			doc["log-level"] = "info"
		}
	}
	applyKernelSettings(doc, opts.kernel)
	if on, _ := doc["allow-lan"].(bool); on {
		// allow-lan 开了但 bind-address 仍是 127.0.0.1 时局域网连不进来，
		// 开关就是假的；强制绑所有地址。
		doc["bind-address"] = "*"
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

	applyCustomHost(doc["proxies"], opts.host, opts.syncSNI)
	applyCustomHostProviders(doc["proxy-providers"], opts.host, opts.syncSNI)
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
		doc["ebpf"] = map[string]any{"enable": false}
		doc["tproxy-port"] = tproxyInboundPort
		dns["listen"] = "127.0.0.1:1053"
	default: // tun：系统 VPN TUN，栈由设置-通用选（mips 默认 / gvisor）
		tun["enable"] = true
		tun["stack"] = normalizeTunStackType(opts.tunStack)
		tun["file-descriptor"] = fd
		tun["auto-route"] = false
		tun["auto-detect-interface"] = false
		tun["inet4-address"] = []any{tunAddr4}
		tun["inet6-address"] = []any{tunAddr6}
		if _, ok := tun["dns-hijack"]; !ok {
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

// applyCustomHost applies the custom Host to WebSocket, TCP HTTP masquerade
// (http-opts) and plain HTTP proxy nodes simultaneously, plus TLS SNI when
// enabled. Nodes the subscription ships without any Host (no ws-opts /
// http-opts / headers at all, empty `ws-opts:`/`http-opts:` values, or
// `network: websocket`) get the missing structure created, so a
// vmess+ws or http node always carries the custom Host. Existing Host keys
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
		proxyType, _ := proxy["type"].(string)
		proxyType = strings.ToLower(strings.TrimSpace(proxyType))
		network, _ := proxy["network"].(string)
		network = strings.ToLower(strings.TrimSpace(network))
		wsOpts, _ := proxy["ws-opts"].(map[string]any)
		// 按键是否存在判断，不按值类型：订阅常把 ws-opts/http-opts 写成
		// 空值（`ws-opts:` 后面没内容）或干脆不带 headers，节点本身仍是
		// ws/http 传输，Host 照样要补上。显式 network 优先于残留的
		// 另一类 opts，避免 Host 写进内核根本不用的那一侧。
		_, hasWSOpts := proxy["ws-opts"]
		_, hasHTTPOpts := proxy["http-opts"]
		var isWS, isHTTP bool
		switch network {
		case "ws", "websocket":
			isWS = true
		case "http":
			isHTTP = true
		default:
			isWS = hasWSOpts
			isHTTP = hasHTTPOpts && !isWS
		}
		if proxyType == "http" && network != "ws" && network != "websocket" && network != "http" {
			// 纯 HTTP 代理节点只认顶层 headers，残留的空 opts 不能把
			// Host 截走。
			isWS, isHTTP = false, false
		}

		if isWS {
			if wsOpts == nil {
				wsOpts = map[string]any{}
				proxy["ws-opts"] = wsOpts
			}
			headers, _ := wsOpts["headers"].(map[string]any)
			if headers == nil {
				headers = map[string]any{}
				wsOpts["headers"] = headers
			}
			setHeaderHostCI(headers, host)
		}
		if isHTTP && !isWS {
			httpOpts, _ := proxy["http-opts"].(map[string]any)
			if httpOpts == nil {
				httpOpts = map[string]any{}
				proxy["http-opts"] = httpOpts
			}
			if _, ok := httpOpts["path"]; !ok {
				httpOpts["path"] = []any{"/"}
			}
			if _, ok := httpOpts["method"]; !ok {
				httpOpts["method"] = "GET"
			}
			headers, _ := httpOpts["headers"].(map[string]any)
			if headers == nil {
				headers = map[string]any{}
				httpOpts["headers"] = headers
			}
			setHeaderHostCI(headers, []any{host})
		}
		if proxyType == "http" && !isWS && !isHTTP {
			// 纯 HTTP 代理节点：Host 写在顶层 headers，机场不带也补上。
			headers, _ := proxy["headers"].(map[string]any)
			if headers == nil {
				headers = map[string]any{}
				proxy["headers"] = headers
			}
			setHeaderHostCI(headers, host)
		}
		if syncSNI && (isWS || isHTTP || proxyType == "http" || proxyType == "trojan" || proxy["tls"] == true) {
			proxy["servername"] = host
			proxy["sni"] = host
		}
	}
}

// applyCustomHostProviders covers nodes that only exist inside
// proxy-providers (the usual airport subscription shape): they never appear
// in doc["proxies"], so the inline pass above cannot reach them. Instead
// each provider gets override-expr rules appended (existing user rules are
// kept, ours run last) that add the custom Host to vmess+ws / http nodes
// even when the subscription ships them without any Host. Lowercase `host`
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
	return nil
}

func (s *appState) listProfiles() map[string]any {
	s.mu.Lock()
	defer s.mu.Unlock()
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
		info := s.meta[name]
		item := map[string]any{
			"name":       name,
			"active":     s.activeNameLocked() == name,
			"source_url": "",
			"updated_at": "",
			"size":       int64(0),
		}
		if st, err := os.Stat(filepath.Join(s.profilesDir, name+".yaml")); err == nil {
			item["size"] = st.Size()
		}
		if info != nil {
			if v, ok := info["source_url"].(string); ok {
				item["source_url"] = v
			}
			if v, ok := info["updated_at"].(string); ok {
				item["updated_at"] = v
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
				int64Or(sub["total"], 0) > 0 {
				item["quota_used"] = int64Or(sub["upload"], 0) + int64Or(sub["download"], 0)
				item["quota_total"] = int64Or(sub["total"], 0)
				item["quota_expire"] = int64Or(sub["expire"], 0)
				item["quota_from"] = "subscription"
			}
		}
		items = append(items, item)
	}
	return map[string]any{"active": s.activeNameLocked(), "profiles": items}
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
		if err != nil {
			continue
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
	if data.Total <= 0 {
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
