package mobilebox

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"

	"gopkg.in/yaml.v3"
)

// 代理页专用裁剪接口：旧路把内核 /proxies 全量原样转发（每个节点一个
// 对象，几千节点时几百 KB），前端还要串行等 overview + 全量解析，
// 进代理页要等数秒。这里后端直查内核、只回代理组 + 节点延迟表。
//
// 缓存策略（SWR，stale-while-revalidate）：
//   - 新鲜（<2 秒）直接回缓存；
//   - 过期但未失效：先回旧缓存（响应带 "stale":true），后台单飞刷新，
//     前端见 stale 后约 0.8 秒补拉一次拿新值。预热每 15 秒一轮，进页
//     不再约 87% 概率同步等一趟内核 /proxies 全量抓取；
//   - 已失效（选节点/切模式/启停/重启，pgDirty）或无缓存或缓存太旧
//     （>90 秒，如退后台太久）：同步抓取（单飞）后回新值，保证选节点
//     后前端 load() 一次就拿到新 now、切模式拿到新 mode，不回旧值；
//   - 抓取失败/控制接口熔断且有旧缓存：回旧缓存保页面可用，dirty
//     保持，下次请求重试同步刷新；无缓存才回 502（与旧行为一致）；
//   - 抓到空组但旧缓存非空（内核重启窗口的毒缓存）：不覆盖、回旧值
//     并置 dirty 下次重试；只有连续空满 3 次且跨度 ≥10 秒才认定真空
//     配置、接受空结果，避免真空配置永远显示旧组；
//   - 不完整结果（有组为空：dance-rs 的 http provider 无缓存时先空组、
//     后台逐个拉取填充，/proxies 逐步补全）：响应带 "incomplete":true，
//     缓存置 dirty，下次请求同步重抓，前端据此有限次自动续拉，不用
//     用户手动刷新好几次；比旧缓存缩水（组数/成员数变少）的不完整
//     结果不覆盖更全的旧缓存，回旧值+incomplete，连续缩水够久才接受
//     （订阅真变少时不永远显示旧组）。
//
// 锁：pgMu 只护缓存字段（短锁）；实际抓取在 pgFetchMu 下单飞进行，
// 不持有 pgMu，过期回旧值的请求不被抓取（及其中串行的 /configs）挡住。
type proxyGroupItem struct {
	Name string   `json:"name"`
	Type string   `json:"type"`
	Now  string   `json:"now"`
	All  []string `json:"all"`
	// Icon 配置 proxy-groups[].icon（图标链接）：内核 /proxies 多数不回
	// 这个字段，由后端读当前配置合并下发，首页头像据此加载图片。
	Icon string `json:"icon,omitempty"`
}

var proxyGroupTypes = map[string]bool{
	"Selector": true, "URLTest": true, "Fallback": true,
	"LoadBalance": true, "Smart": true, "Relay": true,
}

const (
	pgFreshTTL    = 2 * time.Second  // 新鲜窗口：内直接回缓存不刷新
	pgStaleMaxAge = 90 * time.Second // 超过则同步抓，不再回太旧的值
	pgEmptyAccept = 3                // 连续空组达到此次数才可能接受空结果
	pgEmptySpan   = 10 * time.Second // 且连续空跨度达到此时长（防重启窗口误判）
)

// invalidateProxyGroupsCache 标记缓存失效但保留旧值：下次请求走同步
// 刷新拿新值（选节点/切模式/启停后正确性优先）；抓取失败时旧值仍可
// 兜底显示，不至于整页空白。代次递增使失效前已在途的抓取结果作废。
func (s *appState) invalidateProxyGroupsCache() {
	s.pgMu.Lock()
	s.pgDirty = true
	s.pgDiskStale = false // 明确失效（选节点/切模式/启停）后不回磁盘旧值，走同步刷新
	s.pgGen++
	s.pgEmptyN = 0
	s.pgEmptySince = time.Time{}
	s.pgMu.Unlock()
	// 明确失效后磁盘旧值一并删，进程重启也不能把毒缓存载回来。
	if path := s.pgDiskPath(); path != "" {
		_ = os.Remove(path)
	}
}

