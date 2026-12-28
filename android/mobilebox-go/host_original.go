package mobilebox

import (
	"bytes"
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"strings"

	"gopkg.in/yaml.v3"
)

// 自定义 Host 写进订阅原文。
//
// 以前 Host 只在启动时套到运行时配置（core-run.yaml），订阅原文
// （profiles/<name>.yaml，编辑 YAML 里看到的那份）里没有，用户看不到
// 也无从确认。现在保存/启用时直接改写每个订阅的原文：内联 ws/http
// 节点补/改 headers.Host（没写 Host 的也补），proxy-provider 在原文里
// 写 override-expr，同步 SNI 时 servername/sni 一并写。编辑 YAML 里
// 直接能看到，原文拿去别处用也生效。
//
// 改写用 yaml.Node 节点级操作，注释、锚点、flow 写法和键顺序尽量
// 保留，只动 Host 相关字段。改写前把每个节点原来的 Host/SNI（或
// 原本没有）备份到 state.json 的 custom_host_backup，取消 Host 时
// 按备份逐个恢复，节点原有 Host 不丢。导入/更新订阅拿到新原文时
// 若 Host 启用中，自动重新写入并刷新备份；编辑 YAML 保存时同样
// 重新套上（备份保留，取消仍能恢复最初的值）。
// 启动时运行时 patch 仍保留作兜底（完整配置覆写合并节点等场景），
// 与原文里的值一致、幂等。

type hostFieldBackup struct {
	Opts         string `json:"opts,omitempty"` // absent/null/map/other（顶层 headers 时为 map）
	OptsValue    any    `json:"opts_value,omitempty"`
	Headers      string `json:"headers,omitempty"` // absent/null/map/other
	HeadersValue any    `json:"headers_value,omitempty"`
	HostPresent  bool   `json:"host_present,omitempty"`
	HostKey      string `json:"host_key,omitempty"`
	HostValue    any    `json:"host_value,omitempty"`
	AddedPath    bool   `json:"added_path,omitempty"`
	AddedMethod  bool   `json:"added_method,omitempty"`
}

type hostScalarBackup struct {
	Present bool `json:"present,omitempty"`
	Value   any  `json:"value,omitempty"`
}

type hostBackupEntry struct {
	Kind       string            `json:"kind"` // proxy / provider
	Name       string            `json:"name"`
	Occ        int               `json:"occ,omitempty"`
	Index      int               `json:"index,omitempty"`
	WS         *hostFieldBackup  `json:"ws,omitempty"`
	HTTP       *hostFieldBackup  `json:"http,omitempty"`
	Top        *hostFieldBackup  `json:"top,omitempty"`
	ServerName *hostScalarBackup `json:"servername,omitempty"`
	SNI        *hostScalarBackup `json:"sni,omitempty"`
	// provider
	Override      string `json:"override,omitempty"` // absent/null/map/other
	OverrideValue any    `json:"override_value,omitempty"`
	ExprPresent   bool   `json:"expr_present,omitempty"`
	ExprValue     any    `json:"expr_value,omitempty"`
}

// ---------------------------------------------------------------- yaml.Node helpers

func cloneYAMLNode(n *yaml.Node) *yaml.Node {
	if n == nil {
		return nil
	}
	cp := *n
	if n.Content != nil {
		cp.Content = make([]*yaml.Node, len(n.Content))
		for i, c := range n.Content {
			cp.Content[i] = cloneYAMLNode(c)
		}
	}
	return &cp
}

// derefMapping returns a mapping node we may mutate: aliases are expanded
// to a copy so mutating one node never rewrites a shared anchor target.
func derefMapping(n *yaml.Node) *yaml.Node {
	if n == nil {
		return nil
	}
	if n.Kind == yaml.AliasNode && n.Alias != nil {
		n = cloneYAMLNode(n.Alias)
	}
	if n.Kind != yaml.MappingNode {
		return nil
	}
	return n
}

func mapGet(m *yaml.Node, key string) *yaml.Node {
	if m == nil || m.Kind != yaml.MappingNode {
		return nil
	}
	for i := 0; i+1 < len(m.Content); i += 2 {
		if m.Content[i].Value == key {
			return m.Content[i+1]
		}
	}
	return nil
}

