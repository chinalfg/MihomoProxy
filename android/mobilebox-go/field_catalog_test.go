package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

type catalogField struct {
	Key     string `json:"key"`
	Label   string `json:"label"`
	Desc    string `json:"desc"`
	Type    string `json:"type"`
	Options []struct {
		Value string `json:"value"`
		Label string `json:"label"`
	} `json:"options"`
	Groups []catalogGroup `json:"groups"`
}

type catalogGroup struct {
	Title  string         `json:"title"`
	Fields []catalogField `json:"fields"`
}

type catalogSection struct {
	Groups []catalogGroup `json:"groups"`
	Common *struct {
		Groups []catalogGroup `json:"groups"`
	} `json:"common"`
	Protocols map[string]struct {
		Label  string         `json:"label"`
		Groups []catalogGroup `json:"groups"`
	} `json:"protocols"`
	Types []struct {
		Value      string `json:"value"`
		Label      string `json:"label"`
		Desc       string `json:"desc"`
		NeedsValue bool   `json:"needsValue"`
	} `json:"types"`
	Options []struct {
		Value string `json:"value"`
		Label string `json:"label"`
		Desc  string `json:"desc"`
	} `json:"options"`
	Ref string `json:"ref"`
}

func loadCatalog(t *testing.T) map[string]catalogSection {
	t.Helper()
	var cat struct {
		Version  int                       `json:"version"`
		Sections map[string]catalogSection `json:"sections"`
	}
	if err := json.Unmarshal(fieldCatalogJSON, &cat); err != nil {
		t.Fatalf("field_catalog.json 不可解析: %v", err)
	}
	if cat.Version != 1 {
		t.Fatalf("version=%d, want 1", cat.Version)
	}
	return cat.Sections
}

var validFieldTypes = map[string]bool{
	"bool3": true, "bool": true, "text": true, "number": true,
	"select": true, "list": true, "object": true, "map": true, "payload": true,
}

// checkGroups 递归校验字段合法性与同组 key 不重复，返回字段总数（含嵌套）。
func checkGroups(t *testing.T, where string, groups []catalogGroup) int {
	t.Helper()
	n := 0
	for _, g := range groups {
		if g.Title == "" {
			t.Errorf("%s: 组标题为空", where)
		}
		seen := map[string]bool{}
		for _, f := range g.Fields {
			n++
			if f.Key == "" || f.Label == "" || f.Desc == "" {
				t.Errorf("%s/%s: 字段 key/label/desc 不全: %+v", where, g.Title, f)
			}
			if !validFieldTypes[f.Type] {
				t.Errorf("%s/%s/%s: type %q 不合法", where, g.Title, f.Key, f.Type)
			}
			if seen[f.Key] {
				t.Errorf("%s/%s: key %q 同组重复", where, g.Title, f.Key)
			}
			seen[f.Key] = true
			if f.Type == "select" {
				if len(f.Options) == 0 {
					t.Errorf("%s/%s/%s: select 无 options", where, g.Title, f.Key)
				}
				for _, o := range f.Options {
					if o.Label == "" {
						t.Errorf("%s/%s/%s: option %q label 为空", where, g.Title, f.Key, o.Value)
					}
				}
			}
			if f.Type == "object" {
				if len(f.Groups) == 0 {
					t.Errorf("%s/%s/%s: object 无嵌套 groups", where, g.Title, f.Key)
				}
				n += checkGroups(t, where+"/"+f.Key, f.Groups)
			}
		}
	}
	return n
}

