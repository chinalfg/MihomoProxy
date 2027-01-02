package mobilebox

import (
	"net"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"
)

func TestRewriteDelayProbe(t *testing.T) {
	if defaultDelayProbeURL != "https://www.gstatic.com/generate_204" {
		t.Fatalf("defaultDelayProbeURL = %q", defaultDelayProbeURL)
	}
	if domesticDelayProbeURL != "http://connect.rom.miui.com/generate_204" {
		t.Fatalf("domesticDelayProbeURL = %q", domesticDelayProbeURL)
	}
	s := &appState{profileState: map[string]any{}}
	orig := "https://example.com/old-probe"
	q := url.Values{"timeout": {"5000"}, "url": {orig}}.Encode()
	cnNode := url.PathEscape("百度直连/保定联通①")
	cnsNode := url.PathEscape("CNS订阅/节点A")
	cn2Node := url.PathEscape("香港 CN2 GIA")
	foreignNode := url.PathEscape("香港/节点A")

	cases := []struct {
		name     string
		path     string
		query    string
		expected string
	}{
		// 转发层实际传入的是去掉 /api/mihomo/ 的 suffix（无前导斜杠）
		{
			name:     "转发 suffix：国内节点（直连/联通）走国内地址",
			path:     "proxies/" + cnNode + "/delay",
			query:    q,
			expected: domesticDelayProbeURL,
		},
		{
			name:     "转发 suffix：CNS 节点按国外测（关键词不收单独 cn）",
			path:     "proxies/" + cnsNode + "/delay",
			query:    q,
			expected: defaultDelayProbeURL,
		},
		{
			name:     "转发 suffix：香港 CN2 是国外出口，不走国内地址",
			path:     "proxies/" + cn2Node + "/delay",
			query:    q,
			expected: defaultDelayProbeURL,
		},
		{
			name:     "转发 suffix：国外节点走 gstatic",
			path:     "proxies/" + foreignNode + "/delay",
			query:    q,
			expected: defaultDelayProbeURL,
		},
		// 兼容完整请求路径与带前导斜杠路径
		{
			name:     "完整路径：国内节点走国内地址",
			path:     "/api/mihomo/proxies/" + cnNode + "/delay",
			query:    q,
			expected: domesticDelayProbeURL,
		},
		{
			name:     "带斜杠路径：国内节点走国内地址",
			path:     "/proxies/" + cnNode + "/delay",
			query:    q,
			expected: domesticDelayProbeURL,
		},
		// 整组批量测速：group/<name>/delay 同样改写，按组名分派
		{
			name:     "转发 suffix：整组批量（普通组）走 gstatic",
			path:     "group/" + url.PathEscape("🚀 节点选择") + "/delay",
			query:    q,
			expected: defaultDelayProbeURL,
		},
		{
			name:     "转发 suffix：免流组整组批量走国内地址",
			path:     "group/" + url.PathEscape("免流") + "/delay",
			query:    q,
			expected: domesticDelayProbeURL,
		},
		{
			name:     "完整路径：整组批量（国外组）走 gstatic",
			path:     "/api/mihomo/group/" + foreignNode + "/delay",
			query:    q,
			expected: defaultDelayProbeURL,
		},
		{
			name:     "非 delay 请求不改写",
			path:     "proxies",
			query:    q,
			expected: orig,
		},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			got := s.rewriteDelayProbe(tc.path, tc.query)
			v, err := url.ParseQuery(got)
			if err != nil {
				t.Fatal(err)
			}
			if v.Get("url") != tc.expected {
				t.Fatalf("url = %q, want %q", v.Get("url"), tc.expected)
			}
			if v.Get("timeout") != "5000" {
				t.Fatalf("timeout lost: %q", got)
			}
		})
	}
}

// 保证转发层 handlerMihomoProxy 的调用形式能命中改写
func TestRewriteDelayProbeMatchesForwardedSuffix(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	escaped := "/api/mihomo/proxies/" + url.PathEscape("百度直连/保定联通①") + "/delay"
	suffix := strings.TrimPrefix(escaped, "/api/mihomo/")
	q := url.Values{"timeout": {"5000"}, "url": {"https://example.com/old-probe"}}.Encode()
	v, _ := url.ParseQuery(s.rewriteDelayProbe(suffix, q))
	if v.Get("url") != domesticDelayProbeURL {
		t.Fatalf("forwarded suffix url = %q, want %q", v.Get("url"), domesticDelayProbeURL)
	}
}

// 转发层必须真的调用 rewriteDelayProbe：函数写好没接线时，
// 测速地址不生效（2026-12-31 实测坏）。
func TestHandleMihomoProxyRewritesDelayProbe(t *testing.T) {
	var gotQuery string
	ln, err := net.Listen("tcp", "127.0.0.1:19090")
	if err != nil {
		t.Skipf("ctl port busy: %v", err)
	}
	srv := &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotQuery = r.URL.RawQuery
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"delay":123}`))
	})}
	go func() { _ = srv.Serve(ln) }()
	defer srv.Close()

	s := &appState{profileState: map[string]any{}}
	s.runningFlag.Store(true)
	q := url.Values{"timeout": {"5000"}, "url": {"https://example.com/old-probe"}}.Encode()

	for _, tc := range []struct{ node, want string }{
		{"钉钉直连/节点A", domesticDelayProbeURL},
		{"香港/节点A", defaultDelayProbeURL},
	} {
		gotQuery = ""
		req := httptest.NewRequest(http.MethodGet,
			"/api/mihomo/proxies/"+url.PathEscape(tc.node)+"/delay?"+q, nil)
		rec := httptest.NewRecorder()
		s.handleMihomoProxy(rec, req)
		if rec.Code != http.StatusOK {
			t.Fatalf("%s: status=%d body=%s", tc.node, rec.Code, rec.Body.String())
		}
		v, _ := url.ParseQuery(gotQuery)
		if v.Get("url") != tc.want {
			t.Fatalf("%s: forwarded url=%q want %q", tc.node, v.Get("url"), tc.want)
		}
	}
}
