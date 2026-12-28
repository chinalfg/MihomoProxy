package mobilebox

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"sort"
	"strings"

	"gopkg.in/yaml.v3"
)

// 配置节点诊断：后端直查内核控制接口（不走 /api/mihomo 转发、不受熔断
// 影响），把状态码/字节数/解析结果原样报出来。代理组或节点显示 0 时，
// 一眼能分清是内核没起、接口报错（如 405）、还是 provider 没拉到节点。

type ctlProbe struct {
	OK     bool   `json:"ok"`
	Status int    `json:"status"`
	Bytes  int    `json:"bytes"`
	Error  string `json:"error,omitempty"`
	data   map[string]any
}

func (s *appState) ctlProbe(path string) ctlProbe {
	out := ctlProbe{}
	req, err := http.NewRequest(http.MethodGet, fmt.Sprintf("http://%s:%d%s", ctlHost, ctlPort, path), nil)
	if err != nil {
		out.Error = err.Error()
		return out
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	resp, err := ctlHTTPClient.Do(req)
	if err != nil {
		out.Error = err.Error()
		return out
	}
	defer resp.Body.Close()
	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 32<<20))
	out.Status = resp.StatusCode
	out.Bytes = len(raw)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		out.Error = fmt.Sprintf("HTTP %d", resp.StatusCode)
		return out
	}
	var data map[string]any
	if err := json.Unmarshal(raw, &data); err != nil {
		out.Error = "解析失败: " + err.Error()
		return out
	}
	out.OK = true
	out.data = data
	return out
}

var groupTypes = map[string]bool{
	"selector": true, "urltest": true, "fallback": true,
	"loadbalance": true, "relay": true,
}

// diagnoseProxies counts groups/nodes/unmatched from a /proxies payload.
// unmatched = 组里 all[] 引用了不存在的名字；emptyGroups = all 为空的组。
func diagnoseProxies(data map[string]any) (keys, groups, nodes, unmatched int, emptyGroups, unmatchedNames []string) {
	proxies, _ := data["proxies"].(map[string]any)
	keys = len(proxies)
	emptyGroups = []string{}
	seenUnmatched := map[string]bool{}
	for name, raw := range proxies {
		entry, _ := raw.(map[string]any)
		typ := strings.ToLower(strOr(entry["type"], ""))
		if !groupTypes[typ] {
			if name != "GLOBAL" {
				nodes++
			}
			continue
		}
		groups++
		all, _ := entry["all"].([]any)
		if len(all) == 0 {
			emptyGroups = append(emptyGroups, name)
		}
		for _, m := range all {
			member, _ := m.(string)
			if member == "" {
				continue
			}
			if _, ok := proxies[member]; !ok && !seenUnmatched[member] {
				seenUnmatched[member] = true
				unmatchedNames = append(unmatchedNames, member)
			}
		}
	}
	sort.Strings(emptyGroups)
	sort.Strings(unmatchedNames)
	if unmatchedNames == nil {
		unmatchedNames = []string{}
	}
	return keys, groups, nodes, len(unmatchedNames), emptyGroups, unmatchedNames
}

func diagnoseProviders(data map[string]any) (count, indexed int, items []map[string]any) {
	providers, _ := data["providers"].(map[string]any)
	items = []map[string]any{}
	names := make([]string, 0, len(providers))
	for name := range providers {
		names = append(names, name)
	}
	sort.Strings(names)
	for _, name := range names {
		entry, _ := providers[name].(map[string]any)
		list, _ := entry["proxies"].([]any)
		indexed += len(list)
		items = append(items, map[string]any{
			"name":         name,
			"vehicle_type": strOr(entry["vehicleType"], ""),
			"proxies":      len(list),
			"updated_at":   strOr(entry["updatedAt"], ""),
		})
	}
	return len(providers), indexed, items
}

// diagnoseActiveConfig counts what the composed active.yaml itself declares,
// so "配置里有、内核里没有" vs "配置里就没有" can be told apart offline.
func (s *appState) diagnoseActiveConfig() map[string]any {
	out := map[string]any{"proxies": 0, "proxy_groups": 0, "proxy_providers": 0, "rule_providers": 0, "rules": 0}
	raw, err := os.ReadFile(s.activePath)
	if err != nil {
		out["error"] = "读不到生效配置: " + err.Error()
		return out
	}
	out["bytes"] = len(raw)
	var doc map[string]any
	if err := yaml.Unmarshal(raw, &doc); err != nil {
		out["error"] = "生效配置 YAML 解析失败: " + err.Error()
		return out
	}
	count := func(key string) int {
		switch v := doc[key].(type) {
		case []any:
			return len(v)
		case map[string]any:
			return len(v)
		}
		return 0
	}
	out["proxies"] = count("proxies")
	out["proxy_groups"] = count("proxy-groups")
	out["proxy_providers"] = count("proxy-providers")
	out["rule_providers"] = count("rule-providers")
	out["rules"] = count("rules")
	return out
}

func (s *appState) handleDiagnose(w http.ResponseWriter, r *http.Request) {
	running := s.isRunning()
	ov := loadGlobalOverride()
	overrideName := ""
	if ov != nil && ov.Enabled && strings.TrimSpace(ov.Content) != "" {
		overrideName = ov.Name + "（" + ov.Kind + "）"
	}
	out := map[string]any{
		"running":  running,
		"active":   s.activeName(),
		"override": overrideName,
		"config":   s.diagnoseActiveConfig(),
	}
	if !running {
		out["proxies"] = map[string]any{"ok": false, "status": 0, "bytes": 0, "keys": 0,
			"groups": 0, "nodes": 0, "unmatched": 0, "empty_groups": []string{},
			"unmatched_names": []string{}, "error": "内核未运行"}
		out["providers"] = map[string]any{"ok": false, "status": 0, "bytes": 0,
			"count": 0, "indexed": 0, "items": []any{}, "error": "内核未运行"}
		writeJSON(w, 200, out)
		return
	}
	pp := s.ctlProbe("/proxies")
	keys, groups, nodes, unmatched, emptyGroups, unmatchedNames := diagnoseProxies(pp.data)
	out["proxies"] = map[string]any{
		"ok": pp.OK, "status": pp.Status, "bytes": pp.Bytes, "error": pp.Error,
		"keys": keys, "groups": groups, "nodes": nodes, "unmatched": unmatched,
		"empty_groups": emptyGroups, "unmatched_names": unmatchedNames,
	}
	pv := s.ctlProbe("/providers/proxies")
	count, indexed, items := diagnoseProviders(pv.data)
	out["providers"] = map[string]any{
		"ok": pv.OK, "status": pv.Status, "bytes": pv.Bytes, "error": pv.Error,
		"count": count, "indexed": indexed, "items": items,
	}
	writeJSON(w, 200, out)
}
