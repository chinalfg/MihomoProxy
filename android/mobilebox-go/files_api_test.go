package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func filesTestState(t *testing.T) *appState {
	t.Helper()
	dir := t.TempDir()
	for _, sub := range []string{"config", "profiles", "cores"} {
		if err := os.MkdirAll(filepath.Join(dir, sub), 0o700); err != nil {
			t.Fatal(err)
		}
	}
	files := map[string]string{
		"profiles/a.yaml":    "mode: rule\n",
		"config/state.json":  "{}",
		"config/unicom.json": "{}",
		"notes.txt":          "hello",
	}
	for rel, content := range files {
		if err := os.WriteFile(filepath.Join(dir, filepath.FromSlash(rel)), []byte(content), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	if err := os.WriteFile(filepath.Join(dir, "bin.dat"), []byte{0, 1, 2}, 0o600); err != nil {
		t.Fatal(err)
	}
	return &appState{dataDir: dir}
}

func filesReq(s *appState, method, target string) *httptest.ResponseRecorder {
	rec := httptest.NewRecorder()
	req := httptest.NewRequest(method, target, nil)
	if strings.HasPrefix(target, "/api/files/content") {
		s.handleFileContent(rec, req)
	} else {
		s.handleFiles(rec, req)
	}
	return rec
}

func TestFilesListContentDelete(t *testing.T) {
	s := filesTestState(t)
	rec := filesReq(s, http.MethodGet, "/api/files?path=")
	if rec.Code != 200 {
		t.Fatalf("list root: %d %s", rec.Code, rec.Body)
	}
	var out struct {
		Path      string `json:"path"`
		HasParent bool   `json:"hasParent"`
		Items     []struct {
			Name string `json:"name"`
			Path string `json:"path"`
			Dir  bool   `json:"dir"`
		} `json:"items"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if out.HasParent || len(out.Items) == 0 || !out.Items[0].Dir {
		t.Fatalf("root list unexpected: %+v", out)
	}
	rec = filesReq(s, http.MethodGet, "/api/files?path=profiles")
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"path":"profiles/a.yaml"`) ||
		!strings.Contains(rec.Body.String(), `"hasParent":true`) {
		t.Fatalf("list profiles: %d %s", rec.Code, rec.Body)
	}
	rec = filesReq(s, http.MethodGet, "/api/files/content?path=notes.txt")
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), "hello") {
		t.Fatalf("content: %d %s", rec.Code, rec.Body)
	}
	rec = filesReq(s, http.MethodGet, "/api/files/content?path=bin.dat")
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"binary":true`) {
		t.Fatalf("binary content: %d %s", rec.Code, rec.Body)
	}
	rec = filesReq(s, http.MethodDelete, "/api/files?path=notes.txt")
	if rec.Code != 200 {
		t.Fatalf("delete: %d %s", rec.Code, rec.Body)
	}
	if _, err := os.Stat(filepath.Join(s.dataDir, "notes.txt")); !os.IsNotExist(err) {
		t.Fatal("notes.txt still exists")
	}
}

func TestFilesRejectsEscapeAndProtected(t *testing.T) {
	s := filesTestState(t)
	for _, target := range []string{
		"/api/files?path=../",
		"/api/files?path=/etc",
		"/api/files/content?path=config/unicom.json",
		"/api/files/content?path=config/state.json",
	} {
		if rec := filesReq(s, http.MethodGet, target); rec.Code == 200 {
			t.Fatalf("GET %s unexpectedly 200: %s", target, rec.Body)
		}
	}
	for _, target := range []string{
		"/api/files?path=",
		"/api/files?path=config",
		"/api/files?path=config/state.json",
		"/api/files?path=../notes.txt",
	} {
		if rec := filesReq(s, http.MethodDelete, target); rec.Code == 200 {
			t.Fatalf("DELETE %s unexpectedly 200: %s", target, rec.Body)
		}
	}
	// 符号链接逃逸：内容不给看，删除只删链接不删目标。
	outside := filepath.Join(t.TempDir(), "secret.txt")
	if err := os.WriteFile(outside, []byte("secret"), 0o600); err != nil {
		t.Fatal(err)
	}
	link := filepath.Join(s.dataDir, "link.txt")
	if err := os.Symlink(outside, link); err != nil {
		t.Skip("symlink unsupported")
	}
	if rec := filesReq(s, http.MethodGet, "/api/files/content?path=link.txt"); rec.Code == 200 {
		t.Fatalf("symlink content unexpectedly 200: %s", rec.Body)
	}
	if rec := filesReq(s, http.MethodDelete, "/api/files?path=link.txt"); rec.Code != 200 {
		t.Fatalf("delete symlink: %d %s", rec.Code, rec.Body)
	}
	if _, err := os.Stat(outside); err != nil {
		t.Fatal("symlink target was deleted")
	}
}
