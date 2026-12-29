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

	text, hasData := renderOverlayText(cfg, st, telecomStore{Current: &unicomUsage{GeneralUsed: 100, GeneralTotal: 1124}, Balance: "10.00"})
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
	if strings.Contains(text, "电信") || strings.Contains(text, "(#") {
		t.Errorf("original plain template must not carry carrier/style junk: %q", text)
	}
	if strings.Count(text, "剩:") != 1 {
		t.Errorf("expected template rendered once: %q", text)
	}
	if !strings.Contains(text, "200MB") { // free used
		t.Errorf("expected free 200MB in text: %q", text)
	}
	cfg.Carrier = "telecom"
	text, _ = renderOverlayText(cfg, st, telecomStore{Current: &unicomUsage{GeneralUsed: 100, GeneralTotal: 1124}, Balance: "10.00"})
	if strings.Contains(text, "联通") || !strings.Contains(text, "1.00GB") {
		t.Errorf("expected telecom values with same g1 placeholder: %q", text)
	}
	// 卡名 placeholder still resolves when the user writes it.
	cfg.Template = "卡名 g1"
	text, _ = renderOverlayText(cfg, st, telecomStore{Current: &unicomUsage{GeneralUsed: 100, GeneralTotal: 1124}})
	if text != "电信 1.00GB" {
		t.Errorf("卡名 placeholder = %q", text)
	}
}

func TestOverlayChinaTime(t *testing.T) {
	cfg := defaultOverlay()
	cfg.Template = "t1 t2"
	before := time.Now().UTC().Add(8 * time.Hour).Format("01-02 15:04")
	text, _ := renderOverlayText(cfg, unicomStore{}, telecomStore{})
	after := time.Now().UTC().Add(8 * time.Hour).Format("01-02 15:04")
	if text != before && text != after {
		t.Errorf("t1/t2 must be Beijing time: got %q want %q", text, before)
	}
}

func TestRenderOverlayEmpty(t *testing.T) {
	cfg := defaultOverlay()
	st := unicomStore{}
	text, hasData := renderOverlayText(cfg, st, telecomStore{})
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
	text, _ := renderOverlayText(cfg, unicomStore{Current: &unicomUsage{GeneralUsed: 500, GeneralTotal: 1024}}, telecomStore{})
	if strings.Contains(text, `\n`) {
		t.Errorf("literal \\n must become newline: %q", text)
	}
	if strings.Count(text, "\n") != 2 {
		t.Errorf("expected 2 newlines: %q", text)
	}
}

func TestDefaultOverlay(t *testing.T) {
	cfg := defaultOverlay()
	if cfg.IntervalMin != 5 || cfg.Carrier != "unicom" ||
		cfg.Template != defaultOverlayTemplate {
		t.Fatalf("default overlay config invalid: %+v", cfg)
	}
}

func overlayTestStore() unicomStore {
	return unicomStore{
		Current: &unicomUsage{GeneralUsed: 500, GeneralTotal: 1024, FreeUsed: 200, FreeTotal: 2048},
		Balance: "88.50",
		Package: "冰激凌套餐",
	}
}

func TestRenderOverlayValuesNotRescanned(t *testing.T) {
	cfg := defaultOverlay()
	st := overlayTestStore()
	st.Package = "5G cfm p套餐"
	cfg.Template = "p c"
	text, _ := renderOverlayText(cfg, st, telecomStore{})
	if text != "5G cfm p套餐 500MB" {
		t.Errorf("package value corrupted: %q", text)
	}
}

func TestOverlayPayloadNoFloatingFields(t *testing.T) {
	s := &appState{configDir: t.TempDir()}
	payload := s.overlayPayload(defaultOverlay(), overlayTestStore())
	for _, gone := range []string{
		"floating_enabled", "custom_template_enabled", "preset",
		"template_collapsed", "template_expanded", "template_capsule",
		"text_collapsed", "text_expanded", "text_capsule",
		"opacity", "line_spacing", "border", "values",
		"font_size", "padding", "radius", "bg_color", "fg_color",
		"interval_sec", "screen_off_slow_poll",
		"energy_saving_hide_screen_off", "network_auto_pause",
		"poll_count", "consecutive_auth_expired",
	} {
		if _, ok := payload[gone]; ok {
			t.Errorf("payload must not carry floating field %q", gone)
		}
	}
	if payload["interval_min"] != 5 ||
		!strings.Contains(payload["text"].(string), "524MB") {
		t.Errorf("payload polling/text wrong: %v", payload)
	}
}

func TestOverlayPutOriginalFields(t *testing.T) {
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
		"carrier":      "telecom",
		"template":     "卡名 g1",
		"interval_min": 15,
		// Removed seconds/screen-off/offline fields are ignored.
		"interval_sec":                  15,
		"screen_off_slow_poll":          false,
		"energy_saving_hide_screen_off": true,
		"network_auto_pause":            false,
		"floating_enabled":              true,
		"preset":                        "neon",
	})
	if out["carrier"] != "telecom" || out["template"] != "卡名 g1" ||
		out["interval_min"] != float64(15) {
		t.Errorf("PUT original fields not saved: %v", out)
	}
	for _, gone := range []string{"interval_sec", "screen_off_slow_poll", "energy_saving_hide_screen_off", "network_auto_pause", "floating_enabled", "preset"} {
		if _, ok := out[gone]; ok {
			t.Errorf("PUT must not echo removed field %q: %v", gone, out)
		}
	}
	cfg := s.loadOverlay()
	if cfg.Carrier != "telecom" || cfg.IntervalMin != 15 {
		t.Errorf("PUT original fields not persisted: %+v", cfg)
	}
	raw, err := os.ReadFile(filepath.Join(s.configDir, "unicom_overlay.json"))
	if err != nil {
		t.Fatal(err)
	}
	for _, gone := range []string{"interval_sec", "screen_off", "network_auto_pause", "floating", "preset"} {
		if strings.Contains(string(raw), gone) {
			t.Errorf("saved config must drop removed field %q: %s", gone, raw)
		}
	}
	out = put(map[string]any{"interval_min": 0})
	if out["interval_min"] != float64(15) {
		t.Errorf("invalid interval must be ignored: %v", out)
	}
	out = put(map[string]any{"interval_min": 1441})
	if out["interval_min"] != float64(15) {
		t.Errorf("over-range interval must be ignored: %v", out)
	}
}

