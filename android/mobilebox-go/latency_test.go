package mobilebox

import (
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestMeasureLatencyOK(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusNoContent)
	}))
	defer srv.Close()
	ms, ok := measureLatency(&http.Client{Timeout: 5 * time.Second}, srv.URL)
	if !ok || ms < 1 {
		t.Fatalf("expected ok latency >=1, got %d ok=%v", ms, ok)
	}
}

func TestMeasureLatencyUnreachable(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {}))
	url := srv.URL
	srv.Close() // 关掉后端口无人监听
	if _, ok := measureLatency(&http.Client{Timeout: 2 * time.Second}, url); ok {
		t.Fatal("expected failure for unreachable target")
	}
}

func TestLatencyHandlerShape(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusOK)
	}))
	defer srv.Close()
	old := latencyTargets
	latencyTargets = []struct {
		key string
		url string
	}{
		{"baidu", srv.URL},
		{"cloudflare", srv.URL},
		{"google", "http://127.0.0.1:1/"},
	}
	defer func() { latencyTargets = old }()

	s := &appState{}
	out := s.latency()
	if out["running"] != false {
		t.Fatalf("running should be false, got %v", out["running"])
	}
	for _, k := range []string{"baidu", "cloudflare"} {
		if _, ok := out[k].(int64); !ok {
			t.Fatalf("%s should be int64 ms, got %v", k, out[k])
		}
	}
	if out["google"] != nil {
		t.Fatalf("google should be nil on failure, got %v", out["google"])
	}
}
