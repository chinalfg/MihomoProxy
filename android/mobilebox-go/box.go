// Package mobilebox embeds the mihomo core and the Mihomo Box HTTP API so the
// Android application can run everything in a single process. The VpnService
// creates a TUN file descriptor and hands it to CoreStart; mihomo then serves
// the TUN with its selected stack (gVisor by default, Mips optional) while this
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
	"time"

	"github.com/metacubex/mihomo/config"
	C "github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/hub"
	"github.com/metacubex/mihomo/hub/executor"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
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
	mu           sync.Mutex
	initialized  bool
	dataDir      string
	configDir    string
	profilesDir  string
	activePath   string
	statePath    string
	indexPath    string
	coresDir     string
	coreIndex    string
	cores        []coreEntry
	presetMu     sync.Mutex
	unicomMu     sync.Mutex
	overlayMu    sync.Mutex
	webFS        fs.FS
	meta         map[string]map[string]any
	profileState map[string]any
	cb           Callbacks
	server       *http.Server
	port         int
	secret       string

	coreMu    sync.Mutex
	running   bool
	startedAt time.Time
	lastFD    int
	cpuTicks  int64
	cpuAt     time.Time
	ext       extCoreState

	logMu  sync.Mutex
	logs   []logEntry
	logSeq int
	logSub bool

	egressMu   sync.Mutex
	egressAt   time.Time
	egressData map[string]any
}

var st = &appState{port: 18080}

// Init prepares the data directory, seeds the default profile, drains mihomo
// logs and starts the local HTTP server. It is safe to call more than once.
func Init(dataDir string) error {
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
	st.subscribeLogs()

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

func (s *appState) isRunning() bool {
	s.coreMu.Lock()
	defer s.coreMu.Unlock()
	return s.running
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

func (s *appState) saveMeta() {
	raw, err := json.MarshalIndent(s.meta, "", "  ")
	if err == nil {
		_ = os.WriteFile(s.indexPath, raw, 0o600)
	}
}

func (s *appState) saveState() {
	raw, err := json.MarshalIndent(s.profileState, "", "  ")
	if err == nil {
		_ = os.WriteFile(s.statePath, raw, 0o600)
	}
}

func (s *appState) activeName() string {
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

func (s *appState) subscribeLogs() {
	s.logMu.Lock()
	if s.logSub {
		s.logMu.Unlock()
		return
	}
	s.logSub = true
	s.logMu.Unlock()

	sub := log.Subscribe()
	go func() {
		for ev := range sub {
			s.appendLog(levelName(ev.LogLevel), ev.Payload)
		}
	}()
}

func levelName(l log.LogLevel) string {
	switch l {
	case log.ERROR:
		return "error"
	case log.WARNING:
		return "warning"
	case log.DEBUG:
		return "debug"
	default:
		return "info"
	}
}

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
	if fd <= 0 {
		return errors.New("无效的 TUN 文件描述符")
	}
	if entry, ok := s.selectedCore(); ok {
		return s.startExternalCore(fd, entry)
	}
	raw, err := os.ReadFile(s.activePath)
	if err != nil {
		return fmt.Errorf("读取配置失败: %w", err)
	}
	patched, err := patchConfigWith(raw, fd, s.tunStack(), patchOptions{overrides: s.cfgOverrides(), host: s.hostOverride(), syncSNI: s.hostSyncSNI(), kernel: s.kernelSettings()})
	if err != nil {
		return err
	}
	C.SetHomeDir(s.configDir)
	// mihomo defaults Path.Config() to the relative "config.yaml"; resolve it
	// into the writable app data directory before config.Init touches it.
	if !filepath.IsAbs(C.Path.Config()) {
		C.SetConfig(filepath.Join(s.configDir, C.Path.Config()))
	}
	if err := config.Init(s.configDir); err != nil {
		return err
	}
	s.appendLog("info", "starting mihomo core (tun fd)")
	options := []hub.Option{
		hub.WithExternalController(fmt.Sprintf("%s:%d", ctlHost, ctlPort)),
		hub.WithSecret(s.secret),
	}
	if err := hub.Parse(patched, options...); err != nil {
		s.appendLog("error", "parse config error: "+err.Error())
		return err
	}
	s.mu.Lock()
	savedMode, _ := s.profileState["mode"].(string)
	s.mu.Unlock()
	if savedMode != "" {
		var m tunnel.TunnelMode
		if err := m.UnmarshalText([]byte(savedMode)); err == nil {
			tunnel.SetMode(m)
		}
	}
	s.running = true
	s.startedAt = time.Now()
	s.lastFD = fd
	s.cpuTicks = 0
	s.cpuAt = time.Time{}
	return nil
}

func (s *appState) stopCore() {
	s.coreMu.Lock()
	defer s.coreMu.Unlock()
	if !s.running {
		return
	}
	if s.ext.cmd != nil {
		s.killExternalCoreLocked()
		s.running = false
		s.startedAt = time.Time{}
		s.lastFD = 0
		s.cpuTicks = 0
		s.cpuAt = time.Time{}
		s.appendLog("info", "external core stopped")
		go releaseOSMemory()
		return
	}
	executor.Shutdown()
	s.running = false
	s.startedAt = time.Time{}
	s.lastFD = 0
	s.cpuTicks = 0
	s.cpuAt = time.Time{}
	s.appendLog("info", "mihomo core stopped")
	go releaseOSMemory()
}

func (s *appState) restartCore(fd int) error {
	s.stopCore()
	time.Sleep(250 * time.Millisecond)
	return s.startCore(fd)
}

func normalizeTunStack(v any) string {
	raw, _ := v.(string)
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "mips":
		return "mips"
	default:
		return "gvisor"
	}
}

// tunStack returns the persisted TUN stack choice ("gvisor" or "mips").
func (s *appState) tunStack() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return normalizeTunStack(s.profileState["tun_stack"])
}

