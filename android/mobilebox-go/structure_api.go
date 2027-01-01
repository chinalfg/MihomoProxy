package mobilebox

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"reflect"
	"sort"
	"strconv"
	"strings"
	"time"

	"gopkg.in/yaml.v3"
)

// 完整可视化配置表单的后端：把订阅原文按十个区结构化下发/回收。
//
//	GET  /api/profiles/{name}/structure        十区结构化 JSON + 计数 + effective 生效视图
//	PUT  /api/profiles/{name}/structure        分区草稿写回原文（保注释/键序）
//	POST /api/profiles/{name}/structure/undo   撤销上一次 structure 保存
//
// 写回走 yaml.Node 节点级合并：没变的子树原样复用旧节点（注释、锚点、
// flow 写法都在），改了的 map/seq 按键名/条目 name 复用旧节点只换值，
// 所以表单保存不会把原文洗成机器格式。保存前做语义校验（重名、引用
// 不存在、端口冲突等），只拦这次新引入的问题；订阅原文里本来就有的
// 问题降级为 warnings 回传，不挡用户改别处。
//
// 本地修改层：每次 structure 保存把改动分区记进
// profiles/<name>.local.json，每区存 {base, desired}：base 是订阅原始
// 版该区内容（第一次本地改动前的样子），desired 是本地最新版。订阅
// 更新（refresh/refresh-all/自动更新）拿到新原文、重套自定义 Host 后，
// 按区三方合并 base/desired/incoming 重放：本地改过的键/条目以本地为
// 准，本地没碰的跟随新订阅，本地新增的保留、本地删掉的继续删。
// 重放后若引入新的语义问题（比如本地组引用的节点被订阅删了），放弃
// 重放、保留订阅新原文，warning 记进修改层文件与 meta，GET structure
// 与 listProfiles 都能查到；修改层本身保留，用户在表单里修好再保存
// 即可，下次更新还会重试。

var structureSections = []string{
	"global", "dns", "sniffer", "listeners", "proxies",
	"proxy-providers", "proxy-groups", "rules", "rule-providers", "sub-rules",
}

// sectionTopKey maps a section to its top-level YAML key (global has none:
// it is the set of top-level scalar keys outside every other section).
var sectionTopKey = map[string]string{
	"dns": "dns", "sniffer": "sniffer", "listeners": "listeners",
	"proxies": "proxies", "proxy-providers": "proxy-providers",
	"proxy-groups": "proxy-groups", "rules": "rules",
	"rule-providers": "rule-providers", "sub-rules": "sub-rules",
}

func isStructureSection(name string) bool {
	for _, s := range structureSections {
		if s == name {
			return true
		}
	}
	return false
}

// ---------------------------------------------------------------- ordered JSON values
//
// 表单草稿的键顺序有意义（用户排的字段顺序、规则顺序），Go 的
// map[string]any 会丢顺序，所以 JSON 值全程用 orderedMap 承载。

type orderedMap struct {
	keys []string
	vals map[string]any
}

func newOrderedMap() *orderedMap {
	return &orderedMap{vals: map[string]any{}}
}

func (m *orderedMap) get(key string) (any, bool) {
	v, ok := m.vals[key]
	return v, ok
}

func (m *orderedMap) set(key string, v any) {
	if _, ok := m.vals[key]; !ok {
		m.keys = append(m.keys, key)
	}
	m.vals[key] = v
}

func (m *orderedMap) delete(key string) {
	if _, ok := m.vals[key]; !ok {
		return
	}
	delete(m.vals, key)
	for i, k := range m.keys {
		if k == key {
			m.keys = append(m.keys[:i], m.keys[i+1:]...)
			break
		}
	}
}

func (m *orderedMap) MarshalJSON() ([]byte, error) {
	var buf bytes.Buffer
	buf.WriteByte('{')
	for i, k := range m.keys {
		if i > 0 {
			buf.WriteByte(',')
		}
		kb, err := json.Marshal(k)
		if err != nil {
			return nil, err
		}
		buf.Write(kb)
		buf.WriteByte(':')
		vb, err := json.Marshal(m.vals[k])
		if err != nil {
			return nil, err
		}
		buf.Write(vb)
	}
	buf.WriteByte('}')
	return buf.Bytes(), nil
}

// parseJSONValue decodes one JSON value preserving object key order and
// number literals (json.Number, so 7890 stays an int and 1.5 a float).
func parseJSONValue(dec *json.Decoder) (any, error) {
	tok, err := dec.Token()
	if err != nil {
		return nil, err
	}
	switch t := tok.(type) {
	case json.Delim:
		switch t {
		case '{':
			m := newOrderedMap()
			for dec.More() {
				kt, err := dec.Token()
				if err != nil {
					return nil, err
				}
				key, _ := kt.(string)
				v, err := parseJSONValue(dec)
				if err != nil {
					return nil, err
				}
				m.set(key, v)
			}
			if _, err := dec.Token(); err != nil {
				return nil, err
			}
			return m, nil
		case '[':
			arr := []any{}
			for dec.More() {
				v, err := parseJSONValue(dec)
				if err != nil {
					return nil, err
				}
				arr = append(arr, v)
			}
			if _, err := dec.Token(); err != nil {
				return nil, err
			}
			return arr, nil
		}
		return nil, fmt.Errorf("意外的 JSON 符号 %q", string(t))
	default:
		return tok, nil
	}
}

func decodeOrderedJSON(r io.Reader, limit int64) (any, error) {
	dec := json.NewDecoder(io.LimitReader(r, limit))
	dec.UseNumber()
	return parseJSONValue(dec)
}

func parseOrderedJSONBytes(raw []byte) (any, error) {
	if len(raw) == 0 || string(raw) == "null" {
		return nil, nil
	}
	return decodeOrderedJSON(bytes.NewReader(raw), int64(len(raw))+1)
}

// toOrdered views any map-shaped value as an orderedMap. Plain maps (from
// generic JSON/YAML decodes) get sorted keys; orderedMaps pass through.
func toOrdered(v any) (*orderedMap, bool) {
	switch t := v.(type) {
	case *orderedMap:
		return t, true
	case map[string]any:
		m := newOrderedMap()
		keys := make([]string, 0, len(t))
		for k := range t {
			keys = append(keys, k)
		}
		sort.Strings(keys)
		for _, k := range keys {
			m.set(k, t[k])
		}
		return m, true
	}
	return nil, false
}

// normalizeAny flattens orderedMaps/plain maps and unifies numeric types
// so values from YAML, JSON drafts and the local layer compare equal when
// they mean the same thing (7890 == 7890.0 == "7890" is NOT equal: string
// stays string).
func normalizeAny(v any) any {
	switch t := v.(type) {
	case *orderedMap:
		m := make(map[string]any, len(t.keys))
		for _, k := range t.keys {
			m[k] = normalizeAny(t.vals[k])
		}
		return m
	case map[string]any:
		m := make(map[string]any, len(t))
		for k, val := range t {
			m[k] = normalizeAny(val)
		}
		return m
	case []any:
		arr := make([]any, len(t))
		for i, val := range t {
			arr[i] = normalizeAny(val)
		}
		return arr
	case json.Number:
		if n, err := t.Int64(); err == nil {
			return n
		}
		if f, err := t.Float64(); err == nil {
			return normalizeFloat(f)
		}
		return t.String()
	case int:
		return int64(t)
	case int64:
		return t
	case uint64:
		return int64(t)
	case float64:
		return normalizeFloat(t)
	case float32:
		return normalizeFloat(float64(t))
	default:
		return v
	}
}

func normalizeFloat(f float64) any {
	if f == float64(int64(f)) && f < 9e15 && f > -9e15 {
		return int64(f)
	}
	return f
}

func deepEqualAny(a, b any) bool {
	return reflect.DeepEqual(normalizeAny(a), normalizeAny(b))
}

func itemNameValue(v any) string {
	m, ok := toOrdered(v)
	if !ok {
		return ""
	}
	name, _ := m.vals["name"].(string)
	return name
}