type pgSnapshot struct {
	cache      []byte
	at         time.Time
	dirty      bool
	groups     int
	members    int
	incomplete bool
}

// pgStats 统计组成员总数与空组数。空组 = provider 还在后台填充
// （或配置里真有空组），结果标 incomplete 触发前端有限次续拉。
func pgStats(groups []proxyGroupItem) (members, emptyGroups int) {
	for _, g := range groups {
		members += len(g.All)
		if len(g.All) == 0 {
			emptyGroups++
		}
	}
	return members, emptyGroups
}

func (s *appState) pgSnap() pgSnapshot {
	s.pgMu.Lock()
	defer s.pgMu.Unlock()
	return pgSnapshot{cache: s.pgCache, at: s.pgCacheAt, dirty: s.pgDirty, groups: s.pgCacheGrps, members: s.pgCacheMembers, incomplete: s.pgCacheIncomplete}
}

// 代理组磁盘缓存：进程重启后首进代理页先显上次组/节点/延迟
// （stale 标记），后台单飞刷新替换，不再白屏等内核 /proxies 全量。
// 只存裁剪后的组名/成员名/延迟（无节点凭据），按 active 配置校验，
// 超过 24 小时不用；明确失效（选节点/切模式/启停）后不回磁盘旧值。
type pgDiskCache struct {
	Active     string          `json:"active"`
	AtUnix     int64           `json:"at_unix"`
	Groups     int             `json:"groups"`
	Members    int             `json:"members"`
	Incomplete bool            `json:"incomplete"`
	Payload    json.RawMessage `json:"payload"`
}

func (s *appState) pgDiskPath() string {
	if s.configDir == "" {
		return ""
	}
	return filepath.Join(s.configDir, "proxy-groups-cache.json")
}

func (s *appState) pgPersistDisk() {
	path := s.pgDiskPath()
	if path == "" {
		return
	}
	s.pgMu.Lock()
	// 空组/不完整结果不落磁盘：重启首显不能把 0 节点毒缓存顶上来。
	if s.pgCache == nil || s.pgDiskStale || s.pgCacheIncomplete || s.pgCacheMembers == 0 {
		s.pgMu.Unlock()
		return
	}
	payload := append([]byte(nil), s.pgCache...)
	at, groups, members, incomplete := s.pgCacheAt, s.pgCacheGrps, s.pgCacheMembers, s.pgCacheIncomplete
	s.pgMu.Unlock()
	sum := sha256.Sum256(payload)
	hash := hex.EncodeToString(sum[:])
	s.pgMu.Lock()
	if hash == s.pgDiskHash {
		s.pgMu.Unlock()
		return
	}
	s.pgDiskHash = hash
	s.pgMu.Unlock()
	raw, err := json.Marshal(pgDiskCache{
		Active: s.activeName(), AtUnix: at.Unix(), Groups: groups,
		Members: members, Incomplete: incomplete, Payload: payload,
	})
	if err != nil {
		return
	}
	_ = writeFileAtomicErr(path, raw)
}

func (s *appState) pgLoadDisk() {
	path := s.pgDiskPath()
	if path == "" {
		return
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		return
	}
	var disk pgDiskCache
	if json.Unmarshal(raw, &disk) != nil || len(disk.Payload) == 0 ||
		disk.Active != s.activeName() {
		return
	}
	at := time.Unix(disk.AtUnix, 0)
	if time.Since(at) > 24*time.Hour || disk.Groups <= 0 ||
		disk.Members <= 0 || disk.Incomplete {
		return
	}
	sum := sha256.Sum256(disk.Payload)
	s.pgMu.Lock()
	defer s.pgMu.Unlock()
	if s.pgCache != nil {
		return
	}
	s.pgCache = append([]byte(nil), disk.Payload...)
	s.pgCacheAt = at
	s.pgCacheGrps = disk.Groups
	s.pgCacheMembers = disk.Members
	var diskPayload struct {
		Groups []proxyGroupItem `json:"groups"`
	}
	if json.Unmarshal(disk.Payload, &diskPayload) == nil {
		s.pgCacheGroupSizes = map[string]int{}
		for _, g := range diskPayload.Groups {
			s.pgCacheGroupSizes[g.Name] = len(g.All)
		}
	}
	s.pgCacheIncomplete = disk.Incomplete
	s.pgDirty = true
	s.pgDiskStale = true
	s.pgDiskHash = hex.EncodeToString(sum[:])
}

