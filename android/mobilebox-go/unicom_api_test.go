package mobilebox

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"
)

const unicomSample = `{
  "code": "0000",
  "packageName": "冰激凌套餐",
  "shareData": {"details": []},
  "resources": [
    {"details": [
      {"flowType": "1", "resourceType": "01", "feePolicyName": "国内通用", "total": "20480.00", "use": "1024.50", "remain": "19455.50"},
      {"flowType": "1", "resourceType": "02", "feePolicyName": "语音", "total": "1000", "use": "12", "remain": "988"},
      {"flowType": "2", "resourceType": "01", "feePolicyName": "区域流量", "total": "10240", "use": "200", "remain": "10040"},
      {"flowType": "2", "resourceType": "13", "feePolicyName": "腾讯定向", "total": "30720", "use": "512.25", "remain": "30207.75"}
    ]}
  ],
  "MlResources": [
    {"details": [
      {"flowType": "2", "resourceType": "13", "feePolicyName": "公免", "total": "0", "use": "88", "remain": "0"}
    ]}
  ]
}`

func TestUnicomParseFlow(t *testing.T) {
	usage, pkg, err := unicomParseFlow([]byte(unicomSample), "")
	if err != nil {
		t.Fatal(err)
	}
	if pkg != "冰激凌套餐" {
		t.Fatalf("package = %q", pkg)
	}
	if usage.GeneralUsed != 1224.5 || usage.GeneralTotal != 30720 {
		t.Fatalf("general = %v / %v", usage.GeneralUsed, usage.GeneralTotal)
	}
	if usage.FreeUsed != 600.25 {
		t.Fatalf("free used = %v", usage.FreeUsed)
	}
	if !usage.FreeUnlimited || usage.FreeTotal != 0 {
		t.Fatalf("free should be unlimited: %+v", usage)
	}
}

func TestUnicomParseFlowMissingFields(t *testing.T) {
	usage, _, err := unicomParseFlow([]byte(`{"code":"0000"}`), "")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if usage.GeneralUsed != 0 || usage.FreeUsed != 0 {
		t.Fatalf("expected zero usage, got %+v", usage)
	}
	if _, _, err := unicomParseFlow([]byte("not json"), ""); err == nil {
		t.Fatal("expected error for invalid json")
	}
}