func strValue(v any) string {
	s, _ := v.(string)
	return s
}

// intValue reads an integer from JSON/YAML scalar shapes. A numeric string
// counts (some subscriptions quote ports); anything else does not.
func intValue(v any) (int64, bool) {
	switch t := normalizeAny(v).(type) {
	case int64:
		return t, true
	case float64:
		return int64(t), true
	case string:
		n, err := strconv.ParseInt(strings.TrimSpace(t), 10, 64)
		return n, err == nil
	}
	return 0, false
}

// ---------------------------------------------------------------- yaml.Node <-> JSON value

func nodeToJSONValue(n *yaml.Node) any {
	if n == nil {
		return nil
	}
	switch n.Kind {
	case yaml.DocumentNode:
		if len(n.Content) == 0 {
			return nil
		}
		return nodeToJSONValue(n.Content[0])
	case yaml.AliasNode:
		if n.Alias != nil {
			return nodeToJSONValue(n.Alias)
		}
		return nil
	case yaml.MappingNode:
		m := newOrderedMap()
		for i := 0; i+1 < len(n.Content); i += 2 {
			key := n.Content[i].Value
			m.set(key, nodeToJSONValue(n.Content[i+1]))
		}
		return m
	case yaml.SequenceNode:
		arr := make([]any, 0, len(n.Content))
		for _, item := range n.Content {
			arr = append(arr, nodeToJSONValue(item))
		}
		return arr
	case yaml.ScalarNode:
		switch n.Tag {
		case "!!null":
			return nil
		case "!!bool":
			return n.Value == "true" || n.Value == "True" || n.Value == "TRUE"
		case "!!int":
			if v, err := strconv.ParseInt(strings.ReplaceAll(n.Value, "_", ""), 0, 64); err == nil {
				return v
			}
			var decoded any
			if err := n.Decode(&decoded); err == nil {
				return normalizeAny(decoded)
			}
			return n.Value
		case "!!float":
			if f, err := strconv.ParseFloat(n.Value, 64); err == nil {
				return f
			}
			return n.Value
		default:
			return n.Value
		}
	}
	return n.Value
}

func scalarFromValue(v any) *yaml.Node {
	switch t := v.(type) {
	case nil:
		return nullNode()
	case bool:
		return anyNode(t)
	case string:
		return scalarNode(t)
	case json.Number:
		if n, err := t.Int64(); err == nil {
			return &yaml.Node{Kind: yaml.ScalarNode, Tag: "!!int", Value: strconv.FormatInt(n, 10)}
		}
		if f, err := t.Float64(); err == nil {
			return anyNode(f)
		}
		return scalarNode(t.String())
	case int:
		return anyNode(t)
	case int64:
		return anyNode(t)
	case float64:
		return anyNode(t)
	default:
		return anyNode(v)
	}
}

// mergeNode folds a JSON draft value into an existing YAML node, reusing
// old nodes wherever identity matches (map key, sequence item name /
// scalar value / position) so comments, anchors and key order survive.
// An unchanged subtree returns the old node untouched.
func mergeNode(existing *yaml.Node, v any) *yaml.Node {
	if existing != nil && deepEqualAny(nodeToJSONValue(existing), v) {
		return existing
	}
	if om, ok := toOrdered(v); ok {
		m := derefMapping(existing)
		if m == nil {
			m = &yaml.Node{Kind: yaml.MappingNode, Tag: "!!map"}
		}
		oldKey := map[string]*yaml.Node{}
		oldVal := map[string]*yaml.Node{}
		for i := 0; i+1 < len(m.Content); i += 2 {
			k := m.Content[i].Value
			if _, seen := oldKey[k]; !seen {
				oldKey[k] = m.Content[i]
				oldVal[k] = m.Content[i+1]
			}
		}
		content := make([]*yaml.Node, 0, len(om.keys)*2)
		for _, k := range om.keys {
			keyNode := oldKey[k]
			if keyNode == nil {
				keyNode = scalarNode(k)
			}
			content = append(content, keyNode, mergeNode(oldVal[k], om.vals[k]))
		}
		m.Content = content
		return m
	}
	if arr, ok := v.([]any); ok {
		var seq *yaml.Node
		var oldItems []*yaml.Node
		if existing != nil {
			src := existing
			if src.Kind == yaml.AliasNode && src.Alias != nil {
				src = cloneYAMLNode(src.Alias)
			}
			if src.Kind == yaml.SequenceNode {
				seq = src
				oldItems = src.Content
			}
		}
		if seq == nil {
			seq = &yaml.Node{Kind: yaml.SequenceNode, Tag: "!!seq"}
		}
		used := make([]bool, len(oldItems))
		match := func(item any, idx int) *yaml.Node {
			if name := itemNameValue(item); name != "" {
				for i, old := range oldItems {
					if !used[i] && scalarString(derefMapping(old), "name") == name {
						used[i] = true
						return old
					}
				}
				return nil
			}
			if s, isStr := item.(string); isStr {
				for i, old := range oldItems {
					if !used[i] && old.Kind == yaml.ScalarNode && old.Value == s {
						used[i] = true
						return old
					}
				}
				return nil
			}
			if idx < len(oldItems) && !used[idx] {
				used[idx] = true
				return oldItems[idx]
			}
			return nil
		}
		content := make([]*yaml.Node, 0, len(arr))
		for i, item := range arr {
			content = append(content, mergeNode(match(item, i), item))
		}
		seq.Content = content
		return seq
	}
	n := scalarFromValue(v)
	if existing != nil && existing.Kind == yaml.ScalarNode {
		n.HeadComment = existing.HeadComment
		n.LineComment = existing.LineComment
		n.FootComment = existing.FootComment
	}
	return n
}

// ---------------------------------------------------------------- sections

func isScalarNode(n *yaml.Node) bool {
	return n != nil && n.Kind == yaml.ScalarNode
}

// extractSection reads one section out of the root mapping as a JSON
// value. Absent seq/map sections read as empty (so the form always gets
// a list/object), absent dns/sniffer read as null.
func extractSection(root *yaml.Node, section string) any {
	if section == "global" {
		m := newOrderedMap()
		for i := 0; i+1 < len(root.Content); i += 2 {
			key := root.Content[i].Value
			if _, isSection := sectionTopKey[key]; isSection {
				continue
			}
			if isScalarNode(root.Content[i+1]) {
				m.set(key, nodeToJSONValue(root.Content[i+1]))
			}
		}
		return m
	}
	node := mapGet(root, sectionTopKey[section])
	switch section {
	case "dns", "sniffer":
		if node == nil {
			return nil
		}
		return nodeToJSONValue(node)
	case "listeners", "proxies", "proxy-groups", "rules":
		if node == nil {
			return []any{}
		}
		return nodeToJSONValue(node)
	default: // proxy-providers, rule-providers, sub-rules
		if node == nil {
			return newOrderedMap()
		}
		return nodeToJSONValue(node)
	}
}

func extractAllSections(root *yaml.Node) *orderedMap {
	out := newOrderedMap()
	for _, section := range structureSections {
		out.set(section, extractSection(root, section))
	}
	return out
}

func sectionCounts(sections *orderedMap) map[string]int {
	counts := map[string]int{}
	for _, section := range structureSections {
		v, _ := sections.get(section)
		switch t := v.(type) {
		case *orderedMap:
			counts[section] = len(t.keys)
		case []any:
			counts[section] = len(t)
		default:
			counts[section] = 0
		}
	}
	return counts
}