func mapGetCI(m *yaml.Node, key string) (string, *yaml.Node) {
	if m == nil || m.Kind != yaml.MappingNode {
		return "", nil
	}
	for i := 0; i+1 < len(m.Content); i += 2 {
		if strings.EqualFold(m.Content[i].Value, key) {
			return m.Content[i].Value, m.Content[i+1]
		}
	}
	return "", nil
}

func scalarNode(v string) *yaml.Node {
	return &yaml.Node{Kind: yaml.ScalarNode, Tag: "!!str", Value: v}
}

func anyNode(v any) *yaml.Node {
	n := &yaml.Node{}
	if err := n.Encode(v); err != nil {
		return scalarNode(fmt.Sprint(v))
	}
	return n
}

func nullNode() *yaml.Node {
	return &yaml.Node{Kind: yaml.ScalarNode, Tag: "!!null", Value: "null"}
}

func mapSet(m *yaml.Node, key string, val *yaml.Node) {
	for i := 0; i+1 < len(m.Content); i += 2 {
		if m.Content[i].Value == key {
			m.Content[i+1] = val
			return
		}
	}
	m.Content = append(m.Content, scalarNode(key), val)
}

func mapDelete(m *yaml.Node, key string) {
	if m == nil || m.Kind != yaml.MappingNode {
		return
	}
	out := m.Content[:0]
	for i := 0; i+1 < len(m.Content); i += 2 {
		if m.Content[i].Value == key {
			continue
		}
		out = append(out, m.Content[i], m.Content[i+1])
	}
	m.Content = out
}

func mapDeleteCI(m *yaml.Node, key string) {
	if m == nil || m.Kind != yaml.MappingNode {
		return
	}
	out := m.Content[:0]
	for i := 0; i+1 < len(m.Content); i += 2 {
		if strings.EqualFold(m.Content[i].Value, key) {
			continue
		}
		out = append(out, m.Content[i], m.Content[i+1])
	}
	m.Content = out
}

func nodeAny(n *yaml.Node) any {
	if n == nil {
		return nil
	}
	var v any
	if err := n.Decode(&v); err != nil {
		return n.Value
	}
	return v
}

func nodeState(n *yaml.Node) string {
	if n == nil {
		return "absent"
	}
	if n.Kind == yaml.ScalarNode && (n.Tag == "!!null" || n.Value == "~" || n.Value == "null" || n.Value == "") {
		return "null"
	}
	if derefMapping(n) != nil {
		return "map"
	}
	return "other"
}

func scalarString(m *yaml.Node, key string) string {
	n := mapGet(m, key)
	if n == nil || n.Kind != yaml.ScalarNode {
		return ""
	}
	return n.Value
}

func hostValueEquals(v any, host string) bool {
	switch t := v.(type) {
	case string:
		return t == host
	case []any:
		return len(t) == 1 && t[0] == host
	}
	return false
}

// ensureChildMapping returns parent[key] as a mutable mapping, creating or
// replacing absent/null/other values.
func ensureChildMapping(parent *yaml.Node, key string) *yaml.Node {
	cur := mapGet(parent, key)
	if m := derefMapping(cur); m != nil {
		if m != cur {
			mapSet(parent, key, m)
		}
		return m
	}
	m := &yaml.Node{Kind: yaml.MappingNode, Tag: "!!map"}
	mapSet(parent, key, m)
	return m
}

// ---------------------------------------------------------------- capture / apply / restore one Host field

func captureHostField(proxy *yaml.Node, optsKey string, top bool) *hostFieldBackup {
	b := &hostFieldBackup{Opts: "map"}
	var headers *yaml.Node
	if top {
		headers = mapGet(proxy, "headers")
	} else {
		opts := mapGet(proxy, optsKey)
		b.Opts = nodeState(opts)
		if b.Opts == "other" {
			b.OptsValue = nodeAny(opts)
		}
		if m := derefMapping(opts); m != nil {
			headers = mapGet(m, "headers")
		}
	}
	b.Headers = nodeState(headers)
	if b.Headers == "other" {
		b.HeadersValue = nodeAny(headers)
	}
	if hm := derefMapping(headers); hm != nil {
		if k, v := mapGetCI(hm, "Host"); v != nil {
			b.HostPresent = true
			b.HostKey = k
			b.HostValue = nodeAny(v)
		}
	}
	return b
}

