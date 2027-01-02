package mobilebox

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"sync"
	"time"

	"github.com/dop251/goja"
	"gopkg.in/yaml.v3"
)

// ---------------------------------------------------------------- models

type AddedRule struct {
	Type      string `json:"type"`
	Value     string `json:"value"`
	Target    string `json:"target"`
	NoResolve bool   `json:"no_resolve"`
	Position  string `json:"position"` // prepend | append
}

type ScriptItem struct {
	Name    string `json:"name"`
	Enabled bool   `json:"enabled"`
	Kind    string `json:"kind,omitempty"` // js | yaml | full（完整配置）
	Content string `json:"content"`
	URL     string `json:"url,omitempty"`
}

type RuleProviderItem struct {
	Name     string   `json:"name"`
	Type     string   `json:"type"`     // http | file | inline
	Behavior string   `json:"behavior"` // classical | domain | ipcidr
	Format   string   `json:"format"`   // yaml | text | mrs
	URL      string   `json:"url"`
	Path     string   `json:"path"`
	Interval int      `json:"interval"`
	Payload  []string `json:"payload"`
}

type FilterItem struct {
	Label string `json:"label"`
	Regex string `json:"regex"`
}

type IconItem struct {
	Name string `json:"name"`
	URL  string `json:"url"`
}

type IconSet struct {
	Name  string     `json:"name"`
	URL   string     `json:"url"`
	Icons []IconItem `json:"icons"`
}

type ProfileResources struct {
	AddedRules          []AddedRule        `json:"added_rules"`
	Scripts             []ScriptItem       `json:"scripts"`
	Proxies             string             `json:"proxies"`
	ProxyGroups         string             `json:"proxy_groups"`
	RuleProviders       []RuleProviderItem `json:"rule_providers"`
	Filters             []FilterItem       `json:"filters"`
	IconSets            []IconSet          `json:"icon_sets"`
	DisabledGlobalRules []int              `json:"disabled_global_rules"`
}

func (r ProfileResources) isEmpty() bool {
	return len(r.AddedRules) == 0 && len(r.Scripts) == 0 &&
		strings.TrimSpace(r.Proxies) == "" && strings.TrimSpace(r.ProxyGroups) == "" &&
		len(r.RuleProviders) == 0 && len(r.Filters) == 0 && len(r.IconSets) == 0 &&
		len(r.DisabledGlobalRules) == 0
}

// normalized makes sure every list encodes as [] instead of null.
func (r ProfileResources) normalized() ProfileResources {
	out := r
	if out.AddedRules == nil {
		out.AddedRules = []AddedRule{}
	}
	if out.Scripts == nil {
		out.Scripts = []ScriptItem{}
	}
	if out.RuleProviders == nil {
		out.RuleProviders = []RuleProviderItem{}
	}
	if out.Filters == nil {
		out.Filters = []FilterItem{}
	}
	if out.IconSets == nil {
		out.IconSets = []IconSet{}
	}
	if out.DisabledGlobalRules == nil {
		out.DisabledGlobalRules = []int{}
	}
	for i := range out.IconSets {
		if out.IconSets[i].Icons == nil {
			out.IconSets[i].Icons = []IconItem{}
		}
	}
	return out
}

// GlobalOverride is a config override applied to every profile, including
// freshly updated subscriptions, on core start and on subscription refresh.
type GlobalOverride struct {
	Name    string `json:"name"`
	Enabled bool   `json:"enabled"`
	Kind    string `json:"kind"` // js | yaml | full（完整配置，直接启动）
	Content string `json:"content"`
	Source  string `json:"source,omitempty"`
}

type resourcesFile struct {
	Version        int                         `json:"version"`
	Profiles       map[string]ProfileResources `json:"profiles"`
	GlobalRules    []AddedRule                 `json:"global_rules,omitempty"`
	GlobalOverride *GlobalOverride             `json:"global_override,omitempty"`
}

// ---------------------------------------------------------------- persistence

const resourcesVersion = 2

var (
	resMu   sync.Mutex
	resPath string
	resData = resourcesFile{Version: resourcesVersion, Profiles: map[string]ProfileResources{}}
)

func initResources(configDir string) {
	resMu.Lock()
	defer resMu.Unlock()
	resPath = filepath.Join(configDir, "resources.json")
	resData = resourcesFile{Version: resourcesVersion, Profiles: map[string]ProfileResources{}}
	raw, err := os.ReadFile(resPath)
	if err != nil {
		return
	}
	var loaded resourcesFile
	if json.Unmarshal(raw, &loaded) != nil {
		return
	}
	if loaded.Profiles == nil {
		loaded.Profiles = map[string]ProfileResources{}
	}
	if loaded.Version == 0 {
		loaded.Version = 1
	}
	resData = loaded
	// 内置配置（免流/不免流）已删除：还选着它的直接清掉，当前订阅/
	// 自己上传的配置原文生效，不再被内置完整配置盖住。识别按内容
	// 头（旧内置 JS 的版本标记）而不是名字——用户自己写的覆写哪怕
	// 恰好同名也绝不能清（TestLegacyOverrideMigration 明确保护）。
	if ov := resData.GlobalOverride; ov != nil && isLegacyBuiltinOverride(ov) {
		resData.GlobalOverride = nil
		// 版本一并提到当前值，写盘固化清理结果，后续启动不再重复处理。
		resData.Version = resourcesVersion
		if raw, err := json.MarshalIndent(resData, "", "  "); err == nil {
			_ = os.WriteFile(resPath, raw, 0o600)
		}
	}
}

// legacyBuiltinOverrideMark 旧内置覆写脚本（2026-12-25 全量版）的内容头。
// 内置免流/不免流配置已删除，脚本引用的内置节点/组不复存在，残留
// 选择按内容识别后清理；用户自定义内容不匹配标记，一律保留。
const legacyBuiltinOverrideMark = "2026-12-25 全量版"

func isLegacyBuiltinOverride(ov *GlobalOverride) bool {
	return ov != nil && strings.Contains(ov.Content, legacyBuiltinOverrideMark)
}