// checkSectionType rejects drafts whose section shape cannot be a mihomo
// config section at all, with a Chinese reason for the form to show.
func checkSectionType(section string, v any) error {
	if v == nil {
		return nil // null = 删除该区
	}
	switch section {
	case "global", "dns", "sniffer", "proxy-providers", "rule-providers", "sub-rules":
		om, ok := toOrdered(v)
		if !ok {
			return fmt.Errorf("「%s」必须是键值对象", section)
		}
		if section == "global" {
			for _, k := range om.keys {
				if _, isSection := sectionTopKey[k]; isSection {
					return fmt.Errorf("「%s」是独立分区，请在对应分区里修改，不要放进 global", k)
				}
				switch om.vals[k].(type) {
				case *orderedMap, map[string]any, []any:
					return fmt.Errorf("global 只接受顶层标量键，「%s」的值不是标量", k)
				}
			}
		}
		if section == "proxy-providers" || section == "rule-providers" {
			for _, k := range om.keys {
				if _, ok := toOrdered(om.vals[k]); !ok {
					return fmt.Errorf("「%s.%s」必须是键值对象", section, k)
				}
			}
		}
		if section == "sub-rules" {
			for _, k := range om.keys {
				rules, ok := om.vals[k].([]any)
				if !ok {
					return fmt.Errorf("「sub-rules.%s」必须是规则列表", k)
				}
				for _, r := range rules {
					if _, ok := r.(string); !ok {
						return fmt.Errorf("「sub-rules.%s」里的规则必须是字符串", k)
					}
				}
			}
		}
	case "listeners", "proxies", "proxy-groups":
		arr, ok := v.([]any)
		if !ok {
			return fmt.Errorf("「%s」必须是列表", section)
		}
		for i, item := range arr {
			if _, ok := toOrdered(item); !ok {
				return fmt.Errorf("「%s」第 %d 条必须是键值对象", section, i+1)
			}
		}
	case "rules":
		arr, ok := v.([]any)
		if !ok {
			return fmt.Errorf("「rules」必须是规则字符串列表")
		}
		for i, item := range arr {
			if _, ok := item.(string); !ok {
				return fmt.Errorf("「rules」第 %d 条必须是字符串", i+1)
			}
		}
	}
	return nil
}

// applyGlobalSection writes the global scalar set: keys absent from the
// draft are deleted, non-scalar top-level keys (tun/profile/hosts/...)
// are never touched.
func applyGlobalSection(root *yaml.Node, v any) error {
	if v == nil {
		v = newOrderedMap()
	}
	om, ok := toOrdered(v)
	if !ok {
		return fmt.Errorf("「global」必须是键值对象")
	}
	for _, k := range om.keys {
		if existing := mapGet(root, k); existing != nil && !isScalarNode(existing) {
			return fmt.Errorf("「%s」在原文里不是标量键，不能在 global 里改", k)
		}
	}
	// 删除草稿里没有的标量键（分区键与非标量键不动）
	keep := map[string]bool{}
	for _, k := range om.keys {
		keep[k] = true
	}
	content := root.Content[:0]
	for i := 0; i+1 < len(root.Content); i += 2 {
		key := root.Content[i].Value
		_, isSection := sectionTopKey[key]
		if !isSection && isScalarNode(root.Content[i+1]) && !keep[key] {
			continue
		}
		content = append(content, root.Content[i], root.Content[i+1])
	}
	root.Content = content
	for _, k := range om.keys {
		mapSet(root, k, mergeNode(mapGet(root, k), om.vals[k]))
	}
	return nil
}

func applySectionValue(root *yaml.Node, section string, v any) error {
	if section == "global" {
		return applyGlobalSection(root, v)
	}
	key := sectionTopKey[section]
	if v == nil {
		mapDelete(root, key)
		return nil
	}
	mapSet(root, key, mergeNode(mapGet(root, key), v))
	return nil
}

// ---------------------------------------------------------------- rename / delete sync

func seqItemMaps(root *yaml.Node, key string) []*yaml.Node {
	seq := mapGet(root, key)
	if seq == nil || seq.Kind != yaml.SequenceNode {
		return nil
	}
	out := make([]*yaml.Node, 0, len(seq.Content))
	for i, item := range seq.Content {
		if m := derefMapping(item); m != nil {
			seq.Content[i] = m
			out = append(out, m)
		}
	}
	return out
}

func namesOf(items []any) map[string]bool {
	names := map[string]bool{}
	for _, item := range items {
		if name := itemNameValue(item); name != "" {
			names[name] = true
		}
	}
	return names
}

func equalIgnoringName(a, b any) bool {
	am, aok := toOrdered(a)
	bm, bok := toOrdered(b)
	if !aok || !bok {
		return false
	}
	strip := func(m *orderedMap) map[string]any {
		out := map[string]any{}
		for _, k := range m.keys {
			if k != "name" {
				out[k] = normalizeAny(m.vals[k])
			}
		}
		return out
	}
	return reflect.DeepEqual(strip(am), strip(bm))
}

// detectRenames pairs removed names with added names in one submitted
// list section. Explicit renames from the request win; otherwise a pair
// counts as a rename only when the entry is otherwise identical, so a
// delete+add of different nodes never silently rewrites references.
func detectRenames(oldItems, newItems []any, explicit map[string]string) map[string]string {
	oldNames := namesOf(oldItems)
	newNames := namesOf(newItems)
	renames := map[string]string{}
	claimed := map[string]bool{}
	for old, renamed := range explicit {
		if oldNames[old] && !newNames[old] && newNames[renamed] && !claimed[renamed] {
			renames[old] = renamed
			claimed[renamed] = true
		}
	}
	var removed, added []any
	for _, item := range oldItems {
		if name := itemNameValue(item); name != "" && !newNames[name] {
			if _, done := renames[name]; !done {
				removed = append(removed, item)
			}
		}
	}
	for _, item := range newItems {
		if name := itemNameValue(item); name != "" && !oldNames[name] && !claimed[name] {
			added = append(added, item)
		}
	}
	for _, oldItem := range removed {
		var candidates []any
		for _, newItem := range added {
			if !claimed[itemNameValue(newItem)] && equalIgnoringName(oldItem, newItem) {
				candidates = append(candidates, newItem)
			}
		}
		if len(candidates) == 1 {
			renamed := itemNameValue(candidates[0])
			renames[itemNameValue(oldItem)] = renamed
			claimed[renamed] = true
		}
	}
	return renames
}

// ruleTargetIndex returns the field index of a rule's target, or -1.
// Rules are comma-joined; payloads may contain commas (regex, logic
// rules), but the target is always last except MATCH (field 1) and
// RULE-SET (field 2), with an optional trailing no-resolve/src.
func ruleTargetIndex(fields []string) int {
	if len(fields) < 2 {
		return -1
	}
	switch strings.ToUpper(strings.TrimSpace(fields[0])) {
	case "MATCH":
		return 1
	case "RULE-SET":
		if len(fields) >= 3 {
			return 2
		}
		return -1
	case "SUB-RULE":
		return -1 // 目标是 sub-rules 的键，不在节点/组命名空间里
	}
	idx := len(fields) - 1
	for idx > 1 {
		last := strings.TrimSpace(fields[idx])
		if last == "no-resolve" || last == "src" {
			idx--
			continue
		}
		break
	}
	return idx
}

func rewriteRuleTarget(rule string, renames map[string]string) (string, bool) {
	fields := strings.Split(rule, ",")
	idx := ruleTargetIndex(fields)
	if idx < 0 || idx >= len(fields) {
		return rule, false
	}
	target := strings.TrimSpace(fields[idx])
	if renamed, ok := renames[target]; ok {
		fields[idx] = renamed
		return strings.Join(fields, ","), true
	}
	return rule, false
}

