//go:build linux

package mobilebox

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"strings"
	"testing"
	"time"

	"golang.org/x/sys/unix"
)

func openTestTun(t *testing.T) int {
	t.Helper()
	fd, err := unix.Open("/dev/net/tun", unix.O_RDWR, 0)
	if err != nil {
		t.Fatalf("open tun: %v", err)
	}
	ifr, err := unix.NewIfreq("mbtun0")
	if err != nil {
		t.Fatalf("new ifreq: %v", err)
	}
	ifr.SetUint16(unix.IFF_TUN | unix.IFF_NO_PI)
	if err := unix.IoctlIfreq(fd, unix.TUNSETIFF, ifr); err != nil {
		t.Fatalf("TUNSETIFF: %v", err)
	}
	return fd
}

func getJSON(t *testing.T, url string) map[string]any {
	t.Helper()
	resp, err := http.Get(url)
	if err != nil {
		t.Fatalf("GET %s: %v", url, err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		t.Fatalf("GET %s: status %d", url, resp.StatusCode)
	}
	var out map[string]any
	if err := json.NewDecoder(resp.Body).Decode(&out); err != nil {
		t.Fatalf("decode %s: %v", url, err)
	}
	return out
}

func TestEndToEnd(t *testing.T) {
	if err := Init(t.TempDir()); err != nil {
		t.Fatalf("Init: %v", err)
	}
	// 本测试覆盖进程内 Go 引擎；默认内核已是唯一的外部 Rust 预置内核。
	st.mu.Lock()
	if st.profileState == nil {
		st.profileState = map[string]any{}
	}
	st.profileState["core_id"] = coreBuiltin
	st.mu.Unlock()
	base := fmt.Sprintf("http://127.0.0.1:%d", Port())

	// 旧版界面已删除：根路径只回原生壳 JSON 说明，静态资源 404。
	root := getJSON(t, base+"/")
	if root["ui"] != "native" {
		t.Fatalf("root payload: %v", root)
	}
	resp, err := http.Get(base + "/static/app.js")
	if err != nil {
		t.Fatalf("static: %v", err)
	}
	_, _ = io.Copy(io.Discard, resp.Body)
	resp.Body.Close()
	if resp.StatusCode != 404 {
		t.Fatalf("static status=%d, want 404", resp.StatusCode)
	}

	overview := getJSON(t, base+"/api/overview")
	if overview["running"] != false {
		t.Fatalf("expected core stopped, got %v", overview["running"])
	}
	profiles := getJSON(t, base+"/api/profiles")
	if profiles["active"] != seedName {
		t.Fatalf("unexpected active profile: %v", profiles["active"])
	}

	fd := openTestTun(t)
	if err := CoreStart(fd); err != nil {
		t.Fatalf("CoreStart: %v", err)
	}
	defer CoreStop()

	deadline := time.Now().Add(8 * time.Second)
	for time.Now().Before(deadline) {
		overview = getJSON(t, base+"/api/overview")
		if overview["running"] == true {
			break
		}
		time.Sleep(200 * time.Millisecond)
	}
	if overview["running"] != true {
		t.Fatalf("core did not start: %v", overview)
	}
	t.Logf("version=%v mem_mib=%v", overview["version"], overview["mem_mib"])

	proxies := getJSON(t, base+"/api/mihomo/proxies")
	if _, ok := proxies["proxies"]; !ok {
		t.Fatalf("proxies payload missing: %v", proxies)
	}
	req, err := http.NewRequest(http.MethodPatch, base+"/api/mihomo/configs", strings.NewReader(`{"mode":"global"}`))
	if err != nil {
		t.Fatalf("new request: %v", err)
	}
	req.Header.Set("Content-Type", "application/json")
	mresp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("PATCH configs: %v", err)
	}
	mresp.Body.Close()
	if mresp.StatusCode != http.StatusNoContent {
		t.Fatalf("PATCH configs status=%d", mresp.StatusCode)
	}
	overview = getJSON(t, base+"/api/overview")
	cfg, _ := overview["configs"].(map[string]any)
	if cfg["mode"] != "global" {
		t.Fatalf("mode not switched: %v", cfg["mode"])
	}
	logs := getJSON(t, base+"/api/logs?limit=5")
	if _, ok := logs["logs"]; !ok {
		t.Fatalf("logs payload missing")
	}
	CoreStop()
	if Running() {
		t.Fatalf("core still running after stop")
	}
}
