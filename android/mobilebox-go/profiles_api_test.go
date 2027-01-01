package mobilebox

import (
	"path/filepath"
	"strings"
	"testing"
)

const syncedSample = `mixed-port: 7890
mode: rule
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
  - MATCH,PROXY
`

func notesContain(notes []string, want string) bool {
	for _, n := range notes {
		if strings.Contains(n, want) {
			return true
		}
	}
	return false
}

// outNotes normalizes notes from a direct updateProfile call ([]string)
// or a JSON-decoded structure PUT response ([]any).
func outNotes(out map[string]any) []string {
	switch notes := out["notes"].(type) {
	case []string:
		return notes
	case []any:
		out := make([]string, 0, len(notes))
		for _, n := range notes {
			if s, ok := n.(string); ok {
				out = append(out, s)
			}
		}
		return out
	}
	return nil
}

// 基本信息保存订阅链接 -> 代理集合建条目 + 第一个 select 组 use。
func TestSyncedProviderPatchCreatesEntryAndGroupUse(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	url := "https://example.com/sub-a?token=fake-a"
	out, err := s.updateProfile("sub", profilePatch{SourceURL: &url})
	if err != nil {
		t.Fatal(err)
	}
	if out["source_url"] != url {
		t.Fatalf("source_url = %v", out["source_url"])
	}
	if !notesContain(outNotes(out), "同步为代理集合") || !notesContain(outNotes(out), "加入代理组「PROXY」") {
		t.Fatalf("notes = %v", out["notes"])
	}
	raw := readProfile(t, path)
	for _, want := range []string{
		"proxy-providers:", "订阅链接:", "type: http",
		"path: ./providers/订阅链接.yaml", "interval: 3600",
		"health-check:", "http://1.1.1.1/generate_204", "lazy: true",
	} {
		if !strings.Contains(raw, want) {
			t.Fatalf("saved profile missing %q:\n%s", want, raw)
		}
	}
	doc := parseDocMap(t, []byte(raw))
	groups, _ := doc["proxy-groups"].([]any)
	if _, hasUse := groups[0].(map[string]any)["use"]; hasUse {
		t.Fatalf("url-test group should not get use first: %v", groups[0])
	}
	use, _ := groups[1].(map[string]any)["use"].([]any)
	if len(use) != 1 || use[0] != "订阅链接" {
		t.Fatalf("PROXY use = %v\n%s", use, raw)
	}
	// GET effective 标注同步来源
	eff, _ := structureGet(t, s)["effective"].(map[string]any)
	sp, _ := eff["synced_provider"].(map[string]any)
	if sp["name"] != "订阅链接" || sp["present"] != true || sp["synced"] != true {
		t.Fatalf("effective.synced_provider = %v", sp)
	}
}

// 改链接只改条目 url，用户手改字段保留。
func TestSyncedProviderChangeURLKeepsHandEdits(t *testing.T) {
	sample := `mixed-port: 7890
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
    url: https://example.com/sub-a?token=fake-a
    path: ./providers/custom.yaml
    interval: 7200
    filter: "HK|JP"
    header:
      User-Agent: ["fake-agent/1.0"]
    override:
      additional-prefix: "[sub] "
proxy-groups:
  - name: PROXY
    type: select
    proxies: [hk-1]
    use: [订阅链接]
rules:
  - MATCH,PROXY
`
	s, path := structureTestState(t, sample)
	s.meta["sub"]["source_url"] = "https://example.com/sub-a?token=fake-a"
	url := "https://example.com/sub-b?token=fake-b"
	out, err := s.updateProfile("sub", profilePatch{SourceURL: &url})
	if err != nil {
		t.Fatal(err)
	}
	if !notesContain(outNotes(out), "其余字段保留") {
		t.Fatalf("notes = %v", out["notes"])
	}
	raw := readProfile(t, path)
	for _, want := range []string{
		"sub-b?token=fake-b", "path: ./providers/custom.yaml", "interval: 7200",
		"HK|JP", "fake-agent/1.0", "additional-prefix:", "[sub]",
	} {
		if !strings.Contains(raw, want) {
			t.Fatalf("hand-edited field lost %q:\n%s", want, raw)
		}
	}
	if strings.Contains(raw, "token=fake-a") {
		t.Fatalf("old url remains:\n%s", raw)
	}
}