func loadGlobalRules() []AddedRule {
	resMu.Lock()
	defer resMu.Unlock()
	out := make([]AddedRule, 0, len(resData.GlobalRules))
	out = append(out, resData.GlobalRules...)
	return out
}

func saveGlobalRules(rules []AddedRule) error {
	resMu.Lock()
	defer resMu.Unlock()
	if resPath == "" {
		return errors.New("资源存储尚未初始化")
	}
	resData.GlobalRules = rules
	raw, err := json.MarshalIndent(resData, "", "  ")
	if err != nil {
		return err
	}
	return os.WriteFile(resPath, raw, 0o600)
}

func loadGlobalOverride() *GlobalOverride {
	resMu.Lock()
	defer resMu.Unlock()
	if resData.GlobalOverride == nil {
		return nil
	}
	cp := *resData.GlobalOverride
	return &cp
}

func saveGlobalOverride(ov *GlobalOverride) error {
	resMu.Lock()
	defer resMu.Unlock()
	if resPath == "" {
		return errors.New("资源存储尚未初始化")
	}
	if ov != nil {
		cp := *ov
		resData.GlobalOverride = &cp
	} else {
		resData.GlobalOverride = nil
	}
	raw, err := json.MarshalIndent(resData, "", "  ")
	if err != nil {
		return err
	}
	return os.WriteFile(resPath, raw, 0o600)
}

// availableOverrideScripts collects all saved override scripts across profiles,
// so the override sheet can pick any of them as a global override.
func availableOverrideScripts() []ScriptItem {
	resMu.Lock()
	defer resMu.Unlock()
	out := []ScriptItem{}
	seen := map[string]bool{}
	for _, pr := range resData.Profiles {
		for _, sc := range pr.Scripts {
			key := sc.Name + "\x00" + sc.Content
			if seen[key] {
				continue
			}
			seen[key] = true
			out = append(out, sc)
		}
	}
	return out
}

func loadProfileResources(name string) ProfileResources {
	resMu.Lock()
	defer resMu.Unlock()
	return resData.Profiles[name]
}

func saveProfileResources(name string, res ProfileResources) error {
	resMu.Lock()
	defer resMu.Unlock()
	if resPath == "" {
		return errors.New("资源存储尚未初始化")
	}
	if resData.Profiles == nil {
		resData.Profiles = map[string]ProfileResources{}
	}
	if res.isEmpty() {
		delete(resData.Profiles, name)
	} else {
		resData.Profiles[name] = res
	}
	raw, err := json.MarshalIndent(resData, "", "  ")
	if err != nil {
		return err
	}
	return os.WriteFile(resPath, raw, 0o600)
}

func renameProfileResources(oldName, newName string) {
	if oldName == "" || newName == "" || oldName == newName {
		return
	}
	resMu.Lock()
	defer resMu.Unlock()
	res, ok := resData.Profiles[oldName]
	if !ok {
		return
	}
	delete(resData.Profiles, oldName)
	resData.Profiles[newName] = res
	if resPath == "" {
		return
	}
	if raw, err := json.MarshalIndent(resData, "", "  "); err == nil {
		_ = os.WriteFile(resPath, raw, 0o600)
	}
}

func forgetProfileResources(name string) {
	resMu.Lock()
	defer resMu.Unlock()
	if _, ok := resData.Profiles[name]; !ok {
		return
	}
	delete(resData.Profiles, name)
	if resPath == "" {
		return
	}
	if raw, err := json.MarshalIndent(resData, "", "  "); err == nil {
		_ = os.WriteFile(resPath, raw, 0o600)
	}
}

// ---------------------------------------------------------------- validation

func normalizeResources(in ProfileResources) ProfileResources {
	out := ProfileResources{
		Proxies:     strings.TrimSpace(in.Proxies),
		ProxyGroups: strings.TrimSpace(in.ProxyGroups),
	}
	if len(in.AddedRules) > 0 {
		out.AddedRules = normalizeAddedRules(in.AddedRules)
	}
	if len(in.DisabledGlobalRules) > 0 {
		out.DisabledGlobalRules = append(out.DisabledGlobalRules, in.DisabledGlobalRules...)
	}
	for _, sc := range in.Scripts {
		sc.Name = strings.TrimSpace(sc.Name)
		out.Scripts = append(out.Scripts, sc)
	}
	for _, rp := range in.RuleProviders {
		rp.Name = strings.TrimSpace(rp.Name)
		rp.Type = strings.ToLower(strings.TrimSpace(rp.Type))
		rp.Behavior = strings.ToLower(strings.TrimSpace(rp.Behavior))
		rp.Format = strings.ToLower(strings.TrimSpace(rp.Format))
		rp.URL = strings.TrimSpace(rp.URL)
		rp.Path = strings.TrimSpace(rp.Path)
		if rp.Type == "" {
			rp.Type = "http"
		}
		if rp.Behavior == "" {
			rp.Behavior = "classical"
		}
		if rp.Format == "" {
			rp.Format = "yaml"
		}
		out.RuleProviders = append(out.RuleProviders, rp)
	}
	for _, f := range in.Filters {
		f.Label = strings.TrimSpace(f.Label)
		f.Regex = strings.TrimSpace(f.Regex)
		out.Filters = append(out.Filters, f)
	}
	for _, is := range in.IconSets {
		is.Name = strings.TrimSpace(is.Name)
		is.URL = strings.TrimSpace(is.URL)
		icons := make([]IconItem, 0, len(is.Icons))
		for _, ic := range is.Icons {
			ic.Name = strings.TrimSpace(ic.Name)
			ic.URL = strings.TrimSpace(ic.URL)
			icons = append(icons, ic)
		}
		is.Icons = icons
		out.IconSets = append(out.IconSets, is)
	}
	return out.normalized()
}

func normalizeAddedRules(in []AddedRule) []AddedRule {
	out := make([]AddedRule, 0, len(in))
	for _, r := range in {
		r.Type = strings.ToUpper(strings.TrimSpace(r.Type))
		r.Value = strings.TrimSpace(r.Value)
		r.Target = strings.TrimSpace(r.Target)
		if r.Position == "" {
			r.Position = "prepend"
		}
		r.Position = strings.ToLower(strings.TrimSpace(r.Position))
		out = append(out, r)
	}
	return out
}

