package mobilebox

import (
	"net/url"
	"strings"
	"testing"
)

func TestRewriteDelayProbe(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	orig := "https://www.gstatic.com/generate_204"
	q := url.Values{"timeout": {"5000"}, "url": {orig}}.Encode()
	cnNode := url.PathEscape("百度直连/保定联通①")
	cnsNode := url.PathEscape("CNS订阅/节点A")
	foreignNode := url.PathEscape("香港/节点A")

	cases := []struct {
		name     string
		path     string
		query    string
		expected string
	}{
		// 转发层实际传入的是去掉 /api/mihomo/ 的 suffix（无前导斜杠）
		{
			name:     "转发 suffix：百度直连节点改用百度",
			path:     "proxies/" + cnNode + "/delay",
			query:    q,
			expected: cnDelayProbeURL,
		},
		{
			name:     "转发 suffix：CNS 节点改用百度",
			path:     "proxies/" + cnsNode + "/delay",
			query:    q,
			expected: cnDelayProbeURL,
		},
		{
			name:     "转发 suffix：国外节点保持 gstatic",
			path:     "proxies/" + foreignNode + "/delay",
			query:    q,
			expected: orig,
		},
		// 兼容完整请求路径与带前导斜杠路径
		{
			name:     "完整路径：百度直连节点改用百度",
			path:     "/api/mihomo/proxies/" + cnNode + "/delay",
			query:    q,
			expected: cnDelayProbeURL,
		},
		{
			name:     "带斜杠路径：百度直连节点改用百度",
			path:     "/proxies/" + cnNode + "/delay",
			query:    q,
			expected: cnDelayProbeURL,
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

	s.profileState["delay_probe_url"] = "https://example.com/check"
	got := s.rewriteDelayProbe("proxies/"+foreignNode+"/delay", q)
	v, _ := url.ParseQuery(got)
	if v.Get("url") != "https://example.com/check" {
		t.Fatalf("custom url = %q", v.Get("url"))
	}
}

// 保证转发层 handlerMihomoProxy 的调用形式能命中改写
func TestRewriteDelayProbeMatchesForwardedSuffix(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	escaped := "/api/mihomo/proxies/" + url.PathEscape("百度直连/保定联通①") + "/delay"
	suffix := strings.TrimPrefix(escaped, "/api/mihomo/")
	q := url.Values{"timeout": {"5000"}, "url": {"https://www.gstatic.com/generate_204"}}.Encode()
	v, _ := url.ParseQuery(s.rewriteDelayProbe(suffix, q))
	if v.Get("url") != cnDelayProbeURL {
		t.Fatalf("forwarded suffix url = %q, want %q", v.Get("url"), cnDelayProbeURL)
	}
}
