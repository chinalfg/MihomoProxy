package mobilebox

import (
	"strings"
	"testing"
)

// 日志级别跟随配置（0edc227 起尊重原文）：配置写了 silent（免流配置
// 常用，减少日志开销）不提升；缺省才补 info 让日志页有输出；用户
// 显式覆盖始终生效。
func TestPatchConfigLogLevelFollowsConfig(t *testing.T) {
	// 配置显式 silent：原样保留，不提升成 info。
	raw := []byte("mixed-port: 7890\nlog-level: silent\nproxies: []\n")
	out, err := patchConfigWith(raw, 0, "tun", patchOptions{})
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(out), "log-level: silent") {
		t.Fatalf("config log-level silent was overwritten:\n%s", out)
	}

	// 配置没写 log-level：补 info，保证日志页有输出。
	raw2 := []byte("mixed-port: 7890\nproxies: []\n")
	out2, err := patchConfigWith(raw2, 0, "tun", patchOptions{})
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(out2), "log-level: info") {
		t.Fatalf("missing log-level was not filled with info:\n%s", out2)
	}

	// 用户自己通过设置改的日志等级必须保留。
	out3, err := patchConfigWith(raw, 0, "tun", patchOptions{overrides: map[string]any{"log-level": "warning"}})
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(out3), "log-level: warning") {
		t.Fatalf("explicit user log level was overwritten:\n%s", out3)
	}
}
