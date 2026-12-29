package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestRenderOverlayText(t *testing.T) {
	cfg := defaultOverlay()
	st := unicomStore{
		Current: &unicomUsage{GeneralUsed: 500, GeneralTotal: 1024, FreeUsed: 200, FreeTotal: 0, FreeUnlimited: true},
		Balance: "88.50",
		Package: "冰激凌套餐",
	}

	text, hasData := renderOverlayText(cfg, st, telecomStore{Current: &unicomUsage{GeneralUsed: 100, GeneralTotal: 1124}, Balance: "10.00"}, 12)
	if !hasData {
		t.Fatalf("expected hasData=true")
	}
	for _, want := range []string{"剩:", "耗:", "免:"} {
		if !strings.Contains(text, want) {
			t.Errorf("rendered text missing %q: %q", want, text)
		}
	}
	if !strings.Contains(text, "524MB") { // 1024-500 remaining general
		t.Errorf("expected remaining 524MB in text: %q", text)
	}
	if !strings.Contains(text, "500MB") { // consumed general
		t.Errorf("expected consumed 500MB in text: %q", text)
	}
	if !strings.Contains(text, "联通") || strings.Contains(text, "电信") {
		t.Errorf("expected only selected unicom block: %q", text)
	}
	if strings.Count(text, "剩:") != 1 {
		t.Errorf("expected template rendered once: %q", text)
	}
	if !strings.Contains(text, "200MB") { // free used
		t.Errorf("expected free 200MB in text: %q", text)
	}
	cfg.Carrier = "telecom"
	text, _ = renderOverlayText(cfg, st, telecomStore{Current: &unicomUsage{GeneralUsed: 100, GeneralTotal: 1124}, Balance: "10.00"}, 12)
	if !strings.Contains(text, "电信") || strings.Contains(text, "联通") || !strings.Contains(text, "1.00GB") {
		t.Errorf("expected only telecom with same g1 placeholder: %q", text)
	}
}

func TestOverlayChinaTime(t *testing.T) {
	cfg := defaultOverlay()
	cfg.Template = "t1 t2"
	before := time.Now().UTC().Add(8 * time.Hour).Format("01-02 15:04")
	text, _ := renderOverlayText(cfg, unicomStore{}, telecomStore{}, 12)
	after := time.Now().UTC().Add(8 * time.Hour).Format("01-02 15:04")
	if text != before && text != after {
		t.Errorf("t1/t2 must be Beijing time: got %q want %q", text, before)
	}
}

func TestRenderOverlayEmpty(t *testing.T) {
	cfg := defaultOverlay()
	st := unicomStore{}
	text, hasData := renderOverlayText(cfg, st, telecomStore{}, 12)
	if hasData {
		t.Fatalf("expected hasData=false")
	}
	if !strings.Contains(text, "0MB") {
		t.Errorf("expected 0MB placeholder: %q", text)
	}
}

func TestRenderOverlayLiteralNewline(t *testing.T) {
	cfg := defaultOverlay()
	cfg.Template = `卡名\n剩: g1\n耗: c`
	text, _ := renderOverlayText(cfg, unicomStore{Current: &unicomUsage{GeneralUsed: 500, GeneralTotal: 1024}}, telecomStore{}, 12)
	if strings.Contains(text, `\n`) {
		t.Errorf("literal \\n must become newline: %q", text)
	}
	if strings.Count(text, "\n") != 2 {
		t.Errorf("expected 2 newlines: %q", text)
	}
}

func TestEffectivePollIntervalSec(t *testing.T) {
	cases := []struct {
		intervalSec             int
		interactive, slow, want int
		slowPoll                bool
	}{
		{30, 1, 0, 30, true},
		{30, 0, 0, 120, true}, // 息屏降频 max(30*4,120)
		{60, 0, 0, 240, true}, // max(60*4,120)
		{5, 0, 0, 120, true},  // 下限 120
		{30, 0, 0, 30, false}, // 常驻轮询不降频
		{3, 1, 0, 5, true},    // 有效最低 5 秒
	}
	for _, c := range cases {
		got := effectivePollIntervalSec(c.intervalSec, c.interactive == 1, c.slowPoll)
		if got != c.want {
			t.Errorf("effectivePollIntervalSec(%d,%v,%v)=%d want %d",
				c.intervalSec, c.interactive == 1, c.slowPoll, got, c.want)
		}
	}
}

