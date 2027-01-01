package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

// 订阅列表指纹缓存：指纹不变回副本（调用方改不坏缓存），
// 配置文件或 meta 一变下次列表自动重建（保存/更新后不用手动刷新）。
func TestListProfilesFingerprintCache(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	first := s.listProfiles()
	item := first["profiles"].([]map[string]any)[0]
	if item["source_url"] != "https://example.com/sub" {
		t.Fatalf("derived source_url = %v", item["source_url"])
	}
	// 改返回副本不污染缓存
	item["source_url"] = "mutated"
	second := s.listProfiles()
	if got := second["profiles"].([]map[string]any)[0]["source_url"]; got != "https://example.com/sub" {
		t.Fatalf("cached list polluted by caller mutation: %v", got)
	}
	if s.listCache == nil || s.listFP == "" {
		t.Fatal("list cache not populated")
	}
	// 改配置文件（条目换链接）：指纹变，列表自动反映新链接并同步 meta
	pointMainProviderAt(t, path, "https://example.com/sub-v2")
	third := s.listProfiles()
	if got := third["profiles"].([]map[string]any)[0]["source_url"]; got != "https://example.com/sub-v2" {
		t.Fatalf("list after file change = %v, want new provider url", got)
	}
	// 改 meta 配额：指纹变，卡片配额自动更新
	s.mu.Lock()
	s.meta["sub"]["subscription"] = map[string]any{
		"upload": int64(10), "download": int64(20),
		"total": int64(1000), "expire": int64(1893456000),
	}
	s.mu.Unlock()
	fourth := s.listProfiles()
	got := fourth["profiles"].([]map[string]any)[0]
	if got["quota_total"] != int64(1000) || got["quota_used"] != int64(30) {
		t.Fatalf("list after meta quota change = %v", got)
	}
}

// provider 配额 30 秒单飞缓存：重复调用只打一次内核，
// invalidateOvCache（启停/重启/切模式）后重新抓。
func TestProviderQuotaCacheAndInvalidate(t *testing.T) {
	var hits atomic.Int32
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/providers/proxies" {
			w.WriteHeader(404)
			return
		}
		hits.Add(1)
		_, _ = w.Write([]byte(`{"providers":{"airport":{"subscriptionInfo":` +
			`{"Upload":100,"Download":200,"Total":1000,"Expire":1893456000}}}}`))
	}))
	defer srv.Close()
	oldPort := ctlPort
	u, err := url.Parse(srv.URL)
	if err != nil {
		t.Fatal(err)
	}
	ctlPort, _ = strconv.Atoi(u.Port())
	markCtlUp()
	t.Cleanup(func() { ctlPort = oldPort; markCtlUp() })

	s := &appState{secret: "test"}
	for i := 0; i < 3; i++ {
		q := s.providerQuota()
		if q == nil || q["total"] != 1000 || q["upload"]+q["download"] != 300 {
			t.Fatalf("providerQuota = %v", q)
		}
	}
	if hits.Load() != 1 {
		t.Fatalf("ctl hits = %d, want 1 (cached)", hits.Load())
	}
	s.invalidateOvCache()
	if q := s.providerQuota(); q == nil || q["total"] != 1000 {
		t.Fatalf("providerQuota after invalidate = %v", q)
	}
	if hits.Load() != 2 {
		t.Fatalf("ctl hits after invalidate = %d, want 2", hits.Load())
	}
}

// compose 确定性缓存：同输入回副本（改不坏），resources 一变
// 哈希变、结果跟着变（保存资源后自动失效，不用手动刷新）。
func TestComposeConfigCache(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	isolateResources(t, s)
	raw := []byte("mixed-port: 7890\nproxies: []\nrules:\n  - MATCH,DIRECT\n")
	out1, _ := composeConfig("sub", raw)
	out1[0] = 'X' // 改返回值不能污染缓存
	out2, _ := composeConfig("sub", raw)
	if strings.HasPrefix(string(out2), "X") || !strings.Contains(string(out2), "mixed-port: 7890") {
		t.Fatalf("compose cache polluted:\n%s", out2)
	}
	// 加一条配置资源规则：结果必须反映新资源
	res := loadProfileResources("sub")
	res.AddedRules = append(res.AddedRules, AddedRule{
		Type: "DOMAIN", Value: "cache.example.com", Target: "DIRECT", Position: "prepend",
	})
	if err := saveProfileResources("sub", res); err != nil {
		t.Fatal(err)
	}
	out3, _ := composeConfig("sub", raw)
	if !strings.Contains(string(out3), "cache.example.com") {
		t.Fatalf("compose after resources change missing new rule:\n%s", out3)
	}
}

// 代理组磁盘缓存：抓取成功落盘；新进程（新 appState）首请求
// 先回磁盘旧组（stale），后台刷新后拿新值；active 不符不用。
func TestProxyGroupsDiskCacheSWR(t *testing.T) {
	s, stub := pgTestState(t)
	dir := t.TempDir()
	s.configDir = dir
	s.profileState = map[string]any{"active": "sub"}
	out := pgGet(t, s)
	if len(out.Groups) != 1 || out.Groups[0].Now != "节点A" {
		t.Fatalf("first groups = %+v", out.Groups)
	}
	if _, err := os.Stat(filepath.Join(dir, "proxy-groups-cache.json")); err != nil {
		t.Fatalf("disk cache not written: %v", err)
	}
	// 模拟进程重启：新 appState 无进程缓存，内核里 now 已变节点B
	stub.now.Store("节点B")
	s2 := &appState{
		secret: "test", configDir: dir,
		profileState: map[string]any{"active": "sub"},
	}
	s2.runningFlag.Store(true)
	out = pgGet(t, s2)
	if !out.Stale || len(out.Groups) != 1 || out.Groups[0].Now != "节点A" {
		t.Fatalf("disk stale serve = %+v stale=%v, want old groups first", out.Groups, out.Stale)
	}
	// 后台刷新完成后补拉拿新值（前端 stale 续拉同理）
	deadline := time.Now().Add(3 * time.Second)
	for {
		out = pgGet(t, s2)
		if len(out.Groups) == 1 && out.Groups[0].Now == "节点B" && !out.Stale {
			break
		}
		if time.Now().After(deadline) {
			t.Fatalf("background refresh never landed: %+v stale=%v", out.Groups, out.Stale)
		}
		time.Sleep(50 * time.Millisecond)
	}
	// 磁盘文件不含节点凭据类字段（只有组/成员名/延迟）
	rawDisk, err := os.ReadFile(filepath.Join(dir, "proxy-groups-cache.json"))
	if err != nil {
		t.Fatal(err)
	}
	var disk pgDiskCache
	if json.Unmarshal(rawDisk, &disk) != nil || disk.Active != "sub" {
		t.Fatalf("disk cache meta = %+v", disk)
	}
	// active 不符：磁盘缓存不用，走同步抓取拿当前值
	s3 := &appState{
		secret: "test", configDir: dir,
		profileState: map[string]any{"active": "other"},
	}
	s3.runningFlag.Store(true)
	out = pgGet(t, s3)
	if out.Stale || len(out.Groups) != 1 || out.Groups[0].Now != "节点B" {
		t.Fatalf("active mismatch should not serve disk cache: %+v stale=%v", out.Groups, out.Stale)
	}
}