// syncRenamesAndDeletes rewrites references after nodes/groups were
// renamed or deleted: group proxies lists, dialer-proxy fields and rule
// targets follow renames; deleted names are stripped from group lists
// and dialer-proxy. Rules targeting a deleted name are left alone so
// validation reports them instead of silently dropping user rules.
func syncRenamesAndDeletes(root *yaml.Node, renames map[string]string, deleted map[string]bool) []string {
	var notes []string
	renamedRefs, cleanedRefs := 0, 0
	for _, group := range seqItemMaps(root, "proxy-groups") {
		if list := mapGet(group, "proxies"); list != nil && list.Kind == yaml.SequenceNode {
			content := list.Content[:0]
			for _, item := range list.Content {
				if item.Kind == yaml.ScalarNode {
					if renamed, ok := renames[item.Value]; ok {
						item.Value = renamed
						renamedRefs++
					} else if deleted[item.Value] {
						cleanedRefs++
						continue
					}
				}
				content = append(content, item)
			}
			list.Content = content
		}
	}
	for _, key := range []string{"proxies", "proxy-groups"} {
		for _, item := range seqItemMaps(root, key) {
			dialer := scalarString(item, "dialer-proxy")
			if dialer == "" {
				continue
			}
			if renamed, ok := renames[dialer]; ok {
				mapSet(item, "dialer-proxy", scalarNode(renamed))
				renamedRefs++
			} else if deleted[dialer] {
				mapDelete(item, "dialer-proxy")
				cleanedRefs++
			}
		}
	}
	rewriteRules := func(seq *yaml.Node) {
		if seq == nil || seq.Kind != yaml.SequenceNode {
			return
		}
		for _, item := range seq.Content {
			if item.Kind != yaml.ScalarNode {
				continue
			}
			if rewritten, changed := rewriteRuleTarget(item.Value, renames); changed {
				item.Value = rewritten
				renamedRefs++
			}
		}
	}
	rewriteRules(mapGet(root, "rules"))
	if subs := derefMapping(mapGet(root, "sub-rules")); subs != nil {
		for i := 0; i+1 < len(subs.Content); i += 2 {
			rewriteRules(subs.Content[i+1])
		}
	}
	if renamedRefs > 0 {
		notes = append(notes, fmt.Sprintf("已同步 %d 处改名引用（代理组/规则/dialer-proxy）", renamedRefs))
	}
	if cleanedRefs > 0 {
		notes = append(notes, fmt.Sprintf("已清除 %d 处指向已删节点/组的引用（代理组/dialer-proxy）", cleanedRefs))
	}
	return notes
}

// applyStructureDraft folds submitted sections into the parsed document.
// Renames are detected (or taken from the request) before merging so the
// renamed entry reuses its old YAML node, then references are synced.
func applyStructureDraft(root *yaml.Node, sections *orderedMap, explicitRenames map[string]string) ([]string, error) {
	oldSections := extractAllSections(root)
	renames := map[string]string{}
	deleted := map[string]bool{}
	for _, section := range []string{"proxies", "proxy-groups"} {
		submitted, present := sections.get(section)
		if !present {
			continue
		}
		oldItems, _ := oldSections.vals[section].([]any)
		newItems, _ := submitted.([]any)
		for old, renamed := range detectRenames(oldItems, newItems, explicitRenames) {
			renames[old] = renamed
		}
		newNames := namesOf(newItems)
		for _, item := range oldItems {
			name := itemNameValue(item)
			if name != "" && !newNames[name] {
				if _, isRename := renames[name]; !isRename {
					deleted[name] = true
				}
			}
		}
	}
	// 请求里显式给的改名、但对应分区没提交：直接改原文里的条目名。
	for old, renamed := range explicitRenames {
		if _, done := renames[old]; done || renamed == "" || renamed == old {
			continue
		}
		exists := false
		taken := false
		for _, section := range []string{"proxies", "proxy-groups"} {
			items, _ := oldSections.vals[section].([]any)
			names := namesOf(items)
			if names[old] {
				exists = true
			}
			if names[renamed] {
				taken = true
			}
		}
		if exists && !taken {
			renames[old] = renamed
			delete(deleted, old)
		}
	}
	// 先把原文条目名改掉，合并时按新名命中旧节点（注释不丢）。
	for _, key := range []string{"proxies", "proxy-groups"} {
		for _, item := range seqItemMaps(root, key) {
			if renamed, ok := renames[scalarString(item, "name")]; ok {
				if nameNode := mapGet(item, "name"); nameNode != nil {
					nameNode.Value = renamed
				}
			}
		}
	}
	for _, section := range structureSections {
		v, present := sections.get(section)
		if !present {
			continue
		}
		if err := applySectionValue(root, section, v); err != nil {
			return nil, err
		}
	}
	notes := syncRenamesAndDeletes(root, renames, deleted)
	for old, renamed := range renames {
		notes = append(notes, fmt.Sprintf("「%s」已改名为「%s」", old, renamed))
	}
	sort.Strings(notes)
	return notes, nil
}

// ---------------------------------------------------------------- semantic validation

var builtinTargets = map[string]bool{
	"DIRECT": true, "REJECT": true, "REJECT-DROP": true,
	"PASS": true, "COMPATIBLE": true, "GLOBAL": true,
}

