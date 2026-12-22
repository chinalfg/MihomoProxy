package mobilebox

import (
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"time"
)

// overlayConfig is the floating-window appearance/behaviour, persisted at
// config/unicom_overlay.json. The Android side (UnicomOverlayService) reads the
// rendered text and style from /api/unicom/overlay/query on a timer.
type overlayConfig struct {
	Enabled     bool    `json:"enabled"`
	FontSize    float64 `json:"font_size"`   // sp
	Template    string  `json:"template"`    // placeholders: t1 t2 g1 g2 c f f2 m p
	Padding     float64 `json:"padding"`     // dp
	Radius      float64 `json:"radius"`      // dp
	BgColor     string  `json:"bg_color"`    // #RRGGBB
	FgColor     string  `json:"fg_color"`    // #RRGGBB
	IntervalMin int     `json:"interval_min"` // query throttle, minutes
}

func defaultOverlay() overlayConfig {
	return overlayConfig{
		Enabled:     false,
		FontSize:    8,
		Template:    "时: t2\n剩: g1\n耗: c\n免: f",
		Padding:     5,
		Radius:      5,
		BgColor:     "#0B1B3A",
		FgColor:     "#35D07F",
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
		_ = json.Unmarshal(raw, &cfg)
	}
	// guard against empty/invalid values sneaking in
	if cfg.FontSize <= 0 {
		cfg.FontSize = 8
	}
	if cfg.Padding < 0 {
		cfg.Padding = 5
	}
	if cfg.Radius < 0 {
		cfg.Radius = 5
	}
	if cfg.IntervalMin <= 0 {
		cfg.IntervalMin = 5
	}
	if cfg.BgColor == "" {
		cfg.BgColor = "#0B1B3A"
	}
	if cfg.FgColor == "" {
		cfg.FgColor = "#35D07F"
	}
	if strings.TrimSpace(cfg.Template) == "" {
		cfg.Template = "时: t2\n剩: g1\n耗: c\n免: f"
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
	_ = os.WriteFile(s.overlayFile(), raw, 0o600)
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

// renderOverlayText expands the template placeholders against the latest
// unicom data. hasData is false when no query has ever succeeded.
func renderOverlayText(cfg overlayConfig, st unicomStore) (string, bool) {
	now := time.Now()
	cur := st.Current
	hasData := cur != nil

	generalUsed := 0.0
	generalTotal := 0.0
	freeUsed := 0.0
	freeTotal := 0.0
	if cur != nil {
		generalUsed = cur.GeneralUsed
		generalTotal = cur.GeneralTotal
		freeUsed = cur.FreeUsed
		freeTotal = cur.FreeTotal
	}
	generalLeft := generalTotal - generalUsed
	if generalLeft < 0 {
		generalLeft = 0
	}

	vals := map[string]string{
		"t1": now.Format("01-02"),
		"t2": now.Format("15:04"),
		"g1": overlayFmt(generalLeft),
		"g2": overlayFmt(generalTotal),
		"c":  overlayFmt(generalUsed),
		"f":  overlayFmt(freeUsed),
		"f2": overlayFmt(freeTotal),
		"m":  strings.TrimSpace(st.Balance),
		"p":  strings.TrimSpace(st.Package),
	}
	text := cfg.Template
	for k, v := range vals {
		text = strings.ReplaceAll(text, k, v)
	}
	return text, hasData
}

func (s *appState) overlayPayload(cfg overlayConfig, st unicomStore) map[string]any {
	text, hasData := renderOverlayText(cfg, st)
	return map[string]any{
		"enabled":      cfg.Enabled,
		"font_size":    cfg.FontSize,
		"template":     cfg.Template,
		"padding":      cfg.Padding,
		"radius":       cfg.Radius,
		"bg_color":     cfg.BgColor,
		"fg_color":     cfg.FgColor,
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
		var body overlayConfig
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		s.overlayMu.Lock()
		cfg := s.loadOverlay()
		if body.FontSize > 0 {
			cfg.FontSize = body.FontSize
		}
		if v := strings.TrimSpace(body.Template); v != "" {
			cfg.Template = v
		}
		if body.Padding >= 0 && body.Padding <= 100 {
			cfg.Padding = body.Padding
		}
		if body.Radius >= 0 && body.Radius <= 100 {
			cfg.Radius = body.Radius
		}
		if v := strings.TrimSpace(body.BgColor); v != "" {
			cfg.BgColor = v
		}
		if v := strings.TrimSpace(body.FgColor); v != "" {
			cfg.FgColor = v
		}
		if body.IntervalMin >= 1 && body.IntervalMin <= 1440 {
			cfg.IntervalMin = body.IntervalMin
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

// handleOverlayQuery is called by the Android overlay service on its timer. It
// re-queries the operator only when forced or after the configured interval,
// then returns the rendered text plus style.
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

	s.unicomMu.Lock()
	defer s.unicomMu.Unlock()
	st := s.loadUnicom()

	due := body.Force || st.QueriedAt == 0 || time.Now().Unix()-st.QueriedAt >= int64(cfg.IntervalMin)*60
	if due && (st.Cookie != "" || (st.AppID != "" && st.Token != "")) {
		if err := s.unicomDoQuery(&st); err != nil {
			st.LastError = err.Error()
			s.saveUnicom(st)
			writeErr(w, 502, err.Error())
			return
		}
		s.saveUnicom(st)
	}
	writeJSON(w, 200, s.overlayPayload(cfg, st))
}
