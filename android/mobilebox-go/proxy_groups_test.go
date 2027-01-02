package mobilebox

import (
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

func TestTrimProxyGroups(t *testing.T) {
	raw := json.RawMessage(`{
		"节点A":{"name":"节点A","type":"VMess","now":"节点A","history":[{"delay":123}],"alive":true},
		"香港":{"name":"香港","type":"Selector","now":"节点A","all":["节点A","DIRECT"],"history":[]},
		"GLOBAL":{"name":"GLOBAL","type":"Selector","now":"香港","all":["香港","DIRECT"],"history":[]},
		"隐藏组":{"name":"隐藏组","type":"Selector","now":"","all":["DIRECT"],"hidden":true,"history":[]},
		"节点B":{"name":"节点B","type":"Trojan","now":"节点B","history":[],"alive":true}
	}`)
	groups, delays := trimProxyGroups(raw)
	if len(groups) != 2 {
		t.Fatalf("groups=%d want 2: %+v", len(groups), groups)
	}
	if groups[0].Name != "GLOBAL" || groups[1].Name != "香港" {
		t.Fatalf("order=%s,%s want GLOBAL,香港", groups[0].Name, groups[1].Name)
	}
	if delays["节点A"] != 123 || len(delays) != 1 {
		t.Fatalf("delays=%v want only 节点A=123", delays)
	}
}

// --- SWR / 失效 / 空结果（代理组加载提速批） ---

type pgStub struct {
	now     atomic.Value // string：组1 当前节点
	empty   atomic.Bool
	partial atomic.Bool  // 组存在但成员为空（provider 后台填充中）
	delay   atomic.Int64 // /proxies 人为延迟 ms
	hits    atomic.Int64 // /proxies 命中次数
}

func (st *pgStub) handler(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Content-Type", "application/json")
	switch r.URL.Path {
	case "/configs":
		_, _ = w.Write([]byte(`{"mode":"rule"}`))
	case "/proxies":
		st.hits.Add(1)
		if d := st.delay.Load(); d > 0 {
			time.Sleep(time.Duration(d) * time.Millisecond)
		}
		if st.empty.Load() {
			_, _ = w.Write([]byte(`{"proxies":{}}`))
			return
		}
		if st.partial.Load() {
			_, _ = w.Write([]byte(`{"proxies":{"组1":{"type":"Selector","now":"","all":[],"history":[]}}}`))
			return
		}
		now, _ := st.now.Load().(string)
		_, _ = fmt.Fprintf(w, `{"proxies":{`+
			`"节点A":{"type":"VMess","now":"节点A","history":[{"delay":10}]},`+
			`"节点B":{"type":"VMess","now":"节点B","history":[{"delay":20}]},`+
			`"组1":{"type":"Selector","now":%q,"all":["节点A","节点B"],"history":[]}}}`,
			now)
	default:
		w.WriteHeader(404)
	}
}

func pgTestState(t *testing.T) (*appState, *pgStub) {
	t.Helper()
	stub := &pgStub{}
	stub.now.Store("节点A")
	srv := httptest.NewServer(http.HandlerFunc(stub.handler))
	oldPort := ctlPort
	u, err := url.Parse(srv.URL)
	if err != nil {
		t.Fatal(err)
	}
	ctlPort, _ = strconv.Atoi(u.Port())
	markCtlUp()
	t.Cleanup(func() { srv.Close(); ctlPort = oldPort; markCtlUp() })
	s := &appState{secret: "test"}
	s.runningFlag.Store(true)
	return s, stub
}

type pgResp struct {
	Running    bool             `json:"running"`
	Mode       string           `json:"mode"`
	Stale      bool             `json:"stale"`
	Incomplete bool             `json:"incomplete"`
	Groups     []proxyGroupItem `json:"groups"`
	Delays     map[string]int   `json:"delays"`
}

func pgGet(t *testing.T, s *appState) pgResp {
	t.Helper()
	rec := httptest.NewRecorder()
	s.handleProxyGroups(rec, httptest.NewRequest(http.MethodGet, "/api/proxy-groups", nil))
	if rec.Code != 200 {
		t.Fatalf("status=%d body=%s", rec.Code, rec.Body.String())
	}
	var out pgResp
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatalf("decode: %v body=%s", err, rec.Body.String())
	}
	return out
}