// validateStructure returns every semantic problem in the document as a
// Chinese message. Callers diff before/after sets: only newly introduced
// problems block a save, pre-existing ones become warnings.
func validateStructure(root *yaml.Node) []string {
	sections := extractAllSections(root)
	var problems []string
	add := func(format string, args ...any) {
		problems = append(problems, fmt.Sprintf(format, args...))
	}

	proxyNames := map[string]bool{}
	groupNames := map[string]bool{}
	providerNames := map[string]bool{}
	ruleProviderNames := map[string]bool{}
	subRuleNames := map[string]bool{}
	if m, ok := toOrdered(sections.vals["proxy-providers"]); ok {
		for _, k := range m.keys {
			providerNames[k] = true
		}
	}
	if m, ok := toOrdered(sections.vals["rule-providers"]); ok {
		for _, k := range m.keys {
			ruleProviderNames[k] = true
		}
	}
	if m, ok := toOrdered(sections.vals["sub-rules"]); ok {
		for _, k := range m.keys {
			subRuleNames[k] = true
		}
	}

	// 端口：全局监听键 + listeners + dns listen 互斥，范围 0-65535（0=关）
	usedPorts := map[int64]string{}
	checkPort := func(owner string, v any, allowZero bool) {
		port, ok := intValue(v)
		if !ok {
			add("「%s」的端口不是数字：%v", owner, v)
			return
		}
		lo := int64(1)
		if allowZero {
			lo = 0
		}
		if port < lo || port > 65535 {
			add("「%s」的端口 %d 超出范围（%d-65535）", owner, port, lo)
			return
		}
		if port == 0 {
			return
		}
		if other, dup := usedPorts[port]; dup {
			add("端口冲突：「%s」与「%s」都使用 %d", owner, other, port)
			return
		}
		usedPorts[port] = owner
	}
	if global, ok := toOrdered(sections.vals["global"]); ok {
		for _, key := range []string{"port", "socks-port", "mixed-port", "redir-port", "tproxy-port"} {
			if v, present := global.get(key); present {
				checkPort(key, v, true)
			}
		}
	}
	if dns, ok := toOrdered(sections.vals["dns"]); ok {
		if listen, present := dns.get("listen"); present {
			if s := strValue(listen); s != "" {
				if idx := strings.LastIndex(s, ":"); idx >= 0 {
					checkPort("dns listen", s[idx+1:], false)
				}
			}
		}
	}

	if listeners, ok := sections.vals["listeners"].([]any); ok {
		seen := map[string]bool{}
		for i, item := range listeners {
			m, isMap := toOrdered(item)
			if !isMap {
				add("listeners 第 %d 条不是键值对象", i+1)
				continue
			}
			name := strValue(m.vals["name"])
			if name != "" {
				if seen[name] {
					add("入站监听重名：「%s」", name)
				}
				seen[name] = true
			}
			if v, present := m.get("port"); present {
				owner := "listeners"
				if name != "" {
					owner = "入站「" + name + "」"
				}
				checkPort(owner, v, false)
			}
		}
	} else if sections.vals["listeners"] != nil {
		add("「listeners」必须是列表")
	}

	proxies, proxiesOK := sections.vals["proxies"].([]any)
	if !proxiesOK && sections.vals["proxies"] != nil {
		add("「proxies」必须是列表")
	}
	for i, item := range proxies {
		m, isMap := toOrdered(item)
		if !isMap {
			add("proxies 第 %d 条不是键值对象", i+1)
			continue
		}
		name := strValue(m.vals["name"])
		if name == "" {
			add("proxies 第 %d 条没有 name", i+1)
			continue
		}
		if proxyNames[name] {
			add("节点重名：「%s」", name)
		}
		proxyNames[name] = true
		if v, present := m.get("port"); present {
			if port, ok := intValue(v); !ok || port < 1 || port > 65535 {
				add("节点「%s」的端口不合法：%v（1-65535）", name, v)
			}
		}
	}

	groups, groupsOK := sections.vals["proxy-groups"].([]any)
	if !groupsOK && sections.vals["proxy-groups"] != nil {
		add("「proxy-groups」必须是列表")
	}
	for i, item := range groups {
		m, isMap := toOrdered(item)
		if !isMap {
			add("proxy-groups 第 %d 条不是键值对象", i+1)
			continue
		}
		name := strValue(m.vals["name"])
		if name == "" {
			add("proxy-groups 第 %d 条没有 name", i+1)
			continue
		}
		if groupNames[name] {
			add("代理组重名：「%s」", name)
		}
		if proxyNames[name] {
			add("代理组与节点同名：「%s」（mihomo 里共用一个命名空间）", name)
		}
		groupNames[name] = true
	}

	knownTarget := func(name string) bool {
		return builtinTargets[name] || proxyNames[name] || groupNames[name]
	}
	for _, item := range groups {
		m, isMap := toOrdered(item)
		if !isMap {
			continue
		}
		name := strValue(m.vals["name"])
		if list, ok := m.vals["proxies"].([]any); ok {
			for _, ref := range list {
				if refName := strValue(ref); refName != "" && !knownTarget(refName) {
					add("代理组「%s」引用了不存在的节点/组：「%s」", name, refName)
				}
			}
		}
		if list, ok := m.vals["use"].([]any); ok {
			for _, ref := range list {
				if refName := strValue(ref); refName != "" && !providerNames[refName] {
					add("代理组「%s」use 了不存在的 proxy-provider：「%s」", name, refName)
				}
			}
		}
	}
	for _, section := range []string{"proxies", "proxy-groups"} {
		items, _ := sections.vals[section].([]any)
		for _, item := range items {
			m, isMap := toOrdered(item)
			if !isMap {
				continue
			}
			if dialer := strValue(m.vals["dialer-proxy"]); dialer != "" && !knownTarget(dialer) {
				add("「%s」的 dialer-proxy 指向不存在的节点/组：「%s」", strValue(m.vals["name"]), dialer)
			}
		}
	}

	validateRule := func(where, rule string) {
		fields := strings.Split(rule, ",")
		if len(fields) < 2 {
			add("%s规则格式不正确：「%s」", where, rule)
			return
		}
		kind := strings.ToUpper(strings.TrimSpace(fields[0]))
		if kind == "RULE-SET" {
			if len(fields) < 3 {
				add("%sRULE-SET 规则缺少目标：「%s」", where, rule)
				return
			}
			if provider := strings.TrimSpace(fields[1]); !ruleProviderNames[provider] {
				add("%s规则引用了不存在的 rule-provider：「%s」", where, provider)
			}
		}
		if kind == "SUB-RULE" {
			sub := strings.TrimSpace(fields[len(fields)-1])
			if !subRuleNames[sub] {
				add("%sSUB-RULE 引用了不存在的子规则集：「%s」", where, sub)
			}
			return
		}
		idx := ruleTargetIndex(fields)
		if idx < 0 || idx >= len(fields) {
			add("%s规则缺少目标：「%s」", where, rule)
			return
		}
		target := strings.TrimSpace(fields[idx])
		if target == "" {
			add("%s规则目标为空：「%s」", where, rule)
		} else if !knownTarget(target) {
			add("%s规则目标不存在：「%s」（规则：%s）", where, target, rule)
		}
	}
	if rules, ok := sections.vals["rules"].([]any); ok {
		for _, item := range rules {
			if rule, isStr := item.(string); isStr {
				validateRule("", rule)
			} else {
				add("rules 里有非字符串条目：%v", item)
			}
		}
	} else if sections.vals["rules"] != nil {
		add("「rules」必须是列表")
	}
	if subs, ok := toOrdered(sections.vals["sub-rules"]); ok {
		for _, k := range subs.keys {
			list, isList := subs.vals[k].([]any)
			if !isList {
				add("sub-rules「%s」必须是规则列表", k)
				continue
			}
			for _, item := range list {
				if rule, isStr := item.(string); isStr {
					validateRule("子规则「"+k+"」", rule)
				}
			}
		}
	}

	sort.Strings(problems)
	// 去重（同一问题多条规则触发时只报一次）
	out := problems[:0]
	for i, p := range problems {
		if i == 0 || p != problems[i-1] {
			out = append(out, p)
		}
	}
	return out
}

func introducedProblems(before, after []string) (introduced, preexisting []string) {
	beforeSet := map[string]bool{}
	for _, p := range before {
		beforeSet[p] = true
	}
	for _, p := range after {
		if beforeSet[p] {
			preexisting = append(preexisting, p)
		} else {
			introduced = append(introduced, p)
		}
	}
	return introduced, preexisting
}

// ---------------------------------------------------------------- local edit layer

type layerSection struct {
	Base    json.RawMessage `json:"base"`
	Desired json.RawMessage `json:"desired"`
}

func (ls *layerSection) baseValue() any {
	v, _ := parseOrderedJSONBytes(ls.Base)
	return v
}

func (ls *layerSection) desiredValue() any {
	v, _ := parseOrderedJSONBytes(ls.Desired)
	return v
}

type structureLayer struct {
	Sections  map[string]*layerSection `json:"sections,omitempty"`
	UpdatedAt string                   `json:"updated_at,omitempty"`
	Warning   string                   `json:"warning,omitempty"`
	WarningAt string                   `json:"warning_at,omitempty"`
}

func (s *appState) structureLayerPath(name string) string {
	return filepath.Join(s.profilesDir, name+".local.json")
}

func (s *appState) structureBakPath(name string) string {
	return filepath.Join(s.profilesDir, name+".yaml.bak")
}

func (s *appState) loadStructureLayer(name string) *structureLayer {
	layer := &structureLayer{Sections: map[string]*layerSection{}}
	raw, err := os.ReadFile(s.structureLayerPath(name))
	if err != nil {
		return layer
	}
	_ = json.Unmarshal(raw, layer)
	if layer.Sections == nil {
		layer.Sections = map[string]*layerSection{}
	}
	return layer
}

func (s *appState) saveStructureLayer(name string, layer *structureLayer) error {
	path := s.structureLayerPath(name)
	if len(layer.Sections) == 0 && layer.Warning == "" {
		if err := os.Remove(path); err != nil && !os.IsNotExist(err) {
			return err
		}
		return nil
	}
	layer.UpdatedAt = time.Now().Format(timeFmt)
	raw, err := json.MarshalIndent(layer, "", "  ")
	if err != nil {
		return err
	}
	return writeFileAtomicErr(path, raw)
}

func rawMessageOf(v any) json.RawMessage {
	raw, err := json.Marshal(v)
	if err != nil {
		return json.RawMessage("null")
	}
	return raw
}

func (layer *structureLayer) sectionNames() []string {
	names := make([]string, 0, len(layer.Sections))
	for _, section := range structureSections {
		if _, ok := layer.Sections[section]; ok {
			names = append(names, section)
		}
	}
	return names
}

// recordLayerAfterSave diffs old vs new sections and folds every changed
// section into the layer, keeping the original subscription base. Side
// effects of a save (rename sync touching rules, delete cleanup touching
// groups) are captured too because all ten sections are diffed.
func (s *appState) recordLayerAfterSave(name string, oldSections, newSections *orderedMap) error {
	layer := s.loadStructureLayer(name)
	changed := false
	for _, section := range structureSections {
		oldVal, _ := oldSections.get(section)
		newVal, _ := newSections.get(section)
		if deepEqualAny(oldVal, newVal) {
			continue
		}
		changed = true
		entry := layer.Sections[section]
		var base any
		if entry != nil {
			base = entry.baseValue()
		} else {
			base = oldVal
		}
		if deepEqualAny(base, newVal) {
			delete(layer.Sections, section)
		} else {
			layer.Sections[section] = &layerSection{Base: rawMessageOf(base), Desired: rawMessageOf(newVal)}
		}
	}
	if layer.Warning != "" {
		// 用户刚在表单里保存过，旧的重放失败提示不再成立。
		layer.Warning = ""
		layer.WarningAt = ""
		changed = true
		s.setStructureWarning(name, "")
	}
	if !changed {
		return nil
	}
	return s.saveStructureLayer(name, layer)
}

