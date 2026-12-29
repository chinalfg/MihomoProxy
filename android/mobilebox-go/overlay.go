package mobilebox

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"time"
)

// overlayConfig is the floating-window appearance/behaviour, persisted at
// config/unicom_overlay.json. The Android side (UnicomOverlayService) reads the
// rendered text and style from /api/unicom/overlay/query on a timer.
type overlayConfig struct {
	Enabled     bool    `json:"enabled"`
	FontSize    float64 `json:"font_size"`    // sp
	Template    string  `json:"template"`     // notification template; unified placeholders for the selected carrier: 卡名 t1 t2 g1 g2 c f f2 m p
	Carrier     string  `json:"carrier"`      // selected carrier shown: "unicom" or "telecom"
	Padding     float64 `json:"padding"`      // dp
	Radius      float64 `json:"radius"`       // dp
	BgColor     string  `json:"bg_color"`     // #RGB / #RRGGBB / #AARRGGBB
	FgColor     string  `json:"fg_color"`     // #RGB / #RRGGBB / #AARRGGBB
	IntervalMin int     `json:"interval_min"` // legacy, minutes; derived from IntervalSec
	// Update logic follows lidapao1/2TS-Flow-Monitor: the Android
	// service owns a polling loop with a seconds interval (presets
	// 5/15/30/60 + custom, default 30, effective minimum 5), queries
	// only the selected carrier each tick, slows down screen-off,
	// optionally pauses screen-off / when offline.
	IntervalSec               int  `json:"interval_sec"`
	ScreenOffSlowPoll         bool `json:"screen_off_slow_poll"`
	EnergySavingHideScreenOff bool `json:"energy_saving_hide_screen_off"`
	NetworkAutoPause          bool `json:"network_auto_pause"`

	// Floating-window custom template (three states), modelled on
	// lidapao1/2TS-Flow-Monitor's 启用自定义悬浮窗模板. Templates are stored
	// with literal \n / \t escapes (real newline/tab also accepted) and
	// rendered to real newline/tab; style markup ([文字](#HEX), **粗**,
	// *斜*, `等宽`, __下划线__, ~~删除~~) is left for Android to parse.
	FloatingEnabled       bool    `json:"floating_enabled"`
	CustomTemplateEnabled bool    `json:"custom_template_enabled"`
	Preset                string  `json:"preset"`
	TemplateCollapsed     string  `json:"template_collapsed"`
	TemplateExpanded      string  `json:"template_expanded"`
	TemplateCapsule       string  `json:"template_capsule"`
	Opacity               float64 `json:"opacity"`      // 0.2–1
	LineSpacing           float64 `json:"line_spacing"` // 0.85–1.6
	Border                bool    `json:"border"`
}

const (
	defaultOverlayTemplate   = "卡名\n时: t2\n剩: g1\n耗: c\n免: f"
	defaultTemplateCollapsed = `[时:](#7DD3FC)**t2**\t[卡名](#F9A8D4)\n[剩:](#7DD3FC)**g1**\t[耗:](#F9A8D4)**c**\t[免:](#A7F3D0)**f**`
	defaultTemplateExpanded  = `**[卡名](#F9A8D4)** p\n[时:](#7DD3FC)t1 t2\n[通用](#7DD3FC) 剩 g1 / g2\n[已耗](#F9A8D4) c\t[定向](#A7F3D0) f / f2\n[余额](#FDE68A) m`
	defaultTemplateCapsule   = `[剩:](#7DD3FC)**g1**`
	// Standard (non-custom) expanded text; collapsed falls back to the
	// notification template and capsule to "剩 g1".
	standardTemplateExpanded = "卡名 p\n时: t1 t2\n剩: g1 / g2\n耗: c\n免: f / f2\n余额: m"
	standardTemplateCapsule  = "剩 g1"
)

