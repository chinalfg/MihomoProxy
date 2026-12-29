package mobilebox

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"
)

// overlayConfig is the flow-notification behaviour, persisted at
// config/unicom_overlay.json. No floating window: the Android side
// (UnicomOverlayService) polls /api/unicom/overlay/query and shows the
// rendered text in the single 「流量通知」notification. Old config
// files may still carry floating-window fields; they are ignored on
// load and dropped on the next save.
type overlayConfig struct {
	Enabled     bool   `json:"enabled"`
	Template    string `json:"template"`     // notification template; unified placeholders for the selected carrier: 卡名 t1 t2 g1 g2 c f f2 m p, plus [number] poll count
	Carrier     string `json:"carrier"`      // selected carrier shown: "unicom" or "telecom"
	IntervalMin int    `json:"interval_min"` // legacy, minutes; derived from IntervalSec
	// Update logic follows lidapao1/2TS-Flow-Monitor: the Android
	// service owns a polling loop with a seconds interval (presets
	// 5/15/30/60 + custom, default 30, effective minimum 5), queries
	// only the selected carrier each tick, slows down screen-off,
	// optionally pauses screen-off / when offline.
	IntervalSec               int  `json:"interval_sec"`
	ScreenOffSlowPoll         bool `json:"screen_off_slow_poll"`
	EnergySavingHideScreenOff bool `json:"energy_saving_hide_screen_off"` // screen-off pause (name kept for config compatibility)
	NetworkAutoPause          bool `json:"network_auto_pause"`
}

const defaultOverlayTemplate = "卡名\n时: t2\n剩: g1\n耗: c\n免: f"

func defaultOverlay() overlayConfig {
	return overlayConfig{
		Enabled:                   false,
		Template:                  defaultOverlayTemplate,
		Carrier:                   "unicom",
		IntervalMin:               1,
		IntervalSec:               30,
		ScreenOffSlowPoll:         true,
		EnergySavingHideScreenOff: false,
		NetworkAutoPause:          true,
	}
}

func (s *appState) overlayFile() string {
	return filepath.Join(s.configDir, "unicom_overlay.json")
}

func (s *appState) loadOverlay() overlayConfig {
	cfg := defaultOverlay()
	if s.configDir == "" {
		return cfg
	}
	if raw, err := os.ReadFile(s.overlayFile()); err == nil {
		_ = json.Unmarshal(raw, &cfg)
	}
	// Guard against empty/invalid values sneaking in. An old config file
	// missing the polling fields keeps the defaultOverlay values
	// prefilled above (Unmarshal only overwrites fields present).
	// 2TS logic: seconds interval, effective minimum 5. An old config
	// without interval_sec keeps the prefilled 30s default (the old
	// interval_min throttle is retired, not migrated).
	if cfg.IntervalSec < 5 {
		cfg.IntervalSec = 5
	} else if cfg.IntervalSec > 9999 {
		cfg.IntervalSec = 9999
	}
	cfg.IntervalMin = (cfg.IntervalSec + 59) / 60
	if cfg.Carrier != "telecom" {
		cfg.Carrier = "unicom"
	}
	if strings.TrimSpace(cfg.Template) == "" {
		cfg.Template = defaultOverlayTemplate
	}
	return cfg
}

func (s *appState) saveOverlay(cfg overlayConfig) {
	if s.configDir == "" {
		return
	}
	raw, err := json.MarshalIndent(cfg, "", "  ")
	if err != nil {
		return
	}
	_ = os.MkdirAll(s.configDir, 0o700)
	s.writeFileAtomic(s.overlayFile(), raw)
}

func overlayFmt(mb float64) string {
	if mb <= 0 {
		return "0MB"
	}
	if mb >= 1024 {
		return fmt.Sprintf("%.2fGB", mb/1024)
	}
	return fmt.Sprintf("%.0fMB", mb)
}

