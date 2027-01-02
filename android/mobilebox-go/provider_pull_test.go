package mobilebox

import "testing"

func TestProviderPullDefaults(t *testing.T) {
	doc := map[string]any{
		"proxy-providers": map[string]any{
			"sub": map[string]any{"type": "http", "url": "https://example.com/sub"},
			"custom": map[string]any{
				"type": "http", "url": "https://example.com/other",
				"path": "./my.yaml", "interval": 86400,
			},
			"local": map[string]any{"type": "file", "path": "./local.yaml"},
		},
	}
	fillProbeAndProviderDirect(doc, "")
	providers := doc["proxy-providers"].(map[string]any)
	sub := providers["sub"].(map[string]any)
	if sub["proxy"] != "DIRECT" {
		t.Fatalf("proxy = %v, want DIRECT", sub["proxy"])
	}
	if p, _ := sub["path"].(string); len(p) < len("./providers/.yaml") || p[:12] != "./providers/" {
		t.Fatalf("path = %v, want ./providers/<hash>.yaml", sub["path"])
	}
	if sub["interval"] != 3600 {
		t.Fatalf("interval = %v, want 3600", sub["interval"])
	}
	custom := providers["custom"].(map[string]any)
	if custom["path"] != "./my.yaml" || custom["interval"] != 86400 {
		t.Fatalf("explicit path/interval overwritten: %v", custom)
	}
	local := providers["local"].(map[string]any)
	if _, ok := local["interval"]; ok {
		t.Fatalf("file provider got interval: %v", local)
	}
}
