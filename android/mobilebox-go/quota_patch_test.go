package mobilebox

import (
	"net/http"
	"net/http/httptest"
	"testing"
)

// 旧 PATCH 保存链接后自动抓 subscription-userinfo 存配额（兼容路径）。
func TestPatchURLFetchesQuota(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("subscription-userinfo",
			"upload=100; download=200; total=1000; expire=1893456000")
		_, _ = w.Write([]byte("proxies: []\n"))
	}))
	defer srv.Close()
	s, _ := structureTestState(t, syncedSample)
	s.quotaFetch = nil // 走真实抓取（httptest 假响应头）
	url := srv.URL + "/sub"
	out, err := s.updateProfile("sub", profilePatch{SourceURL: &url})
	if err != nil {
		t.Fatal(err)
	}
	if out["has_quota"] != true {
		t.Fatalf("has_quota = %v notes=%v", out["has_quota"], out["notes"])
	}
	sub, _ := s.meta["sub"]["subscription"].(map[string]any)
	if sub == nil || int64Or(sub["total"], 0) != 1000 ||
		int64Or(sub["expire"], 0) != 1893456000 {
		t.Fatalf("subscription meta = %v", s.meta["sub"])
	}
	if !notesContain(outNotes(out), "配额已更新") {
		t.Fatalf("notes = %v", out["notes"])
	}
}

// 响应没有配额头时 notes 明示原因，不静默。
func TestPatchURLQuotaMissingHeaderNote(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("proxies: []\n"))
	}))
	defer srv.Close()
	s, _ := structureTestState(t, syncedSample)
	s.quotaFetch = nil // 走真实抓取（httptest 假响应头）
	url := srv.URL + "/sub"
	out, err := s.updateProfile("sub", profilePatch{SourceURL: &url})
	if err != nil {
		t.Fatal(err)
	}
	if out["has_quota"] != false ||
		!notesContain(outNotes(out), "配额获取失败") ||
		!notesContain(outNotes(out), "subscription-userinfo") {
		t.Fatalf("out = %v", out)
	}
}

// total=0 无限流量但有到期：保留到期不丢弃。
func TestParseUserInfoExpireOnly(t *testing.T) {
	info := parseUserInfo("upload=0; download=0; total=0; expire=1893456000")
	if info == nil || info.Expire != 1893456000 {
		t.Fatalf("info = %+v", info)
	}
	if parseUserInfo("") != nil {
		t.Fatal("empty header should be nil")
	}
}
