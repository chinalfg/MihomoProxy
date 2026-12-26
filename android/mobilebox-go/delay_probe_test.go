package mobilebox

import (
	"net/url"
	"testing"
)

func TestRewriteDelayProbe(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	orig := "https://www.gstatic.com/generate_204"
	q := url.Values{"timeout": {"5000"}, "url": {orig}}.Encode()

	cases := []struct {
		name     string
		path     string
		query    string
		expected string
	}{
		{
			name:     "百度直连节点改用百度",
			path:     "/proxies/" + url.PathEscape("百度直连/保定联通①") + "/delay",
			query:    q,
			expected: cnDelayProbeURL,
		},
		{
			name:     "CNS 节点改用百度",
			path:     "/proxies/" + url.PathEscape("CNS订阅/节点A") + "/delay",
			query:    q,
			expected: cnDelayProbeURL,
		},
		{
			name:     "国外节点保持 gstatic",
			path:     "/proxies/" + url.PathEscape("香港/节点A") + "/delay",
			query:    q,
			expected: orig,
		},
		{
			name:     "非 delay 请求不改写",
			path:     "/proxies",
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
		})
	}

	s.profileState["delay_probe_url"] = "https://example.com/check"
	got := s.rewriteDelayProbe("/proxies/"+url.PathEscape("香港/节点A")+"/delay", q)
	v, _ := url.ParseQuery(got)
	if v.Get("url") != "https://example.com/check" {
		t.Fatalf("custom url = %q", v.Get("url"))
	}
}
