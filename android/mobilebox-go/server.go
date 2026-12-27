package mobilebox

import (
	"crypto/subtle"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"mime"
	"net"
	"net/http"
	"path/filepath"
	"strings"
	"time"
)

func (s *appState) listen() error {
	var lastErr error
	for port := 18080; port <= 18090; port++ {
		addr := fmt.Sprintf("%s:%d", httpHost, port)
		ln, err := net.Listen("tcp4", addr)
		if err != nil {
			lastErr = err
			continue
		}
		s.mu.Lock()
		s.port = port
		s.server = &http.Server{
			Handler:           http.HandlerFunc(s.route),
			ReadHeaderTimeout: 10 * time.Second,
			IdleTimeout:       60 * time.Second,
			// 不设 WriteTimeout：订阅导入/运营商查询等长操作合法耗时数十秒
		}
		s.mu.Unlock()
		go func(l net.Listener, srv *http.Server) {
			_ = srv.Serve(l)
		}(ln, s.server)
		return nil
	}
	return fmt.Errorf("cannot listen on local port: %w", lastErr)
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func writeErr(w http.ResponseWriter, status int, msg string) {
	writeJSON(w, status, map[string]any{"detail": msg})
}

// apiAuthorized checks the per-process token on /api/* requests so other apps
// on the device cannot read subscriptions or change settings over loopback.
func (s *appState) apiAuthorized(r *http.Request) bool {
	s.mu.Lock()
	want := s.apiToken
	s.mu.Unlock()
	if want == "" {
		return true
	}
	got := r.Header.Get("X-API-Token")
	if got == "" {
		if auth := r.Header.Get("Authorization"); strings.HasPrefix(auth, "Bearer ") {
			got = strings.TrimPrefix(auth, "Bearer ")
		}
	}
	return subtle.ConstantTimeCompare([]byte(got), []byte(want)) == 1
}

func (s *appState) route(w http.ResponseWriter, r *http.Request) {
	path := r.URL.Path
	method := r.Method
	if strings.HasPrefix(path, "/api/") && !s.apiAuthorized(r) {
		writeErr(w, 401, "未授权：缺少或错误的 API 令牌")
		return
	}
	switch {
	case path == "/":
		s.serveStatic(w, "index.html")
	case strings.HasPrefix(path, "/static/"):
		s.serveStatic(w, strings.TrimPrefix(path, "/static/"))
	case path == "/api/overview" && method == http.MethodGet:
		writeJSON(w, 200, s.overview())
	case path == "/api/traffic-summary" && method == http.MethodGet:
		// 首页实时流量：不走 overview 的 10 秒缓存，直接读内核累计量
		conns := s.ctlGetConnSummary()
		writeJSON(w, 200, map[string]any{
			"downloadTotal": conns.downloadTotal,
			"uploadTotal":   conns.uploadTotal,
			"connections":   conns.count,
		})
	case path == "/api/connections" && method == http.MethodGet:
		s.handleConnections(w, r)
	case path == "/api/egress" && method == http.MethodGet:
		refresh := r.URL.Query().Get("refresh") == "1"
		writeJSON(w, 200, s.egress(refresh))
	case strings.HasPrefix(path, "/api/core/") && method == http.MethodPost:
		s.handleCoreAction(w, strings.TrimPrefix(path, "/api/core/"))
	case path == "/api/logs" && method == http.MethodGet:
		s.handleLogs(w, r)
	case path == "/api/tun-stack" && (method == http.MethodGet || method == http.MethodPut):
		s.handleTunStack(w, r)
	case path == "/api/cores" && method == http.MethodGet:
		s.handleCores(w, r)
	case path == "/api/cores/import" && method == http.MethodPost:
		s.handleCoreImport(w, r)
	case path == "/api/cores/current" && (method == http.MethodPut || method == http.MethodPost):
		s.handleCoreCurrent(w, r)
	case strings.HasPrefix(path, "/api/cores/") && method == http.MethodDelete:
		s.handleCoreDelete(w, r, strings.TrimPrefix(path, "/api/cores/"))
	case path == "/api/host-override" && (method == http.MethodGet || method == http.MethodPut):
		s.handleHostOverride(w, r)
	case path == "/api/kernel-settings" && (method == http.MethodGet || method == http.MethodPut || method == http.MethodPost):
		s.handleKernelSettings(w, r)
	case path == "/api/delay-probe" && (method == http.MethodGet || method == http.MethodPut):
		s.handleDelayProbe(w, r)
	case path == "/api/memory-mode" && (method == http.MethodGet || method == http.MethodPut):
		s.handleMemoryMode(w, r)
	case path == "/api/memory/release" && method == http.MethodPost:
		s.handleMemoryRelease(w, r)
	case path == "/api/profiles" && method == http.MethodGet:
		writeJSON(w, 200, s.listProfiles())
	case path == "/api/profiles/import" && method == http.MethodPost:
		s.handleImport(w, r)
	case path == "/api/override" && (method == http.MethodGet || method == http.MethodPut):
		s.handleOverride(w, r)
	case path == "/api/global-rules" && (method == http.MethodGet || method == http.MethodPut):
		s.handleGlobalRules(w, r)
	case path == "/api/resources" && (method == http.MethodGet || method == http.MethodPut):
		s.handleResources(w, r)
	case path == "/api/resources/script/check" && method == http.MethodPost:
		s.handleScriptCheck(w, r)
	case path == "/api/resources/script/fetch" && method == http.MethodPost:
		s.handleScriptFetch(w, r)
	case path == "/api/resources/icons/fetch" && method == http.MethodPost:
		s.handleIconSetFetch(w, r)
	case strings.HasPrefix(path, "/api/mihomo/"):
		s.handleMihomoProxy(w, r)
	case strings.HasPrefix(path, "/api/profiles/"):
		s.handleProfile(w, r)
	case path == "/api/telecom" && (method == http.MethodGet || method == http.MethodPut):
		s.handleTelecom(w, r)
	case path == "/api/telecom/query" && method == http.MethodPost:
		s.handleTelecomQuery(w, r)
	case path == "/api/telecom/reset" && method == http.MethodPost:
		s.handleTelecomReset(w, r)
	case path == "/api/telecom/sms/send" && method == http.MethodPost:
		s.handleTelecomSMSSend(w, r)
	case path == "/api/telecom/sms/login" && method == http.MethodPost:
		s.handleTelecomSMSLogin(w, r)
	case path == "/api/unicom" && (method == http.MethodGet || method == http.MethodPut):
		s.handleUnicom(w, r)
	case path == "/api/unicom/query" && method == http.MethodPost:
		s.handleUnicomQuery(w, r)
	case path == "/api/unicom/reset" && method == http.MethodPost:
		s.handleUnicomReset(w, r)
	case path == "/api/unicom/online/appid" && method == http.MethodPost:
		s.handleUnicomOnlineAppID(w, r)
	case path == "/api/unicom/online/login" && method == http.MethodPost:
		s.handleUnicomOnlineLogin(w, r)
	case path == "/api/unicom/overlay" && (method == http.MethodGet || method == http.MethodPut):
		s.handleOverlay(w, r)
	case path == "/api/unicom/overlay/toggle" && method == http.MethodPost:
		s.handleOverlayToggle(w, r)
	case path == "/api/unicom/overlay/query" && method == http.MethodPost:
		s.handleOverlayQuery(w, r)
	case path == "/api/quota" && method == http.MethodGet:
		writeJSON(w, 200, s.quotaPayload())
	case path == "/api/quota/refresh" && method == http.MethodPost:
		s.handleQuotaRefresh(w)
	case path == "/api/quota/manual" && method == http.MethodPost:
		s.handleQuotaManual(w, r)
	default:
		writeErr(w, 404, "Not Found")
	}
}

func (s *appState) serveStatic(w http.ResponseWriter, name string) {
	name = strings.TrimPrefix(name, "/")
	if name == "" || strings.Contains(name, "..") || s.webFS == nil {
		writeErr(w, 404, "Not Found")
		return
	}
	data, err := fs.ReadFile(s.webFS, name)
	if err != nil {
		writeErr(w, 404, "Not Found")
		return
	}
	if ct := mime.TypeByExtension(filepath.Ext(name)); ct != "" {
		w.Header().Set("Content-Type", ct)
	}
	w.Header().Set("Cache-Control", "no-cache")
	_, _ = w.Write(data)
}

// keep errors import used in this file for future guards
var _ = errors.New
var _ = time.Second