// applyHostField stamps host into proxy's ws-opts/http-opts/top headers.
// existing+prevHost implement the edit-YAML case: a node still carrying
// the custom Host keeps its original backup instead of backing up the
// custom value itself.
func applyHostField(proxy *yaml.Node, optsKey string, top bool, host string, hostValue any, existing *hostFieldBackup, prevHost string) *hostFieldBackup {
	cur := captureHostField(proxy, optsKey, top)
	b := cur
	if existing != nil && prevHost != "" && cur.HostPresent && hostValueEquals(cur.HostValue, prevHost) {
		b = existing
	}
	var headers *yaml.Node
	if top {
		headers = ensureChildMapping(proxy, "headers")
	} else {
		opts := ensureChildMapping(proxy, optsKey)
		if optsKey == "http-opts" {
			if mapGet(opts, "path") == nil {
				mapSet(opts, "path", anyNode([]any{"/"}))
				b.AddedPath = true
			}
			if mapGet(opts, "method") == nil {
				mapSet(opts, "method", scalarNode("GET"))
				b.AddedMethod = true
			}
		}
		headers = ensureChildMapping(opts, "headers")
	}
	mapDeleteCI(headers, "Host")
	mapSet(headers, "Host", anyNode(hostValue))
	return b
}

func restoreHostField(proxy *yaml.Node, optsKey string, top bool, b *hostFieldBackup) {
	if b == nil {
		return
	}
	var opts *yaml.Node
	if top {
		opts = proxy
	} else {
		opts = derefMapping(mapGet(proxy, optsKey))
		if opts == nil {
			return
		}
		mapSet(proxy, optsKey, opts)
		if b.AddedPath {
			mapDelete(opts, "path")
		}
		if b.AddedMethod {
			mapDelete(opts, "method")
		}
	}
	headers := derefMapping(mapGet(opts, "headers"))
	switch b.Headers {
	case "map":
		if headers == nil {
			headers = ensureChildMapping(opts, "headers")
		} else {
			mapSet(opts, "headers", headers)
		}
		mapDeleteCI(headers, "Host")
		if b.HostPresent {
			key := b.HostKey
			if key == "" {
				key = "Host"
			}
			mapSet(headers, key, anyNode(b.HostValue))
		}
	case "null", "other":
		// 原本 headers 是空值/非映射；用户启用期间往里加了别的头就保留。
		if headers != nil && len(headers.Content) > 2 {
			mapDeleteCI(headers, "Host")
		} else if b.Headers == "null" {
			mapSet(opts, "headers", nullNode())
		} else {
			mapSet(opts, "headers", anyNode(b.HeadersValue))
		}
	default: // absent
		if headers != nil && len(headers.Content) > 2 {
			// 启用期间用户加了别的头，只摘掉我们加的 Host。
			mapDeleteCI(headers, "Host")
		} else {
			mapDelete(opts, "headers")
		}
	}
	if top {
		return
	}
	switch b.Opts {
	case "absent":
		if len(opts.Content) == 0 {
			mapDelete(proxy, optsKey)
		}
	case "null":
		if len(opts.Content) == 0 {
			mapSet(proxy, optsKey, nullNode())
		}
	case "other":
		if len(opts.Content) == 0 {
			mapSet(proxy, optsKey, anyNode(b.OptsValue))
		}
	}
}

func applyScalarField(proxy *yaml.Node, key, host, prevHost string, existing *hostScalarBackup) *hostScalarBackup {
	cur := &hostScalarBackup{}
	if v := mapGet(proxy, key); v != nil {
		cur.Present = true
		cur.Value = nodeAny(v)
	}
	b := cur
	if existing != nil && prevHost != "" && cur.Present && hostValueEquals(cur.Value, prevHost) {
		b = existing
	}
	mapSet(proxy, key, scalarNode(host))
	return b
}

func restoreScalarField(proxy *yaml.Node, key string, b *hostScalarBackup) {
	if b == nil {
		return
	}
	if b.Present {
		mapSet(proxy, key, anyNode(b.Value))
	} else {
		mapDelete(proxy, key)
	}
}

// ---------------------------------------------------------------- whole-document apply / restore

func parseProfileDoc(raw []byte) (*yaml.Node, *yaml.Node, error) {
	var doc yaml.Node
	if err := yaml.Unmarshal(raw, &doc); err != nil {
		return nil, nil, fmt.Errorf("YAML 解析失败: %w", err)
	}
	if len(doc.Content) == 0 || doc.Content[0].Kind != yaml.MappingNode {
		return nil, nil, fmt.Errorf("配置根节点必须是键值映射")
	}
	return &doc, doc.Content[0], nil
}

