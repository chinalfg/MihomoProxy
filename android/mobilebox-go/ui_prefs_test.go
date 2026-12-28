package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestUIPrefsMergeWhitelist(t *testing.T) {
	s := &appState{profileState: map[string]any{}}
	put := httptest.NewRequest(http.MethodPut, "/api/ui-prefs",
		strings.NewReader(`{"theme_mode":"dark","delay_timeout":3000,"evil":"x","accent":{"nested":1}}`))
	rec := httptest.NewRecorder()
	s.handleUIPrefs(rec, put)
	if rec.Code != 200 {
		t.Fatalf("PUT code=%d body=%s", rec.Code, rec.Body.String())
	}
	get := httptest.NewRequest(http.MethodGet, "/api/ui-prefs", nil)
	rec = httptest.NewRecorder()
	s.handleUIPrefs(rec, get)
	var out map[string]any
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if out["theme_mode"] != "dark" || out["delay_timeout"] != float64(3000) {
		t.Fatalf("unexpected prefs: %v", out)
	}
	if _, ok := out["evil"]; ok {
		t.Fatal("non-whitelisted key stored")
	}
	if _, ok := out["accent"]; ok {
		t.Fatal("nested value stored")
	}
	// null 删除键，其余保留
	put = httptest.NewRequest(http.MethodPut, "/api/ui-prefs",
		strings.NewReader(`{"theme_mode":null,"carrier":"telecom"}`))
	rec = httptest.NewRecorder()
	s.handleUIPrefs(rec, put)
	get = httptest.NewRequest(http.MethodGet, "/api/ui-prefs", nil)
	rec = httptest.NewRecorder()
	s.handleUIPrefs(rec, get)
	out = nil
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if _, ok := out["theme_mode"]; ok || out["carrier"] != "telecom" || out["delay_timeout"] != float64(3000) {
		t.Fatalf("merge/delete wrong: %v", out)
	}
}