func TestLoadOverlayOldConfigDefaults(t *testing.T) {
	dir := t.TempDir()
	s := &appState{configDir: dir}
	// Config written by the floating-window version: appearance and
	// three-state fields are ignored, template/carrier preserved,
	// interval_min is preserved.
	old := `{"enabled":true,"font_size":8,"template":"卡名 g1","carrier":"telecom","padding":5,"radius":5,"bg_color":"#0B1B3A","fg_color":"#35D07F","interval_min":5,"floating_enabled":true,"custom_template_enabled":true,"preset":"neon","template_collapsed":"[TS]","opacity":0.92}`
	if err := os.WriteFile(filepath.Join(dir, "unicom_overlay.json"), []byte(old), 0o600); err != nil {
		t.Fatal(err)
	}
	cfg := s.loadOverlay()
	if !cfg.Enabled || cfg.Template != "卡名 g1" || cfg.Carrier != "telecom" {
		t.Errorf("old config fields not preserved: %+v", cfg)
	}
	if cfg.IntervalMin != 5 {
		t.Errorf("interval_min not preserved: %+v", cfg)
	}
	// Next save drops the floating fields for good.
	s.saveOverlay(cfg)
	raw, err := os.ReadFile(filepath.Join(dir, "unicom_overlay.json"))
	if err != nil {
		t.Fatal(err)
	}
	for _, gone := range []string{"floating", "preset", "template_collapsed", "font_size", "bg_color", "interval_sec", "screen_off", "network_auto_pause"} {
		if strings.Contains(string(raw), gone) {
			t.Errorf("saved config still carries %q: %s", gone, raw)
		}
	}
}

func TestLoadOverlayStyledTemplateResetsToOriginal(t *testing.T) {
	dir := t.TempDir()
	s := &appState{configDir: dir}
	// Template saved by the deleted workshop preset (colour spans,
	// bracket aliases, markdown) must not survive: load resets it
	// to the original plain default, and the next save drops it.
	styled := "**[卡名](#F9A8D4)** p\\n[时:](#7DD3FC)t1 t2\\n[通用](#7DD3FC) 剩 g1 / g2"
	raw, _ := json.Marshal(map[string]any{"enabled": true, "template": styled, "carrier": "unicom", "interval_sec": 30})
	if err := os.WriteFile(filepath.Join(dir, "unicom_overlay.json"), raw, 0o600); err != nil {
		t.Fatal(err)
	}
	cfg := s.loadOverlay()
	if cfg.Template != defaultOverlayTemplate {
		t.Fatalf("styled template not reset: %q", cfg.Template)
	}
	if !cfg.Enabled || cfg.IntervalMin != 5 {
		t.Errorf("seconds config must restore original default interval: %+v", cfg)
	}
	s.saveOverlay(cfg)
	saved, err := os.ReadFile(filepath.Join(dir, "unicom_overlay.json"))
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(saved), "F9A8D4") || strings.Contains(string(saved), "(#") {
		t.Errorf("saved config still carries styled template: %s", saved)
	}
	// Bracket-alias leftovers reset too; plain custom templates are
	// preserved.
	for _, tc := range []struct {
		tmpl string
		want string
	}{
		{"时:[time]\\t#[number]", defaultOverlayTemplate},
		{"剩:[TS] 跳:[TD!]", defaultOverlayTemplate},
		{"卡名 剩 g1 #[number]", defaultOverlayTemplate},
		{"时: t2\\n剩: g1", "时: t2\\n剩: g1"},
	} {
		raw, _ := json.Marshal(map[string]any{"template": tc.tmpl})
		if err := os.WriteFile(filepath.Join(dir, "unicom_overlay.json"), raw, 0o600); err != nil {
			t.Fatal(err)
		}
		if got := s.loadOverlay().Template; got != tc.want {
			t.Errorf("template %q loaded as %q, want %q", tc.tmpl, got, tc.want)
		}
	}
	// An old client PUTting the styled template back gets the
	// original default instead of re-saving the junk.
	req := httptest.NewRequest(http.MethodPut, "/api/unicom/overlay",
		strings.NewReader(`{"template":"**[卡名](#F9A8D4)** p"}`))
	rec := httptest.NewRecorder()
	s.handleOverlay(rec, req)
	if rec.Code != 200 {
		t.Fatalf("PUT styled status %d: %s", rec.Code, rec.Body.String())
	}
	var out map[string]any
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if out["template"] != defaultOverlayTemplate {
		t.Errorf("PUT styled template = %v, want original default", out["template"])
	}
}
