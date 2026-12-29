package mobilebox

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"sort"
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
	Template    string `json:"template"`     // notification template; placeholders: 卡名 t1 t2 g1 g2 c f f2 m p
	Carrier     string `json:"carrier"`      // selected carrier shown: "unicom" or "telecom"
	IntervalMin int    `json:"interval_min"` // carrier re-query interval, minutes (default 5, 1-1440)
}

// Original plain notification template (pre-workshop). The styled
// three-state workshop templates are gone; a saved template still
// carrying workshop style syntax is reset to this on load/save.
const defaultOverlayTemplate = "时: t2\n剩: g1\n耗: c\n免: f"

// isWorkshopStyledTemplate reports whether a saved template still
// carries floating-window workshop syntax: colour spans
// [文字](#HEX) / {标签}(#HEX), bracket aliases like [TS]/[卡名]
// (the plain template uses bare placeholders), or markdown
// bold/underline/strike markers. Such leftovers render as literal
// junk in the plain notification, so they are reset to the
// original default instead of being preserved.
func isWorkshopStyledTemplate(t string) bool {
	if strings.Contains(t, "(#") || strings.Contains(t, "**") ||
		strings.Contains(t, "__") || strings.Contains(t, "~~") {
		return true
	}
	for i := 0; i < len(t); i++ {
		if t[i] != '[' {
			continue
		}
		end := strings.IndexByte(t[i:], ']')
		if end <= 0 {
			continue
		}
		return true
	}
	return false
}

func defaultOverlay() overlayConfig {
	return overlayConfig{
		Enabled:     false,
		Template:    defaultOverlayTemplate,
		Carrier:     "unicom",
		IntervalMin: 5,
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
		var keys map[string]json.RawMessage
		_ = json.Unmarshal(raw, &keys)
		_ = json.Unmarshal(raw, &cfg)
		// A config written by the removed seconds-based logic carries
		// interval_sec and a derived interval_min; restore the original
		// default instead of keeping that derived value. The extra
		// fields are ignored here and dropped on the next save.
		if _, ok := keys["interval_sec"]; ok {
			cfg.IntervalMin = 5
		}
	}
	if cfg.IntervalMin < 1 {
		cfg.IntervalMin = 1
	} else if cfg.IntervalMin > 1440 {
		cfg.IntervalMin = 1440
	}
	if cfg.Carrier != "telecom" {
		cfg.Carrier = "unicom"
	}
	if strings.TrimSpace(cfg.Template) == "" || isWorkshopStyledTemplate(cfg.Template) {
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
// Literal \n / \t become real newline/tab.
func renderOverlayText(cfg overlayConfig, st unicomStore, tc telecomStore) (string, bool) {
	vals, hasData := overlayValues(cfg, st, tc)
	text := strings.ReplaceAll(cfg.Template, "\x00", "")
	text = strings.ReplaceAll(text, `\n`, "\n")
	text = strings.ReplaceAll(text, `\t`, "\t")
	return replaceOverlayPlaceholders(text, vals), hasData
}

func (s *appState) overlayPayload(cfg overlayConfig, st unicomStore) map[string]any {
	tc := s.loadTelecom()
	text, hasData := renderOverlayText(cfg, st, tc)
	return map[string]any{
		"enabled":      cfg.Enabled,
		"template":     cfg.Template,
		"carrier":      cfg.Carrier,
		"interval_min": cfg.IntervalMin,
		"text":         text,
		"has_data":     hasData,
		"has_cookie":   st.Cookie != "" || (st.AppID != "" && st.Token != ""),
		"queried_at":   st.QueriedAt,
		"error":        st.LastError,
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
			Template    string `json:"template"`
			Carrier     string `json:"carrier"`
			IntervalMin *int   `json:"interval_min"`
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
		// 带工坊样式语法的旧模板不保存，直接恢复原版默认。
		if t := strings.TrimSpace(body.Template); t != "" && len([]rune(t)) <= 4000 {
			if isWorkshopStyledTemplate(t) {
				cfg.Template = defaultOverlayTemplate
			} else {
				cfg.Template = t
			}
		}
		if body.IntervalMin != nil && *body.IntervalMin >= 1 && *body.IntervalMin <= 1440 {
			cfg.IntervalMin = *body.IntervalMin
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
	if body.Enabled {
		s.overlayForceQuery = true // 重启流量通知强制查一次
	}
	s.saveOverlay(cfg)
	s.overlayMu.Unlock()
	s.unicomMu.Lock()
	st := s.loadUnicom()
	s.unicomMu.Unlock()
	writeJSON(w, 200, s.overlayPayload(cfg, st))
}

// handleOverlayQuery is called by the Android service every 15 seconds
// to refresh the notification text. Carrier data is re-queried only
// when interval_min has elapsed since the last successful query, on
// the first tick after (re)starting the notification, or 60 seconds
// after a failure. Both configured carriers are refreshed, as in the
// original logic; failures keep the last known data.
func (s *appState) handleOverlayQuery(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	// Older clients may still send a force flag; it is ignored. The
	// backend throttle above is the original timing authority.
	var body struct {
		Force bool `json:"force"`
	}
	_ = json.NewDecoder(r.Body).Decode(&body)
	_ = body

	s.overlayMu.Lock()
	cfg := s.loadOverlay()
	now := time.Now()
	due := s.overlayForceQuery || s.overlayLastQueryAt.IsZero() ||
		now.Sub(s.overlayLastQueryAt) >= time.Duration(cfg.IntervalMin)*time.Minute
	if !s.overlayLastFailAt.IsZero() && now.Sub(s.overlayLastFailAt) < time.Minute {
		due = false
	}
	s.overlayMu.Unlock()

	if !due {
		st := s.loadUnicom()
		writeJSON(w, 200, s.overlayPayload(cfg, st))
		return
	}
	if !s.overlayBusy.CompareAndSwap(false, true) {
		st := s.loadUnicom()
		writeJSON(w, 200, s.overlayPayload(cfg, st))
		return
	}
	defer s.overlayBusy.Store(false)
	s.unicomMu.Lock()
	defer s.unicomMu.Unlock()
	st := s.loadUnicom()

	queried := false
	var queryErr error
	if st.Cookie != "" || (st.AppID != "" && st.Token != "") {
		queried = true
		if err := s.unicomDoQuery(&st); err != nil {
			st.LastError = err.Error()
			queryErr = err
		}
		s.saveUnicom(st)
	}
	tc := s.loadTelecom()
	if tc.Phone != "" && (tc.Token != "" || tc.Password != "") {
		queried = true
		if err := telecomDoQuery(&tc); err != nil {
			tc.LastError = err.Error()
			if queryErr == nil {
				queryErr = err
			}
		}
		s.saveTelecom(tc)
	}

	s.overlayMu.Lock()
	if queried && queryErr == nil {
		s.overlayLastQueryAt = now
		s.overlayLastFailAt = time.Time{}
		s.overlayForceQuery = false
	} else if queryErr != nil {
		s.overlayLastFailAt = now
		s.overlayForceQuery = false
	}
	s.overlayMu.Unlock()

	writeJSON(w, 200, s.overlayPayload(cfg, st))
}
