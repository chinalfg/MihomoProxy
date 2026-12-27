package mobilebox

import (
	"strings"
	"testing"
)

func TestPatchConfigPromotesSilentLogLevel(t *testing.T) {
	raw := []byte("mixed-port: 7890\nlog-level: silent\nproxies: []\n")
	out, err := patchConfigWith(raw, 0, "tun", patchOptions{})
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(out), "log-level: info") {
		t.Fatalf("silent log level was not promoted:\n%s", out)
	}

	// 用户自己通过设置改的日志等级必须保留。
	out, err = patchConfigWith(raw, 0, "tun", patchOptions{overrides: map[string]any{"log-level": "silent"}})
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(out), "log-level: silent") {
		t.Fatalf("explicit user log level was overwritten:\n%s", out)
	}
}