func TestOverlayAuthExpiredErr(t *testing.T) {
	if !overlayAuthExpiredErr(errUnicomCookie) {
		t.Errorf("cookie expired must be auth-expired")
	}
	if overlayAuthExpiredErr(nil) {
		t.Errorf("nil must not be auth-expired")
	}
}

func TestDefaultOverlay(t *testing.T) {
	cfg := defaultOverlay()
	if cfg.FontSize != 12 || cfg.Padding != 10 || cfg.Radius != 14 ||
		cfg.BgColor != "#E6101626" || cfg.FgColor != "#FFFFFF" || cfg.IntervalSec != 30 ||
		!cfg.ScreenOffSlowPoll || cfg.EnergySavingHideScreenOff || !cfg.NetworkAutoPause {
		t.Fatalf("default overlay style invalid: %+v", cfg)
	}
	if !cfg.FloatingEnabled || !cfg.CustomTemplateEnabled || !cfg.Border ||
		cfg.Preset != "neon" || cfg.Opacity != 0.92 || cfg.LineSpacing != 1.0 {
		t.Fatalf("default overlay custom-template fields invalid: %+v", cfg)
	}
	if cfg.TemplateCollapsed != defaultTemplateCollapsed ||
		cfg.TemplateExpanded != defaultTemplateExpanded ||
		cfg.TemplateCapsule != defaultTemplateCapsule {
		t.Fatalf("default three-state templates invalid: %+v", cfg)
	}
}

func overlayTestStore() unicomStore {
	return unicomStore{
		Current: &unicomUsage{GeneralUsed: 500, GeneralTotal: 1024, FreeUsed: 200, FreeTotal: 2048},
		Balance: "88.50",
		Package: "冰激凌套餐",
	}
}

func TestRenderOverlayThreeStates(t *testing.T) {
	cfg := defaultOverlay()
	st := overlayTestStore()

	collapsed, hasData := renderOverlayTemplate(cfg, cfg.TemplateCollapsed, st, telecomStore{}, 12)
	if !hasData {
		t.Fatalf("expected hasData=true")
	}
	for _, want := range []string{
		"[时:](#7DD3FC)**",
		"\t[联通](#F9A8D4)\n",
		"[剩:](#7DD3FC)**524MB**\t[耗:](#F9A8D4)**500MB**\t[免:](#A7F3D0)**200MB**",
	} {
		if !strings.Contains(collapsed, want) {
			t.Errorf("collapsed missing %q: %q", want, collapsed)
		}
	}
	if strings.Contains(collapsed, `\n`) || strings.Contains(collapsed, `\t`) {
		t.Errorf("literal escapes must become newline/tab: %q", collapsed)
	}

	expanded, _ := renderOverlayTemplate(cfg, cfg.TemplateExpanded, st, telecomStore{}, 12)
	for _, want := range []string{
		"**[联通](#F9A8D4)** 冰激凌套餐\n[时:](#7DD3FC)",
		"[通用](#7DD3FC) 剩 524MB / 1.00GB\n",
		"[已耗](#F9A8D4) 500MB\t[定向](#A7F3D0) 200MB / 2.00GB\n[余额](#FDE68A) 88.50",
	} {
		if !strings.Contains(expanded, want) {
			t.Errorf("expanded missing %q: %q", want, expanded)
		}
	}

	capsule, _ := renderOverlayTemplate(cfg, cfg.TemplateCapsule, st, telecomStore{}, 12)
	if capsule != "[剩:](#7DD3FC)**524MB**" {
		t.Errorf("capsule = %q", capsule)
	}
}

func TestRenderOverlayColorNotCorrupted(t *testing.T) {
	cfg := defaultOverlay()
	st := overlayTestStore()
	// Lowercase hex contains the bare-placeholder letters c/f; the colour
	// segments must survive verbatim while values around them resolve.
	tpl := "[x](#a7f3d0) c f m p [卡名](#abcdef) [[g1]](#c0ffee) [[TS]](#a7f3d0) [TS](#f9a8d4) {标签}(#fde68a) **g1** *c* `f` __m__ ~~p~~" + `\tg1`
	got, _ := renderOverlayTemplate(cfg, tpl, st, telecomStore{}, 12)
	want := "[x](#a7f3d0) 500MB 200MB 88.50 冰激凌套餐 [联通](#abcdef) [[524MB]](#c0ffee) [[524MB]](#a7f3d0) [524MB](#f9a8d4) {标签}(#fde68a) **524MB** *500MB* `200MB` __88.50__ ~~冰激凌套餐~~\t524MB"
	if got != want {
		t.Errorf("rendered = %q\nwant     %q", got, want)
	}

	// Substituted values are not rescanned: placeholder letters inside a
	// package name survive.
	st.Package = "5G cfm p套餐"
	got, _ = renderOverlayTemplate(cfg, "p c", st, telecomStore{}, 12)
	if got != "5G cfm p套餐 500MB" {
		t.Errorf("package value corrupted: %q", got)
	}
}