// validateAddedRules checks rule items. The value may contain commas so that
// logic rules such as AND,((NETWORK,UDP),(DST-PORT,443)),REJECT are allowed.
func validateAddedRules(rules []AddedRule, label string) error {
	for i, r := range rules {
		if r.Type == "" || r.Value == "" || r.Target == "" {
			return fmt.Errorf("第 %d 条%s缺少类型、内容或目标", i+1, label)
		}
		if r.Position != "prepend" && r.Position != "append" {
			return fmt.Errorf("第 %d 条%s的位置只能是前置或后置", i+1, label)
		}
		if strings.ContainsAny(r.Type+r.Target, ",\n") {
			return fmt.Errorf("第 %d 条%s的类型和目标不能包含逗号或换行", i+1, label)
		}
		if strings.ContainsAny(r.Value, "\n") {
			return fmt.Errorf("第 %d 条%s的内容不能包含换行", i+1, label)
		}
	}
	return nil
}

func validateResources(res ProfileResources) error {
	if err := validateAddedRules(res.AddedRules, "附加规则"); err != nil {
		return err
	}
	if res.Proxies != "" {
		if _, err := parseYAMLItems("proxies", res.Proxies); err != nil {
			return fmt.Errorf("自定义代理: %v", err)
		}
	}
	if res.ProxyGroups != "" {
		if _, err := parseYAMLItems("proxy-groups", res.ProxyGroups); err != nil {
			return fmt.Errorf("自定义代理组: %v", err)
		}
	}
	seen := map[string]bool{}
	for i, rp := range res.RuleProviders {
		if rp.Name == "" {
			return fmt.Errorf("第 %d 个规则集缺少名称", i+1)
		}
		if strings.ContainsAny(rp.Name, ",\n") {
			return fmt.Errorf("规则集名称「%s」不能包含逗号或换行", rp.Name)
		}
		if seen[rp.Name] {
			return fmt.Errorf("规则集名称「%s」重复", rp.Name)
		}
		seen[rp.Name] = true
		switch rp.Type {
		case "http":
			if rp.URL == "" {
				return fmt.Errorf("规则集「%s」缺少 URL", rp.Name)
			}
		case "file":
			if rp.Path == "" {
				return fmt.Errorf("规则集「%s」缺少文件路径", rp.Name)
			}
		case "inline":
			if len(rp.Payload) == 0 {
				return fmt.Errorf("规则集「%s」缺少内联内容", rp.Name)
			}
		default:
			return fmt.Errorf("规则集「%s」的类型只支持 http / file / inline", rp.Name)
		}
		switch rp.Behavior {
		case "classical", "domain", "ipcidr":
		default:
			return fmt.Errorf("规则集「%s」的 behavior 只支持 classical / domain / ipcidr", rp.Name)
		}
		switch rp.Format {
		case "yaml", "text", "mrs":
		default:
			return fmt.Errorf("规则集「%s」的格式只支持 yaml / text / mrs", rp.Name)
		}
	}
	for i, f := range res.Filters {
		if f.Label == "" || f.Regex == "" {
			return fmt.Errorf("第 %d 个筛选项缺少名称或正则表达式", i+1)
		}
	}
	for i, is := range res.IconSets {
		if is.Name == "" {
			return fmt.Errorf("第 %d 个图标集缺少名称", i+1)
		}
		if len(is.Icons) == 0 {
			return fmt.Errorf("图标集「%s」没有可用图标", is.Name)
		}
		for j, ic := range is.Icons {
			if ic.Name == "" || ic.URL == "" {
				return fmt.Errorf("图标集「%s」第 %d 个图标缺少名称或地址", is.Name, j+1)
			}
		}
	}
	for i, sc := range res.Scripts {
		if sc.Name == "" {
			return fmt.Errorf("第 %d 个脚本缺少名称", i+1)
		}
		if strings.TrimSpace(sc.Content) == "" {
			return fmt.Errorf("脚本「%s」内容为空", sc.Name)
		}
		if err := checkScript(sc.Content); err != nil {
			return fmt.Errorf("脚本「%s」: %v", sc.Name, err)
		}
	}
	return nil
}

// ---------------------------------------------------------------- yaml merge

// parseYAMLItems parses either a bare YAML list or a mapping that carries the
// items under key (for example `proxies:`).
func parseYAMLItems(key, text string) ([]any, error) {
	var doc any
	if err := yaml.Unmarshal([]byte(text), &doc); err != nil {
		return nil, fmt.Errorf("YAML 解析失败: %v", err)
	}
	switch v := doc.(type) {
	case nil:
		return nil, nil
	case []any:
		return validateNamedItems(v)
	case map[string]any:
		raw, ok := v[key]
		if !ok {
			return nil, fmt.Errorf("需要直接写列表，或以 %s: 开头", key)
		}
		list, ok := raw.([]any)
		if !ok {
			return nil, fmt.Errorf("%s 必须是列表", key)
		}
		return validateNamedItems(list)
	default:
		return nil, errors.New("需要是列表形式")
	}
}

func validateNamedItems(items []any) ([]any, error) {
	out := make([]any, 0, len(items))
	for i, item := range items {
		m, ok := item.(map[string]any)
		if !ok {
			return nil, fmt.Errorf("第 %d 项必须是键值映射", i+1)
		}
		name, ok := m["name"].(string)
		if !ok || strings.TrimSpace(name) == "" {
			return nil, fmt.Errorf("第 %d 项缺少 name", i+1)
		}
		out = append(out, m)
	}
	return out, nil
}

func itemName(v any) string {
	m, ok := v.(map[string]any)
	if !ok {
		return ""
	}
	name, _ := m["name"].(string)
	return name
}

