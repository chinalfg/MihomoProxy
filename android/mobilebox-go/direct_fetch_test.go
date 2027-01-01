package mobilebox

import (
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
	"time"
)

func TestDirectHTTPClientIgnoresEnvProxy(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("subscription-userinfo", "upload=1; download=2; total=100; expire=1893456000")
		_, _ = w.Write([]byte("proxies: []\n"))
	}))
	defer srv.Close()
	os.Setenv("HTTP_PROXY", "http://127.0.0.1:1")
	os.Setenv("HTTPS_PROXY", "http://127.0.0.1:1")
	defer os.Unsetenv("HTTP_PROXY")
	defer os.Unsetenv("HTTPS_PROXY")
	resp, err := directHTTPClient(5 * time.Second).Get(srv.URL)
	if err != nil {
		t.Fatalf("direct fetch failed with env proxy set: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != 200 {
		t.Fatalf("status %d", resp.StatusCode)
	}
}

func TestStructurePutStampsCustomHostOnNewProvider(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	s.profileState["custom_host"] = "host.example.com"
	s.profileState["custom_host_on"] = true
	code, out := structurePut(t, s, `{"sections":{"proxy-providers":{"airport":{"type":"http","url":"https://example.com/sub","interval":3600,"proxy":"DIRECT"}}}}`)
	if code != 200 {
		t.Fatalf("PUT -> %d %v", code, out)
	}
	raw := readProfile(t, path)
	if !strings.Contains(raw, "override-expr") || !strings.Contains(raw, "host.example.com") {
		t.Fatalf("provider missing custom host expr:\n%s", raw)
	}
	if !strings.Contains(raw, "proxy: DIRECT") {
		t.Fatalf("provider proxy DIRECT lost:\n%s", raw)
	}
}