func defaultOverlay() overlayConfig {
	return overlayConfig{
		Enabled:                   false,
		FontSize:                  12,
		Template:                  defaultOverlayTemplate,
		Carrier:                   "unicom",
		Padding:                   10,
		Radius:                    14,
		BgColor:                   "#E6101626",
		FgColor:                   "#FFFFFF",
		IntervalMin:               1,
		IntervalSec:               30,
		ScreenOffSlowPoll:         true,
		EnergySavingHideScreenOff: false,
		NetworkAutoPause:          true,

		FloatingEnabled:       true,
		CustomTemplateEnabled: true,
		Preset:                "neon",
		TemplateCollapsed:     defaultTemplateCollapsed,
		TemplateExpanded:      defaultTemplateExpanded,
		TemplateCapsule:       defaultTemplateCapsule,
		Opacity:               0.92,
		LineSpacing:           1.0,
		Border:                true,
	}
}

var overlayColorRe = regexp.MustCompile(`^#(?:[0-9A-Fa-f]{3}|[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$`)

// validOverlayColor accepts #RGB, #RRGGBB and #AARRGGBB only.
func validOverlayColor(s string) bool {
	return overlayColorRe.MatchString(s)
}

func clampFloat(v, lo, hi float64) float64 {
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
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
	// missing the new fields keeps the defaultOverlay values prefilled
	// above (Unmarshal only overwrites fields present in the file), so
	// floating/custom/border default to true and the three-state
	// templates to the neon preset. Out-of-range numbers loaded from
	// disk are clamped; the PUT handler instead ignores out-of-range
	// submissions and keeps the previous value.
	if cfg.FontSize <= 0 {
		cfg.FontSize = 12
	} else {
		cfg.FontSize = clampFloat(cfg.FontSize, 4, 40)
	}
	if cfg.Padding < 0 {
		cfg.Padding = 10
	} else if cfg.Padding > 60 {
		cfg.Padding = 60
	}
	if cfg.Radius < 0 {
		cfg.Radius = 14
	} else if cfg.Radius > 60 {
		cfg.Radius = 60
	}
	// 2TS logic: seconds interval, effective minimum 5. An old config
	// without interval_sec keeps the prefilled 30s default (the old
	// interval_min throttle is retired, not migrated).
	if cfg.IntervalSec < 5 {
		cfg.IntervalSec = 5
	} else if cfg.IntervalSec > 9999 {
		cfg.IntervalSec = 9999
	}
	cfg.IntervalMin = (cfg.IntervalSec + 59) / 60
	if !validOverlayColor(cfg.BgColor) {
		cfg.BgColor = "#E6101626"
	}
	if !validOverlayColor(cfg.FgColor) {
		cfg.FgColor = "#FFFFFF"
	}
	if cfg.Carrier != "telecom" {
		cfg.Carrier = "unicom"
	}
	if strings.TrimSpace(cfg.Template) == "" {
		cfg.Template = defaultOverlayTemplate
	}
	if strings.TrimSpace(cfg.Preset) == "" || len([]rune(cfg.Preset)) > 32 {
		cfg.Preset = "neon"
	}
	if strings.TrimSpace(cfg.TemplateCollapsed) == "" {
		cfg.TemplateCollapsed = defaultTemplateCollapsed
	}
	if strings.TrimSpace(cfg.TemplateExpanded) == "" {
		cfg.TemplateExpanded = defaultTemplateExpanded
	}
	if strings.TrimSpace(cfg.TemplateCapsule) == "" {
		cfg.TemplateCapsule = defaultTemplateCapsule
	}
	cfg.Opacity = clampFloat(cfg.Opacity, 0.2, 1)
	cfg.LineSpacing = clampFloat(cfg.LineSpacing, 0.85, 1.6)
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

// overlayAliases maps bracket variable aliases ([TS], [通余], ...) to the
// current values. Aliases are only recognised inside brackets (optionally
// with a colour suffix, see renderOverlayTemplate), never bare.
func overlayAliases(vals map[string]string, pollCount int) map[string]string {
	return map[string]string{
		"TS":        vals["g1"],
		"TY":        vals["c"],
		"FU":        vals["f"],
		"time":      vals["t2"],
		"date":      vals["t1"],
		"name":      vals["卡名"],
		"carrier":   vals["卡名"],
		"balance":   vals["m"],
		"package":   vals["p"],
		"total":     vals["g2"],
		"freeTotal": vals["f2"],
		"通余":        vals["g1"],
		"通用已用":      vals["c"],
		"免流":        vals["f"],
		"话费":        vals["m"],
		"套餐":        vals["p"],
		"时间":        vals["t2"],
		"number":    strconv.Itoa(pollCount),
		"查询次数":      strconv.Itoa(pollCount),
	}
}

var (
	// [[TS]](#HEX) — alias wrapped in double brackets with a colour.
	overlayDoubleBracketAliasRe = regexp.MustCompile(`\[\[([^\[\]]+)\]\](\(#[^)\s]*\))`)
	// [TS](#HEX) — alias in single brackets with a colour.
	overlayBracketAliasColorRe = regexp.MustCompile(`\[([^\[\]]+)\](\(#[^)\s]*\))`)
	// {TS}(#HEX) — alias in braces with a colour.
	overlayBraceAliasColorRe = regexp.MustCompile(`\{([^{}]+)\}(\(#[^)\s]*\))`)
	// A (#HEX) colour segment. Its letters (c, f, ...) must never be
	// eaten by bare-placeholder replacement.
	overlayColorSegmentRe = regexp.MustCompile(`\(#[^)\s]*\)`)
)

// overlayProtector swaps protected spans (colour segments, substituted
// alias values) for NUL-delimited sentinels while bare placeholders are
// replaced, then restores them verbatim.
type overlayProtector struct {
	parts []string
}

func (p *overlayProtector) protect(s string) string {
	p.parts = append(p.parts, s)
	return "\x00" + strconv.Itoa(len(p.parts)-1) + "\x00"
}

func (p *overlayProtector) restore(text string) string {
	var b strings.Builder
	for i := 0; i < len(text); {
		if text[i] == 0 {
			if j := strings.IndexByte(text[i+1:], 0); j >= 0 {
				if n, err := strconv.Atoi(text[i+1 : i+1+j]); err == nil && n >= 0 && n < len(p.parts) {
					b.WriteString(p.parts[n])
					i += j + 2
					continue
				}
			}
		}
		b.WriteByte(text[i])
		i++
	}
	return b.String()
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

// renderOverlayTemplate expands one template (notification or any of the
// three floating states). Literal \n / \t become real newline/tab. Style
// markup — [文字](#HEX), [[g1]](#HEX), {标签}(#HEX), **粗**, *斜*,
// `等宽`, __下划线__, ~~删除~~ — is preserved verbatim for Android to
// parse, and (#HEX) colour segments are protected so placeholder
// replacement cannot corrupt the hex letters. Bracket aliases ([TS],
// [通余], ...) resolve with or without a colour suffix:
// [[TS]](#HEX) renders to [[值]](#HEX), [TS](#HEX) to [值](#HEX).
func renderOverlayTemplate(cfg overlayConfig, tpl string, st unicomStore, tc telecomStore, pollCount int) (string, bool) {
	vals, hasData := overlayValues(cfg, st, tc)
	aliases := overlayAliases(vals, pollCount)
	// 模板里手写的字面 \n / \t 也要换行/制表，否则悬浮窗会原样显示。
	text := strings.ReplaceAll(tpl, "\x00", "")
	text = strings.ReplaceAll(text, `\n`, "\n")
	text = strings.ReplaceAll(text, `\t`, "\t")

	prot := &overlayProtector{}
	// Coloured aliases first, keeping the brackets and colour suffix.
	text = overlayDoubleBracketAliasRe.ReplaceAllStringFunc(text, func(m string) string {
		sub := overlayDoubleBracketAliasRe.FindStringSubmatch(m)
		if v, ok := aliases[sub[1]]; ok {
			return "[[" + prot.protect(v) + "]]" + sub[2]
		}
		return m
	})
	text = overlayBracketAliasColorRe.ReplaceAllStringFunc(text, func(m string) string {
		sub := overlayBracketAliasColorRe.FindStringSubmatch(m)
		if v, ok := aliases[sub[1]]; ok {
			return "[" + prot.protect(v) + "]" + sub[2]
		}
		return m
	})
	text = overlayBraceAliasColorRe.ReplaceAllStringFunc(text, func(m string) string {
		sub := overlayBraceAliasColorRe.FindStringSubmatch(m)
		if v, ok := aliases[sub[1]]; ok {
			return "{" + prot.protect(v) + "}" + sub[2]
		}
		return m
	})
	// Plain bracket aliases: [TS] -> value (brackets dropped).
	aliasKeys := make([]string, 0, len(aliases))
	for k := range aliases {
		aliasKeys = append(aliasKeys, k)
	}
	sort.Slice(aliasKeys, func(i, j int) bool { return len(aliasKeys[i]) > len(aliasKeys[j]) })
	for _, k := range aliasKeys {
		if strings.Contains(text, "["+k+"]") {
			text = strings.ReplaceAll(text, "["+k+"]", prot.protect(aliases[k]))
		}
	}
	// Protect every remaining (#HEX) segment, then substitute the bare
	// placeholders (卡名 t1 t2 g1 g2 c f f2 m p and legacy d*). This also
	// resolves placeholders inside style labels: [卡名](#HEX) and
	// [[g1]](#HEX) keep their markup with the value inside.
	text = overlayColorSegmentRe.ReplaceAllStringFunc(text, func(m string) string {
		return prot.protect(m)
	})
	text = replaceOverlayPlaceholders(text, vals)
	return prot.restore(text), hasData
}

// renderOverlayText renders the notification template (cfg.Template).
// Signature kept for existing callers/tests.
func renderOverlayText(cfg overlayConfig, st unicomStore, tc telecomStore, pollCount int) (string, bool) {
	return renderOverlayTemplate(cfg, cfg.Template, st, tc, pollCount)
}

func (s *appState) overlayPayload(cfg overlayConfig, st unicomStore) map[string]any {
	tc := s.loadTelecom()
	s.overlayMu.Lock()
	pollCount, authExpired := s.overlayPollCount, s.overlayAuthExpired
	s.overlayMu.Unlock()
	text, hasData := renderOverlayText(cfg, st, tc, pollCount)
	vals, _ := overlayValues(cfg, st, tc)
	// values feeds the style workshop's live preview: placeholder -> value.
	values := map[string]string{}
	for _, k := range []string{"卡名", "t1", "t2", "g1", "g2", "c", "f", "f2", "m", "p"} {
		values[k] = vals[k]
	}
	values["number"] = strconv.Itoa(pollCount)
	// Three floating states. With the custom template off, fall back to
	// the standard wording (collapsed = notification template render).
	var textCollapsed, textExpanded, textCapsule string
	if cfg.CustomTemplateEnabled {
		textCollapsed, _ = renderOverlayTemplate(cfg, cfg.TemplateCollapsed, st, tc, pollCount)
		textExpanded, _ = renderOverlayTemplate(cfg, cfg.TemplateExpanded, st, tc, pollCount)
		textCapsule, _ = renderOverlayTemplate(cfg, cfg.TemplateCapsule, st, tc, pollCount)
	} else {
		textCollapsed = text
		textExpanded, _ = renderOverlayTemplate(cfg, standardTemplateExpanded, st, tc, pollCount)
		textCapsule, _ = renderOverlayTemplate(cfg, standardTemplateCapsule, st, tc, pollCount)
	}
	return map[string]any{
		"enabled":                       cfg.Enabled,
		"font_size":                     cfg.FontSize,
		"template":                      cfg.Template,
		"carrier":                       cfg.Carrier,
		"padding":                       cfg.Padding,
		"radius":                        cfg.Radius,
		"bg_color":                      cfg.BgColor,
		"fg_color":                      cfg.FgColor,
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

		"floating_enabled":        cfg.FloatingEnabled,
		"custom_template_enabled": cfg.CustomTemplateEnabled,
		"preset":                  cfg.Preset,
		"template_collapsed":      cfg.TemplateCollapsed,
		"template_expanded":       cfg.TemplateExpanded,
		"template_capsule":        cfg.TemplateCapsule,
		"text_collapsed":          textCollapsed,
		"text_expanded":           textExpanded,
		"text_capsule":            textCapsule,
		"opacity":                 cfg.Opacity,
		"line_spacing":            cfg.LineSpacing,
		"border":                  cfg.Border,
		"values":                  values,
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
		// 边距/弧度清成 0（旧版 padding/radius 缺省 0 也写入），
		// bool 开关同理。越界/非法值一律忽略、保留旧值（与既有
		// font/padding 行为一致）；loadOverlay 从磁盘读时则钳制。
		var body struct {
			FontSize                  *float64 `json:"font_size"`
			Template                  string   `json:"template"`
			Carrier                   string   `json:"carrier"`
			Padding                   *float64 `json:"padding"`
			Radius                    *float64 `json:"radius"`
			BgColor                   string   `json:"bg_color"`
			FgColor                   string   `json:"fg_color"`
			IntervalMin               *int     `json:"interval_min"`
			IntervalSec               *int     `json:"interval_sec"`
			ScreenOffSlowPoll         *bool    `json:"screen_off_slow_poll"`
			EnergySavingHideScreenOff *bool    `json:"energy_saving_hide_screen_off"`
			NetworkAutoPause          *bool    `json:"network_auto_pause"`

			FloatingEnabled       *bool    `json:"floating_enabled"`
			CustomTemplateEnabled *bool    `json:"custom_template_enabled"`
			Preset                string   `json:"preset"`
			TemplateCollapsed     string   `json:"template_collapsed"`
			TemplateExpanded      string   `json:"template_expanded"`
			TemplateCapsule       string   `json:"template_capsule"`
			Opacity               *float64 `json:"opacity"`
			LineSpacing           *float64 `json:"line_spacing"`
			Border                *bool    `json:"border"`
		}
		if err := json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		s.overlayMu.Lock()
		cfg := s.loadOverlay()
		if body.FontSize != nil && *body.FontSize >= 4 && *body.FontSize <= 40 {
			cfg.FontSize = *body.FontSize
		}
		if body.Carrier == "unicom" || body.Carrier == "telecom" {
			cfg.Carrier = body.Carrier
		}
		// 模板非空才写、限长 4000 字（超长整条忽略，不截断以免
		// 截坏样式语法）。
		applyTemplate := func(dst *string, v string) {
			if t := strings.TrimSpace(v); t != "" && len([]rune(t)) <= 4000 {
				*dst = t
			}
		}
		applyTemplate(&cfg.Template, body.Template)
		applyTemplate(&cfg.TemplateCollapsed, body.TemplateCollapsed)
		applyTemplate(&cfg.TemplateExpanded, body.TemplateExpanded)
		applyTemplate(&cfg.TemplateCapsule, body.TemplateCapsule)
		if body.Padding != nil && *body.Padding >= 0 && *body.Padding <= 60 {
			cfg.Padding = *body.Padding
		}
		if body.Radius != nil && *body.Radius >= 0 && *body.Radius <= 60 {
			cfg.Radius = *body.Radius
		}
		if v := strings.TrimSpace(body.BgColor); validOverlayColor(v) {
			cfg.BgColor = v
		}
		if v := strings.TrimSpace(body.FgColor); validOverlayColor(v) {
			cfg.FgColor = v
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
		if body.FloatingEnabled != nil {
			cfg.FloatingEnabled = *body.FloatingEnabled
		}
		if body.CustomTemplateEnabled != nil {
			cfg.CustomTemplateEnabled = *body.CustomTemplateEnabled
		}
		if v := strings.TrimSpace(body.Preset); v != "" && len([]rune(v)) <= 32 {
			cfg.Preset = v
		}
		if body.Opacity != nil && *body.Opacity >= 0.2 && *body.Opacity <= 1 {
			cfg.Opacity = *body.Opacity
		}
		if body.LineSpacing != nil && *body.LineSpacing >= 0.85 && *body.LineSpacing <= 1.6 {
			cfg.LineSpacing = *body.LineSpacing
		}
		if body.Border != nil {
			cfg.Border = *body.Border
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

// handleOverlayToggle turns the floating window on/off. The actual Android
// window is managed by UnicomOverlayService; this only persists the flag.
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
// now; force=false only re-renders (workshop/settings save). Only the
// selected carrier is queried, like 2TS's active account. A first
// non-auth failure retries once after 1.2s; failures still return the
// last known data so the window never sticks on 查询中….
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