// syncLayerDesiredFromContent folds a raw-YAML edit into the layer:
// sections already tracked take the edited content as their new desired,
// so hand edits are not rolled back by the next replay. Sections never
// edited via the form stay untracked (raw edits there still follow the
// subscription on refresh, as before). Caller holds profileMu.
func (s *appState) syncLayerDesiredFromContent(name, content string) {
	layer := s.loadStructureLayer(name)
	if len(layer.Sections) == 0 {
		return
	}
	_, root, err := parseProfileDoc([]byte(content))
	if err != nil {
		return
	}
	sections := extractAllSections(root)
	for section, entry := range layer.Sections {
		current, _ := sections.get(section)
		if deepEqualAny(entry.baseValue(), current) {
			delete(layer.Sections, section)
		} else {
			entry.Desired = rawMessageOf(current)
		}
	}
	_ = s.saveStructureLayer(name, layer)
}

func (s *appState) setStructureWarning(name, warning string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	entry := s.meta[name]
	if entry == nil {
		if warning == "" {
			return
		}
		entry = map[string]any{}
		s.meta[name] = entry
	}
	if warning == "" {
		if _, ok := entry["structure_warning"]; !ok {
			return
		}
		delete(entry, "structure_warning")
	} else {
		entry["structure_warning"] = warning
	}
	s.saveMeta()
}

// ---------------------------------------------------------------- three-way merge
//
// base = 订阅原始版，desired = 本地版，incoming = 订阅新版。
// 本地改过的以本地为准，本地没碰的跟随新订阅；本地新增保留、本地
// 删除继续删；顺序本地改过则按本地相对顺序排，新订阅的新条目按
// 原相对位置插入。

func threeWayMerge(base, desired, incoming any) any {
	if deepEqualAny(desired, base) {
		return incoming
	}
	if deepEqualAny(incoming, base) {
		return desired
	}
	if deepEqualAny(desired, incoming) {
		return incoming
	}
	if desired == nil {
		return nil // 本地删掉整区，订阅怎么变都保持删除
	}
	if dm, ok := toOrdered(desired); ok {
		bm, _ := toOrdered(base)
		if bm == nil {
			bm = newOrderedMap()
		}
		im, _ := toOrdered(incoming)
		if im == nil {
			im = newOrderedMap()
		}
		result := newOrderedMap()
		for _, k := range im.keys {
			result.set(k, im.vals[k])
		}
		for _, k := range bm.keys {
			if _, kept := dm.get(k); !kept {
				result.delete(k) // 本地删掉的键
			}
		}
		for _, k := range dm.keys {
			dv := dm.vals[k]
			bv, inBase := bm.get(k)
			if !inBase {
				result.set(k, dv) // 本地新增的键
				continue
			}
			if deepEqualAny(dv, bv) {
				continue // 本地没碰，跟随新订阅
			}
			if iv, inIncoming := im.get(k); inIncoming {
				result.set(k, threeWayMerge(bv, dv, iv))
			} else {
				result.set(k, dv) // 订阅删了但本地改过：本地为准
			}
		}
		return result
	}
	if darr, ok := desired.([]any); ok {
		barr, _ := base.([]any)
		iarr, _ := incoming.([]any)
		return threeWayMergeSeq(barr, darr, iarr)
	}
	return desired
}

type seqEntry struct {
	id   string
	item any
}

func seqEntries(list []any) []seqEntry {
	counts := map[string]int{}
	out := make([]seqEntry, 0, len(list))
	for _, item := range list {
		var id string
		if name := itemNameValue(item); name != "" {
			id = "n:" + name
		} else if s, ok := item.(string); ok {
			id = "s:" + s
		} else {
			raw, _ := json.Marshal(normalizeAny(item))
			id = "j:" + string(raw)
		}
		counts[id]++
		out = append(out, seqEntry{id: fmt.Sprintf("%s#%d", id, counts[id]), item: item})
	}
	return out
}

func threeWayMergeSeq(base, desired, incoming []any) []any {
	baseE := seqEntries(base)
	desiredE := seqEntries(desired)
	incomingE := seqEntries(incoming)
	byID := func(entries []seqEntry) map[string]any {
		m := map[string]any{}
		for _, e := range entries {
			m[e.id] = e.item
		}
		return m
	}
	baseByID, desiredByID := byID(baseE), byID(desiredE)

	var result []seqEntry
	inResult := map[string]bool{}
	for _, e := range incomingE {
		baseItem, inBase := baseByID[e.id]
		desiredItem, inDesired := desiredByID[e.id]
		if inBase && !inDesired {
			continue // 本地删掉的条目
		}
		item := e.item
		if inDesired && (!inBase || !deepEqualAny(desiredItem, baseItem)) {
			item = threeWayMerge(baseItem, desiredItem, e.item)
		}
		result = append(result, seqEntry{id: e.id, item: item})
		inResult[e.id] = true
	}
	// 本地新增条目按它在本地版里的相对位置插入（规则顺序要紧）。
	lastPos := -1
	for _, e := range desiredE {
		if inResult[e.id] {
			for i, r := range result {
				if r.id == e.id {
					lastPos = i
					break
				}
			}
			continue
		}
		if _, inBase := baseByID[e.id]; inBase {
			continue // 本地保留但订阅删了：跟随订阅删除
		}
		pos := lastPos + 1
		result = append(result, seqEntry{})
		copy(result[pos+1:], result[pos:])
		result[pos] = e
		inResult[e.id] = true
		lastPos = pos
	}
	// 本地改过相对顺序：按本地顺序排，订阅新条目留在原邻居后面。
	commonOrder := func(entries []seqEntry) []string {
		var order []string
		for _, e := range entries {
			if _, inBase := baseByID[e.id]; inBase {
				if _, inDesired := desiredByID[e.id]; inDesired {
					order = append(order, e.id)
				}
			}
		}
		return order
	}
	if !reflect.DeepEqual(commonOrder(baseE), commonOrder(desiredE)) {
		desiredIdx := map[string]int{}
		for i, e := range desiredE {
			desiredIdx[e.id] = i
		}
		type ranked struct {
			entry seqEntry
			rank  float64
		}
		pairs := make([]ranked, len(result))
		last := -0.5
		for i, e := range result {
			if idx, ok := desiredIdx[e.id]; ok {
				pairs[i] = ranked{e, float64(idx)}
				last = float64(idx)
			} else {
				pairs[i] = ranked{e, last + 0.5}
			}
		}
		sort.SliceStable(pairs, func(a, b int) bool { return pairs[a].rank < pairs[b].rank })
		for i, p := range pairs {
			result[i] = p.entry
		}
	}
	out := make([]any, 0, len(result))
	for _, e := range result {
		out = append(out, e.item)
	}
	return out
}

