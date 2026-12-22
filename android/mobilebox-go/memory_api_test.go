package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestNormalizeMemoryMode(t *testing.T) {
	cases := map[string]string{
		"":         "balanced",
		"off":      "off",
		"balanced": "balanced",
		"low":      "low",
		" LOW ":    "low",
		"unknown":  "balanced",
	}
	for in, want := range cases {
		if got := normalizeMemoryMode(in); got != want {
			t.Fatalf("normalizeMemoryMode(%q) = %s, want %s", in, got, want)
		}
	}
}

func TestHandleMemoryMode(t *testing.T) {
	s := &appState{profileState: map[string]any{}}

	// default is balanced
	rec := httptest.NewRecorder()
	s.handleMemoryMode(rec, httptest.NewRequest(http.MethodGet, "/api/memory-mode", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"mode":"balanced"`) {
		t.Fatalf("GET default: %d %s", rec.Code, rec.Body.String())
	}

	// invalid mode rejected
	rec = httptest.NewRecorder()
	s.handleMemoryMode(rec, httptest.NewRequest(http.MethodPut, "/api/memory-mode", strings.NewReader(`{"mode":"turbo"}`)))
	if rec.Code != 400 {
		t.Fatalf("PUT invalid: %d", rec.Code)
	}

	// low mode accepted and persisted
	rec = httptest.NewRecorder()
	s.handleMemoryMode(rec, httptest.NewRequest(http.MethodPut, "/api/memory-mode", strings.NewReader(`{"mode":"low"}`)))
	if rec.Code != 200 {
		t.Fatalf("PUT low: %d %s", rec.Code, rec.Body.String())
	}
	var out map[string]any
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatalf("decode: %v", err)
	}
	if out["mode"] != "low" || out["label"] != "省内存" {
		t.Fatalf("PUT low body: %s", rec.Body.String())
	}
	if got := s.memoryMode(); got != "low" {
		t.Fatalf("memoryMode() = %s, want low", got)
	}

	// release endpoint reports RSS
	rec = httptest.NewRecorder()
	s.handleMemoryRelease(rec, httptest.NewRequest(http.MethodPost, "/api/memory/release", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"ok":true`) {
		t.Fatalf("release: %d %s", rec.Code, rec.Body.String())
	}
}
