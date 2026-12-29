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
	if cfg.IntervalSec != 30 || !cfg.ScreenOffSlowPoll ||
		cfg.EnergySavingHideScreenOff || !cfg.NetworkAutoPause ||
		cfg.Carrier != "unicom" || cfg.Template != defaultOverlayTemplate {
		t.Fatalf("default overlay polling config invalid: %+v", cfg)
	}
}

func overlayTestStore() unicomStore {
	return unicomStore{
		Current: &unicomUsage{GeneralUsed: 500, GeneralTotal: 1024, FreeUsed: 200, FreeTotal: 2048},
		Balance: "88.50",
		Package: "冰激凌套餐",
	}
}

func TestRenderOverlayPollCount(t *testing.T) {
	cfg := defaultOverlay()
	cfg.Template = "剩 g1 #[number] [查询次数]"
	text, _ := renderOverlayText(cfg, overlayTestStore(), telecomStore{}, 12)
	if text != "剩 524MB #12 12" {
		t.Errorf("poll count render = %q", text)
	}
	// Substituted values are not rescanned: placeholder letters inside a
	// package name survive.
	st := overlayTestStore()
	st.Package = "5G cfm p套餐"
	cfg.Template = "p c"
	text, _ = renderOverlayText(cfg, st, telecomStore{}, 12)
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
	} {
		if _, ok := payload[gone]; ok {
			t.Errorf("payload must not carry floating field %q", gone)
		}
	}
	if payload["interval_sec"] != 30 || payload["poll_count"] != 0 ||
		!strings.Contains(payload["text"].(string), "524MB") {
		t.Errorf("payload polling/text wrong: %v", payload)
	}
}

func TestOverlayPutPollingFields(t *testing.T) {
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
		"carrier":                       "telecom",
		"template":                      "卡名 g1",
		"interval_sec":                  15,
		"screen_off_slow_poll":          false,
		"energy_saving_hide_screen_off": true,
		"network_auto_pause":            false,
		// Floating-window fields from an old client are ignored.
		"floating_enabled":        true,
		"custom_template_enabled": true,
		"preset":                  "neon",
		"template_collapsed":      "[TS]",
		"opacity":                 0.5,
	})
	if out["carrier"] != "telecom" || out["template"] != "卡名 g1" ||
		out["interval_sec"] != float64(15) || out["screen_off_slow_poll"] != false ||
		out["energy_saving_hide_screen_off"] != true || out["network_auto_pause"] != false {
		t.Errorf("PUT polling fields not saved: %v", out)
	}
	if _, ok := out["floating_enabled"]; ok {
		t.Errorf("PUT must not echo floating fields: %v", out)
	}
	cfg := s.loadOverlay()
	if cfg.Carrier != "telecom" || cfg.IntervalSec != 15 || cfg.ScreenOffSlowPoll ||
		!cfg.EnergySavingHideScreenOff || cfg.NetworkAutoPause {
		t.Errorf("PUT polling fields not persisted: %+v", cfg)
	}
	raw, err := os.ReadFile(filepath.Join(s.configDir, "unicom_overlay.json"))
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(raw), "floating") || strings.Contains(string(raw), "preset") {
		t.Errorf("saved config must drop floating fields: %s", raw)
	}

	// Out-of-range interval is ignored, keeping the old value.
	out = put(map[string]any{"interval_sec": 3})
	if out["interval_sec"] != float64(15) {
		t.Errorf("invalid interval must be ignored: %v", out)
	}
}

func TestLoadOverlayOldConfigDefaults(t *testing.T) {
	dir := t.TempDir()
	s := &appState{configDir: dir}
	// Config written by the floating-window version: appearance and
	// three-state fields are ignored, template/carrier preserved,
	// missing polling fields take the 2TS defaults.
	old := `{"enabled":true,"font_size":8,"template":"卡名 g1","carrier":"telecom","padding":5,"radius":5,"bg_color":"#0B1B3A","fg_color":"#35D07F","interval_min":5,"floating_enabled":true,"custom_template_enabled":true,"preset":"neon","template_collapsed":"[TS]","opacity":0.92}`
	if err := os.WriteFile(filepath.Join(dir, "unicom_overlay.json"), []byte(old), 0o600); err != nil {
		t.Fatal(err)
	}
	cfg := s.loadOverlay()
	if !cfg.Enabled || cfg.Template != "卡名 g1" || cfg.Carrier != "telecom" {
		t.Errorf("old config fields not preserved: %+v", cfg)
	}
	if cfg.IntervalSec != 30 || !cfg.ScreenOffSlowPoll ||
		cfg.EnergySavingHideScreenOff || !cfg.NetworkAutoPause {
		t.Errorf("missing polling fields must default: %+v", cfg)
	}
	// Next save drops the floating fields for good.
	s.saveOverlay(cfg)
	raw, err := os.ReadFile(filepath.Join(dir, "unicom_overlay.json"))
	if err != nil {
		t.Fatal(err)
	}
	for _, gone := range []string{"floating", "preset", "template_collapsed", "font_size", "bg_color"} {
		if strings.Contains(string(raw), gone) {
			t.Errorf("saved config still carries %q: %s", gone, raw)
		}
	}
}
