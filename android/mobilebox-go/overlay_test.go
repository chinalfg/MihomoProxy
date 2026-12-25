package mobilebox

import (
	"strings"
	"testing"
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
	if !strings.Contains(text, "电: 1.00GB") { // telecom remaining 1124-100=1024MB
		t.Errorf("expected telecom remaining in text: %q", text)
	}
	if !strings.Contains(text, "200MB") { // free used
		t.Errorf("expected free 200MB in text: %q", text)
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

func TestDefaultOverlay(t *testing.T) {
	cfg := defaultOverlay()
	if cfg.FontSize <= 0 || cfg.IntervalMin <= 0 || cfg.BgColor == "" || cfg.FgColor == "" {
		t.Fatalf("default overlay invalid: %+v", cfg)
	}
}