func encodeProfileDoc(doc *yaml.Node) ([]byte, error) {
	var buf bytes.Buffer
	enc := yaml.NewEncoder(&buf)
	enc.SetIndent(2)
	if err := enc.Encode(doc); err != nil {
		return nil, err
	}
	if err := enc.Close(); err != nil {
		return nil, err
	}
	return buf.Bytes(), nil
}

func backupKey(kind, name string, occ int) string {
	return fmt.Sprintf("%s\x00%s\x00%d", kind, name, occ)
}

// applyHostToOriginal stamps the custom Host into the profile original
// text and returns the new text plus the backup needed to undo it.
// existing/prevHost are only for re-applying over text that already
// carries the custom Host (edit-YAML save); pass nil/"" for fresh text.
func applyHostToOriginal(raw []byte, host string, syncSNI bool, existing []hostBackupEntry, prevHost string) ([]byte, []hostBackupEntry, int, error) {
	host = strings.TrimSpace(host)
	if host == "" {
		return raw, nil, 0, nil
	}
	doc, root, err := parseProfileDoc(raw)
	if err != nil {
		return nil, nil, 0, err
	}
	existingByKey := map[string]*hostBackupEntry{}
	for i := range existing {
		e := &existing[i]
		existingByKey[backupKey(e.Kind, e.Name, e.Occ)] = e
	}
	var backup []hostBackupEntry
	changed := 0

	if seq := mapGet(root, "proxies"); seq != nil && seq.Kind == yaml.SequenceNode {
		occByName := map[string]int{}
		for idx, item := range seq.Content {
			proxy := derefMapping(item)
			if proxy == nil {
				continue
			}
			if proxy != item {
				seq.Content[idx] = proxy
			}
			name := scalarString(proxy, "name")
			occ := occByName[name]
			occByName[name]++
			proxyType := strings.ToLower(strings.TrimSpace(scalarString(proxy, "type")))
			network := strings.ToLower(strings.TrimSpace(scalarString(proxy, "network")))
			hasWS := mapGet(proxy, "ws-opts") != nil
			hasHTTP := mapGet(proxy, "http-opts") != nil
			var isWS, isHTTP bool
			switch network {
			case "ws", "websocket":
				isWS = true
			case "http":
				isHTTP = true
			default:
				isWS = hasWS
				isHTTP = hasHTTP && !isWS
			}
			if proxyType == "http" && network != "ws" && network != "websocket" && network != "http" {
				isWS, isHTTP = false, false
			}
			syncHere := syncSNI && (isWS || isHTTP || proxyType == "http" || proxyType == "trojan" ||
				strings.EqualFold(scalarString(proxy, "tls"), "true"))
			if !isWS && !isHTTP && proxyType != "http" && !syncHere {
				continue
			}
			entry := hostBackupEntry{Kind: "proxy", Name: name, Occ: occ, Index: idx}
			var ex *hostBackupEntry
			if e, ok := existingByKey[backupKey("proxy", name, occ)]; ok {
				ex = e
			}
			if isWS {
				var exField *hostFieldBackup
				if ex != nil {
					exField = ex.WS
				}
				entry.WS = applyHostField(proxy, "ws-opts", false, host, host, exField, prevHost)
			}
			if isHTTP && !isWS {
				var exField *hostFieldBackup
				if ex != nil {
					exField = ex.HTTP
				}
				entry.HTTP = applyHostField(proxy, "http-opts", false, host, []any{host}, exField, prevHost)
			}
			if proxyType == "http" && !isWS && !isHTTP {
				var exField *hostFieldBackup
				if ex != nil {
					exField = ex.Top
				}
				entry.Top = applyHostField(proxy, "", true, host, host, exField, prevHost)
			}
			if syncHere {
				var exSN, exSNI *hostScalarBackup
				if ex != nil {
					exSN, exSNI = ex.ServerName, ex.SNI
				}
				entry.ServerName = applyScalarField(proxy, "servername", host, prevHost, exSN)
				entry.SNI = applyScalarField(proxy, "sni", host, prevHost, exSNI)
			}
			backup = append(backup, entry)
			changed++
		}
	}

	if providers := derefMapping(mapGet(root, "proxy-providers")); providers != nil {
		exprs := customHostProviderExprs(host, syncSNI)
		var prevExprs map[string]bool
		if prevHost != "" {
			prevExprs = map[string]bool{}
			for _, e := range customHostProviderExprs(prevHost, true) {
				prevExprs[e] = true
			}
			for _, e := range customHostProviderExprs(prevHost, false) {
				prevExprs[e] = true
			}
		}
		for i := 0; i+1 < len(providers.Content); i += 2 {
			name := providers.Content[i].Value
			provider := derefMapping(providers.Content[i+1])
			if provider == nil {
				continue
			}
			providers.Content[i+1] = provider
			entry := hostBackupEntry{Kind: "provider", Name: name}
			overrideNode := mapGet(provider, "override")
			entry.Override = nodeState(overrideNode)
			if entry.Override == "other" {
				entry.OverrideValue = nodeAny(overrideNode)
			}
			var exprNode *yaml.Node
			if om := derefMapping(overrideNode); om != nil {
				exprNode = mapGet(om, "override-expr")
			}
			if exprNode != nil {
				entry.ExprPresent = true
				entry.ExprValue = nodeAny(exprNode)
			}
			// 编辑 YAML 重新套用：原文里已有我们的 expr 时保留最初备份。
			if ex, ok := existingByKey[backupKey("provider", name, 0)]; ok && prevExprs != nil {
				for _, cur := range exprStrings(exprNode) {
					if prevExprs[cur] {
						entry.Override = ex.Override
						entry.OverrideValue = ex.OverrideValue
						entry.ExprPresent = ex.ExprPresent
						entry.ExprValue = ex.ExprValue
						break
					}
				}
			}
			override := ensureChildMapping(provider, "override")
			merged := exprStrings(mapGet(override, "override-expr"))
			seen := map[string]bool{}
			for _, e := range merged {
				seen[e] = true
			}
			for _, e := range exprs {
				if !seen[e] {
					merged = append(merged, e)
					seen[e] = true
				}
			}
			seq := &yaml.Node{Kind: yaml.SequenceNode, Tag: "!!seq"}
			for _, e := range merged {
				seq.Content = append(seq.Content, scalarNode(e))
			}
			mapSet(override, "override-expr", seq)
			backup = append(backup, entry)
			changed++
		}
	}

	out, err := encodeProfileDoc(doc)
	if err != nil {
		return nil, nil, 0, err
	}
	if backup == nil {
		backup = []hostBackupEntry{}
	}
	return out, backup, changed, nil
}