// replayStructureLayer re-applies local edits onto freshly fetched
// subscription content (already host-stamped by the caller). On any
// failure the fresh content is returned untouched and the warning is
// recorded where the frontend can query it. Caller holds profileMu.
func (s *appState) replayStructureLayer(name, content string) (string, []string) {
	layer := s.loadStructureLayer(name)
	if len(layer.Sections) == 0 {
		return content, nil
	}
	fail := func(reason string) (string, []string) {
		warning := "本地修改重放失败，已保留订阅新原文：" + reason
		layer.Warning = warning
		layer.WarningAt = time.Now().Format(timeFmt)
		_ = s.saveStructureLayer(name, layer)
		s.setStructureWarning(name, warning)
		s.appendLog("warning", "[app] 订阅「"+name+"」"+warning)
		return content, []string{warning}
	}
	doc, root, err := parseProfileDoc([]byte(content))
	if err != nil {
		return fail(err.Error())
	}
	before := validateStructure(root)
	incomingSections := extractAllSections(root)
	mergedBySection := map[string]any{}
	var applied []string
	for _, section := range layer.sectionNames() {
		entry := layer.Sections[section]
		incomingVal, _ := incomingSections.get(section)
		merged := threeWayMerge(entry.baseValue(), entry.desiredValue(), incomingVal)
		mergedBySection[section] = merged
		if err := applySectionValue(root, section, merged); err != nil {
			return fail(err.Error())
		}
		if !deepEqualAny(merged, incomingVal) {
			applied = append(applied, section)
		}
	}
	out, err := encodeProfileDoc(doc)
	if err != nil {
		return fail(err.Error())
	}
	introduced, _ := introducedProblems(before, validateStructure(root))
	if len(introduced) > 0 {
		return fail(strings.Join(introduced, "；"))
	}
	// 重放成功：base 推进到这版订阅原文，desired 推进到合并结果，
	// 两者相同的区退出修改层（本地改动已被订阅吸收或不再需要）。
	for section, merged := range mergedBySection {
		incomingVal, _ := incomingSections.get(section)
		if deepEqualAny(incomingVal, merged) {
			delete(layer.Sections, section)
		} else {
			layer.Sections[section] = &layerSection{Base: rawMessageOf(incomingVal), Desired: rawMessageOf(merged)}
		}
	}
	layer.Warning = ""
	layer.WarningAt = ""
	_ = s.saveStructureLayer(name, layer)
	s.setStructureWarning(name, "")
	if len(applied) == 0 {
		return string(out), nil
	}
	note := "已重放本地修改（分区：" + strings.Join(applied, "、") + "）"
	s.appendLog("info", "[app] 订阅「"+name+"」更新后"+note)
	return string(out), []string{note}
}

// ---------------------------------------------------------------- handlers

func writeFileAtomicErr(path string, raw []byte) error {
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, raw, 0o600); err != nil {
		return err
	}
	if err := os.Rename(tmp, path); err != nil {
		_ = os.Remove(tmp)
		return err
	}
	return nil
}

// recomposeIfActive mirrors the raw-PUT chain: when the edited profile is
// the active one, compose + write active.yaml + restart, and hand the
// compose warnings back to the caller instead of only logging them.
func (s *appState) recomposeIfActive(name string, content []byte) (bool, []string) {
	if s.activeName() != name {
		return false, nil
	}
	merged, warnings := composeConfig(name, content)
	for _, wmsg := range warnings {
		s.appendLog("warning", wmsg)
	}
	if err := writeFileAtomicErr(s.activePath, merged); err != nil {
		return false, append(warnings, "写入生效配置失败: "+err.Error())
	}
	return s.triggerRestart(), warnings
}

func (s *appState) localEditsPayload(name string) map[string]any {
	layer := s.loadStructureLayer(name)
	_, bakErr := os.Stat(s.structureBakPath(name))
	return map[string]any{
		"present":        len(layer.Sections) > 0,
		"sections":       layer.sectionNames(),
		"updated_at":     layer.UpdatedAt,
		"warning":        layer.Warning,
		"warning_at":     layer.WarningAt,
		"undo_available": bakErr == nil,
	}
}

// ---------------------------------------------------------------- effective
//
// 表单十区只读订阅原文；用户节点常由全局覆写（full 完整配置 / yaml
// patch / js）与 profile resources 在 composeConfig 时注入，原文里看不
// 见，用户会以为没订阅。effective 把 compose 后的生效视图一并下发：
// 十区计数、覆写信息、注入差集（生效有、原文无，按 name 差集，只回
// name/type，不回 url/password/uuid 等敏感字段）与内核运行时组/节点
// （只读代理组缓存，不主动打内核）。

type effEntry struct {
	name string
	typ  string
	item *orderedMap
}

// sectionEntries lists the named entries of one section: list sections
// (proxies/proxy-groups/listeners) by item name, map sections
// (proxy-providers/rule-providers) by key. Unnamed items cannot take part
// in a name diff and are skipped.
func sectionEntries(sections *orderedMap, section string) []effEntry {
	v, _ := sections.get(section)
	var out []effEntry
	switch t := v.(type) {
	case []any:
		for _, it := range t {
			om, ok := toOrdered(it)
			if !ok {
				continue
			}
			name := strValue(om.vals["name"])
			if name == "" {
				continue
			}
			out = append(out, effEntry{name: name, typ: strValue(om.vals["type"]), item: om})
		}
	case *orderedMap:
		for _, k := range t.keys {
			om, _ := toOrdered(t.vals[k])
			typ := ""
			if om != nil {
				typ = strValue(om.vals["type"])
			}
			out = append(out, effEntry{name: k, typ: typ, item: om})
		}
	}
	return out
}

// injectedEntries returns effective entries whose name is absent from the
// raw profile, in effective order, de-duplicated by name.
func injectedEntries(raw, eff []effEntry) []effEntry {
	have := map[string]bool{}
	for _, e := range raw {
		have[e.name] = true
	}
	out := []effEntry{}
	seen := map[string]bool{}
	for _, e := range eff {
		if have[e.name] || seen[e.name] {
			continue
		}
		seen[e.name] = true
		out = append(out, e)
	}
	return out
}

func nameTypePayload(entries []effEntry) []any {
	out := make([]any, 0, len(entries))
	for _, e := range entries {
		out = append(out, map[string]any{"name": e.name, "type": e.typ})
	}
	return out
}

func listLen(v any) int {
	if arr, ok := v.([]any); ok {
		return len(arr)
	}
	return 0
}

func boolValue(v any) bool {
	if b, ok := v.(bool); ok {
		return b
	}
	s, _ := v.(string)
	return strings.EqualFold(s, "true")
}

func injectedPayload(rawSections, effSections *orderedMap, rawCounts, effCounts map[string]int) map[string]any {
	diff := func(section string) []effEntry {
		return injectedEntries(sectionEntries(rawSections, section), sectionEntries(effSections, section))
	}
	groups := []any{}
	for _, e := range diff("proxy-groups") {
		members, includeAll := 0, false
		if e.item != nil {
			members = listLen(e.item.vals["proxies"]) + listLen(e.item.vals["use"])
			includeAll = boolValue(e.item.vals["include-all"]) ||
				boolValue(e.item.vals["include-all-proxies"]) ||
				boolValue(e.item.vals["include-all-providers"])
		}
		groups = append(groups, map[string]any{
			"name": e.name, "type": e.typ, "members": members, "include_all": includeAll,
		})
	}
	return map[string]any{
		"proxies":         nameTypePayload(diff("proxies")),
		"proxy-providers": nameTypePayload(diff("proxy-providers")),
		"proxy-groups":    groups,
		"rule-providers":  nameTypePayload(diff("rule-providers")),
		"listeners":       nameTypePayload(diff("listeners")),
		"rules":           map[string]any{"raw": rawCounts["rules"], "effective": effCounts["rules"]},
	}
}

// runtimePayload reads the proxy-group cache only (never queries the
// core): present only for the active profile with a non-empty cache.
// nodes is the union of every group's members minus the group names
// themselves (provider-expanded nodes show up here), capped at 300.
func (s *appState) runtimePayload(name string) map[string]any {
	out := map[string]any{
		"present": false, "node_count": 0, "nodes": []string{}, "groups": []any{},
	}
	if s.activeName() != name {
		return out
	}
	cache := s.pgSnap().cache
	if len(cache) == 0 {
		return out
	}
	var payload struct {
		Groups []proxyGroupItem `json:"groups"`
	}
	if err := json.Unmarshal(cache, &payload); err != nil {
		return out
	}
	groupNames := map[string]bool{}
	for _, g := range payload.Groups {
		groupNames[g.Name] = true
	}
	seen := map[string]bool{}
	nodes := []string{}
	for _, g := range payload.Groups {
		for _, n := range g.All {
			if groupNames[n] || seen[n] {
				continue
			}
			seen[n] = true
			nodes = append(nodes, n)
		}
	}
	groups := make([]any, 0, len(payload.Groups))
	for _, g := range payload.Groups {
		groups = append(groups, map[string]any{
			"name": g.Name, "type": g.Type, "members": len(g.All),
		})
	}
	capped := nodes
	if len(capped) > 300 {
		capped = capped[:300]
	}
	out["present"] = true
	out["node_count"] = len(nodes)
	out["nodes"] = capped
	out["groups"] = groups
	return out
}

