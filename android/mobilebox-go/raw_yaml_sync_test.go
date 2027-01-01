package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
)

// rawPut drives handleRawPut the way the YAML editor dialog does.
func rawPut(t *testing.T, s *appState, content string) (int, map[string]any) {
	t.Helper()
	body, err := json.Marshal(map[string]string{"content": content})
	if err != nil {
		t.Fatal(err)
	}
	req := httptest.NewRequest(http.MethodPut, "/api/profiles/sub/raw", strings.NewReader(string(body)))
	rec := httptest.NewRecorder()
	s.handleRawPut(rec, req, "sub")
	var out map[string]any
	_ = json.Unmarshal(rec.Body.Bytes(), &out)
	return rec.Code, out
}

func outStringList(out map[string]any, key string) []string {
	switch v := out[key].(type) {
	case []string:
		return v
	case []any:
		list := make([]string, 0, len(v))
		for _, item := range v {
			if str, ok := item.(string); ok {
				list = append(list, str)
			}
		}
		return list
	}
	return nil
}

// 先填链接后粘贴：粘贴里没有 provider，保存时补回条目+组 use，
// 粘贴自带改动保留，原文备份可撤销。
func TestRawPutAfterLinkPasteWithoutProviderRestores(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	url := "https://example.com/sub-a?token=fake-a"
	if _, err := s.updateProfile("sub", profilePatch{SourceURL: &url}); err != nil {
		t.Fatal(err)
	}
	before := readProfile(t, path)
	paste := `mixed-port: 7890
mode: rule
dns:
  enable: true
  nameserver: [1.1.1.1]
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1, DIRECT]
rules:
  - MATCH,PROXY
`
	code, out := rawPut(t, s, paste)
	if code != 200 {
		t.Fatalf("raw PUT -> %d %v", code, out)
	}
	notes := outStringList(out, "notes")
	if !notesContain(notes, "同步为代理集合") || !notesContain(notes, "加入代理组「PROXY」") {
		t.Fatalf("notes = %v", notes)
	}
	if out["source_url"] != url {
		t.Fatalf("source_url = %v", out["source_url"])
	}
	raw := readProfile(t, path)
	for _, want := range []string{"订阅链接:", url, "1.1.1.1"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("saved profile missing %q:\n%s", want, raw)
		}
	}
	doc := parseDocMap(t, []byte(raw))
	groups, _ := doc["proxy-groups"].([]any)
	use, _ := groups[0].(map[string]any)["use"].([]any)
	if len(use) != 1 || use[0] != "订阅链接" {
		t.Fatalf("PROXY use = %v\n%s", use, raw)
	}
	// 补回的条目/use 与粘贴改动都进修改层
	layer := s.loadStructureLayer("sub")
	for _, section := range []string{"proxy-providers", "proxy-groups", "dns"} {
		if layer.Sections[section] == nil {
			t.Fatalf("layer missing %q: %v", section, layer.sectionNames())
		}
	}
	// 备份是粘贴前原文
	bak, err := os.ReadFile(s.structureBakPath("sub"))
	if err != nil {
		t.Fatal(err)
	}
	if string(bak) != before {
		t.Fatalf("backup != pre-paste profile")
	}
}

// 先填链接后粘贴同名异 url 条目：只同步 url，手改字段保留。
func TestRawPutSameNameDifferentURLSyncsOnlyURL(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	url := "https://example.com/sub-a?token=fake-a"
	if _, err := s.updateProfile("sub", profilePatch{SourceURL: &url}); err != nil {
		t.Fatal(err)
	}
	paste := `mixed-port: 7890
mode: rule
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-providers:
  订阅链接:
    type: http
    url: https://example.com/sub-b?token=fake-b
    path: ./providers/custom.yaml
    interval: 7200
    filter: "HK|JP"
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1]
    use: [订阅链接]
rules:
  - MATCH,PROXY
`
	code, out := rawPut(t, s, paste)
	if code != 200 {
		t.Fatalf("raw PUT -> %d %v", code, out)
	}
	if !notesContain(outStringList(out, "notes"), "其余字段保留") {
		t.Fatalf("notes = %v", out["notes"])
	}
	raw := readProfile(t, path)
	for _, want := range []string{url, "path: ./providers/custom.yaml", "interval: 7200", "HK|JP"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("saved profile missing %q:\n%s", want, raw)
		}
	}
	if strings.Contains(raw, "token=fake-b") {
		t.Fatalf("pasted url not synced over:\n%s", raw)
	}
	if got := s.meta["sub"]["source_url"]; got != url {
		t.Fatalf("meta source_url = %v", got)
	}
}