func TestRenderOverlayAliases(t *testing.T) {
	cfg := defaultOverlay()
	st := overlayTestStore()
	got, _ := renderOverlayTemplate(cfg,
		"[TS]|[TY]|[FU]|[name]|[carrier]|[balance]|[package]|[total]|[freeTotal]|[通余]|[通用已用]|[免流]|[话费]|[套餐]",
		st, telecomStore{}, 12)
	want := "524MB|500MB|200MB|联通|联通|88.50|冰激凌套餐|1.00GB|2.00GB|524MB|500MB|200MB|88.50|冰激凌套餐"
	if got != want {
		t.Errorf("aliases = %q\nwant    %q", got, want)
	}
	got, _ = renderOverlayTemplate(cfg, "[time] [date] [时间] #[number]", st, telecomStore{}, 12)
	parts := strings.Split(got, " ")
	if len(parts) != 4 || parts[3] != "#12" || len(parts[0]) != 5 || len(parts[1]) != 5 || parts[0] != parts[2] || !strings.Contains(parts[1], "-") {
		t.Errorf("time/date aliases = %q", got)
	}
}

func TestOverlayPayloadCustomAndStandard(t *testing.T) {
	s := &appState{configDir: t.TempDir()}
	cfg := defaultOverlay()
	st := overlayTestStore()

	payload := s.overlayPayload(cfg, st)
	if payload["floating_enabled"] != true || payload["custom_template_enabled"] != true ||
		payload["preset"] != "neon" || payload["border"] != true ||
		payload["opacity"] != 0.92 || payload["line_spacing"] != 1.0 {
		t.Errorf("payload custom fields wrong: %v", payload)
	}
	if payload["template_collapsed"] != cfg.TemplateCollapsed ||
		payload["template_expanded"] != cfg.TemplateExpanded ||
		payload["template_capsule"] != cfg.TemplateCapsule {
		t.Errorf("payload must echo raw templates: %v", payload)
	}
	if !strings.Contains(payload["text_collapsed"].(string), "**524MB**") ||
		payload["text_capsule"] != "[剩:](#7DD3FC)**524MB**" {
		t.Errorf("payload three-state text wrong: %v / %v", payload["text_collapsed"], payload["text_capsule"])
	}
	values := payload["values"].(map[string]string)
	if values["卡名"] != "联通" || values["g1"] != "524MB" || values["g2"] != "1.00GB" ||
		values["c"] != "500MB" || values["f"] != "200MB" || values["f2"] != "2.00GB" ||
		values["m"] != "88.50" || values["p"] != "冰激凌套餐" || values["t1"] == "" || values["t2"] == "" {
		t.Errorf("payload values wrong: %v", values)
	}

	cfg.CustomTemplateEnabled = false
	payload = s.overlayPayload(cfg, st)
	if payload["text_collapsed"] != payload["text"] {
		t.Errorf("standard collapsed must equal notification text: %q vs %q",
			payload["text_collapsed"], payload["text"])
	}
	expanded := payload["text_expanded"].(string)
	for _, want := range []string{
		"联通 冰激凌套餐\n时: ",
		"\n剩: 524MB / 1.00GB\n耗: 500MB\n免: 200MB / 2.00GB\n余额: 88.50",
	} {
		if !strings.Contains(expanded, want) {
			t.Errorf("standard expanded missing %q: %q", want, expanded)
		}
	}
	if payload["text_capsule"] != "剩 524MB" {
		t.Errorf("standard capsule = %q", payload["text_capsule"])
	}
}