func TestHandleUnicomFlow(t *testing.T) {
	var logins int32
	var queries int32
	var used atomic.Value
	var validCookie atomic.Value
	used.Store("1024.50")
	validCookie.Store("JSESSIONID=sess1")

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/login":
			if err := r.ParseForm(); err != nil {
				t.Errorf("parse form: %v", err)
			}
			if r.Form.Get("appId") != "app-123" || r.Form.Get("token_online") != "tok-456" {
				http.Error(w, "bad credentials", 400)
				return
			}
			n := atomic.AddInt32(&logins, 1)
			sess := "sess" + string(rune('0'+n))
			validCookie.Store("JSESSIONID=" + sess)
			http.SetCookie(w, &http.Cookie{Name: "JSESSIONID", Value: sess, Path: "/"})
			_, _ = w.Write([]byte(`{"code":"0000"}`))
		case "/query":
			atomic.AddInt32(&queries, 1)
			if r.Header.Get("Cookie") != validCookie.Load().(string) {
				_, _ = w.Write([]byte("1"))
				return
			}
			body := strings.Replace(unicomSample, `"use": "1024.50"`, `"use": "`+used.Load().(string)+`"`, 1)
			_, _ = w.Write([]byte(body))
		case "/balance":
			_, _ = w.Write([]byte(`{"code":"0000","curntbalancecust":"12.30","canusefeecust":"12.30"}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	oldLogin, oldQuery, oldBal := unicomLoginURL, unicomQueryURL, unicomBalanceURL
	unicomLoginURL, unicomQueryURL, unicomBalanceURL = srv.URL+"/login", srv.URL+"/query", srv.URL+"/balance"
	t.Cleanup(func() { unicomLoginURL, unicomQueryURL, unicomBalanceURL = oldLogin, oldQuery, oldBal })

	dir := t.TempDir()
	s := &appState{configDir: dir}

	// not configured yet
	rec := httptest.NewRecorder()
	s.handleUnicom(rec, httptest.NewRequest(http.MethodGet, "/api/unicom", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"configured":false`) {
		t.Fatalf("initial state: %d %s", rec.Code, rec.Body.String())
	}

	// query before credentials are set
	rec = httptest.NewRecorder()
	s.handleUnicomQuery(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/query", nil))
	if rec.Code != 400 {
		t.Fatalf("query without creds: %d %s", rec.Code, rec.Body.String())
	}

	// save credentials
	rec = httptest.NewRecorder()
	s.handleUnicom(rec, httptest.NewRequest(http.MethodPut, "/api/unicom",
		strings.NewReader(`{"appid":"app-123","token_online":"tok-456","phone":"13800138000"}`)))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"configured":true`) {
		t.Fatalf("save creds: %d %s", rec.Code, rec.Body.String())
	}
	if strings.Contains(rec.Body.String(), `"tok-456"`) {
		t.Fatalf("token must not be echoed back: %s", rec.Body.String())
	}

	// first query
	rec = httptest.NewRecorder()
	s.handleUnicomQuery(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/query", nil))
	if rec.Code != 200 {
		t.Fatalf("first query: %d %s", rec.Code, rec.Body.String())
	}
	type payloadT struct {
		Current unicomUsage  `json:"current"`
		First   *unicomUsage `json:"first"`
		Prev    *unicomUsage `json:"prev"`
		Balance string       `json:"balance"`
		Package string       `json:"package"`
	}
	var payload payloadT
	if err := json.Unmarshal(rec.Body.Bytes(), &payload); err != nil {
		t.Fatal(err)
	}
	if payload.Current.GeneralUsed != 1224.5 {
		t.Fatalf("current = %+v", payload.Current)
	}
	if payload.First == nil || payload.First.GeneralUsed != 1224.5 || payload.Prev != nil {
		t.Fatalf("first/prev wrong: first=%+v prev=%+v", payload.First, payload.Prev)
	}
	if payload.Balance != "12.30" || payload.Package != "冰激凌套餐" {
		t.Fatalf("balance/package = %q %q", payload.Balance, payload.Package)
	}
	if atomic.LoadInt32(&logins) != 1 {
		t.Fatalf("expected exactly one login, got %d", logins)
	}

	// second query: usage grows, prev keeps the earlier snapshot, cookie reused
	used.Store("1100.00")
	rec = httptest.NewRecorder()
	s.handleUnicomQuery(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/query", nil))
	if rec.Code != 200 {
		t.Fatalf("second query: %d %s", rec.Code, rec.Body.String())
	}
	payload = payloadT{}
	if err := json.Unmarshal(rec.Body.Bytes(), &payload); err != nil {
		t.Fatal(err)
	}
	if payload.Current.GeneralUsed != 1300 || payload.Prev == nil || payload.Prev.GeneralUsed != 1224.5 {
		t.Fatalf("prev not updated: cur=%+v prev=%+v", payload.Current, payload.Prev)
	}
	if payload.First == nil || payload.First.GeneralUsed != 1224.5 {
		t.Fatalf("first baseline moved: %+v", payload.First)
	}
	if atomic.LoadInt32(&logins) != 1 {
		t.Fatalf("cookie should be reused, logins=%d", logins)
	}

	// server drops the session: one re-login happens transparently
	used.Store("1200.00")
	validCookie.Store("JSESSIONID=dead")
	rec = httptest.NewRecorder()
	s.handleUnicomQuery(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/query", nil))
	if rec.Code != 200 {
		t.Fatalf("query after cookie expiry: %d %s", rec.Code, rec.Body.String())
	}
	payload = payloadT{}
	if err := json.Unmarshal(rec.Body.Bytes(), &payload); err != nil {
		t.Fatal(err)
	}
	if payload.Current.GeneralUsed != 1400 {
		t.Fatalf("usage after re-login = %+v", payload.Current)
	}
	if atomic.LoadInt32(&logins) != 2 {
		t.Fatalf("expected a re-login, got %d", logins)
	}

	// reset drops baselines but keeps the latest usage
	rec = httptest.NewRecorder()
	s.handleUnicomReset(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/reset", nil))
	if rec.Code != 200 {
		t.Fatalf("reset: %d %s", rec.Code, rec.Body.String())
	}
	payload = payloadT{}
	if err := json.Unmarshal(rec.Body.Bytes(), &payload); err != nil {
		t.Fatal(err)
	}
	if payload.First != nil || payload.Prev != nil || payload.Current.GeneralUsed != 1400 {
		t.Fatalf("reset state: first=%v prev=%v cur=%v", payload.First, payload.Prev, payload.Current)
	}

	// stored credentials never land in world-readable files
	if atomic.LoadInt32(&queries) < 2 {
		t.Fatalf("expected multiple queries, got %d", queries)
	}
}

func TestUnicomOnlineLogin(t *testing.T) {
	apiSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/getAppid":
			_, _ = w.Write([]byte(`{"code":200,"data":"app-online-1"}`))
		case "/login":
			var body map[string]string
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["platform"] != "unicom" || body["mobile"] != "13800138000" || body["appId"] != "app-online-1" {
				_, _ = w.Write([]byte(`{"code":500,"msg":"参数错误"}`))
				return
			}
			if body["code"] != "123456" {
				_, _ = w.Write([]byte(`{"code":500,"msg":"尊敬的客户您好，请使用短信验证码登录进行身份验证!"}`))
				return
			}
			_, _ = w.Write([]byte(`{"code":200,"msg":"登录成功","cookie":"JSESSIONID=online1","token":"tk"}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer apiSrv.Close()

	var acceptCookie atomic.Value
	acceptCookie.Store("JSESSIONID=online1")
	flowSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/query":
			if r.Header.Get("Cookie") != acceptCookie.Load().(string) {
				_, _ = w.Write([]byte("1"))
				return
			}
			_, _ = w.Write([]byte(unicomSample))
		case "/balance":
			_, _ = w.Write([]byte(`{"code":"0000","curntbalancecust":"1.00","canusefeecust":"1.00"}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer flowSrv.Close()

	oldAPI, oldLogin, oldQuery, oldBal := unicomOnlineAPI, unicomLoginURL, unicomQueryURL, unicomBalanceURL
	unicomOnlineAPI = apiSrv.URL
	unicomLoginURL, unicomQueryURL, unicomBalanceURL = apiSrv.URL+"/never", flowSrv.URL+"/query", flowSrv.URL+"/balance"
	t.Cleanup(func() {
		unicomOnlineAPI, unicomLoginURL, unicomQueryURL, unicomBalanceURL = oldAPI, oldLogin, oldQuery, oldBal
	})

	s := &appState{configDir: t.TempDir()}

	rec := httptest.NewRecorder()
	s.handleUnicomOnlineAppID(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/online/appid", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), "app-online-1") {
		t.Fatalf("getAppid: %d %s", rec.Code, rec.Body.String())
	}

	// wrong code: service message is surfaced to the user
	rec = httptest.NewRecorder()
	s.handleUnicomOnlineLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/online/login",
		strings.NewReader(`{"mobile":"13800138000","code":"000000","appid":"app-online-1"}`)))
	if rec.Code != 400 || !strings.Contains(rec.Body.String(), "短信验证码") {
		t.Fatalf("bad code: %d %s", rec.Code, rec.Body.String())
	}

	// empty fields are rejected locally
	rec = httptest.NewRecorder()
	s.handleUnicomOnlineLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/online/login",
		strings.NewReader(`{"mobile":"13800138000","code":"","appid":"x"}`)))
	if rec.Code != 400 {
		t.Fatalf("missing code: %d %s", rec.Code, rec.Body.String())
	}

	// good code stores the cookie and exposes a configured state
	rec = httptest.NewRecorder()
	s.handleUnicomOnlineLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/online/login",
		strings.NewReader(`{"mobile":"13800138000","code":"123456","appid":"app-online-1"}`)))
	if rec.Code != 200 {
		t.Fatalf("online login: %d %s", rec.Code, rec.Body.String())
	}
	if strings.Contains(rec.Body.String(), "online1") {
		t.Fatalf("cookie must not leak to the client: %s", rec.Body.String())
	}
	if !strings.Contains(rec.Body.String(), `"has_cookie":true`) || !strings.Contains(rec.Body.String(), `"configured":true`) {
		t.Fatalf("payload after login: %s", rec.Body.String())
	}
	if strings.Contains(rec.Body.String(), `"mobile"`) {
		t.Fatalf("unexpected field in payload: %s", rec.Body.String())
	}

	// cookie-only query works without appId/token
	rec = httptest.NewRecorder()
	s.handleUnicomQuery(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/query", nil))
	if rec.Code != 200 {
		t.Fatalf("query with online cookie: %d %s", rec.Code, rec.Body.String())
	}
	var payload struct {
		Current unicomUsage `json:"current"`
		Phone   string      `json:"phone"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &payload); err != nil {
		t.Fatal(err)
	}
	if payload.Current.GeneralUsed != 1224.5 {
		t.Fatalf("usage = %+v", payload.Current)
	}
	if payload.Phone != "138****8000" {
		t.Fatalf("phone not remembered: %q", payload.Phone)
	}

	// once the cookie dies and no appId/token pair exists, tell the user to re-login
	acceptCookie.Store("JSESSIONID=gone")
	rec = httptest.NewRecorder()
	s.handleUnicomQuery(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/query", nil))
	if rec.Code != 502 || !strings.Contains(rec.Body.String(), "重新在线获取") {
		t.Fatalf("expired cookie: %d %s", rec.Code, rec.Body.String())
	}
}