func exprStrings(n *yaml.Node) []string {
	if n == nil {
		return nil
	}
	if n.Kind == yaml.ScalarNode {
		if strings.TrimSpace(n.Value) == "" {
			return nil
		}
		return []string{n.Value}
	}
	if n.Kind != yaml.SequenceNode {
		return nil
	}
	var out []string
	for _, c := range n.Content {
		if c.Kind == yaml.ScalarNode {
			out = append(out, c.Value)
		}
	}
	return out
}

// restoreHostOriginal undoes applyHostToOriginal using its backup.
func restoreHostOriginal(raw []byte, backup []hostBackupEntry) ([]byte, int, error) {
	if len(backup) == 0 {
		return raw, 0, nil
	}
	doc, root, err := parseProfileDoc(raw)
	if err != nil {
		return nil, 0, err
	}
	changed := 0
	byKey := map[string]*hostBackupEntry{}
	for i := range backup {
		e := &backup[i]
		byKey[backupKey(e.Kind, e.Name, e.Occ)] = e
	}
	if seq := mapGet(root, "proxies"); seq != nil && seq.Kind == yaml.SequenceNode {
		occByName := map[string]int{}
		for idx, item := range seq.Content {
			proxy := derefMapping(item)
			if proxy == nil {
				continue
			}
			if proxy != item {
				seq.Content[idx] = proxy
			}
			name := scalarString(proxy, "name")
			occ := occByName[name]
			occByName[name]++
			entry, ok := byKey[backupKey("proxy", name, occ)]
			if !ok {
				continue
			}
			restoreHostField(proxy, "ws-opts", false, entry.WS)
			restoreHostField(proxy, "http-opts", false, entry.HTTP)
			restoreHostField(proxy, "", true, entry.Top)
			restoreScalarField(proxy, "servername", entry.ServerName)
			restoreScalarField(proxy, "sni", entry.SNI)
			changed++
		}
	}
	if providers := derefMapping(mapGet(root, "proxy-providers")); providers != nil {
		for i := 0; i+1 < len(providers.Content); i += 2 {
			name := providers.Content[i].Value
			entry, ok := byKey[backupKey("provider", name, 0)]
			if !ok {
				continue
			}
			provider := derefMapping(providers.Content[i+1])
			if provider == nil {
				continue
			}
			providers.Content[i+1] = provider
			switch entry.Override {
			case "absent":
				if om := derefMapping(mapGet(provider, "override")); om != nil && len(om.Content) > 2 {
					mapDelete(om, "override-expr")
				} else {
					mapDelete(provider, "override")
				}
			case "null":
				if om := derefMapping(mapGet(provider, "override")); om != nil && len(om.Content) > 2 {
					mapDelete(om, "override-expr")
				} else {
					mapSet(provider, "override", nullNode())
				}
			case "other":
				if om := derefMapping(mapGet(provider, "override")); om != nil && len(om.Content) > 2 {
					mapDelete(om, "override-expr")
				} else {
					mapSet(provider, "override", anyNode(entry.OverrideValue))
				}
			default: // map
				override := ensureChildMapping(provider, "override")
				if entry.ExprPresent {
					mapSet(override, "override-expr", anyNode(entry.ExprValue))
				} else {
					mapDelete(override, "override-expr")
				}
			}
			changed++
		}
	}
	out, err := encodeProfileDoc(doc)
	if err != nil {
		return nil, 0, err
	}
	return out, changed, nil
}

