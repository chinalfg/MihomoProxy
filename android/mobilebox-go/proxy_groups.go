package mobilebox

import (
	"bytes"
	"encoding/json"
	"fmt"
	"net/http"
	"sort"
	"time"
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
//     配置、接受空结果，避免真空配置永远显示旧组。
//
// 锁：pgMu 只护缓存字段（短锁）；实际抓取在 pgFetchMu 下单飞进行，
// 不持有 pgMu，过期回旧值的请求不被抓取（及其中串行的 /configs）挡住。
type proxyGroupItem struct {
	Name string   `json:"name"`
	Type string   `json:"type"`
	Now  string   `json:"now"`
	All  []string `json:"all"`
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
	s.pgGen++
	s.pgEmptyN = 0
	s.pgEmptySince = time.Time{}
	s.pgMu.Unlock()
}

type pgSnapshot struct {
	cache  []byte
	at     time.Time
	dirty  bool
	groups int
}

func (s *appState) pgSnap() pgSnapshot {
	s.pgMu.Lock()
	defer s.pgMu.Unlock()
	return pgSnapshot{cache: s.pgCache, at: s.pgCacheAt, dirty: s.pgDirty, groups: s.pgCacheGrps}
}

// pgServe 回缓存字节；stale 时在 JSON 对象尾注入 "stale":true，
// 前端据此补拉一次。缓存字节恒为本文件 Marshal 的对象，以 '}' 结尾。
func pgServe(w http.ResponseWriter, payload []byte, stale bool) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	if stale && len(payload) > 1 && payload[len(payload)-1] == '}' {
		_, _ = w.Write(payload[:len(payload)-1])
		_, _ = w.Write([]byte(`,"stale":true}`))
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
		if snap.cache != nil && !snap.dirty && time.Since(snap.at) < pgFreshTTL {
			return
		}
		_, _ = s.pgFetchAndStore()
	}()
}

// pgFetchAndStore 抓一趟内核 /proxies 并按规则落缓存，返回应回给
// 调用方的值。调用方必须持有 pgFetchMu（同步/后台共用单飞）。
// 抓取途中被失效（代次变化）的结果不落缓存、dirty 保持，返回值仍是
// 本次抓到的内容（该请求开始于失效之前）；失效后的新请求会同步重抓。
func (s *appState) pgFetchAndStore() ([]byte, error) {
	s.pgMu.Lock()
	gen := s.pgGen
	s.pgMu.Unlock()

	req, err := http.NewRequest(http.MethodGet,
		fmt.Sprintf("http://%s:%d/proxies", ctlHost, ctlPort), nil)
	if err != nil {
		return nil, fmt.Errorf("内核接口请求失败: %w", err)
	}
	req.Header.Set("Authorization", "Bearer "+s.secret)
	resp, err := ctlHTTPClient.Do(req)
	if err != nil {
		markCtlDown()
		return nil, fmt.Errorf("读取代理组超时或失败: %w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, fmt.Errorf("内核代理接口返回 %d", resp.StatusCode)
	}
	var raw struct {
		Proxies json.RawMessage `json:"proxies"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&raw); err != nil {
		markCtlDown()
		return nil, fmt.Errorf("解析代理组失败: %w", err)
	}
	markCtlUp()
	groups, delays := trimProxyGroups(raw.Proxies)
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
		return nil, fmt.Errorf("编码代理组失败")
	}

	s.pgMu.Lock()
	defer s.pgMu.Unlock()
	if gen != s.pgGen {
		return payload, nil // 失效前在途的结果：不落缓存，dirty 保持
	}
	if len(groups) == 0 && s.pgCache != nil && s.pgCacheGrps > 0 {
		// 空结果不覆盖非空缓存（重启窗口毒缓存）；连续空够久才接受。
		now := time.Now()
		if s.pgEmptyN == 0 {
			s.pgEmptySince = now
		}
		s.pgEmptyN++
		if s.pgEmptyN < pgEmptyAccept || now.Sub(s.pgEmptySince) < pgEmptySpan {
			s.pgDirty = true // 下次请求同步重试，不吃这份空结果
			return s.pgCache, nil
		}
		// 认定真空配置：落空结果（下方统一落缓存并清 streak）
	}
	s.pgCache = payload
	s.pgCacheAt = time.Now()
	s.pgCacheGrps = len(groups)
	s.pgDirty = false
	s.pgEmptyN = 0
	s.pgEmptySince = time.Time{}
	return payload, nil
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
	if snap.cache != nil && !snap.dirty {
		age := time.Since(snap.at)
		if age < pgFreshTTL {
			pgServe(w, snap.cache, false)
			return
		}
		if age <= pgStaleMaxAge {
			// SWR：先回旧值不等待，后台单飞刷新，前端补拉拿新值
			s.pgTriggerRefresh()
			pgServe(w, snap.cache, true)
			return
		}
	}
	if ctlDown() && snap.cache != nil {
		// 熔断期回旧缓存（哪怕已失效/太旧），页面先显示、稍后重试恢复；
		// dirty 保持，熔断过后下次请求同步刷新。
		pgServe(w, snap.cache, true)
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
			pgServe(w, snap.cache, false)
			return
		}
		if age <= pgStaleMaxAge {
			// 等锁期间后台刷新已完成或状态已变：按 SWR 回旧+触发刷新。
			// 触发的 goroutine 会等本锁释放后复查，不会重复抓。
			s.pgTriggerRefresh()
			pgServe(w, snap.cache, true)
			return
		}
	}
	payload, err := s.pgFetchAndStore()
	if err != nil {
		if snap.cache != nil {
			pgServe(w, snap.cache, true)
			return
		}
		writeErr(w, 502, err.Error())
		return
	}
	pgServe(w, payload, false)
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
			Name: name, Type: p.Type, Now: p.Now, All: p.All,
		})
	}
	sort.SliceStable(groups, func(i, j int) bool {
		return groups[i].Name == "GLOBAL" && groups[j].Name != "GLOBAL"
	})
	return groups, delays
}