func mergeNamedItems(existing any, items []any) []any {
	var merged []any
	if list, ok := existing.([]any); ok {
		merged = append(merged, list...)
	}
	for _, item := range items {
		name := itemName(item)
		replaced := false
		for i := range merged {
			if itemName(merged[i]) == name {
				merged[i] = item
				replaced = true
				break
			}
		}
		if !replaced {
			merged = append(merged, item)
		}
	}
	return merged
}

func ruleSupportsNoResolve(ruleType string) bool {
	switch ruleType {
	case "IP-CIDR", "IP-CIDR6", "IP-ASN", "GEOIP", "RULE-SET":
		return true
	}
	return false
}

func defaultRuleProviderPath(name, format string) string {
	ext := "yaml"
	switch format {
	case "mrs":
		ext = "mrs"
	case "text":
		ext = "txt"
	}
	return "./ruleset/" + name + "." + ext
}

// composeConfig merges the profile resources on top of the raw profile YAML.
// It returns the merged YAML and human readable warnings for scripts that
// failed to run.
func enabledGlobalRules(disabled []int) []AddedRule {
	return enabledGlobalRulesFrom(loadGlobalRules(), disabled)
}

func enabledGlobalRulesFrom(global []AddedRule, disabled []int) []AddedRule {
	if len(global) == 0 {
		return nil
	}
	skip := map[int]bool{}
	for _, idx := range disabled {
		skip[idx] = true
	}
	out := make([]AddedRule, 0, len(global))
	for i, r := range global {
		if !skip[i] {
			out = append(out, r)
		}
	}
	return out
}

// mergeSubscriptionNodes merges the current subscription's proxies and
// proxy-providers into a full config. Entries already present in the full
// config (by name / key) win. When nothing is merged the full config is
// returned verbatim so anchors and comments survive.
func mergeSubscriptionNodes(full string, raw []byte) ([]byte, []string) {
	if len(raw) == 0 {
		return []byte(full), nil
	}
	var sub map[string]any
	if err := yaml.Unmarshal(raw, &sub); err != nil || sub == nil {
		return []byte(full), nil
	}
	subProxies, _ := sub["proxies"].([]any)
	subProviders, _ := sub["proxy-providers"].(map[string]any)
	if len(subProxies) == 0 && len(subProviders) == 0 {
		return []byte(full), nil
	}
	var doc map[string]any
	if err := yaml.Unmarshal([]byte(full), &doc); err != nil || doc == nil {
		return []byte(full), []string{"完整配置不是有效的 YAML，订阅节点未合并"}
	}
	changed := false
	if len(subProxies) > 0 {
		existing, _ := doc["proxies"].([]any)
		names := map[string]bool{}
		for _, p := range existing {
			names[itemName(p)] = true
		}
		for _, p := range subProxies {
			if name := itemName(p); name != "" && !names[name] {
				existing = append(existing, p)
				names[name] = true
				changed = true
			}
		}
		if changed {
			doc["proxies"] = existing
		}
	}
	if len(subProviders) > 0 {
		providers, _ := doc["proxy-providers"].(map[string]any)
		if providers == nil {
			providers = map[string]any{}
		}
		for name, def := range subProviders {
			if _, ok := providers[name]; !ok {
				providers[name] = def
				changed = true
			}
		}
		doc["proxy-providers"] = providers
	}
	if !changed {
		return []byte(full), nil
	}
	out, err := yaml.Marshal(doc)
	if err != nil {
		return []byte(full), []string{"合并订阅节点后配置无法序列化: " + err.Error()}
	}
	return out, nil
}

// compose 缓存：structure GET 的 effective、保存/更新后 recompose、
// 启用配置都会 compose 同一份原文+resources+override，以前每回
// 全量 YAML 解析/合并/序列化。确定性输入（无 JS）按内容哈希
// 缓存结果（进程内至多 8 份，满了清空），单飞合并并发相同请求；
// JS 覆写与配置资源里的 JS 脚本都可能用 Date/随机，不缓存、每次
// 真跑。缓存键与实际 compose 用同一份快照（resources/全局规则/
// 覆写只读一次），免得并发保存时把新结果存到旧键下毒化缓存。
// 返回副本防调用方改坏。
var composeCacheMu sync.Mutex
var composeCache = map[string]struct {
	out      []byte
	warnings []string
}{}

func composeConfig(profileName string, raw []byte) ([]byte, []string) {
	res := loadProfileResources(profileName)
	globalRules := loadGlobalRules()
	override := loadGlobalOverride()
	jsOverride := override != nil && override.Enabled &&
		strings.TrimSpace(override.Content) != "" &&
		!strings.EqualFold(override.Kind, "full") &&
		!strings.EqualFold(override.Kind, "yaml")
	jsScript := false
	for _, sc := range res.Scripts {
		if sc.Enabled && strings.TrimSpace(sc.Content) != "" {
			jsScript = true
			break
		}
	}
	if jsOverride || jsScript {
		return composeConfigWith(profileName, raw, res, globalRules, override)
	}
	h := sha256.New()
	h.Write([]byte(profileName))
	h.Write([]byte{0})
	h.Write(raw)
	for _, v := range []any{res, globalRules, override} {
		rawJSON, _ := json.Marshal(v)
		h.Write([]byte{0})
		h.Write(rawJSON)
	}
	key := hex.EncodeToString(h.Sum(nil))
	composeCacheMu.Lock()
	defer composeCacheMu.Unlock()
	if hit, ok := composeCache[key]; ok {
		return append([]byte(nil), hit.out...),
			append([]string(nil), hit.warnings...)
	}
	out, warnings := composeConfigWith(profileName, raw, res, globalRules, override)
	if len(composeCache) >= 8 {
		composeCache = map[string]struct {
			out      []byte
			warnings []string
		}{}
	}
	composeCache[key] = struct {
		out      []byte
		warnings []string
	}{append([]byte(nil), out...), append([]string(nil), warnings...)}
	// 返回副本：无 resources 时 uncached 直接回 raw 切片，
	// 调用方改返回值不能连带改输入/缓存。
	return append([]byte(nil), out...), append([]string(nil), warnings...)
}

func composeConfigUncached(profileName string, raw []byte) ([]byte, []string) {
	return composeConfigWith(profileName, raw,
		loadProfileResources(profileName), loadGlobalRules(), loadGlobalOverride())
}