// ---------------------------------------------------------------- backup storage (state.json)

func (s *appState) hostBackupMapLocked() map[string][]hostBackupEntry {
	out := map[string][]hostBackupEntry{}
	raw, ok := s.profileState["custom_host_backup"]
	if !ok || raw == nil {
		return out
	}
	data, err := json.Marshal(raw)
	if err != nil {
		return out
	}
	_ = json.Unmarshal(data, &out)
	if out == nil {
		out = map[string][]hostBackupEntry{}
	}
	return out
}

func (s *appState) setHostBackupMapLocked(m map[string][]hostBackupEntry) {
	if s.profileState == nil {
		s.profileState = map[string]any{}
	}
	if len(m) == 0 {
		delete(s.profileState, "custom_host_backup")
		return
	}
	data, err := json.Marshal(m)
	if err != nil {
		return
	}
	var v any
	if json.Unmarshal(data, &v) == nil {
		s.profileState["custom_host_backup"] = v
	}
}

// storeHostBackup records (or with has=false removes) one profile's
// backup. Callers hold profileMu.
func (s *appState) storeHostBackup(name string, backup []hostBackupEntry, has bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	m := s.hostBackupMapLocked()
	if has {
		if backup == nil {
			backup = []hostBackupEntry{}
		}
		m[name] = backup
	} else {
		delete(m, name)
	}
	s.setHostBackupMapLocked(m)
	s.saveState()
}

func (s *appState) hostStateSnapshot() (host string, on bool, syncSNI bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	host, _ = s.profileState["custom_host"].(string)
	on, _ = s.profileState["custom_host_on"].(bool)
	v, ok := s.profileState["custom_host_sni"].(bool)
	return host, on && strings.TrimSpace(host) != "", !ok || v
}

// ---------------------------------------------------------------- profile file rewriting

func (s *appState) profileNames() []string {
	entries, _ := os.ReadDir(s.profilesDir)
	var names []string
	for _, e := range entries {
		if !e.IsDir() && strings.HasSuffix(e.Name(), ".yaml") {
			names = append(names, strings.TrimSuffix(e.Name(), ".yaml"))
		}
	}
	return names
}