func pgBackdate(s *appState, age time.Duration) {
	s.pgMu.Lock()
	s.pgCacheAt = time.Now().Add(-age)
	s.pgMu.Unlock()
}

func TestProxyGroupsFreshCacheSkipsKernel(t *testing.T) {
	s, stub := pgTestState(t)
	first := pgGet(t, s)
	if len(first.Groups) != 1 || first.Groups[0].Now != "节点A" || first.Stale {
		t.Fatalf("first=%+v", first)
	}
	if first.Delays["节点A"] != 10 {
		t.Fatalf("delays=%v", first.Delays)
	}
	second := pgGet(t, s)
	if second.Stale || stub.hits.Load() != 1 {
		t.Fatalf("fresh cache must not hit kernel: stale=%v hits=%d", second.Stale, stub.hits.Load())
	}
}

func TestProxyGroupsSWRStaleThenRefresh(t *testing.T) {
	s, stub := pgTestState(t)
	pgGet(t, s) // 同步种子缓存
	stub.now.Store("节点B")
	stub.delay.Store(300)
	pgBackdate(s, 5*time.Second) // 过期未失效 -> SWR

	start := time.Now()
	stale := pgGet(t, s)
	if elapsed := time.Since(start); elapsed > 200*time.Millisecond {
		t.Fatalf("stale response waited %v, want immediate old value", elapsed)
	}
	if !stale.Stale || stale.Groups[0].Now != "节点A" {
		t.Fatalf("stale=%+v want old now + stale flag", stale)
	}
	// 后台刷新完成后补拉应拿到新值且不再 stale
	deadline := time.Now().Add(3 * time.Second)
	for {
		got := pgGet(t, s)
		if !got.Stale && got.Groups[0].Now == "节点B" {
			break
		}
		if time.Now().After(deadline) {
			t.Fatalf("background refresh never landed: %+v hits=%d", got, stub.hits.Load())
		}
		time.Sleep(50 * time.Millisecond)
	}
	if stub.hits.Load() != 2 {
		t.Fatalf("hits=%d want 2 (seed + one background refresh)", stub.hits.Load())
	}
}

func TestProxyGroupsDirtySyncRefresh(t *testing.T) {
	s, stub := pgTestState(t)
	pgGet(t, s)
	stub.now.Store("节点B")
	s.invalidateProxyGroupsCache() // 模拟选节点
	got := pgGet(t, s)
	if got.Stale || got.Groups[0].Now != "节点B" {
		t.Fatalf("after invalidate first load must return new value synchronously: %+v", got)
	}
}

func TestProxyGroupsDirtySingleflight(t *testing.T) {
	s, stub := pgTestState(t)
	pgGet(t, s)
	stub.now.Store("节点B")
	stub.delay.Store(200)
	s.invalidateProxyGroupsCache()
	var wg sync.WaitGroup
	results := make([]pgResp, 8)
	for i := range results {
		wg.Add(1)
		go func(i int) {
			defer wg.Done()
			rec := httptest.NewRecorder()
			s.handleProxyGroups(rec, httptest.NewRequest(http.MethodGet, "/api/proxy-groups", nil))
			_ = json.Unmarshal(rec.Body.Bytes(), &results[i])
		}(i)
	}
	wg.Wait()
	for i, r := range results {
		if len(r.Groups) != 1 || r.Groups[0].Now != "节点B" {
			t.Fatalf("result %d=%+v", i, r)
		}
	}
	if stub.hits.Load() != 2 {
		t.Fatalf("hits=%d want 2 (seed + one singleflight fetch)", stub.hits.Load())
	}
}

func TestProxyGroupsEmptyDoesNotOverwrite(t *testing.T) {
	s, stub := pgTestState(t)
	pgGet(t, s) // 非空缓存
	stub.empty.Store(true)
	s.invalidateProxyGroupsCache() // 模拟重启窗口：内核回空组
	got := pgGet(t, s)
	if len(got.Groups) != 1 {
		t.Fatalf("empty fetch overwrote non-empty cache: %+v", got)
	}
	s.pgMu.Lock()
	dirty, grps := s.pgDirty, s.pgCacheGrps
	s.pgMu.Unlock()
	if !dirty || grps != 1 {
		t.Fatalf("dirty=%v cachedGroups=%d want dirty retry with old cache kept", dirty, grps)
	}
	// 再抓仍空（跨度未满）继续保旧值
	if got := pgGet(t, s); len(got.Groups) != 1 {
		t.Fatalf("second empty overwrote cache: %+v", got)
	}
	// 连续空够久（模拟 streak 已满且首次空在 11 秒前）-> 认定真空配置
	s.pgMu.Lock()
	s.pgEmptyN = pgEmptyAccept - 1
	s.pgEmptySince = time.Now().Add(-11 * time.Second)
	s.pgMu.Unlock()
	if got := pgGet(t, s); len(got.Groups) != 0 {
		t.Fatalf("genuinely empty config never accepted: %+v", got)
	}
}

