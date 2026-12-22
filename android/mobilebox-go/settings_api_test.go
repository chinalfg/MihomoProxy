package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"gopkg.in/yaml.v3"
)

func TestPatchConfigTunStack(t *testing.T) {
	raw := []byte("mixed-port: 7890\ntun:\n  enable: true\n  stack: system\n")
	cases := []struct {
		in   string
		want string
	}{
		{"", "gvisor"},
		{"gvisor", "gvisor"},
		{"mips", "mips"},
		{"MIPS", "mips"},
		{"unknown", "gvisor"},
	}
	for _, c := range cases {
		out, err := patchConfig(raw, 42, c.in)
		if err != nil {
			t.Fatalf("patchConfig(%q): %v", c.in, err)
		}
		var doc map[string]any
		if err := yaml.Unmarshal(out, &doc); err != nil {
			t.Fatalf("unmarshal: %v", err)
		}
		tun, _ := doc["tun"].(map[string]any)
		if got := tun["stack"]; got != c.want {
			t.Fatalf("stack(%q) = %v, want %s", c.in, got, c.want)
		}
		if fd, _ := tun["file-descriptor"].(int); fd != 42 {
			t.Fatalf("file-descriptor = %v, want 42", tun["file-descriptor"])
		}
	}
}

func TestHandleTunStack(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	rec := httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodGet, "/api/tun-stack", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"gvisor"`) {
		t.Fatalf("GET default: %d %s", rec.Code, rec.Body.String())
	}
	// bad stack rejected
	rec = httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"stack":"lwip"}`)))
	if rec.Code != 400 {
		t.Fatalf("PUT invalid: %d", rec.Code)
	}
	// mips accepted & persisted in profileState
	rec = httptest.NewRecorder()
	s.handleTunStack(rec, httptest.NewRequest(http.MethodPut, "/api/tun-stack", strings.NewReader(`{"stack":"mips"}`)))
	if rec.Code != 200 {
		t.Fatalf("PUT mips: %d %s", rec.Code, rec.Body.String())
	}
	var out map[string]any
	_ = json.Unmarshal(rec.Body.Bytes(), &out)
	if out["stack"] != "mips" {
		t.Fatalf("PUT mips body: %s", rec.Body.String())
	}
	if got := s.tunStack(); got != "mips" {
		t.Fatalf("tunStack() = %s, want mips", got)
	}
}