// rewriteProfilesForHost restores every profile original from its backup
// (undoing the previous custom Host) and, when enabling, stamps the new
// Host in. Caller holds profileMu. Returns warnings for profiles that
// could not be rewritten (left untouched) plus change counts.
func (s *appState) rewriteProfilesForHost(newHost string, newOn bool, syncSNI bool) (warnings []string, profilesChanged int, nodesChanged int) {
	warnings = []string{}
	s.mu.Lock()
	backups := s.hostBackupMapLocked()
	s.mu.Unlock()
	for _, name := range s.profileNames() {
		path := filepath.Join(s.profilesDir, name+".yaml")
		raw, err := os.ReadFile(path)
		if err != nil {
			warnings = append(warnings, "订阅「"+name+"」读取失败，原文未改: "+err.Error())
			continue
		}
		base := raw
		if old, ok := backups[name]; ok && len(old) > 0 {
			restored, _, err := restoreHostOriginal(raw, old)
			if err != nil {
				warnings = append(warnings, "订阅「"+name+"」恢复原文失败，未改: "+err.Error())
				continue
			}
			base = restored
		}
		out := base
		nodes := 0
		if newOn {
			applied, backup, n, err := applyHostToOriginal(base, newHost, syncSNI, nil, "")
			if err != nil {
				warnings = append(warnings, "订阅「"+name+"」写入 Host 失败，原文未改: "+err.Error())
				continue
			}
			out, nodes = applied, n
			backups[name] = backup
		} else {
			delete(backups, name)
		}
		if !bytes.Equal(out, raw) {
			if err := os.WriteFile(path, out, 0o600); err != nil {
				warnings = append(warnings, "订阅「"+name+"」写入失败: "+err.Error())
				continue
			}
			profilesChanged++
			nodesChanged += nodes
		}
	}
	s.mu.Lock()
	s.setHostBackupMapLocked(backups)
	s.saveState()
	s.mu.Unlock()
	return warnings, profilesChanged, nodesChanged
}

// migrateHostToOriginal runs once at startup: profiles saved before the
// write-into-original change have no backup yet, so stamp the enabled
// custom Host into their originals now. Profiles with a backup already
// carry it and are left alone.
func (s *appState) migrateHostToOriginal() {
	host, on, syncSNI := s.hostStateSnapshot()
	if !on {
		return
	}
	s.mu.Lock()
	backups := s.hostBackupMapLocked()
	active := s.activeNameLocked()
	s.mu.Unlock()
	changedActive := false
	dirty := false
	for _, name := range s.profileNames() {
		if _, ok := backups[name]; ok {
			continue
		}
		path := filepath.Join(s.profilesDir, name+".yaml")
		raw, err := os.ReadFile(path)
		if err != nil {
			continue
		}
		out, backup, _, err := applyHostToOriginal(raw, host, syncSNI, nil, "")
		if err != nil {
			s.appendLog("warning", "[app] 自定义 Host 写入订阅「"+name+"」原文失败: "+err.Error())
			continue
		}
		backups[name] = backup
		dirty = true
		if !bytes.Equal(out, raw) {
			if err := os.WriteFile(path, out, 0o600); err != nil {
				s.appendLog("warning", "[app] 自定义 Host 写入订阅「"+name+"」原文失败: "+err.Error())
				continue
			}
			if name == active {
				changedActive = true
			}
		}
	}
	if dirty {
		s.mu.Lock()
		s.setHostBackupMapLocked(backups)
		s.saveState()
		s.mu.Unlock()
	}
	if changedActive {
		if raw, err := os.ReadFile(filepath.Join(s.profilesDir, active+".yaml")); err == nil {
			merged, _ := composeConfig(active, raw)
			_ = os.WriteFile(s.activePath, merged, 0o600)
		}
	}
}

// ---------------------------------------------------------------- incoming profile content

type hostIncomingResult struct {
	content   string
	backup    []hostBackupEntry
	store     bool // caller should persist backup after writing the file
	hasBackup bool
}

// prepareHostIncoming stamps the enabled custom Host into freshly
// imported/refreshed/edited profile content before it is written, so
// the original on disk always carries it. preserve=true is the
// edit-YAML case (content may already carry the custom Host; keep the
// original backup). Caller holds profileMu and must call
// storeHostBackup after the file write succeeds when result.store.
func (s *appState) prepareHostIncoming(name, content string, preserve bool) hostIncomingResult {
	host, on, syncSNI := s.hostStateSnapshot()
	if !on {
		if preserve {
			return hostIncomingResult{content: content}
		}
		// 新原文没有自定义 Host，清掉旧备份，免得取消时误恢复。
		return hostIncomingResult{content: content, store: true, hasBackup: false}
	}
	var existing []hostBackupEntry
	prevHost := ""
	if preserve {
		s.mu.Lock()
		existing = s.hostBackupMapLocked()[name]
		s.mu.Unlock()
		prevHost = host
	}
	out, backup, _, err := applyHostToOriginal([]byte(content), host, syncSNI, existing, prevHost)
	if err != nil {
		s.appendLog("warning", "[app] 自定义 Host 写入订阅「"+name+"」原文失败: "+err.Error())
		return hostIncomingResult{content: content}
	}
	return hostIncomingResult{content: string(out), backup: backup, store: true, hasBackup: true}
}
