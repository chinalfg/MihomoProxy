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
// 覆盖范围与运行时 patch 共用 customHostTargets：ws/http/h2/xhttp
// （含下载腿）/httpupgrade 传输、http/cns 顶层 headers、ss
// v2ray-plugin、snell http 混淆；同步 SNI 时 grpc/anytls/hy2/tuic/
// shadow-tls 等 SNI 字段一并写。旧版只写 ws/http，覆盖版本标记
// custom_host_coverage 让已启用的装新版首次启动自动补全原文。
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

// hostCoverageVersion bumps whenever customHostTargets coverage grows;
// the startup migration re-stamps originals saved by an older coverage.
const hostCoverageVersion = 2

// hostPathBackup is the generic per-field backup: the leaf's original
// key/value plus every ancestor map's original state, so cancelling
// removes exactly the structure we created and nothing the user added
// meanwhile.
type hostAncestorBackup struct {
	State string `json:"state"` // absent/null/map/other
	Value any    `json:"value,omitempty"`
}

type hostPathBackup struct {
	Path      []string             `json:"path"`
	CI        bool                 `json:"ci,omitempty"`
	Ancestors []hostAncestorBackup `json:"ancestors,omitempty"`
	Present   bool                 `json:"present,omitempty"`
	Key       string               `json:"key,omitempty"`
	Value     any                  `json:"value,omitempty"`
}