// 先粘贴后填链接：粘贴自带同名条目时反向同步基本信息并接组 use；
// 之后再保存基本信息同链接不重复建条目。
func TestRawPutPasteFirstReverseSyncsMeta(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	url := "https://example.com/sub-c?token=fake-c"
	paste := `mixed-port: 7890
mode: rule
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-providers:
  订阅链接:
    type: http
    url: ` + url + `
    interval: 3600
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1, DIRECT]
rules:
  - MATCH,PROXY
`
	code, out := rawPut(t, s, paste)
	if code != 200 {
		t.Fatalf("raw PUT -> %d %v", code, out)
	}
	if got := s.meta["sub"]["source_url"]; got != url {
		t.Fatalf("meta source_url = %v", got)
	}
	if out["source_url"] != url {
		t.Fatalf("response source_url = %v", out["source_url"])
	}
	notes := outStringList(out, "notes")
	if !notesContain(notes, "同步回基本信息") || !notesContain(notes, "加入代理组「PROXY」") {
		t.Fatalf("notes = %v", notes)
	}
	raw := readProfile(t, path)
	doc := parseDocMap(t, []byte(raw))
	groups, _ := doc["proxy-groups"].([]any)
	use, _ := groups[0].(map[string]any)["use"].([]any)
	if len(use) != 1 || use[0] != "订阅链接" {
		t.Fatalf("PROXY use = %v\n%s", use, raw)
	}
	// 再填同链接保存基本信息：不报错、不重复条目
	if _, err := s.updateProfile("sub", profilePatch{SourceURL: &url}); err != nil {
		t.Fatal(err)
	}
	raw = readProfile(t, path)
	if n := strings.Count(raw, "订阅链接:"); n != 1 {
		t.Fatalf("synced entry count = %d\n%s", n, raw)
	}
}

// 非法 YAML 不写盘、errors 逐条回传；语义问题只警告不拦截。
func TestRawPutInvalidYAMLDoesNotWrite(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	before := readProfile(t, path)
	code, out := rawPut(t, s, "proxies: [unclosed\n")
	if code != 400 {
		t.Fatalf("invalid YAML raw PUT -> %d %v", code, out)
	}
	if len(outStringList(out, "errors")) == 0 {
		t.Fatalf("errors missing: %v", out)
	}
	if raw := readProfile(t, path); raw != before {
		t.Fatalf("profile overwritten by invalid YAML:\n%s", raw)
	}
	if _, err := os.Stat(s.structureBakPath("sub")); !os.IsNotExist(err) {
		t.Fatalf("backup written for refused save: %v", err)
	}

	// 空组是语义问题：保存成功，warnings 明示
	code, out = rawPut(t, s, "proxy-groups:\n  - {name: 国外代理, type: select}\nrules:\n  - MATCH,国外代理\n")
	if code != 200 {
		t.Fatalf("semantic-problem raw PUT -> %d %v", code, out)
	}
	if !notesContain(outStringList(out, "warnings"), "没有成员") {
		t.Fatalf("warnings = %v", out["warnings"])
	}
	if raw := readProfile(t, path); !strings.Contains(raw, "国外代理") {
		t.Fatalf("paste not saved:\n%s", raw)
	}
}