// pgServe 回缓存字节；stale/incomplete 时在 JSON 对象尾注入标记，
// 前端据此有限次自动续拉。缓存字节恒为本文件 Marshal 的对象，以 '}' 结尾。
func pgServe(w http.ResponseWriter, payload []byte, stale, incomplete bool) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	if (stale || incomplete) && len(payload) > 1 && payload[len(payload)-1] == '}' {
		_, _ = w.Write(payload[:len(payload)-1])
		if stale {
			_, _ = w.Write([]byte(`,"stale":true`))
		}
		if incomplete {
			_, _ = w.Write([]byte(`,"incomplete":true`))
		}
		_, _ = w.Write([]byte(`}`))
		return
	}
	_, _ = w.Write(payload)
}

// pgTriggerRefresh 后台单飞刷新（SWR）：已有刷新在途或控制接口熔断期
// 不重复触发。刷新前复查状态，同步抓取刚刷过的新鲜缓存不重复打内核。
func (s *appState) pgTriggerRefresh() {
	if ctlDown() {
		return
	}
	s.pgMu.Lock()
	if s.pgRefreshing {
		s.pgMu.Unlock()
		return
	}
	s.pgRefreshing = true
	s.pgMu.Unlock()
	go func() {
		defer func() {
			s.pgMu.Lock()
			s.pgRefreshing = false
			s.pgMu.Unlock()
		}()
		s.pgFetchMu.Lock()
		defer s.pgFetchMu.Unlock()
		snap := s.pgSnap()
		if snap.cache != nil && !snap.dirty && !snap.incomplete && time.Since(snap.at) < pgFreshTTL {
			return
		}
		_, _, _ = s.pgFetchAndStore()
		s.pgPersistDisk()
	}()
}