type hostBackupEntry struct {
	Kind   string           `json:"kind"` // proxy / provider
	Name   string           `json:"name"`
	Occ    int              `json:"occ,omitempty"`
	Index  int              `json:"index,omitempty"`
	Fields []hostPathBackup `json:"fields,omitempty"`
	// Legacy per-field backups written by the ws/http-only version;
	// restore still honours them, new writes use Fields.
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

func hostAnyEquals(v, want any) bool {
	if s, ok := want.(string); ok {
		return hostValueEquals(v, s)
	}
	if list, ok := want.([]any); ok && len(list) == 1 {
		if s, ok := list[0].(string); ok {
			return hostValueEquals(v, s)
		}
	}
	return fmt.Sprint(v) == fmt.Sprint(want)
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

// ---------------------------------------------------------------- generic path apply / restore

func hostShapeFromNode(proxy *yaml.Node) hostNodeShape {
	has := func(key string) bool { return mapGet(proxy, key) != nil }
	shape := hostNodeShape{
		Type: scalarString(proxy, "type"), Network: scalarString(proxy, "network"),
		Plugin:  scalarString(proxy, "plugin"),
		TLS:     strings.EqualFold(scalarString(proxy, "tls"), "true"),
		Reality: has("reality-opts"),
		HasWS:   has("ws-opts"), HasHTTP: has("http-opts"), HasH2: has("h2-opts"),
		HasGRPC: has("grpc-opts"), HasXHTTP: has("xhttp-opts"), HasUpgrade: has("http-upgrade-opts"),
		HasShadowTLSOpts: has("shadow-tls-opts"), ShadowTLSEnabled: true,
		HasDelHost: has("del-host"), HasDelHostUnderscore: has("del_host"),
	}
	if xhttp := derefMapping(mapGet(proxy, "xhttp-opts")); xhttp != nil {
		if dsNode := mapGet(xhttp, "download-settings"); dsNode != nil {
			shape.HasDownload = true
			if ds := derefMapping(dsNode); ds != nil && mapGet(ds, "xhttp-opts") != nil {
				shape.HasNestedDownload = true
			}
		}
	}
	if obfs := derefMapping(mapGet(proxy, "obfs-opts")); obfs != nil {
		shape.ObfsMode = strings.TrimSpace(scalarString(obfs, "mode"))
	}
	if shadow := derefMapping(mapGet(proxy, "shadow-tls-opts")); shadow != nil {
		if strings.EqualFold(scalarString(shadow, "enable"), "false") {
			shape.ShadowTLSEnabled = false
		}
	}
	return shape
}

func hostPathKey(path []string) string { return strings.Join(path, "\x00") }

// captureHostPath records the leaf and ancestor states before stamping.
func captureHostPath(proxy *yaml.Node, target hostTarget) hostPathBackup {
	b := hostPathBackup{Path: target.Path, CI: target.CI}
	cur := proxy
	for _, key := range target.Path[:len(target.Path)-1] {
		child := mapGet(cur, key)
		state := nodeState(child)
		ancestor := hostAncestorBackup{State: state}
		if state == "other" {
			ancestor.Value = nodeAny(child)
		}
		b.Ancestors = append(b.Ancestors, ancestor)
		next := derefMapping(child)
		if next == nil {
			return b
		}
		cur = next
	}
	leaf := target.Path[len(target.Path)-1]
	if target.CI {
		if k, v := mapGetCI(cur, leaf); v != nil {
			b.Present, b.Key, b.Value = true, k, nodeAny(v)
		}
	} else if v := mapGet(cur, leaf); v != nil {
		b.Present, b.Key, b.Value = true, leaf, nodeAny(v)
	}
	return b
}

// applyHostPath stamps one target, returning its backup. Re-applying
// over text that already carries the custom value keeps the original
// backup instead of backing up the custom value itself.
func applyHostPath(proxy *yaml.Node, target hostTarget, existing *hostPathBackup, prevHost string) hostPathBackup {
	cur := captureHostPath(proxy, target)
	b := cur
	if existing != nil && prevHost != "" && cur.Present &&
		(hostValueEquals(cur.Value, prevHost) || hostAnyEquals(cur.Value, target.Value)) {
		b = *existing
	}
	parent := proxy
	for _, key := range target.Path[:len(target.Path)-1] {
		parent = ensureChildMapping(parent, key)
	}
	leaf := target.Path[len(target.Path)-1]
	if target.OnlyIfAbsent {
		if mapGet(parent, leaf) == nil {
			mapSet(parent, leaf, anyNode(target.Value))
		}
		return b
	}
	if target.CI {
		mapDeleteCI(parent, leaf)
	}
	mapSet(parent, leaf, anyNode(target.Value))
	return b
}

func restoreHostPath(proxy *yaml.Node, b hostPathBackup) {
	if len(b.Path) == 0 {
		return
	}
	parents := []*yaml.Node{proxy}
	cur := proxy
	for _, key := range b.Path[:len(b.Path)-1] {
		next := derefMapping(mapGet(cur, key))
		if next == nil {
			if !b.Present {
				return
			}
			next = ensureChildMapping(cur, key)
		} else {
			mapSet(cur, key, next)
		}
		parents = append(parents, next)
		cur = next
	}
	leaf := b.Path[len(b.Path)-1]
	if b.CI {
		mapDeleteCI(cur, leaf)
	} else {
		mapDelete(cur, leaf)
	}
	if b.Present {
		key := b.Key
		if key == "" {
			key = leaf
		}
		mapSet(cur, key, anyNode(b.Value))
	}
	// Prune ancestor maps we created (originally absent/null/other)
	// once they are empty again; user-added keys keep the map.
	for i := len(b.Path) - 2; i >= 0; i-- {
		if i >= len(b.Ancestors) {
			continue
		}
		child := parents[i+1]
		if len(child.Content) > 0 {
			continue
		}
		switch b.Ancestors[i].State {
		case "absent":
			mapDelete(parents[i], b.Path[i])
		case "null":
			mapSet(parents[i], b.Path[i], nullNode())
		case "other":
			mapSet(parents[i], b.Path[i], anyNode(b.Ancestors[i].Value))
		}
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
			targets := customHostTargets(hostShapeFromNode(proxy), host, syncSNI)
			if len(targets) == 0 {
				continue
			}
			entry := hostBackupEntry{Kind: "proxy", Name: name, Occ: occ, Index: idx}
			existingFields := map[string]*hostPathBackup{}
			if ex, ok := existingByKey[backupKey("proxy", name, occ)]; ok {
				for i := range ex.Fields {
					existingFields[hostPathKey(ex.Fields[i].Path)] = &ex.Fields[i]
				}
			}
			for _, target := range targets {
				entry.Fields = append(entry.Fields,
					applyHostPath(proxy, target, existingFields[hostPathKey(target.Path)], prevHost))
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

	if changed == 0 {
		return raw, []hostBackupEntry{}, 0, nil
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
			for i := len(entry.Fields) - 1; i >= 0; i-- {
				restoreHostPath(proxy, entry.Fields[i])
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
	if changed == 0 {
		return raw, 0, nil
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
	if s.profileState == nil {
		s.profileState = map[string]any{}
	}
	if newOn && len(warnings) == 0 {
		s.profileState["custom_host_coverage"] = hostCoverageVersion
	} else if !newOn {
		delete(s.profileState, "custom_host_coverage")
	}
	s.saveState()
	s.mu.Unlock()
	return warnings, profilesChanged, nodesChanged
}

// migrateHostToOriginal runs at startup when the enabled custom Host
// was stamped by an older coverage version (or never stamped into the
// originals at all): restore from the old backup, re-stamp with the
// current coverage, keep the original values backed up for cancel.
func (s *appState) migrateHostToOriginal() {
	host, on, syncSNI := s.hostStateSnapshot()
	if !on {
		return
	}
	s.mu.Lock()
	coverage, _ := s.profileState["custom_host_coverage"].(float64)
	active := s.activeNameLocked()
	s.mu.Unlock()
	if int(coverage) >= hostCoverageVersion {
		return
	}
	warnings, profilesChanged, _ := s.rewriteProfilesForHost(host, true, syncSNI)
	for _, warning := range warnings {
		s.appendLog("warning", "[app] 自定义 Host 补全订阅原文: "+warning)
	}
	if profilesChanged > 0 && active != "" {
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