func TestOverlayPutNewFields(t *testing.T) {
	s := &appState{configDir: t.TempDir()}
	put := func(body map[string]any) map[string]any {
		t.Helper()
		raw, _ := json.Marshal(body)
		req := httptest.NewRequest(http.MethodPut, "/api/unicom/overlay", strings.NewReader(string(raw)))
		rec := httptest.NewRecorder()
		s.handleOverlay(rec, req)
		if rec.Code != 200 {
			t.Fatalf("PUT status %d: %s", rec.Code, rec.Body.String())
		}
		var out map[string]any
		if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
			t.Fatalf("PUT response not JSON: %v", err)
		}
		return out
	}

	out := put(map[string]any{
		"floating_enabled":        false,
		"custom_template_enabled": false,
		"preset":                  "glass",
		"template_collapsed":      "[TS] left",
		"template_expanded":       "[name] [balance]",
		"template_capsule":        "[通余]",
		"opacity":                 0.5,
		"line_spacing":            1.25,
		"border":                  false,
		"bg_color":                "#80112233",
		"fg_color":                "#abc",
	})
	if out["floating_enabled"] != false || out["custom_template_enabled"] != false ||
		out["preset"] != "glass" || out["template_collapsed"] != "[TS] left" ||
		out["template_expanded"] != "[name] [balance]" || out["template_capsule"] != "[通余]" ||
		out["opacity"] != 0.5 || out["line_spacing"] != 1.25 || out["border"] != false ||
		out["bg_color"] != "#80112233" || out["fg_color"] != "#abc" {
		t.Errorf("PUT new fields not saved: %v", out)
	}
	cfg := s.loadOverlay()
	if cfg.FloatingEnabled || cfg.CustomTemplateEnabled || cfg.Border ||
		cfg.Preset != "glass" || cfg.Opacity != 0.5 || cfg.LineSpacing != 1.25 {
		t.Errorf("PUT new fields not persisted: %+v", cfg)
	}

	// Out-of-range / invalid submissions are ignored, keeping old values.
	out = put(map[string]any{
		"opacity":            2.0,
		"line_spacing":       0.1,
		"bg_color":           "red",
		"fg_color":           "#12345",
		"preset":             strings.Repeat("x", 33),
		"template_collapsed": strings.Repeat("y", 4001),
		"font_size":          100.0,
	})
	if out["opacity"] != 0.5 || out["line_spacing"] != 1.25 ||
		out["bg_color"] != "#80112233" || out["fg_color"] != "#abc" ||
		out["preset"] != "glass" || out["template_collapsed"] != "[TS] left" {
		t.Errorf("invalid PUT values must be ignored: %v", out)
	}
}

func TestLoadOverlayOldConfigDefaults(t *testing.T) {
	dir := t.TempDir()
	s := &appState{configDir: dir}
	old := `{"enabled":true,"font_size":8,"template":"卡名 g1","carrier":"telecom","padding":5,"radius":5,"bg_color":"#0B1B3A","fg_color":"#35D07F","interval_min":5}`
	if err := os.WriteFile(filepath.Join(dir, "unicom_overlay.json"), []byte(old), 0o600); err != nil {
		t.Fatal(err)
	}
	cfg := s.loadOverlay()
	// Old fields preserved as-is...
	if !cfg.Enabled || cfg.FontSize != 8 || cfg.Template != "卡名 g1" ||
		cfg.Carrier != "telecom" || cfg.BgColor != "#0B1B3A" {
		t.Errorf("old config fields not preserved: %+v", cfg)
	}
	// ...missing new fields take defaults.
	if !cfg.FloatingEnabled || !cfg.CustomTemplateEnabled || !cfg.Border ||
		cfg.Preset != "neon" || cfg.Opacity != 0.92 || cfg.LineSpacing != 1.0 ||
		cfg.TemplateCollapsed != defaultTemplateCollapsed ||
		cfg.TemplateExpanded != defaultTemplateExpanded ||
		cfg.TemplateCapsule != defaultTemplateCapsule ||
		cfg.IntervalSec != 30 || !cfg.ScreenOffSlowPoll ||
		cfg.EnergySavingHideScreenOff || !cfg.NetworkAutoPause {
		t.Errorf("missing new fields must default: %+v", cfg)
	}

	// Explicit false stays false; invalid values are guarded/clamped.
	bad := `{"floating_enabled":false,"custom_template_enabled":false,"border":false,"opacity":5,"line_spacing":0.1,"preset":"","template_collapsed":"  ","bg_color":"red"}`
	if err := os.WriteFile(filepath.Join(dir, "unicom_overlay.json"), []byte(bad), 0o600); err != nil {
		t.Fatal(err)
	}
	cfg = s.loadOverlay()
	if cfg.FloatingEnabled || cfg.CustomTemplateEnabled || cfg.Border {
		t.Errorf("explicit false must stay false: %+v", cfg)
	}
	if cfg.Opacity != 1 || cfg.LineSpacing != 0.85 || cfg.Preset != "neon" ||
		cfg.TemplateCollapsed != defaultTemplateCollapsed || cfg.BgColor != "#E6101626" {
		t.Errorf("invalid loaded values must be guarded: %+v", cfg)
	}
}
