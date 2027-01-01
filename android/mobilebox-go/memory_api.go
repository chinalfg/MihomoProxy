package mobilebox

import (
	"encoding/json"
	"math"
	"net/http"
	"runtime"
	"runtime/debug"
	"strings"
	"sync"
	"time"
)

const (
	memModeOff      = "off"
	memModeBalanced = "balanced"
	memModeLow      = "low"
)

func normalizeMemoryMode(v any) string {
	raw, _ := v.(string)
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case memModeOff:
		return memModeOff
	case memModeLow:
		return memModeLow
	default:
		return memModeBalanced
	}
}

func memoryModeLabel(mode string) string {
	switch normalizeMemoryMode(mode) {
	case memModeOff:
		return "关闭"
	case memModeLow:
		return "省内存"
	default:
		return "均衡"
	}
}

// memoryMode returns the persisted Go runtime memory profile. New installs
// and old state files default to "balanced".
func (s *appState) memoryMode() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return normalizeMemoryMode(s.profileState["memory_mode"])
}

// applyMemoryProfile tunes the Go garbage collector at runtime. A lower GC
// percentage trades a little CPU for a smaller heap; the soft memory limit
// keeps the core from growing without bound on phones with tight RAM.
func applyMemoryProfile(mode string) {
	switch normalizeMemoryMode(mode) {
	case memModeOff:
		debug.SetGCPercent(100)
		debug.SetMemoryLimit(math.MaxInt64)
	case memModeLow:
		debug.SetGCPercent(40)
		debug.SetMemoryLimit(160 << 20)
	default:
		debug.SetGCPercent(70)
		debug.SetMemoryLimit(224 << 20)
	}
}

func releaseOSMemory() {
	runtime.GC()
	debug.FreeOSMemory()
}

// ReleaseMemory is exported to the Android host so it can ask the runtime to
// hand unused heap pages back when the app goes to the background or the
// system reports memory pressure.
func ReleaseMemory() {
	go releaseOSMemory()
}

var memJanitorOnce sync.Once

func (s *appState) startMemoryJanitor() {
	memJanitorOnce.Do(func() {
		go func() {
			ticker := time.NewTicker(2 * time.Minute)
			defer ticker.Stop()
			for range ticker.C {
				// Only trim aggressively in low-memory mode while the core is up.
				if s.memoryMode() == memModeLow && s.isRunning() {
					releaseOSMemory()
				}
				// 订阅自动更新搭这个现成的 2 分钟 ticker，不新增轮询；
				// 到期判断与失败退避在 maybeAutoRefreshProfiles 里。
				s.maybeAutoRefreshProfiles(time.Now())
			}
		}()
	})
}

// handleMemoryMode serves GET/PUT /api/memory-mode. The chosen profile is
// persisted and applied to the running Go runtime immediately.
func (s *appState) handleMemoryMode(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		mode := s.memoryMode()
		writeJSON(w, 200, map[string]any{
			"mode":    mode,
			"label":   memoryModeLabel(mode),
			"rss_mib": selfRSSKB() / 1024,
		})
	case http.MethodPut:
		var body struct {
			Mode string `json:"mode"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		mode := strings.ToLower(strings.TrimSpace(body.Mode))
		if mode != memModeOff && mode != memModeBalanced && mode != memModeLow {
			writeErr(w, 400, "不支持的内存模式（仅支持 off / balanced / low）")
			return
		}
		s.mu.Lock()
		if s.profileState == nil {
			s.profileState = map[string]any{}
		}
		s.profileState["memory_mode"] = mode
		s.saveState()
		s.mu.Unlock()
		applyMemoryProfile(mode)
		if mode != memModeOff {
			go releaseOSMemory()
		}
		s.appendLog("info", "[app] memory mode -> "+mode)
		writeJSON(w, 200, map[string]any{
			"mode":    mode,
			"label":   memoryModeLabel(mode),
			"rss_mib": selfRSSKB() / 1024,
		})
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

// handleMemoryRelease serves POST /api/memory/release: run a full GC and
// return unused heap pages to the OS right away.
func (s *appState) handleMemoryRelease(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	releaseOSMemory()
	writeJSON(w, 200, map[string]any{"ok": true, "rss_mib": selfRSSKB() / 1024})
}