func TestProxyGroupsEmptyNoCache(t *testing.T) {
	s, stub := pgTestState(t)
	stub.empty.Store(true)
	got := pgGet(t, s)
	if !got.Running || len(got.Groups) != 0 {
		t.Fatalf("empty with no cache=%+v", got)
	}
}

func TestProxyGroupsTooOldSyncRefresh(t *testing.T) {
	s, stub := pgTestState(t)
	pgGet(t, s)
	stub.now.Store("节点B")
	pgBackdate(s, pgStaleMaxAge+time.Second) // 退后台太久：同步抓不回太旧值
	got := pgGet(t, s)
	if got.Stale || got.Groups[0].Now != "节点B" {
		t.Fatalf("too-old cache must sync refresh: %+v", got)
	}
}

func TestProxyGroupsIncompleteEmptyGroup(t *testing.T) {
	s, stub := pgTestState(t)
	stub.partial.Store(true) // provider 未填充：组在、成员空
	got := pgGet(t, s)
	if !got.Incomplete || len(got.Groups) != 1 || len(got.Groups[0].All) != 0 {
		t.Fatalf("partial must be flagged incomplete: %+v", got)
	}
	// 不完整缓存不算新鲜：provider 填好后下次请求同步拿到全量，
	// 不用等 TTL、不用手动刷多次。
	stub.partial.Store(false)
	got = pgGet(t, s)
	if got.Incomplete || len(got.Groups[0].All) != 2 {
		t.Fatalf("after provider filled, next load must be complete: %+v", got)
	}
	if stub.hits.Load() != 2 {
		t.Fatalf("hits=%d want 2 (partial + refetch)", stub.hits.Load())
	}
	// 完整后进新鲜缓存，不再打内核
	got = pgGet(t, s)
	if got.Incomplete || stub.hits.Load() != 2 {
		t.Fatalf("complete cache must be fresh: %+v hits=%d", got, stub.hits.Load())
	}
}

func TestProxyGroupsShrinkDoesNotOverwrite(t *testing.T) {
	s, stub := pgTestState(t)
	pgGet(t, s) // 完整缓存：组1 两成员
	stub.partial.Store(true)
	s.invalidateProxyGroupsCache() // 模拟重启后 provider 未填充
	got := pgGet(t, s)
	if !got.Incomplete || len(got.Groups[0].All) != 2 {
		t.Fatalf("shrink result overwrote fuller cache: %+v", got)
	}
	// provider 填好后恢复完整且不再 incomplete
	stub.partial.Store(false)
	got = pgGet(t, s)
	if got.Incomplete || len(got.Groups[0].All) != 2 {
		t.Fatalf("after refill: %+v", got)
	}
}

func TestFillGroupIconsFromConfig(t *testing.T) {
	dir := t.TempDir()
	active := filepath.Join(dir, "active.yaml")
	cfg := "proxy-groups:\n" +
		"  - name: 香港\n    type: select\n    icon: https://example.com/hk.png\n" +
		"  - name: 无图标\n    type: select\n"
	if err := os.WriteFile(active, []byte(cfg), 0o600); err != nil {
		t.Fatal(err)
	}
	s := &appState{activePath: active, configDir: dir}
	groups := []proxyGroupItem{
		{Name: "香港", Type: "Selector"},
		{Name: "无图标", Type: "Selector"},
		{Name: "内核已给", Type: "Selector", Icon: "https://example.com/k.svg"},
	}
	s.fillGroupIcons(groups)
	if groups[0].Icon != "https://example.com/hk.png" {
		t.Fatalf("icon=%q want config icon", groups[0].Icon)
	}
	if groups[1].Icon != "" || groups[2].Icon != "https://example.com/k.svg" {
		t.Fatalf("groups=%+v", groups)
	}
}