func TestFieldCatalogSectionsAndFields(t *testing.T) {
	sections := loadCatalog(t)
	want := []string{"global", "dns", "sniffer", "listeners", "proxies",
		"proxy-providers", "proxy-groups", "rule-providers", "rules", "sub-rules"}
	if len(sections) != len(want) {
		t.Fatalf("区数=%d, want %d", len(sections), len(want))
	}
	total := 0
	for _, name := range want {
		sec, ok := sections[name]
		if !ok {
			t.Fatalf("缺区 %s", name)
		}
		switch name {
		case "proxies":
			if sec.Common == nil {
				t.Fatal("proxies 缺 common")
			}
			n := checkGroups(t, "proxies/common", sec.Common.Groups)
			for proto, p := range sec.Protocols {
				if p.Label == "" {
					t.Errorf("proxies/%s: label 为空", proto)
				}
				n += checkGroups(t, "proxies/"+proto, p.Groups)
			}
			t.Logf("proxies: %d 字段, %d 协议", n, len(sec.Protocols))
			total += n
		case "rules":
			if len(sec.Types) == 0 || len(sec.Options) == 0 {
				t.Fatal("rules types/options 为空")
			}
			seen := map[string]bool{}
			for _, rt := range sec.Types {
				if rt.Value == "" || rt.Label == "" || rt.Desc == "" {
					t.Errorf("rules type 不全: %+v", rt)
				}
				if seen[rt.Value] {
					t.Errorf("rules type %q 重复", rt.Value)
				}
				seen[rt.Value] = true
			}
			for _, v := range []string{"DOMAIN", "DOMAIN-SUFFIX", "IP-CIDR", "GEOIP", "GEOSITE",
				"RULE-SET", "AND", "OR", "NOT", "MATCH", "DST-PORT", "PROCESS-NAME"} {
				if !seen[v] {
					t.Errorf("rules 缺类型 %s", v)
				}
			}
			t.Logf("rules: %d 类型", len(sec.Types))
			total += len(sec.Types)
		case "sub-rules":
			if sec.Ref != "rules" {
				t.Fatalf("sub-rules ref=%q, want rules", sec.Ref)
			}
		default:
			n := checkGroups(t, name, sec.Groups)
			if n == 0 {
				t.Errorf("%s 无字段", name)
			}
			t.Logf("%s: %d 字段", name, n)
			total += n
		}
	}
	t.Logf("字段总数（含嵌套，rules 按类型计）: %d", total)
}

func TestFieldCatalogProtocolRequiredFields(t *testing.T) {
	sections := loadCatalog(t)
	required := map[string][]string{
		"ss":         {"server", "port", "cipher", "password"},
		"vmess":      {"server", "port", "uuid", "alterId"},
		"vless":      {"server", "port", "uuid", "flow"},
		"trojan":     {"server", "port", "password"},
		"hysteria2":  {"server", "port", "password"},
		"tuic":       {"server", "port", "uuid", "password"},
		"wireguard":  {"server", "port", "private-key", "public-key"},
		"anytls":     {"server", "port", "password"},
		"socks5":     {"server", "port", "username", "password"},
		"http":       {"server", "port", "username", "password"},
		"ssh":        {"server", "port", "username"},
		"mieru":      {"server", "port", "username", "password"},
		"snell":      {"server", "port", "psk"},
		"shadow-tls": {"server", "port", "password", "host"},
	}
	proxies := sections["proxies"]
	for proto, keys := range required {
		p, ok := proxies.Protocols[proto]
		if !ok {
			t.Errorf("缺协议 %s", proto)
			continue
		}
		have := map[string]bool{}
		var walk func(groups []catalogGroup)
		walk = func(groups []catalogGroup) {
			for _, g := range groups {
				for _, f := range g.Fields {
					have[f.Key] = true
					walk(f.Groups)
				}
			}
		}
		walk(p.Groups)
		for _, k := range keys {
			if !have[k] {
				t.Errorf("proxies/%s 缺必填字段 %s", proto, k)
			}
		}
	}
	// common 必须含三态开关与链式拨号
	have := map[string]string{}
	for _, g := range proxies.Common.Groups {
		for _, f := range g.Fields {
			have[f.Key] = f.Type
		}
	}
	for _, k := range []string{"name", "type", "dialer-proxy", "interface-name", "routing-mark", "ip-version"} {
		if _, ok := have[k]; !ok {
			t.Errorf("proxies/common 缺字段 %s", k)
		}
	}
	for _, k := range []string{"udp", "tfo", "mptcp"} {
		if have[k] != "bool3" {
			t.Errorf("proxies/common %s type=%q, want bool3", k, have[k])
		}
	}
}