// overlayValues resolves the unified placeholder set for the selected
// carrier only (cfg.Carrier): 选联通显示联通，选电信显示电信。
// 卡名 = carrier name; t1/t2 date/time; g1/g2/c general left/total/used;
// f/f2 free used/total; m balance; p package. Legacy telecom-only
// placeholders (d1 d2 dc df df2 dm) still resolve to telecom values.
func overlayValues(cfg overlayConfig, st unicomStore, tc telecomStore) (map[string]string, bool) {
	now := time.Now()
	name, cur, balance, pkg := "联通", st.Current, st.Balance, st.Package
	if cfg.Carrier == "telecom" {
		name, cur, balance, pkg = "电信", tc.Current, tc.Balance, ""
	}
	hasData := cur != nil
	var used, total, freeUsed, freeTotal float64
	if cur != nil {
		used, total, freeUsed, freeTotal = cur.GeneralUsed, cur.GeneralTotal, cur.FreeUsed, cur.FreeTotal
	}
	left := total - used
	if left < 0 {
		left = 0
	}
	vals := map[string]string{
		"卡名": name,
		"t1": now.Format("01-02"),
		"t2": now.Format("15:04"),
		"g1": overlayFmt(left),
		"g2": overlayFmt(total),
		"c":  overlayFmt(used),
		"f":  overlayFmt(freeUsed),
		"f2": overlayFmt(freeTotal),
		"m":  strings.TrimSpace(balance),
		"p":  strings.TrimSpace(pkg),
	}
	// Legacy d* placeholders always mean telecom.
	{
		var u, t, fu, ft float64
		if tc.Current != nil {
			u, t, fu, ft = tc.Current.GeneralUsed, tc.Current.GeneralTotal, tc.Current.FreeUsed, tc.Current.FreeTotal
		}
		l := t - u
		if l < 0 {
			l = 0
		}
		vals["d1"], vals["d2"], vals["dc"] = overlayFmt(l), overlayFmt(t), overlayFmt(u)
		vals["df"], vals["df2"] = overlayFmt(fu), overlayFmt(ft)
		vals["dm"] = strings.TrimSpace(tc.Balance)
	}
	return vals, hasData
}

// replaceOverlayPlaceholders substitutes bare placeholders in a single
// left-to-right pass (longest key first), so substituted values are never
// rescanned — a package name containing c/f/m/p survives intact.
func replaceOverlayPlaceholders(text string, vals map[string]string) string {
	keys := make([]string, 0, len(vals))
	for k := range vals {
		keys = append(keys, k)
	}
	sort.Slice(keys, func(i, j int) bool {
		if len(keys[i]) != len(keys[j]) {
			return len(keys[i]) > len(keys[j])
		}
		return keys[i] < keys[j]
	})
	var b strings.Builder
	for i := 0; i < len(text); {
		matched := false
		for _, k := range keys {
			if strings.HasPrefix(text[i:], k) {
				b.WriteString(vals[k])
				i += len(k)
				matched = true
				break
			}
		}
		if !matched {
			b.WriteByte(text[i])
			i++
		}
	}
	return b.String()
}

// renderOverlayText renders the notification template (cfg.Template).
// Literal \n / \t become real newline/tab. [number] / [查询次数] is
// the successful-poll count from the 2TS update logic.
func renderOverlayText(cfg overlayConfig, st unicomStore, tc telecomStore, pollCount int) (string, bool) {
	vals, hasData := overlayValues(cfg, st, tc)
	text := strings.ReplaceAll(cfg.Template, "\x00", "")
	text = strings.ReplaceAll(text, `\n`, "\n")
	text = strings.ReplaceAll(text, `\t`, "\t")
	text = strings.ReplaceAll(text, "[number]", strconv.Itoa(pollCount))
	text = strings.ReplaceAll(text, "[查询次数]", strconv.Itoa(pollCount))
	return replaceOverlayPlaceholders(text, vals), hasData
}