func (s *appState) effectivePayload(name string, raw []byte, rawSections *orderedMap) map[string]any {
	rawCounts := sectionCounts(rawSections)
	composed, warnings := composeConfig(name, raw)
	if warnings == nil {
		warnings = []string{}
	}
	effSections, effCounts := rawSections, rawCounts
	if _, root, err := parseProfileDoc(composed); err != nil {
		warnings = append(warnings, "生效配置解析失败，计数与注入项按订阅原文显示："+err.Error())
	} else {
		effSections = extractAllSections(root)
		effCounts = sectionCounts(effSections)
	}
	override := map[string]any{"present": false, "enabled": false, "kind": "", "name": ""}
	if ov := loadGlobalOverride(); ov != nil {
		override = map[string]any{
			"present": true, "enabled": ov.Enabled, "kind": ov.Kind, "name": ov.Name,
		}
	}
	return map[string]any{
		"counts":            effCounts,
		"override":          override,
		"resources_present": !loadProfileResources(name).isEmpty() || len(loadGlobalRules()) > 0,
		"warnings":          warnings,
		"injected":          injectedPayload(rawSections, effSections, rawCounts, effCounts),
		"runtime":           s.runtimePayload(name),
	}
}

func (s *appState) handleStructureGet(w http.ResponseWriter, rawName string) {
	name, path, err := s.profilePath(rawName)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		writeErr(w, 404, "配置不存在")
		return
	}
	_, root, err := parseProfileDoc(raw)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	sections := extractAllSections(root)
	writeJSON(w, 200, map[string]any{
		"name":          name,
		"active":        s.activeName() == name,
		"section_order": structureSections,
		"counts":        sectionCounts(sections),
		"sections":      sections,
		"notes": map[string]string{
			"proxies": "计数与条目仅顶层 proxies，不含 proxy-providers 展开的节点",
			"global":  "仅顶层标量键；tun/profile/hosts 等非标量顶层键不在此区，保存时不会被改动",
		},
		"local_edits": s.localEditsPayload(name),
		"effective":   s.effectivePayload(name, raw, sections),
	})
}

func (s *appState) handleStructurePut(w http.ResponseWriter, r *http.Request, rawName string) {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	oldRaw, err := os.ReadFile(path)
	if err != nil {
		writeErr(w, 404, "配置不存在")
		return
	}
	bodyVal, err := decodeOrderedJSON(r.Body, 16<<20)
	if err != nil {
		writeErr(w, 400, "请求格式错误: "+err.Error())
		return
	}
	body, ok := toOrdered(bodyVal)
	if !ok {
		writeErr(w, 400, "请求必须是 JSON 对象")
		return
	}
	sections := newOrderedMap()
	if rawSections, present := body.get("sections"); present {
		parsed, isMap := toOrdered(rawSections)
		if !isMap {
			writeErr(w, 400, "「sections」必须是键值对象")
			return
		}
		sections = parsed
	} else {
		// 也接受直接把分区放在顶层：{"dns": {...}, "rules": [...]}
		for _, k := range body.keys {
			if k != "renames" {
				sections.set(k, body.vals[k])
			}
		}
	}
	renames := map[string]string{}
	if rawRenames, present := body.get("renames"); present {
		parsed, isMap := toOrdered(rawRenames)
		if !isMap {
			writeErr(w, 400, "「renames」必须是 {旧名: 新名} 对象")
			return
		}
		for _, k := range parsed.keys {
			renames[k] = strValue(parsed.vals[k])
		}
	}
	if len(sections.keys) == 0 && len(renames) == 0 {
		writeErr(w, 400, "没有要保存的分区")
		return
	}
	for _, section := range sections.keys {
		if !isStructureSection(section) {
			writeErr(w, 400, "未知分区「"+section+"」，可选："+strings.Join(structureSections, "、"))
			return
		}
		if err := checkSectionType(section, sections.vals[section]); err != nil {
			writeErr(w, 400, err.Error())
			return
		}
	}
	doc, root, err := parseProfileDoc(oldRaw)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	oldSections := extractAllSections(root)
	before := validateStructure(root)
	notes, err := applyStructureDraft(root, sections, renames)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	introduced, preexisting := introducedProblems(before, validateStructure(root))
	if len(introduced) > 0 {
		writeJSON(w, 400, map[string]any{
			"detail": "校验失败，未保存：" + strings.Join(introduced, "；"),
			"errors": introduced,
		})
		return
	}
	out, err := encodeProfileDoc(doc)
	if err != nil {
		writeErr(w, 500, "序列化配置失败: "+err.Error())
		return
	}
	if err := validateYAML(string(out)); err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	if err := writeFileAtomicErr(s.structureBakPath(name), oldRaw); err != nil {
		writeErr(w, 500, "备份原文失败，未保存: "+err.Error())
		return
	}
	if err := writeFileAtomicErr(path, out); err != nil {
		writeErr(w, 500, "写入配置失败: "+err.Error())
		return
	}
	newSections := extractAllSections(root)
	warnings := append([]string{}, notes...)
	for _, p := range preexisting {
		warnings = append(warnings, "原文已有问题（未拦截本次保存）："+p)
	}
	if err := s.recordLayerAfterSave(name, oldSections, newSections); err != nil {
		warnings = append(warnings, "本地修改层记录失败，下次更新订阅可能覆盖本次修改: "+err.Error())
	}
	restarted, composeWarnings := s.recomposeIfActive(name, out)
	warnings = append(warnings, composeWarnings...)
	writeJSON(w, 200, map[string]any{
		"ok":          true,
		"name":        name,
		"active":      s.activeName() == name,
		"restarted":   restarted,
		"warnings":    warnings,
		"counts":      sectionCounts(newSections),
		"local_edits": s.localEditsPayload(name),
	})
}

func (s *appState) handleStructureUndo(w http.ResponseWriter, rawName string) {
	s.profileMu.Lock()
	defer s.profileMu.Unlock()
	name, path, err := s.profilePath(rawName)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	bak, err := os.ReadFile(s.structureBakPath(name))
	if err != nil {
		writeErr(w, 400, "没有可撤销的修改")
		return
	}
	if _, err := os.Stat(path); err != nil {
		writeErr(w, 404, "配置不存在")
		return
	}
	if err := validateYAML(string(bak)); err != nil {
		writeErr(w, 400, "备份已损坏，未撤销: "+err.Error())
		return
	}
	if err := writeFileAtomicErr(path, bak); err != nil {
		writeErr(w, 500, "写入配置失败: "+err.Error())
		return
	}
	_ = os.Remove(s.structureBakPath(name))
	// 修改层 desired 回退到撤销后的样子，与 base 相同则退出修改层。
	if _, root, err := parseProfileDoc(bak); err == nil {
		restored := extractAllSections(root)
		layer := s.loadStructureLayer(name)
		for section, entry := range layer.Sections {
			restoredVal, _ := restored.get(section)
			if deepEqualAny(entry.baseValue(), restoredVal) {
				delete(layer.Sections, section)
			} else {
				entry.Desired = rawMessageOf(restoredVal)
			}
		}
		_ = s.saveStructureLayer(name, layer)
	}
	restarted, warnings := s.recomposeIfActive(name, bak)
	if warnings == nil {
		warnings = []string{}
	}
	writeJSON(w, 200, map[string]any{
		"ok":          true,
		"name":        name,
		"active":      s.activeName() == name,
		"restarted":   restarted,
		"warnings":    warnings,
		"local_edits": s.localEditsPayload(name),
	})
}