func TestFieldCatalogEndpoint(t *testing.T) {
	rec := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodGet, "/api/field-catalog", nil)
	handleFieldCatalog(rec, req)
	if rec.Code != http.StatusOK {
		t.Fatalf("status=%d, want 200", rec.Code)
	}
	if ct := rec.Header().Get("Content-Type"); ct != "application/json; charset=utf-8" {
		t.Fatalf("Content-Type=%q", ct)
	}
	var cat struct {
		Version  int                        `json:"version"`
		Sections map[string]json.RawMessage `json:"sections"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &cat); err != nil {
		t.Fatalf("响应不可解析: %v", err)
	}
	if cat.Version != 1 || len(cat.Sections) != 10 {
		t.Fatalf("version=%d sections=%d, want 1/10", cat.Version, len(cat.Sections))
	}
}

// TestFieldCatalogAuditCompletions 审计补齐项回归：缺失字段/错键/标注别再丢。
func TestFieldCatalogAuditCompletions(t *testing.T) {
	sections := loadCatalog(t)
	proxies := sections["proxies"]
	keysOf := func(groups []catalogGroup) map[string]catalogField {
		out := map[string]catalogField{}
		var walk func(gs []catalogGroup)
		walk = func(gs []catalogGroup) {
			for _, g := range gs {
				for _, f := range g.Fields {
					if _, dup := out[f.Key]; !dup {
						out[f.Key] = f
					}
					walk(f.Groups)
				}
			}
		}
		walk(groups)
		return out
	}
	// cns 整个协议 + wireguard 必填 ip/ipv6/preshared-key
	cns, ok := proxies.Protocols["cns"]
	if !ok {
		t.Fatal("缺协议 cns")
	}
	for _, k := range []string{"server", "port", "key", "password", "flag", "headers", "servername"} {
		if _, ok := keysOf(cns.Groups)[k]; !ok {
			t.Errorf("cns 缺字段 %s", k)
		}
	}
	wg := keysOf(proxies.Protocols["wireguard"].Groups)
	for _, k := range []string{"ip", "ipv6", "preshared-key"} {
		if _, ok := wg[k]; !ok {
			t.Errorf("wireguard 缺字段 %s", k)
		}
	}
	if _, bad := wg["pre-shared-key"]; bad {
		t.Error("wireguard 不应再有 pre-shared-key（内核键 preshared-key）")
	}
	// vmess 错键 cipher 已改 security
	vm := keysOf(proxies.Protocols["vmess"].Groups)
	if _, ok := vm["security"]; !ok {
		t.Error("vmess 缺 security")
	}
	if _, bad := vm["cipher"]; bad {
		t.Error("vmess 不应再有 cipher 错键")
	}
	// shadow-tls-opts 五协议 + sni/servername
	for _, p := range []string{"ss", "vmess", "vless", "trojan", "anytls"} {
		if _, ok := keysOf(proxies.Protocols[p].Groups)["shadow-tls-opts"]; !ok {
			t.Errorf("%s 缺 shadow-tls-opts", p)
		}
	}
	for _, p := range []string{"vmess", "vless"} {
		if _, ok := keysOf(proxies.Protocols[p].Groups)["sni"]; !ok {
			t.Errorf("%s 缺 sni", p)
		}
	}
	for _, p := range []string{"trojan", "anytls"} {
		if _, ok := keysOf(proxies.Protocols[p].Groups)["servername"]; !ok {
			t.Errorf("%s 缺 servername", p)
		}
	}
	// smart 组类型
	foundSmart := false
	for _, f := range keysOf(sections["proxy-groups"].Groups) {
		for _, o := range f.Options {
			if o.Value == "smart" {
				foundSmart = true
			}
		}
	}
	if !foundSmart {
		t.Error("proxy-groups type 缺 smart")
	}
	// 未实现标注：openvpn/tailscale/reject 协议 desc 必须明示
	for _, p := range []string{"openvpn", "tailscale", "reject"} {
		// catalogSection.Protocols 的测试结构体未含 Desc，这里只查协议存在；
		// desc 文案由 JSON 原文检查兜底。
		if _, ok := proxies.Protocols[p]; !ok {
			t.Errorf("缺协议 %s", p)
		}
	}
	for _, frag := range []string{"未实现 OpenVPN", "未实现 Tailscale", "未实现 reject",
		"override-expr", "store-fake-ip", "only-tcp", "traffic-pattern", "del-host"} {
		if !strings.Contains(string(fieldCatalogJSON), frag) {
			t.Errorf("field_catalog.json 缺 %q", frag)
		}
	}
}
