package mobilebox

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

// 骨架+代理集合1条目+include-all国外组：更新订阅不能拿节点订阅
// 覆盖骨架，条目与组必须原样保留，节点由内核拉 provider 进组。
func TestRefreshProviderModePreservesSkeletonAndEntry(t *testing.T) {
	srv := subServer(t, structureSampleV2, nil, nil)
	content := `mixed-port: 7890
mode: rule
proxies:
  - {name: DNS_Hijack, type: dns}
proxy-providers:
  活人:
    type: http
    url: ` + srv.URL + `
    interval: 3600
    proxy: DIRECT
proxy-groups:
  - name: 国外代理
    type: select
    include-all: true
    exclude-type: "dns"
  - name: 国内直连
    type: select
    proxies: [DIRECT]
rules:
  - DST-PORT,53,DNS_Hijack
  - MATCH,国外代理
`
	s, path := structureTestState(t, content)
	if _, _, err := s.refreshProfileInternal("sub"); err != nil {
		t.Fatalf("refresh: %v", err)
	}
	raw := readProfile(t, path)
	for _, want := range []string{"活人:", "proxy: DIRECT", "include-all: true", "国外代理", "DNS_Hijack"} {
		if !strings.Contains(raw, want) {
			t.Fatalf("skeleton lost %q after refresh:\n%s", want, raw)
		}
	}
	if strings.Contains(raw, "us-1") {
		t.Fatalf("node subscription overwrote skeleton:\n%s", raw)
	}
}

// 修改层重放：incoming 无 proxy-providers 时本地条目保留。
func TestReplayPreservesProvidersWhenIncomingHasNone(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	layer := &structureLayer{Sections: map[string]*layerSection{
		"proxy-providers": {
			Base:    rawMessageOf(nil),
			Desired: rawMessageOf(map[string]any{"活人": map[string]any{"type": "http", "url": "https://example.com/sub", "proxy": "DIRECT"}}),
		},
	}}
	if err := s.saveStructureLayer("sub", layer); err != nil {
		t.Fatal(err)
	}
	out, warnings := s.replayStructureLayer("sub", structureSampleV2)
	if !strings.Contains(out, "活人") {
		t.Fatalf("provider dropped in replay warnings=%v:\n%s", warnings, out)
	}
}

// 空组/不完整结果不落磁盘，毒磁盘缓存不载入。
func TestProxyGroupsEmptyNotPersistedOrLoaded(t *testing.T) {
	s, _ := structureTestState(t, structureSample)
	s.pgCache = []byte(`{"running":true,"mode":"rule","groups":[{"name":"国外代理","type":"Selector","now":"","all":[]}],"delays":{}}`)
	s.pgCacheGrps = 1
	s.pgCacheMembers = 0
	s.pgCacheIncomplete = true
	s.pgPersistDisk()
	if _, err := os.Stat(filepath.Join(s.configDir, "proxy-groups-cache.json")); !os.IsNotExist(err) {
		t.Fatalf("empty groups persisted to disk, stat err=%v", err)
	}
	// 手工放一份毒缓存，载入必须拒绝。
	poison := `{"active":"sub","at_unix":9999999999,"groups":1,"members":0,"incomplete":true,"payload":{"running":true,"groups":[]}}`
	if err := os.WriteFile(filepath.Join(s.configDir, "proxy-groups-cache.json"), []byte(poison), 0o600); err != nil {
		t.Fatal(err)
	}
	s2, _ := structureTestState(t, structureSample)
	s2.configDir = s.configDir
	s2.pgLoadDisk()
	if s2.pgCache != nil {
		t.Fatalf("poison disk cache loaded: %s", s2.pgCache)
	}
}

// 纯 use 骨架与 include-all+use 双保险同样不能被覆盖。
func TestRefreshPureUseSkeletonPreserved(t *testing.T) {
	srv := subServer(t, structureSampleV2, nil, nil)
	content := "mixed-port: 7890\nproxies:\n  - {name: DNS_Hijack, type: dns}\nproxy-providers:\n  活人:\n    type: http\n    url: " + srv.URL + "\n    proxy: DIRECT\nproxy-groups:\n  - name: 国外代理\n    type: select\n    include-all: true\n    use: [活人]\nrules:\n  - MATCH,国外代理\n"
	s, path := structureTestState(t, content)
	if _, _, err := s.refreshProfileInternal("sub"); err != nil {
		t.Fatal(err)
	}
	raw := readProfile(t, path)
	if !strings.Contains(raw, "活人:") || !strings.Contains(raw, "use: [活人]") {
		t.Fatalf("pure-use skeleton lost:\n%s", raw)
	}
}