// composeConfigWith composes from one consistent snapshot of the
// resources / global rules / override (see composeConfig).
func composeConfigWith(profileName string, raw []byte, res ProfileResources, globalRules []AddedRule, override *GlobalOverride) ([]byte, []string) {
	globalActive := enabledGlobalRulesFrom(globalRules, res.DisabledGlobalRules)
	hasOverride := override != nil && override.Enabled && strings.TrimSpace(override.Content) != ""
	if hasOverride && strings.EqualFold(override.Kind, "full") {
		// 完整配置：配置本身直接生效，但把当前订阅的节点合并进来，
		// 否则 include-all 组选不到订阅节点。配置已有同名不覆盖。
		return mergeSubscriptionNodes(override.Content, raw)
	}
	if res.isEmpty() && len(globalActive) == 0 && !hasOverride {
		return raw, nil
	}
	var doc map[string]any
	if err := yaml.Unmarshal(raw, &doc); err != nil {
		return raw, []string{"配置不是有效的 YAML，跳过配置资源: " + err.Error()}
	}
	if doc == nil {
		return raw, []string{"配置根节点不是键值映射，跳过配置资源"}
	}
	warnings := []string{}

	if len(res.RuleProviders) > 0 {
		providers, _ := doc["rule-providers"].(map[string]any)
		if providers == nil {
			providers = map[string]any{}
		}
		for _, rp := range res.RuleProviders {
			def := map[string]any{
				"type":     rp.Type,
				"behavior": rp.Behavior,
			}
			switch rp.Type {
			case "http":
				def["format"] = rp.Format
				def["url"] = rp.URL
				path := rp.Path
				if path == "" {
					path = defaultRuleProviderPath(rp.Name, rp.Format)
				}
				def["path"] = path
				if rp.Interval > 0 {
					def["interval"] = rp.Interval
				}
			case "file":
				def["format"] = rp.Format
				def["path"] = rp.Path
			case "inline":
				payload := make([]any, 0, len(rp.Payload))
				for _, line := range rp.Payload {
					payload = append(payload, line)
				}
				def["payload"] = payload
			}
			providers[rp.Name] = def
		}
		doc["rule-providers"] = providers
	}

	if res.Proxies != "" {
		items, err := parseYAMLItems("proxies", res.Proxies)
		if err != nil {
			warnings = append(warnings, "自定义代理解析失败: "+err.Error())
		} else if len(items) > 0 {
			doc["proxies"] = mergeNamedItems(doc["proxies"], items)
		}
	}

	if res.ProxyGroups != "" {
		items, err := parseYAMLItems("proxy-groups", res.ProxyGroups)
		if err != nil {
			warnings = append(warnings, "自定义代理组解析失败: "+err.Error())
		} else if len(items) > 0 {
			doc["proxy-groups"] = mergeNamedItems(doc["proxy-groups"], items)
		}
	}

	for i, sc := range res.Scripts {
		if !sc.Enabled || strings.TrimSpace(sc.Content) == "" {
			continue
		}
		label := sc.Name
		if label == "" {
			label = fmt.Sprintf("脚本 %d", i+1)
		}
		out, err := runJSConfig(sc.Content, doc)
		if err != nil {
			warnings = append(warnings, fmt.Sprintf("脚本「%s」执行失败: %v", label, err))
			continue
		}
		doc = out
	}

	if len(res.AddedRules) > 0 || len(globalActive) > 0 {
		prepend := make([]any, 0)
		appendRules := make([]any, 0)
		for _, r := range res.AddedRules {
			line := r.Type + "," + r.Value + "," + r.Target
			if r.NoResolve && ruleSupportsNoResolve(r.Type) {
				line += ",no-resolve"
			}
			if r.Position == "append" {
				appendRules = append(appendRules, line)
			} else {
				prepend = append(prepend, line)
			}
		}
		for _, r := range globalActive {
			line := r.Type + "," + r.Value + "," + r.Target
			if r.NoResolve && ruleSupportsNoResolve(r.Type) {
				line += ",no-resolve"
			}
			prepend = append(prepend, line)
		}
		existing, _ := doc["rules"].([]any)
		merged := make([]any, 0, len(prepend)+len(existing)+len(appendRules))
		merged = append(merged, prepend...)
		merged = append(merged, existing...)
		merged = append(merged, appendRules...)
		doc["rules"] = merged
	}

	if hasOverride {
		label := override.Name
		if label == "" {
			label = "全局覆写"
		}
		if strings.EqualFold(override.Kind, "yaml") {
			var patch map[string]any
			if err := yaml.Unmarshal([]byte(override.Content), &patch); err != nil {
				warnings = append(warnings, fmt.Sprintf("全局覆写「%s」YAML 解析失败: %v", label, err))
			} else {
				for k, v := range patch {
					doc[k] = v
				}
			}
		} else {
			out, err := runJSConfig(override.Content, doc)
			if err != nil {
				warnings = append(warnings, fmt.Sprintf("全局覆写「%s」执行失败: %v", label, err))
			} else {
				doc = out
			}
		}
	}

	mergedYAML, err := yaml.Marshal(doc)
	if err != nil {
		return raw, append(warnings, "合并后的配置无法序列化: "+err.Error())
	}
	return mergedYAML, warnings
}

// ---------------------------------------------------------------- js scripts

func isJSIdentChar(c byte) bool {
	return c == '_' || c == '$' || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
}