// 清空链接删同步条目并清组 use，其他 provider 不动。
func TestSyncedProviderClearURLRemovesEntryAndUse(t *testing.T) {
	s, path := structureTestState(t, structureSample)
	url := "https://example.com/sub-a?token=fake-a"
	if _, err := s.updateProfile("sub", profilePatch{SourceURL: &url}); err != nil {
		t.Fatal(err)
	}
	if raw := readProfile(t, path); !strings.Contains(raw, "订阅链接:") {
		t.Fatalf("synced entry not created:\n%s", raw)
	}
	empty := ""
	out, err := s.updateProfile("sub", profilePatch{SourceURL: &empty})
	if err != nil {
		t.Fatal(err)
	}
	if out["source_url"] != "" {
		t.Fatalf("source_url = %v", out["source_url"])
	}
	if !notesContain(outNotes(out), "已删除同步的代理集合") {
		t.Fatalf("notes = %v", out["notes"])
	}
	raw := readProfile(t, path)
	if strings.Contains(raw, "订阅链接") {
		t.Fatalf("synced entry or use ref remains:\n%s", raw)
	}
	if !strings.Contains(raw, "airport:") || !strings.Contains(raw, "- airport") {
		t.Fatalf("other provider touched:\n%s", raw)
	}
}

// 导入带链接建条目；无组新建「订阅」组，include-all-providers 组
// 自动包含则不加 use。
func TestSyncedProviderImportWithURL(t *testing.T) {
	s, _ := structureTestState(t, syncedSample)
	noGroups := `mixed-port: 7890
mode: rule
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
rules:
  - MATCH,DIRECT
`
	name, notes, err := s.addProfile("imported", noGroups, "https://example.com/sub-a?token=fake-a", nil, "", 0)
	if err != nil {
		t.Fatal(err)
	}
	joined := strings.Join(notes, "\n")
	if !strings.Contains(joined, "同步为代理集合") || !strings.Contains(joined, "新建 select 组「订阅」") {
		t.Fatalf("notes = %v", notes)
	}
	raw := readProfile(t, filepath.Join(s.profilesDir, name+".yaml"))
	doc := parseDocMap(t, []byte(raw))
	groups, _ := doc["proxy-groups"].([]any)
	if len(groups) != 1 || groups[0].(map[string]any)["name"] != "订阅" {
		t.Fatalf("groups = %v\n%s", groups, raw)
	}
	use, _ := groups[0].(map[string]any)["use"].([]any)
	if len(use) != 1 || use[0] != "订阅链接" {
		t.Fatalf("订阅组 use = %v", use)
	}

	includeAll := `mixed-port: 7890
mode: rule
proxies:
  - name: hk-1
    type: ss
    server: 203.0.113.1
    port: 8388
    cipher: aes-128-gcm
    password: secret1
proxy-groups:
  - name: ALL
    type: select
    include-all-providers: true
    proxies: [DIRECT]
rules:
  - MATCH,ALL
`
	name, notes, err = s.addProfile("imported2", includeAll, "https://example.com/sub-a?token=fake-a", nil, "", 0)
	if err != nil {
		t.Fatal(err)
	}
	raw = readProfile(t, filepath.Join(s.profilesDir, name+".yaml"))
	if !strings.Contains(raw, "订阅链接:") {
		t.Fatalf("synced entry missing:\n%s", raw)
	}
	doc = parseDocMap(t, []byte(raw))
	groups, _ = doc["proxy-groups"].([]any)
	if len(groups) != 1 {
		t.Fatalf("extra group created: %v", groups)
	}
	if _, hasUse := groups[0].(map[string]any)["use"]; hasUse {
		t.Fatalf("include-all-providers group should not get use: %v", groups[0])
	}
}