// proxy-providers 非 mapping 时同步报错不白填：raw 粘贴与 PATCH
// 填链接都拒绝且不动 meta/原文；PATCH 非 http/https 链接同样拒绝。
func TestSyncedProviderNonMappingAndBadURLRefused(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	url := "https://example.com/sub-a?token=fake-a"
	if _, err := s.updateProfile("sub", profilePatch{SourceURL: &url}); err != nil {
		t.Fatal(err)
	}
	before := readProfile(t, path)
	paste := strings.Replace(syncedSample, "rules:", "proxy-providers: oops\nrules:", 1)
	code, out := rawPut(t, s, paste)
	if code != 400 {
		t.Fatalf("non-mapping providers raw PUT -> %d %v", code, out)
	}
	if !notesContain(outStringList(out, "errors"), "proxy-providers") {
		t.Fatalf("errors = %v", out["errors"])
	}
	if raw := readProfile(t, path); raw != before {
		t.Fatalf("profile overwritten by refused paste:\n%s", raw)
	}

	s2, _ := structureTestState(t, paste)
	if _, err := s2.updateProfile("sub", profilePatch{SourceURL: &url}); err == nil {
		t.Fatal("PATCH link with non-mapping providers should fail")
	}
	if got := s2.meta["sub"]["source_url"]; got != "" {
		t.Fatalf("meta source_url after refused PATCH = %v", got)
	}

	for _, bad := range []string{"ftp://example.com/sub", "example.com/sub", "https://"} {
		s3, _ := structureTestState(t, syncedSample)
		if _, err := s3.updateProfile("sub", profilePatch{SourceURL: &bad}); err == nil {
			t.Fatalf("PATCH bad url %q should fail", bad)
		}
		if got := s3.meta["sub"]["source_url"]; got != "" {
			t.Fatalf("meta source_url after bad url %q = %v", bad, got)
		}
	}
}

// 粘贴整份入修改层：refresh 拉新原文三方合并，粘贴改动不被冲掉，
// 未碰分区跟随新订阅，同步条目仍在。
func TestRawPutPasteSurvivesRefresh(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	srv := subServer(t, structureSampleV2, nil, nil)
	if _, err := s.updateProfile("sub", profilePatch{SourceURL: &srv.URL}); err != nil {
		t.Fatal(err)
	}
	paste := `mixed-port: 7890
mode: rule
dns:
  enable: true
  nameserver: [1.1.1.1]
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-groups:
  - name: AUTO
    type: url-test
    proxies: [hk-1]
    url: http://www.gstatic.com/generate_204
    interval: 300
  - name: PROXY
    type: select
    proxies: [hk-1, DIRECT]
rules:
  - DOMAIN-SUFFIX,example.com,DIRECT
  - MATCH,PROXY
`
	if code, out := rawPut(t, s, paste); code != 200 {
		t.Fatalf("raw PUT -> %d %v", code, out)
	}
	if _, _, err := s.refreshProfileInternal("sub"); err != nil {
		t.Fatalf("refresh: %v", err)
	}
	raw := readProfile(t, path)
	for _, want := range []string{
		"DOMAIN-SUFFIX,example.com,DIRECT", // 粘贴规则保留
		"DOMAIN-SUFFIX,other.com,PROXY",    // 新订阅规则进来
		"1.1.1.1",                          // 粘贴 DNS 保留
		"us-1",                             // 未碰的 proxies 跟随新订阅
		"订阅链接:", srv.URL,                   // 同步条目仍在
	} {
		if !strings.Contains(raw, want) {
			t.Fatalf("after refresh missing %q:\n%s", want, raw)
		}
	}
	if strings.Contains(raw, "114.114.114.114") {
		t.Fatalf("pasted nameserver overwritten by refresh:\n%s", raw)
	}
	doc := parseDocMap(t, []byte(raw))
	groups, _ := doc["proxy-groups"].([]any)
	foundUse := false
	for _, g := range groups {
		use, _ := g.(map[string]any)["use"].([]any)
		for _, u := range use {
			if u == "订阅链接" {
				foundUse = true
			}
		}
	}
	if !foundUse {
		t.Fatalf("group use lost after refresh:\n%s", raw)
	}
}