// normalizeTopLevelReturn upgrades top-level `return ...;` statements so a
// script mixing `function main(config)` with body-style `return config;` still
// applies main(config) before returning. Comments and strings are skipped.
func normalizeTopLevelReturn(src string) string {
	var b strings.Builder
	depth := 0
	inSingle, inDouble, inBacktick := false, false, false
	lineComment, blockComment := false, false
	for i := 0; i < len(src); {
		c := src[i]
		next := byte(0)
		if i+1 < len(src) {
			next = src[i+1]
		}
		switch {
		case lineComment:
			b.WriteByte(c)
			if c == '\n' {
				lineComment = false
			}
			i++
			continue
		case blockComment:
			b.WriteByte(c)
			if c == '*' && next == '/' {
				b.WriteByte(next)
				i += 2
				blockComment = false
				continue
			}
			i++
			continue
		case inSingle || inDouble || inBacktick:
			b.WriteByte(c)
			if c == '\\' && i+1 < len(src) {
				b.WriteByte(src[i+1])
				i += 2
				continue
			}
			if (inSingle && c == '\'') || (inDouble && c == '"') || (inBacktick && c == '`') {
				inSingle, inDouble, inBacktick = false, false, false
			}
			i++
			continue
		}
		if c == '/' && next == '/' {
			lineComment = true
			b.WriteString("//")
			i += 2
			continue
		}
		if c == '/' && next == '*' {
			blockComment = true
			b.WriteString("/*")
			i += 2
			continue
		}
		if c == '\'' {
			inSingle = true
			b.WriteByte(c)
			i++
			continue
		}
		if c == '"' {
			inDouble = true
			b.WriteByte(c)
			i++
			continue
		}
		if c == '`' {
			inBacktick = true
			b.WriteByte(c)
			i++
			continue
		}
		if c == '{' || c == '(' || c == '[' {
			depth++
			b.WriteByte(c)
			i++
			continue
		}
		if c == '}' || c == ')' || c == ']' {
			depth--
			b.WriteByte(c)
			i++
			continue
		}
		if depth == 0 && strings.HasPrefix(src[i:], "return") &&
			(i == 0 || !isJSIdentChar(src[i-1])) &&
			(i+6 >= len(src) || !isJSIdentChar(src[i+6])) {
			j := i + 6
			for j < len(src) && src[j] != ';' && src[j] != '\n' {
				j++
			}
			if j < len(src) && src[j] == ';' {
				j++
			}
			b.WriteString("config = (typeof main === 'function' ? main(config) : config); ")
			b.WriteString(src[i:j])
			i = j
			continue
		}
		b.WriteByte(c)
		i++
	}
	return b.String()
}

// wrapJSConfig wraps a config script into a callable function so that scripts
// defining main(config) and scripts ending with a top-level `return config;`
// (a common Mihomo Party habit) both compile without a SyntaxError.
// Note: checkScript still requires an explicit main(config) definition.
func wrapJSConfig(src string) string {
	return "(function(config){\n" + normalizeTopLevelReturn(src) +
		"\n; if (typeof main === 'function') return main(config); return config; })"
}

var jsMainDefRe = regexp.MustCompile(`(?:function\s+main\s*\(|(?:var|let|const)\s+main\s*=|\bmain\s*=\s*(?:async\s+)?function\b|\bmain\s*=\s*\()`)

func checkScript(src string) error {
	vm := goja.New()
	timer := time.AfterFunc(5*time.Second, func() { vm.Interrupt("脚本执行超时") })
	defer timer.Stop()
	fnVal, err := vm.RunString(wrapJSConfig(src))
	if err != nil {
		return err
	}
	if _, ok := goja.AssertFunction(fnVal); !ok {
		return errors.New("脚本编译失败")
	}
	if !jsMainDefRe.MatchString(src) {
		return errors.New("脚本需要定义 main(config) 函数")
	}
	return nil
}

func runJSConfig(src string, cfg map[string]any) (map[string]any, error) {
	vm := goja.New()
	// 超时罩住编译+输入解析+main 执行全程，脚本死循环不能卡死请求线程。
	timer := time.AfterFunc(5*time.Second, func() { vm.Interrupt("脚本执行超时") })
	defer timer.Stop()
	fnVal, err := vm.RunString(wrapJSConfig(src))
	if err != nil {
		return nil, err
	}
	mainFn, ok := goja.AssertFunction(fnVal)
	if !ok {
		return nil, errors.New("脚本需要定义 main(config) 函数")
	}
	data, err := json.Marshal(cfg)
	if err != nil {
		return nil, err
	}
	input, err := vm.RunString("(" + string(data) + ")")
	if err != nil {
		return nil, err
	}
	result, err := mainFn(goja.Undefined(), input)
	if err != nil {
		return nil, err
	}
	if result == nil || goja.IsUndefined(result) || goja.IsNull(result) {
		return nil, errors.New("main(config) 需要返回配置对象")
	}
	outRaw, err := json.Marshal(result.Export())
	if err != nil {
		return nil, errors.New("main(config) 返回值无法序列化")
	}
	var out map[string]any
	if err := json.Unmarshal(outRaw, &out); err != nil {
		return nil, errors.New("main(config) 需要返回配置对象")
	}
	return out, nil
}

// ---------------------------------------------------------------- http handlers

func (s *appState) recomposeActive(name string) (bool, []string) {
	_, path, err := s.profilePath(name)
	if err != nil {
		return false, nil
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		return false, []string{"读取配置失败: " + err.Error()}
	}
	merged, warnings := composeConfig(name, raw)
	if err := os.WriteFile(s.activePath, merged, 0o600); err != nil {
		return false, append(warnings, "写入生效配置失败: "+err.Error())
	}
	for _, warning := range warnings {
		s.appendLog("warning", warning)
	}
	// 真重启等完成再回报：以前异步触发立即报 restarted=true，
	// 覆写/资源/Host 保存后重启被吞也假成功。
	if !s.isRunning() {
		return false, warnings
	}
	restarted, err := s.triggerRestartAndWait(45 * time.Second)
	if err != nil {
		return restarted, append(warnings, "内核重启失败，新配置可能未生效："+err.Error())
	}
	return restarted, warnings
}

