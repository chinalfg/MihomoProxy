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

func withAuth(req *http.Request) *http.Request {
	req.Header.Set("X-API-Token", Token())
	return req
}

func getJSON(t *testing.T, url string) map[string]any {
	t.Helper()
	req, err := http.NewRequest(http.MethodGet, url, nil)
	if err != nil {
		t.Fatalf("GET %s: %v", url, err)
	}
	resp, err := http.DefaultClient.Do(withAuth(req))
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

	resp, err := http.Get(base + "/")
	if err != nil {
		t.Fatalf("index: %v", err)
	}
	body, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode != 200 || len(body) < 100 {
		t.Fatalf("index status=%d len=%d", resp.StatusCode, len(body))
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
	mresp, err := http.DefaultClient.Do(withAuth(req))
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

func TestAPITokenRequired(t *testing.T) {
	st.mu.Lock()
	st.initialized = false
	st.mu.Unlock()
	if err := Init(t.TempDir()); err != nil {
		t.Fatalf("Init: %v", err)
	}
	if Token() == "" {
		t.Fatalf("API token is empty")
	}
	base := fmt.Sprintf("http://127.0.0.1:%d", Port())

	// Static UI stays readable without the token.
	resp, err := http.Get(base + "/")
	if err != nil {
		t.Fatalf("index: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != 200 {
		t.Fatalf("index without token: status=%d", resp.StatusCode)
	}

	// API without token or with a wrong token is rejected.
	resp, err = http.Get(base + "/api/overview")
	if err != nil {
		t.Fatalf("overview without token: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != 401 {
		t.Fatalf("overview without token: status=%d, want 401", resp.StatusCode)
	}
	req, _ := http.NewRequest(http.MethodGet, base+"/api/overview", nil)
	req.Header.Set("X-API-Token", "wrong-token")
	resp, err = http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("overview wrong token: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != 401 {
		t.Fatalf("overview wrong token: status=%d, want 401", resp.StatusCode)
	}

	// Correct token works.
	ov := getJSON(t, base+"/api/overview")
	if _, ok := ov["running"]; !ok {
		t.Fatalf("overview missing running: %v", ov)
	}
}
