package mobilebox

import (
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"
)

// 主订阅条目规则：优先「订阅链接」http 条目，否则第一个 http 条目；
// file 条目与空 url 跳过；header User-Agent 列表/字符串/大小写键都认。
func TestMainHTTPProviderSelection(t *testing.T) {
	cases := []struct {
		name     string
		yaml     string
		wantName string
		wantURL  string
		wantUA   string
		wantOK   bool
	}{
		{
			name: "订阅链接优先于靠前的 http 条目",
			yaml: "proxy-providers:\n" +
				"  airport: {type: http, url: \"https://example.com/a\"}\n" +
				"  订阅链接: {type: http, url: \"https://example.com/sub\"}\n",
			wantName: "订阅链接", wantURL: "https://example.com/sub", wantOK: true,
		},
		{
			name: "订阅链接非 http 时取第一个 http",
			yaml: "proxy-providers:\n" +
				"  订阅链接: {type: file, path: ./providers/local.yaml}\n" +
				"  airport: {type: http, url: \"https://example.com/a\"}\n" +
				"  other: {type: http, url: \"https://example.com/b\"}\n",
			wantName: "airport", wantURL: "https://example.com/a", wantOK: true,
		},
		{
			name: "空 url 跳过，UA 列表形式",
			yaml: "proxy-providers:\n" +
				"  empty: {type: http, url: \"\"}\n" +
				"  airport:\n    type: http\n    url: https://example.com/a\n" +
				"    header: {User-Agent: [\"fake-agent/2.0\"]}\n",
			wantName: "airport", wantURL: "https://example.com/a",
			wantUA: "fake-agent/2.0", wantOK: true,
		},
		{
			name: "UA 字符串形式与小写键",
			yaml: "proxy-providers:\n" +
				"  airport:\n    type: http\n    url: https://example.com/a\n" +
				"    header: {user-agent: \"fake-agent/3.0\"}\n",
			wantName: "airport", wantURL: "https://example.com/a",
			wantUA: "fake-agent/3.0", wantOK: true,
		},
		{
			name:   "没有 http 条目",
			yaml:   "proxy-providers:\n  local: {type: file, path: ./providers/local.yaml}\n",
			wantOK: false,
		},
		{
			name:   "没有代理集合区",
			yaml:   "proxies: []\n",
			wantOK: false,
		},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			_, root, err := parseProfileDoc([]byte(tc.yaml))
			if err != nil {
				t.Fatal(err)
			}
			main, ok := mainHTTPProvider(extractAllSections(root))
			if ok != tc.wantOK || main.Name != tc.wantName ||
				main.URL != tc.wantURL || main.UserAgent != tc.wantUA {
				t.Fatalf("main = %+v ok=%v, want %q %q %q ok=%v",
					main, ok, tc.wantName, tc.wantURL, tc.wantUA, tc.wantOK)
			}
		})
	}
}

func quotaServer(t *testing.T, total int64, hits *atomic.Int32, lastUA *atomic.Value) *httptest.Server {
	t.Helper()
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if hits != nil {
			hits.Add(1)
		}
		if lastUA != nil {
			lastUA.Store(r.UserAgent())
		}
		w.Header().Set("subscription-userinfo",
			"upload=100; download=200; total="+strconv.FormatInt(total, 10)+"; expire=1893456000")
		_, _ = w.Write([]byte("proxies: []\n"))
	}))
	t.Cleanup(srv.Close)
	return srv
}