// handleOverride manages the global config override selected from the home
// screen. It applies to every profile, including updated subscriptions,
// whenever active.yaml is composed.
func (s *appState) handleOverride(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		// lite=1：订阅页只要覆写状态行，不下发全文和全部脚本（可能几 MB），
		// 进订阅页不再被这趟请求拖慢。
		if r.URL.Query().Get("lite") == "1" {
			var lite map[string]any
			if ov := loadGlobalOverride(); ov != nil {
				lite = map[string]any{
					"name":        ov.Name,
					"enabled":     ov.Enabled,
					"kind":        ov.Kind,
					"source":      ov.Source,
					"has_content": strings.TrimSpace(ov.Content) != "",
				}
			}
			writeJSON(w, 200, map[string]any{"override": lite})
			return
		}
		writeJSON(w, 200, map[string]any{
			"override": loadGlobalOverride(),
			"builtins": []ScriptItem{}, // 内置配置已删除，字段保留兼容旧前端
			"scripts":  availableOverrideScripts(),
		})
	case http.MethodPut:
		s.profileMu.Lock()
		defer s.profileMu.Unlock()
		var body struct {
			Override *GlobalOverride `json:"override"`
		}
		// 完整配置可能超过 2MB（自配设为完整配置），上限与订阅导入一致 8MB。
		// 先读成 map 区分「没带 override 字段」与「显式 null 关闭」：
		// 空请求体不能把现有覆写静默清掉。
		rawBody, err := io.ReadAll(io.LimitReader(r.Body, (8<<20)+1))
		if err != nil || len(rawBody) > 8<<20 {
			writeErr(w, 400, "请求格式错误")
			return
		}
		var fields map[string]json.RawMessage
		if json.Unmarshal(rawBody, &fields) != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		if _, present := fields["override"]; !present {
			writeErr(w, 400, "缺少 override 字段（关闭覆写请显式传 override:null）")
			return
		}
		if err := json.Unmarshal(rawBody, &body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		ov := body.Override
		if ov != nil {
			ov.Name = strings.TrimSpace(ov.Name)
			ov.Kind = strings.ToLower(strings.TrimSpace(ov.Kind))
			if ov.Kind != "yaml" && ov.Kind != "full" {
				ov.Kind = "js"
			}
			if ov.Enabled && strings.TrimSpace(ov.Content) == "" {
				// 空内容启用是假开关：compose 直接跳过，界面却显示已启用。
				writeErr(w, 400, "覆写内容为空，不能启用")
				return
			}
			if ov.Enabled && strings.TrimSpace(ov.Content) != "" {
				if ov.Kind == "yaml" || ov.Kind == "full" {
					var patch map[string]any
					if err := yaml.Unmarshal([]byte(ov.Content), &patch); err != nil {
						writeErr(w, 400, "YAML 覆写格式错误: "+err.Error())
						return
					}
					if patch == nil {
						writeErr(w, 400, "YAML 覆写需要是键值映射")
						return
					}
				} else if err := checkScript(ov.Content); err != nil {
					writeErr(w, 400, "覆写脚本校验失败: "+err.Error())
					return
				}
			}
		}
		if err := saveGlobalOverride(ov); err != nil {
			writeErr(w, 500, err.Error())
			return
		}
		restarted := false
		warnings := []string{}
		if name := s.activeName(); name != "" {
			restarted, warnings = s.recomposeActive(name)
		}
		writeJSON(w, 200, map[string]any{
			"ok":        true,
			"override":  ov,
			"restarted": restarted,
			"warnings":  warnings,
		})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

func (s *appState) handleResources(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		name := strings.TrimSpace(r.URL.Query().Get("profile"))
		if name == "" {
			name = s.activeName()
		}
		name = strings.TrimSuffix(name, ".yaml")
		writeJSON(w, 200, map[string]any{
			"profile":   name,
			"active":    s.activeName(),
			"resources": loadProfileResources(name).normalized(),
		})
	case http.MethodPut:
		s.profileMu.Lock()
		defer s.profileMu.Unlock()
		var body struct {
			Profile   string            `json:"profile"`
			Resources *ProfileResources `json:"resources"`
		}
		if err := json.NewDecoder(io.LimitReader(r.Body, 2<<20)).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		if body.Resources == nil {
			// 缺字段/空请求体不能把整份配置资源静默清空；
			// 真清空显式传 resources:{}。
			writeErr(w, 400, "缺少 resources 字段（清空请显式传 resources:{}）")
			return
		}
		name := strings.TrimSpace(body.Profile)
		if name == "" {
			name = s.activeName()
		}
		if name == "" {
			writeErr(w, 400, "当前没有启用的配置")
			return
		}
		name, path, err := s.profilePath(name)
		if err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		if _, err := os.Stat(path); err != nil {
			writeErr(w, 404, "配置不存在")
			return
		}
		res := normalizeResources(*body.Resources)
		if err := validateResources(res); err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		if err := saveProfileResources(name, res); err != nil {
			writeErr(w, 500, err.Error())
			return
		}
		restarted := false
		warnings := []string{}
		if s.activeName() == name {
			restarted, warnings = s.recomposeActive(name)
		}
		writeJSON(w, 200, map[string]any{
			"ok":        true,
			"profile":   name,
			"resources": res.normalized(),
			"restarted": restarted,
			"warnings":  warnings,
		})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

func (s *appState) handleGlobalRules(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		name := strings.TrimSpace(r.URL.Query().Get("profile"))
		if name == "" {
			name = s.activeName()
		}
		name = strings.TrimSuffix(name, ".yaml")
		res := loadProfileResources(name)
		disabled := res.DisabledGlobalRules
		if disabled == nil {
			disabled = []int{}
		}
		writeJSON(w, 200, map[string]any{
			"profile":  name,
			"rules":    loadGlobalRules(),
			"disabled": disabled,
		})
	case http.MethodPut:
		s.profileMu.Lock()
		defer s.profileMu.Unlock()
		var body struct {
			Profile string       `json:"profile"`
			Rules   *[]AddedRule `json:"rules"`
		}
		if err := json.NewDecoder(io.LimitReader(r.Body, 2<<20)).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		if body.Rules == nil {
			writeErr(w, 400, "缺少 rules 字段（清空请显式传 rules:[]）")
			return
		}
		rules := normalizeAddedRules(*body.Rules)
		if err := validateAddedRules(rules, "全局附加规则"); err != nil {
			writeErr(w, 400, err.Error())
			return
		}
		if err := saveGlobalRules(rules); err != nil {
			writeErr(w, 500, err.Error())
			return
		}
		name := strings.TrimSpace(body.Profile)
		if name == "" {
			name = s.activeName()
		}
		name = strings.TrimSuffix(name, ".yaml")
		restarted := false
		warnings := []string{}
		if name != "" && s.activeName() == name {
			restarted, warnings = s.recomposeActive(name)
		}
		writeJSON(w, 200, map[string]any{
			"ok":        true,
			"profile":   name,
			"rules":     rules,
			"restarted": restarted,
			"warnings":  warnings,
		})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

func (s *appState) handleScriptCheck(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Content string `json:"content"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 512<<10)).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	if strings.TrimSpace(body.Content) == "" {
		writeErr(w, 400, "脚本内容为空")
		return
	}
	if err := checkScript(body.Content); err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true})
}

func (s *appState) handleScriptFetch(w http.ResponseWriter, r *http.Request) {
	var body struct {
		URL string `json:"url"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 64<<10)).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	rawURL := strings.TrimSpace(body.URL)
	if rawURL == "" {
		writeErr(w, 400, "请填写脚本链接")
		return
	}
	parsed, err := url.Parse(rawURL)
	if err != nil || (parsed.Scheme != "http" && parsed.Scheme != "https") || parsed.Host == "" {
		writeErr(w, 400, "脚本链接必须是 http/https 地址")
		return
	}
	req, err := http.NewRequest(http.MethodGet, rawURL, nil)
	if err != nil {
		writeErr(w, 400, "脚本链接无效")
		return
	}
	req.Header.Set("User-Agent", "mihomo/1.19")
	resp, err := directHTTPClient(20 * time.Second).Do(req)
	if err != nil {
		writeErr(w, 400, fmt.Sprintf("下载脚本失败: %v", err))
		return
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		writeErr(w, 400, fmt.Sprintf("下载脚本失败: HTTP %d", resp.StatusCode))
		return
	}
	payload, err := io.ReadAll(io.LimitReader(resp.Body, (1<<20)+1))
	if err != nil {
		writeErr(w, 400, fmt.Sprintf("读取脚本失败: %v", err))
		return
	}
	if len(payload) > 1<<20 {
		writeErr(w, 400, "脚本超过 1MB，已拒绝（不截断保存）")
		return
	}
	content := string(payload)
	if err := checkScript(content); err != nil {
		writeErr(w, 400, "远程脚本校验失败: "+err.Error())
		return
	}
	base := strings.TrimSuffix(filepath.Base(parsed.Path), filepath.Ext(parsed.Path))
	writeJSON(w, 200, map[string]any{"content": content, "name": strings.TrimSpace(base)})
}

func (s *appState) handleIconSetFetch(w http.ResponseWriter, r *http.Request) {
	var body struct {
		URL string `json:"url"`
	}
	if err := json.NewDecoder(io.LimitReader(r.Body, 64<<10)).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	rawURL := strings.TrimSpace(body.URL)
	if rawURL == "" {
		writeErr(w, 400, "请填写图标集地址")
		return
	}
	if parsed, err := url.Parse(rawURL); err != nil ||
		(parsed.Scheme != "http" && parsed.Scheme != "https") || parsed.Host == "" {
		writeErr(w, 400, "图标集地址必须是 http/https 地址")
		return
	}
	req, err := http.NewRequest(http.MethodGet, rawURL, nil)
	if err != nil {
		writeErr(w, 400, "图标集地址无效")
		return
	}
	req.Header.Set("User-Agent", "mihomo/1.19")
	resp, err := directHTTPClient(20 * time.Second).Do(req)
	if err != nil {
		writeErr(w, 400, fmt.Sprintf("下载图标集失败: %v", err))
		return
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		writeErr(w, 400, fmt.Sprintf("下载图标集失败: HTTP %d", resp.StatusCode))
		return
	}
	payload, err := io.ReadAll(io.LimitReader(resp.Body, (4<<20)+1))
	if err != nil {
		writeErr(w, 400, fmt.Sprintf("读取图标集失败: %v", err))
		return
	}
	if len(payload) > 4<<20 {
		writeErr(w, 400, "图标集超过 4MB，已拒绝（不截断解析）")
		return
	}
	fallback := ""
	if parsed, err := url.Parse(rawURL); err == nil {
		base := filepath.Base(parsed.Path)
		base = strings.TrimSuffix(base, filepath.Ext(base))
		fallback = strings.TrimSpace(base)
	}
	iconSet, err := parseIconSetPayload(payload, fallback)
	if err != nil {
		writeErr(w, 400, err.Error())
		return
	}
	writeJSON(w, 200, iconSet)
}

func parseIconSetPayload(content []byte, fallbackName string) (IconSet, error) {
	var doc struct {
		Name  string `json:"name"`
		Icons []struct {
			Name string `json:"name"`
			URL  string `json:"url"`
		} `json:"icons"`
	}
	if err := json.Unmarshal(content, &doc); err != nil {
		return IconSet{}, errors.New("图标集格式错误：需要 Quantumult X 图标集 JSON（{\"name\": ..., \"icons\": [{\"name\": ..., \"url\": ...}]}）")
	}
	seen := map[string]bool{}
	icons := make([]IconItem, 0, len(doc.Icons))
	for _, item := range doc.Icons {
		link := strings.TrimSpace(item.URL)
		if link == "" || seen[link] {
			continue
		}
		u, err := url.Parse(link)
		if err != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" {
			continue
		}
		name := strings.TrimSpace(item.Name)
		if name == "" {
			base := filepath.Base(u.Path)
			name = strings.TrimSuffix(base, filepath.Ext(base))
		}
		if name == "" {
			continue
		}
		seen[link] = true
		icons = append(icons, IconItem{Name: name, URL: link})
	}
	if len(icons) == 0 {
		return IconSet{}, errors.New("图标集中没有可用的图标")
	}
	name := strings.TrimSpace(doc.Name)
	if name == "" {
		name = fallbackName
	}
	if name == "" {
		name = "图标集"
	}
	return IconSet{Name: name, Icons: icons}, nil
}