// pgFetchAndStore 抓一趟内核 /proxies 并按规则落缓存，返回应回给
// 调用方的值。调用方必须持有 pgFetchMu（同步/后台共用单飞）。
// 抓取途中被失效（代次变化）的结果不落缓存、dirty 保持，返回值仍是
// 本次抓到的内容（该请求开始于失效之前）；失效后的新请求会同步重抓。
func (s *appState) pgFetchAndStore() ([]byte, bool, error) {
	s.pgMu.Lock()
	gen := s.pgGen
	s.pgMu.Unlock()

	req, err := http.NewRequest(http.MethodGet,
		fmt.Sprintf("http://%s:%d/proxies", ctlHost, ctlPort), nil)
	if err != nil {
		return nil, false, fmt.Errorf("内核接口请求失败: %w", err)
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	resp, err := ctlHTTPClient.Do(req)
	if err != nil {
		markCtlDown()
		return nil, false, fmt.Errorf("读取代理组超时或失败: %w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, false, fmt.Errorf("内核代理接口返回 %d", resp.StatusCode)
	}
	var raw struct {
		Proxies json.RawMessage `json:"proxies"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&raw); err != nil {
		markCtlDown()
		return nil, false, fmt.Errorf("解析代理组失败: %w", err)
	}
	markCtlUp()
	groups, delays := trimProxyGroups(raw.Proxies)
	s.fillGroupIcons(groups)
	mode := "rule"
	if cfg := s.ctlGetCached("/configs"); cfg != nil {
		if m := strOr(cfg["mode"], ""); m != "" {
			mode = m
		}
	}
	payload, err := json.Marshal(map[string]any{
		"running": true, "mode": mode, "groups": groups, "delays": delays,
	})
	if err != nil {
		return nil, false, fmt.Errorf("编码代理组失败")
	}

	members, emptyGroups := pgStats(groups)
	incomplete := emptyGroups > 0
	s.pgMu.Lock()
	defer s.pgMu.Unlock()
	if gen != s.pgGen {
		return payload, incomplete, nil // 失效前在途的结果：不落缓存，dirty 保持
	}
	// 缩水结果（空组/组变少/成员变少）不覆盖更全的旧缓存：内核重启或
	// provider 后台填充中途的 /proxies 只是还没补全。连续缩水够久
	// （pgEmptyAccept 次且跨度 ≥pgEmptySpan）才认定配置真变少、接受。
	shrink := s.pgCache != nil && s.pgCacheGrps > 0 &&
		(len(groups) < s.pgCacheGrps || members < s.pgCacheMembers)
	if !shrink && s.pgCache != nil {
		// 单组变空/消失也算缩水：总数被其它组补全抵消时不能放行，
		// 否则国外代理 0 节点直接落缓存（2027-01-01 真机回归）。
		nowSizes := map[string]int{}
		for _, g := range groups {
			nowSizes[g.Name] = len(g.All)
		}
		for name, old := range s.pgCacheGroupSizes {
			if old > 0 && nowSizes[name] == 0 {
				shrink = true
				break
			}
		}
	}
	if shrink {
		now := time.Now()
		if s.pgEmptyN == 0 {
			s.pgEmptySince = now
		}
		s.pgEmptyN++
		// 不完整结果（有空组）永不接受覆盖更全缓存：provider 填充
		// 再慢也回旧值+incomplete 续拉，不把 0 节点钉死。
		if incomplete || s.pgEmptyN < pgEmptyAccept || now.Sub(s.pgEmptySince) < pgEmptySpan {
			s.pgDirty = true // 下次请求同步重试，不吃这份缩水结果
			return s.pgCache, true, nil
		}
		// 认定真变少：落新结果（下方统一落缓存并清 streak）
	}
	s.pgCache = payload
	s.pgCacheAt = time.Now()
	s.pgCacheGrps = len(groups)
	s.pgCacheMembers = members
	s.pgCacheGroupSizes = map[string]int{}
	for _, g := range groups {
		s.pgCacheGroupSizes[g.Name] = len(g.All)
	}
	s.pgCacheIncomplete = incomplete
	s.pgDiskStale = false
	// 不完整结果不算新鲜完整缓存：置 dirty，下次请求同步重抓，
	// 前端续拉直接拿到 provider 填充后的新值。
	s.pgDirty = incomplete
	s.pgEmptyN = 0
	s.pgEmptySince = time.Time{}
	return payload, incomplete, nil
}

func (s *appState) handleProxyGroups(w http.ResponseWriter, r *http.Request) {
	if !s.isRunning() {
		mode := s.savedMode()
		if mode == "" {
			mode = "rule"
		}
		writeJSON(w, 200, map[string]any{
			"running": false, "mode": mode,
			"groups": []any{}, "delays": map[string]int{},
		})
		return
	}
	snap := s.pgSnap()
	if snap.cache == nil {
		// 进程重启后首请求：载入磁盘缓存先显旧组，后台刷新替换。
		s.pgLoadDisk()
		snap = s.pgSnap()
	}
	s.pgMu.Lock()
	diskStale := s.pgDiskStale
	s.pgMu.Unlock()
	if diskStale && snap.cache != nil {
		s.pgTriggerRefresh()
		pgServe(w, snap.cache, true, snap.incomplete)
		return
	}
	if snap.cache != nil && !snap.dirty {
		age := time.Since(snap.at)
		if age < pgFreshTTL {
			pgServe(w, snap.cache, false, snap.incomplete)
			return
		}
		if age <= pgStaleMaxAge {
			// SWR：先回旧值不等待，后台单飞刷新，前端补拉拿新值
			s.pgTriggerRefresh()
			pgServe(w, snap.cache, true, snap.incomplete)
			return
		}
	}
	if ctlDown() && snap.cache != nil {
		// 熔断期回旧缓存（哪怕已失效/太旧），页面先显示、稍后重试恢复；
		// dirty 保持，熔断过后下次请求同步刷新。
		pgServe(w, snap.cache, true, snap.incomplete)
		return
	}
	// 同步抓取：无缓存 / 已失效 / 缓存太旧。pgFetchMu 单飞，并发请求
	// 等锁后复查，多半直接命中刚刷好的新鲜缓存，不重复打内核。
	s.pgFetchMu.Lock()
	defer s.pgFetchMu.Unlock()
	snap = s.pgSnap()
	if snap.cache != nil && !snap.dirty {
		age := time.Since(snap.at)
		if age < pgFreshTTL {
			pgServe(w, snap.cache, false, snap.incomplete)
			return
		}
		if age <= pgStaleMaxAge {
			// 等锁期间后台刷新已完成或状态已变：按 SWR 回旧+触发刷新。
			// 触发的 goroutine 会等本锁释放后复查，不会重复抓。
			s.pgTriggerRefresh()
			pgServe(w, snap.cache, true, snap.incomplete)
			return
		}
	}
	payload, incomplete, err := s.pgFetchAndStore()
	if err != nil {
		if snap.cache != nil {
			pgServe(w, snap.cache, true, true)
			return
		}
		writeErr(w, 502, err.Error())
		return
	}
	s.pgPersistDisk()
	pgServe(w, payload, false, incomplete)
}

// trimProxyGroups 把内核 /proxies 的全量对象裁成组列表 + 延迟表，
// 保留内核返回的键顺序（组顺序与配置一致，不按名称重排；GLOBAL 置顶）。
func trimProxyGroups(raw json.RawMessage) ([]proxyGroupItem, map[string]int) {
	groups := []proxyGroupItem{}
	delays := map[string]int{}
	if len(raw) == 0 {
		return groups, delays
	}
	dec := json.NewDecoder(bytes.NewReader(raw))
	tok, err := dec.Token()
	if err != nil || tok != json.Delim('{') {
		return groups, delays
	}
	for dec.More() {
		keyTok, err := dec.Token()
		if err != nil {
			break
		}
		name, _ := keyTok.(string)
		var p struct {
			Type    string   `json:"type"`
			Now     string   `json:"now"`
			All     []string `json:"all"`
			Icon    string   `json:"icon"`
			Hidden  bool     `json:"hidden"`
			History []struct {
				Delay int `json:"delay"`
			} `json:"history"`
		}
		if err := dec.Decode(&p); err != nil {
			break
		}
		if n := len(p.History); n > 0 && p.History[n-1].Delay > 0 {
			delays[name] = p.History[n-1].Delay
		}
		if p.All == nil || p.Hidden || !proxyGroupTypes[p.Type] {
			continue
		}
		groups = append(groups, proxyGroupItem{
			Name: name, Type: p.Type, Now: p.Now, All: p.All, Icon: strings.TrimSpace(p.Icon),
		})
	}
	sort.SliceStable(groups, func(i, j int) bool {
		return groups[i].Name == "GLOBAL" && groups[j].Name != "GLOBAL"
	})
	return groups, delays
}

// fillGroupIcons 给缺 icon 的组补配置里的图标链接：先读当前启用配置
// （active.yaml），再读运行时合并配置（core-run.yaml，含资源覆写的组）
// 覆盖同名。内核 /proxies 已回 icon 的组不覆盖。读不到/解析失败就
// 保持为空，前端回退文字头像，不影响组列表本身。
func (s *appState) fillGroupIcons(groups []proxyGroupItem) {
	need := false
	for _, g := range groups {
		if g.Icon == "" {
			need = true
			break
		}
	}
	if !need {
		return
	}
	icons := map[string]string{}
	for _, path := range []string{s.activePath, filepath.Join(s.configDir, "core-run.yaml")} {
		if path == "" {
			continue
		}
		raw, err := os.ReadFile(path)
		if err != nil {
			continue
		}
		var doc map[string]any
		if yaml.Unmarshal(raw, &doc) != nil || doc == nil {
			continue
		}
		items, _ := doc["proxy-groups"].([]any)
		for _, item := range items {
			group, ok := item.(map[string]any)
			if !ok {
				continue
			}
			name, _ := group["name"].(string)
			icon, _ := group["icon"].(string)
			if name = strings.TrimSpace(name); name != "" {
				if icon = strings.TrimSpace(icon); icon != "" {
					icons[name] = icon
				}
			}
		}
	}
	for i := range groups {
		if groups[i].Icon == "" {
			groups[i].Icon = icons[groups[i].Name]
		}
	}
}