// 手动在代理集合加 http 条目保存：抓 subscription-userinfo 存配额
// （带条目 header UA），profile 链接跟随，订阅卡片能显示配额。
func TestStructureSaveManualProviderFetchesQuota(t *testing.T) {
	var hits atomic.Int32
	var lastUA atomic.Value
	srv := quotaServer(t, 1000, &hits, &lastUA)
	s, path := structureTestState(t, syncedSample)
	s.quotaFetch = nil // 真实抓取（httptest 假响应头）

	code, out := structurePut(t, s, `{"sections":{"proxy-providers":{"机场":{`+
		`"type":"http","url":"`+srv.URL+`/sub","path":"./providers/airport.yaml","interval":3600,`+
		`"header":{"User-Agent":["fake-agent/2.0"]}}}}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	if hits.Load() != 1 || lastUA.Load() != "fake-agent/2.0" {
		t.Fatalf("quota fetch hits=%d ua=%v", hits.Load(), lastUA.Load())
	}
	if out["has_quota"] != true || out["quota_provider"] != "机场" ||
		out["source_url"] != srv.URL+"/sub" {
		t.Fatalf("out = %v", out)
	}
	if !notesContain(outNotes(out), "跟随代理集合「机场」") ||
		!notesContain(outNotes(out), "配额已更新") {
		t.Fatalf("notes = %v", out["notes"])
	}
	if got := s.meta["sub"]["source_url"]; got != srv.URL+"/sub" {
		t.Fatalf("meta source_url = %v", got)
	}
	sub, _ := s.meta["sub"]["subscription"].(map[string]any)
	if sub == nil || int64Or(sub["total"], 0) != 1000 ||
		int64Or(sub["expire"], 0) != 1893456000 {
		t.Fatalf("subscription meta = %v", s.meta["sub"])
	}
	if raw := readProfile(t, path); !strings.Contains(raw, "机场:") {
		t.Fatalf("manual entry not saved:\n%s", raw)
	}
	// 订阅列表卡片下发配额
	items, _ := s.listProfiles()["profiles"].([]map[string]any)
	if len(items) != 1 || items[0]["quota_used"] != int64(300) ||
		items[0]["quota_total"] != int64(1000) ||
		items[0]["quota_expire"] != int64(1893456000) ||
		items[0]["quota_from"] != "subscription" {
		t.Fatalf("listProfiles item = %v", items)
	}
	// effective 标注主条目
	eff, _ := structureGet(t, s)["effective"].(map[string]any)
	mp, _ := eff["main_provider"].(map[string]any)
	if mp["name"] != "机场" || mp["present"] != true {
		t.Fatalf("effective.main_provider = %v", mp)
	}
}

// 抓不到配额（无响应头/链接非法）notes 明示，不拦截保存，链接仍跟随。
func TestStructureSaveProviderQuotaFailureNoteNotBlock(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("proxies: []\n")) // 没有 subscription-userinfo
	}))
	defer srv.Close()
	s, path := structureTestState(t, syncedSample)
	s.quotaFetch = nil

	code, out := structurePut(t, s, `{"sections":{"proxy-providers":{"机场":{`+
		`"type":"http","url":"`+srv.URL+`/sub","interval":3600}}}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	if out["has_quota"] != false || out["source_url"] != srv.URL+"/sub" {
		t.Fatalf("out = %v", out)
	}
	if !notesContain(outNotes(out), "配额获取失败") ||
		!notesContain(outNotes(out), "subscription-userinfo") {
		t.Fatalf("notes = %v", out["notes"])
	}
	if raw := readProfile(t, path); !strings.Contains(raw, "机场:") {
		t.Fatalf("entry not saved despite quota failure:\n%s", raw)
	}
	if _, has := s.meta["sub"]["subscription"]; has {
		t.Fatalf("stale subscription meta = %v", s.meta["sub"])
	}

	// 链接不是 http/https：同样只明示不拦截
	code, out = structurePut(t, s, `{"sections":{"proxy-providers":{"机场":{`+
		`"type":"http","url":"ftp://example.com/sub","interval":3600}}}}`)
	if code != 200 {
		t.Fatalf("bad-url PUT -> %d %v", code, out)
	}
	if out["has_quota"] != false ||
		!notesContain(outNotes(out), "配额获取失败") {
		t.Fatalf("out = %v", out)
	}
}

// profile 链接跟随主条目：改「订阅链接」url 跟随并重抓；删掉它后
// 跟随下一个 http 条目；新增非主条目不抢主、不重抓。
func TestProfileURLFollowsMainProvider(t *testing.T) {
	var hitsA, hitsB atomic.Int32
	srvA := quotaServer(t, 1000, &hitsA, nil)
	srvB := quotaServer(t, 2000, &hitsB, nil)
	sample := `mixed-port: 7890
mode: rule
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-providers:
  airport:
    type: http
    url: ` + srvB.URL + `/sub
    interval: 3600
  订阅链接:
    type: http
    url: https://example.com/old?token=fake-old
    interval: 3600
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1]
    use: [airport, 订阅链接]
rules:
  - MATCH,PROXY
`
	s, _ := structureTestState(t, sample)
	s.quotaFetch = nil
	s.meta["sub"]["source_url"] = "https://example.com/old?token=fake-old"

	// 改主条目 url：meta 跟随新 url，配额按新条目抓
	code, out := structurePut(t, s, `{"sections":{"proxy-providers":{`+
		`"airport":{"type":"http","url":"`+srvB.URL+`/sub","interval":3600},`+
		`"订阅链接":{"type":"http","url":"`+srvA.URL+`/sub","interval":3600}}}}`)
	if code != 200 {
		t.Fatalf("edit main PUT -> %d %v", code, out)
	}
	if out["source_url"] != srvA.URL+"/sub" || out["quota_provider"] != "订阅链接" ||
		out["has_quota"] != true || hitsA.Load() != 1 || hitsB.Load() != 0 {
		t.Fatalf("out = %v hitsA=%d hitsB=%d", out, hitsA.Load(), hitsB.Load())
	}
	if sub, _ := s.meta["sub"]["subscription"].(map[string]any); int64Or(sub["total"], 0) != 1000 {
		t.Fatalf("subscription meta = %v", s.meta["sub"])
	}

	// 新增非主条目：主条目不变，不重抓，meta 不动
	code, out = structurePut(t, s, `{"sections":{"proxy-providers":{`+
		`"airport":{"type":"http","url":"`+srvB.URL+`/sub","interval":3600},`+
		`"订阅链接":{"type":"http","url":"`+srvA.URL+`/sub","interval":3600},`+
		`"extra":{"type":"http","url":"https://example.com/extra","interval":3600}}}}`)
	if code != 200 {
		t.Fatalf("add extra PUT -> %d %v", code, out)
	}
	if out["source_url"] != srvA.URL+"/sub" || out["has_quota"] != true ||
		hitsA.Load() != 1 || hitsB.Load() != 0 {
		t.Fatalf("out = %v hitsA=%d hitsB=%d", out, hitsA.Load(), hitsB.Load())
	}

	// 删掉「订阅链接」：跟随第一个 http 条目 airport 并重抓其配额
	code, out = structurePut(t, s, `{"sections":{"proxy-providers":{`+
		`"airport":{"type":"http","url":"`+srvB.URL+`/sub","interval":3600}}}}`)
	if code != 200 {
		t.Fatalf("delete main PUT -> %d %v", code, out)
	}
	if out["source_url"] != srvB.URL+"/sub" || out["quota_provider"] != "airport" ||
		out["has_quota"] != true || hitsB.Load() != 1 {
		t.Fatalf("out = %v hitsB=%d", out, hitsB.Load())
	}
	if !notesContain(outNotes(out), "跟随代理集合「airport」") {
		t.Fatalf("notes = %v", out["notes"])
	}
	if sub, _ := s.meta["sub"]["subscription"].(map[string]any); int64Or(sub["total"], 0) != 2000 {
		t.Fatalf("subscription meta = %v", s.meta["sub"])
	}
}