// 表单改条目 url 后 meta 跟随主条目；删光 http 条目清 meta；
// 「订阅链接」改名后主条目按规则重选（改名条目仍是第一个 http，
// meta 不变），旧 PATCH 兼容路径仍能重建「订阅链接」条目。
func TestSyncedProviderReverseEditDeleteRename(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	url := "https://example.com/sub-a?token=fake-a"
	if _, err := s.updateProfile("sub", profilePatch{SourceURL: &url}); err != nil {
		t.Fatal(err)
	}
	entry := func(u string) string {
		return `{"type":"http","url":"` + u + `","path":"./providers/订阅链接.yaml","interval":3600,` +
			`"health-check":{"enable":true,"url":"http://1.1.1.1/generate_204","interval":300,"lazy":true}}`
	}
	code, out := structurePut(t, s, `{"sections":{"proxy-providers":{"订阅链接":`+
		entry("https://example.com/sub-b?token=fake-b")+`}}}`)
	if code != 200 {
		t.Fatalf("reverse edit PUT -> %d %v", code, out)
	}
	if got := s.meta["sub"]["source_url"]; got != "https://example.com/sub-b?token=fake-b" {
		t.Fatalf("meta source_url = %v", got)
	}
	if !notesContain(outNotes(out), "跟随代理集合「订阅链接」") {
		t.Fatalf("notes = %v", out["notes"])
	}

	code, out = structurePut(t, s, `{"sections":{"proxy-providers":{}}}`)
	if code != 200 {
		t.Fatalf("delete entry PUT -> %d %v", code, out)
	}
	if got := s.meta["sub"]["source_url"]; got != "" {
		t.Fatalf("meta source_url after delete = %v", got)
	}
	if !notesContain(outNotes(out), "没有 http 订阅条目") {
		t.Fatalf("notes = %v", out["notes"])
	}
	if raw := readProfile(t, path); strings.Contains(raw, "订阅链接") {
		t.Fatalf("entry or use ref remains:\n%s", raw)
	}

	// 改名：use 跟着改名，meta 跟随重选的主条目（url 不变）；
	// 旧 PATCH 保存链接仍重建「订阅链接」条目。
	s2, path2 := structureTestState(t, syncedSample)
	if _, err := s2.updateProfile("sub", profilePatch{SourceURL: &url}); err != nil {
		t.Fatal(err)
	}
	code, out = structurePut(t, s2, `{"sections":{"proxy-providers":{"我的集合":`+entry(url)+
		`}},"renames":{"订阅链接":"我的集合"}}`)
	if code != 200 {
		t.Fatalf("rename entry PUT -> %d %v", code, out)
	}
	if got := s2.meta["sub"]["source_url"]; got != url {
		t.Fatalf("meta source_url after rename = %v", got)
	}
	if !notesContain(outNotes(out), "不再是优先主订阅条目") {
		t.Fatalf("notes = %v", out["notes"])
	}
	raw := readProfile(t, path2)
	if !strings.Contains(raw, "我的集合:") || !strings.Contains(raw, "- 我的集合") {
		t.Fatalf("renamed entry/use missing:\n%s", raw)
	}
	if _, err := s2.updateProfile("sub", profilePatch{SourceURL: &url}); err != nil {
		t.Fatal(err)
	}
	raw = readProfile(t, path2)
	if !strings.Contains(raw, "订阅链接:") || !strings.Contains(raw, "我的集合:") {
		t.Fatalf("synced entry not recreated alongside renamed one:\n%s", raw)
	}
}

// refresh 拉新原文后条目仍在（修改层重放保留，refresh 不再补条目）。
func TestSyncedProviderSurvivesRefresh(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	srv := subServer(t, structureSampleV2, nil, nil)
	if _, err := s.updateProfile("sub", profilePatch{SourceURL: &srv.URL}); err != nil {
		t.Fatal(err)
	}
	if raw := readProfile(t, path); !strings.Contains(raw, "订阅链接:") {
		t.Fatalf("synced entry not created:\n%s", raw)
	}
	if _, _, err := s.refreshProfileInternal("sub"); err != nil {
		t.Fatalf("refresh: %v", err)
	}
	raw := readProfile(t, path)
	if !strings.Contains(raw, "订阅链接:") || !strings.Contains(raw, srv.URL) {
		t.Fatalf("synced entry lost on refresh:\n%s", raw)
	}
	if !strings.Contains(raw, "us-1") {
		t.Fatalf("fresh subscription node missing:\n%s", raw)
	}
	doc := parseDocMap(t, []byte(raw))
	groups, _ := doc["proxy-groups"].([]any)
	use, _ := groups[0].(map[string]any)["use"].([]any)
	found := false
	for _, u := range use {
		if u == "订阅链接" {
			found = true
		}
	}
	if !found {
		t.Fatalf("group use lost synced provider: %v\n%s", use, raw)
	}
}
