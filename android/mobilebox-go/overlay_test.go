package mobilebox

import (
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
	text, _ = renderOverlayText(cfg, st, telecomStore{Current: &unicomUsage{GeneralUsed: 100, GeneralTotal: 1124}, Balance: "10.00"})
	if !strings.Contains(text, "电信") || strings.Contains(text, "联通") || !strings.Contains(text, "1.00GB") {
		t.Errorf("expected only telecom with same g1 placeholder: %q", text)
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

func TestOverlayDue(t *testing.T) {
	now := int64(100000)
	cases := []struct {
		name               string
		queriedAt, lastTry int64
		intervalMin        int
		force, want        bool
	}{
		{"force always", now, now, 5, true, true},
		{"never queried", 0, 0, 5, false, true},
		{"fresh data", now - 60, now - 60, 5, false, false},
		{"stale data", now - 301, now - 301, 5, false, true},
		{"failed 15s ago throttled", 0, now - 15, 5, false, false},
		{"failed 61s ago retry", 0, now - 61, 5, false, true},
		{"stale but just tried", now - 3600, now - 10, 5, false, false},
	}
	for _, c := range cases {
		if got := overlayDue(now, c.queriedAt, c.lastTry, c.intervalMin, c.force); got != c.want {
			t.Errorf("%s: overlayDue=%v want %v", c.name, got, c.want)
		}
	}
}

func TestDefaultOverlay(t *testing.T) {
	cfg := defaultOverlay()
	if cfg.FontSize <= 0 || cfg.IntervalMin <= 0 || cfg.BgColor == "" || cfg.FgColor == "" {
		t.Fatalf("default overlay invalid: %+v", cfg)
	}
}