func (s *appState) overlayPayload(cfg overlayConfig, st unicomStore) map[string]any {
	tc := s.loadTelecom()
	s.overlayMu.Lock()
	pollCount, authExpired := s.overlayPollCount, s.overlayAuthExpired
	s.overlayMu.Unlock()
	text, hasData := renderOverlayText(cfg, st, tc, pollCount)
	return map[string]any{
		"enabled":                       cfg.Enabled,
		"template":                      cfg.Template,
		"carrier":                       cfg.Carrier,
		"interval_min":                  cfg.IntervalMin,
		"interval_sec":                  cfg.IntervalSec,
		"screen_off_slow_poll":          cfg.ScreenOffSlowPoll,
		"energy_saving_hide_screen_off": cfg.EnergySavingHideScreenOff,
		"network_auto_pause":            cfg.NetworkAutoPause,
		"poll_count":                    pollCount,
		"consecutive_auth_expired":      authExpired,
		"text":                          text,
		"has_data":                      hasData,
		"has_cookie":                    st.Cookie != "" || (st.AppID != "" && st.Token != ""),
		"queried_at":                    st.QueriedAt,
		"error":                         st.LastError,
	}
}

func (s *appState) handleOverlay(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		s.overlayMu.Lock()
		cfg := s.loadOverlay()
		s.overlayMu.Unlock()
		s.unicomMu.Lock()
		st := s.loadUnicom()
		s.unicomMu.Unlock()
		writeJSON(w, 200, s.overlayPayload(cfg, st))
	case http.MethodPut:
		// 指针字段区分"未提交"与"提交 0/false"：只切运营商时不能把
		// 开关清掉。越界/非法值一律忽略、保留旧值；loadOverlay
		// 从磁盘读时则钳制。
		var body struct {
			Template                  string `json:"template"`
			Carrier                   string `json:"carrier"`
			IntervalMin               *int   `json:"interval_min"`
			IntervalSec               *int   `json:"interval_sec"`
			ScreenOffSlowPoll         *bool  `json:"screen_off_slow_poll"`
			EnergySavingHideScreenOff *bool  `json:"energy_saving_hide_screen_off"`
			NetworkAutoPause          *bool  `json:"network_auto_pause"`
		}
		if err := json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		s.overlayMu.Lock()
		cfg := s.loadOverlay()
		if body.Carrier == "unicom" || body.Carrier == "telecom" {
			cfg.Carrier = body.Carrier
		}
		// 模板非空才写、限长 4000 字（超长整条忽略，不截断）。
		if t := strings.TrimSpace(body.Template); t != "" && len([]rune(t)) <= 4000 {
			cfg.Template = t
		}
		// 秒间隔为准（2TS：预设 5/15/30/60 + 自定义，有效最低 5 秒）；
		// 旧 interval_min（Web 壳旧版）换算成秒兼容。
		if body.IntervalSec != nil && *body.IntervalSec >= 5 && *body.IntervalSec <= 9999 {
			cfg.IntervalSec = *body.IntervalSec
		} else if body.IntervalMin != nil && *body.IntervalMin >= 1 && *body.IntervalMin <= 1440 {
			cfg.IntervalSec = *body.IntervalMin * 60
		}
		cfg.IntervalMin = (cfg.IntervalSec + 59) / 60
		if body.ScreenOffSlowPoll != nil {
			cfg.ScreenOffSlowPoll = *body.ScreenOffSlowPoll
		}
		if body.EnergySavingHideScreenOff != nil {
			cfg.EnergySavingHideScreenOff = *body.EnergySavingHideScreenOff
		}
		if body.NetworkAutoPause != nil {
			cfg.NetworkAutoPause = *body.NetworkAutoPause
		}
		s.saveOverlay(cfg)
		s.overlayMu.Unlock()
		s.unicomMu.Lock()
		st := s.loadUnicom()
		s.unicomMu.Unlock()
		writeJSON(w, 200, s.overlayPayload(cfg, st))
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

// handleOverlayToggle turns the flow notification on/off. The actual
// Android service is UnicomOverlayService; this only persists the flag.
func (s *appState) handleOverlayToggle(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	var body struct {
		Enabled bool `json:"enabled"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	s.overlayMu.Lock()
	cfg := s.loadOverlay()
	cfg.Enabled = body.Enabled
	s.saveOverlay(cfg)
	s.overlayMu.Unlock()
	s.unicomMu.Lock()
	st := s.loadUnicom()
	s.unicomMu.Unlock()
	writeJSON(w, 200, s.overlayPayload(cfg, st))
}

// overlayAuthExpiredErr 判断错误是否登录失效类（2TS 的 authExpired：
// 连续 >=2 次后等待拉到至少 300 秒，不再按设定间隔反复打）。
func overlayAuthExpiredErr(err error) bool {
	if err == nil {
		return false
	}
	msg := err.Error()
	return strings.Contains(msg, "失效") || strings.Contains(msg, "重新在线获取") ||
		strings.Contains(msg, "重新登录") || strings.Contains(msg, "短信验证")
}

// effectivePollIntervalSec 照 2TS computeEffectivePollIntervalSec：
// 亮屏或未开息屏降频用设定秒数；息屏降频 = max(设定*4, 120)。
// （2TS 对移动账号另有 360 上限，我们没有移动卡，不适用。）
func effectivePollIntervalSec(intervalSec int, interactive, screenOffSlowPoll bool) int {
	safe := intervalSec
	if safe < 5 {
		safe = 5
	}
	if interactive || !screenOffSlowPoll {
		return safe
	}
	if slow := safe * 4; slow > 120 {
		return slow
	}
	return 120
}

// handleOverlayQuery is called by the Android overlay service's polling
// loop (2TS logic: the loop owns timing — seconds interval, screen-off
// slowdown/pause, offline pause, unlock/network triggers, auth-expired
// backoff). force=true means this tick queries the selected carrier
// now; force=false only re-renders (settings save). Only the
// selected carrier is queried, like 2TS's active account. A first
// non-auth failure retries once after 1.2s; failures still return the
// last known data so the notification never sticks on 查询中….
func (s *appState) handleOverlayQuery(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	var body struct {
		Force bool `json:"force"`
	}
	_ = json.NewDecoder(r.Body).Decode(&body)

	s.overlayMu.Lock()
	cfg := s.loadOverlay()
	s.overlayMu.Unlock()

	if !body.Force {
		st := s.loadUnicom()
		writeJSON(w, 200, s.overlayPayload(cfg, st))
		return
	}

	// 单飞：已有查询在途时直接回缓存（2TS 的 refreshChannel 合并
	// 触发同理），绝不在 unicomMu 上排队堆积。
	if !s.overlayBusy.CompareAndSwap(false, true) {
		st := s.loadUnicom()
		writeJSON(w, 200, s.overlayPayload(cfg, st))
		return
	}
	defer s.overlayBusy.Store(false)
	s.unicomMu.Lock()
	defer s.unicomMu.Unlock()
	st := s.loadUnicom()

	s.overlayMu.Lock()
	failCount := s.overlayFailCount
	s.overlayMu.Unlock()

	queried := false
	query := func() error {
		if cfg.Carrier == "telecom" {
			tc := s.loadTelecom()
			if tc.Phone == "" || (tc.Token == "" && tc.Password == "") {
				return nil // 未配置：不算失败，照 2TS 无账号只渲染
			}
			queried = true
			err := telecomDoQuery(&tc)
			if err != nil {
				tc.LastError = err.Error()
			}
			s.saveTelecom(tc)
			return err
		}
		if st.Cookie == "" && (st.AppID == "" || st.Token == "") {
			return nil
		}
		queried = true
		err := s.unicomDoQuery(&st)
		if err != nil {
			st.LastError = err.Error()
		}
		s.saveUnicom(st)
		return err
	}

	err := query()
	if err != nil && !overlayAuthExpiredErr(err) && failCount == 0 {
		// 2TS：首次非登录失效失败隔 1.2 秒重试一次
		time.Sleep(1200 * time.Millisecond)
		err = query()
	}

	s.overlayMu.Lock()
	switch {
	case err == nil:
		// 未配置时 query 返回 nil 但没真查，不计数
		if queried {
			s.overlayPollCount++
		}
		s.overlayFailCount = 0
		s.overlayAuthExpired = 0
	case overlayAuthExpiredErr(err):
		s.overlayFailCount++
		s.overlayAuthExpired++
	default:
		s.overlayFailCount++
		s.overlayAuthExpired = 0
	}
	s.overlayMu.Unlock()

	writeJSON(w, 200, s.overlayPayload(cfg, st))
}