type patchOptions struct {
	controller string
	secret     string
	mode       string
	overrides  map[string]any
	host       string
	syncSNI    bool
	kernel     map[string]any
}

// patchConfig injects Android TUN fields into the active profile without
// touching the stored YAML.
func patchConfig(raw []byte, fd int, stack string) ([]byte, error) {
	return patchConfigWith(raw, fd, stack, patchOptions{})
}

// applyKernelSettings overlays the app-level DNS / sniffer settings on a config.
func applyKernelSettings(doc map[string]any, ks map[string]any) {
	if len(ks) == 0 {
		return
	}
	if on, ok := ks["configured"].(bool); ok && !on {
		return
	}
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
		dns["fake-ip-filter"] = v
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
	if on, ok := ks["sniffer_enable"].(bool); ok {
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
		if len(ports) > 0 {
			sniff["sniff"] = ports
		}
		doc["sniffer"] = sniff
	}
}

// patchConfigWith is patchConfig plus optional controller/mode fields used
// when the profile is handed to an external core process.
func patchConfigWith(raw []byte, fd int, stack string, opts patchOptions) ([]byte, error) {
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
	applyKernelSettings(doc, opts.kernel)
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
	tun, _ := doc["tun"].(map[string]any)
	if tun == nil {
		tun = map[string]any{}
	}
	tun["enable"] = true
	tun["stack"] = normalizeTunStack(stack)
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
	doc["tun"] = tun
	return yaml.Marshal(doc)
}

// applyCustomHost applies the custom Host to WebSocket and TCP HTTP masquerade
// (http-opts) nodes simultaneously, plus TLS SNI when enabled. Existing Host
// keys are removed case-insensitively so lowercase `host` cannot shadow the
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
		wsOpts, hasWSOpts := proxy["ws-opts"].(map[string]any)
		_, hasHTTPOpts := proxy["http-opts"].(map[string]any)
		isWS := network == "ws" || hasWSOpts
		isHTTP := network == "http" || hasHTTPOpts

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
		if syncSNI && (isWS || isHTTP || proxyType == "trojan" || proxy["tls"] == true) {
			proxy["servername"] = host
			proxy["sni"] = host
		}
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
			"active":     s.activeName() == name,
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
		}
		items = append(items, item)
	}
	return map[string]any{"active": s.activeName(), "profiles": items}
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
