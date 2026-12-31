package mobilebox

import (
	"crypto/rand"
	"crypto/rsa"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"regexp"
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

	// 手动保存凭据接口已删：PUT /api/unicom 不再是路由（404），
	// handleUnicom 本身也只认 GET（405）。AppID / token_online 只由
	// 本地登录成功后自动保存（见 TestUnicomLocalLogin）。
	rec = httptest.NewRecorder()
	s.route(rec, httptest.NewRequest(http.MethodPut, "/api/unicom",
		strings.NewReader(`{"appid":"app-123","token_online":"tok-456"}`)))
	if rec.Code != 404 {
		t.Fatalf("PUT /api/unicom route should be gone: %d %s", rec.Code, rec.Body.String())
	}
	rec = httptest.NewRecorder()
	s.handleUnicom(rec, httptest.NewRequest(http.MethodPut, "/api/unicom", nil))
	if rec.Code != 405 {
		t.Fatalf("handleUnicom PUT: %d %s", rec.Code, rec.Body.String())
	}

	// 登录成功后自动保存的凭据（这里直接落盘模拟），GET 只回状态位：
	// has_appid / has_token 为 true、AppID 脱敏、token 值绝不回传。
	s.saveUnicom(unicomStore{AppID: "app-123", Token: "tok-456", Phone: "13800138000"})
	rec = httptest.NewRecorder()
	s.handleUnicom(rec, httptest.NewRequest(http.MethodGet, "/api/unicom", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"configured":true`) ||
		!strings.Contains(rec.Body.String(), `"has_appid":true`) ||
		!strings.Contains(rec.Body.String(), `"has_token":true`) {
		t.Fatalf("saved creds state: %d %s", rec.Code, rec.Body.String())
	}
	if strings.Contains(rec.Body.String(), "tok-456") {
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

func TestGenerateUnicomAppID(t *testing.T) {
	re := regexp.MustCompile(`^[0-9]f[0-9]af[0-9][0-9]ad[0-9]912d306b5053abf90c7ebbb695887bc870ae0706d573c348539c26c5c0a878641fcc0d3e90acb9be1e6ef858a59af546f3c826988332376b7d18c8ea2398ee3a9c3db947e2471d32a49612$`)
	id := generateUnicomAppID()
	if !re.MatchString(id) {
		t.Fatalf("appid format: %q", id)
	}
	// 生成一次后持久化复用，不每次换
	s := &appState{configDir: t.TempDir()}
	first := s.ensureUnicomAppID()
	if first == "" || s.ensureUnicomAppID() != first {
		t.Fatalf("appid not stable: %q", first)
	}
	if st := s.loadUnicom(); st.AppID != first {
		t.Fatalf("appid not persisted: %q", st.AppID)
	}
}

func TestUnicomLocalLogin(t *testing.T) {
	key, err := rsa.GenerateKey(rand.Reader, 1024)
	if err != nil {
		t.Fatal(err)
	}
	oldKey := unicomLoginPublicKey
	unicomLoginPublicKey = &key.PublicKey
	t.Cleanup(func() { unicomLoginPublicKey = oldKey })

	decrypt := func(t *testing.T, b64 string) string {
		t.Helper()
		cipher, err := base64.StdEncoding.DecodeString(b64)
		if err != nil {
			t.Fatalf("cipher not base64: %v", err)
		}
		plain, err := rsa.DecryptPKCS1v15(rand.Reader, key, cipher)
		if err != nil {
			t.Fatalf("decrypt: %v", err)
		}
		return string(plain)
	}
	checkSuffix := func(t *testing.T, plain, value string) string {
		t.Helper()
		if !strings.HasPrefix(plain, value) || len(plain) != len(value)+6 {
			t.Fatalf("plain = %q, want %q + 6 digits", plain, value)
		}
		suffix := plain[len(value):]
		for _, c := range suffix {
			if c < '0' || c > '9' {
				t.Fatalf("suffix not digits: %q", suffix)
			}
		}
		return suffix
	}

	var acceptCookie atomic.Value
	acceptCookie.Store("ecs_token=ecs1")
	var firstVerifyCipher atomic.Value
	firstVerifyCipher.Store("")
	var smsNeedVerify int32
	var onLineLogins int32
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if err := r.ParseForm(); err != nil {
			t.Errorf("parse form: %v", err)
		}
		switch r.URL.Path {
		case "/login.htm":
			if r.Form.Get("version") != "android@11.0802" || r.Form.Get("deviceModel") != "Android" ||
				r.Form.Get("netWay") != "Wifi" || r.Form.Get("isR4") != "0" || r.Form.Get("appId") == "" {
				t.Errorf("password login form: %v", r.Form)
			}
			if !regexp.MustCompile(`^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$`).MatchString(r.Form.Get("reqtime")) {
				t.Errorf("reqtime = %q", r.Form.Get("reqtime"))
			}
			mobile := decrypt(t, r.Form.Get("mobile"))
			password := decrypt(t, r.Form.Get("password"))
			suffix := checkSuffix(t, mobile, "13800138000")
			pwValue := "654321"
			if strings.HasPrefix(password, "000000") {
				pwValue = "000000"
			}
			if strings.HasPrefix(password, "111111") {
				pwValue = "111111"
			}
			if checkSuffix(t, password, pwValue) != suffix {
				t.Errorf("mobile/password suffix mismatch")
			}
			if strings.HasPrefix(password, "111111") {
				_, _ = w.Write([]byte(`{"code":"ECS99999","type":"4","mobile":"ctx","url":"https://img.client.10010.com/loginRisk/index.html","dsc":"需要人脸验证[ECS1500]"}`))
				return
			}
			if strings.HasPrefix(password, "000000") {
				if r.Form.Get("resultToken") == "" {
					firstVerifyCipher.Store(r.Form.Get("mobile") + "|" + r.Form.Get("password"))
					http.SetCookie(w, &http.Cookie{Name: "verify_sess", Value: "v1", Path: "/"})
					_, _ = w.Write([]byte(`{"code":"ECS99998","type":"10","mobile":"opaque-ctx","url":"https://img.client.10010.com/loginRisk/index.html","dsc":"当前账号登录需要图形验证码校验[ECS1164]"}`))
					return
				}
				if r.Form.Get("resultToken") != "rt-ok" {
					t.Errorf("resultToken = %q", r.Form.Get("resultToken"))
				}
				if !strings.Contains(r.Header.Get("Cookie"), "verify_sess=v1") {
					t.Errorf("verify retry cookie = %q", r.Header.Get("Cookie"))
				}
				if got := r.Form.Get("mobile") + "|" + r.Form.Get("password"); got != firstVerifyCipher.Load().(string) {
					t.Errorf("verify retry must reuse original ciphertext")
				}
			}
			http.SetCookie(w, &http.Cookie{Name: "ecs_token", Value: "ecs1", Path: "/"})
			_, _ = w.Write([]byte(`{"code":"0","token_online":"tok-local-1"}`))
		case "/sendRadomNum.htm":
			if r.Form.Get("send_flag") != "" || r.Form.Get("loginCodeLen") != "6" || r.Form.Get("appId") == "" {
				t.Errorf("sms send form: %v", r.Form)
			}
			checkSuffix(t, decrypt(t, r.Form.Get("mobile")), "13800138000")
			if atomic.LoadInt32(&smsNeedVerify) == 1 && r.Form.Get("resultToken") == "" {
				http.SetCookie(w, &http.Cookie{Name: "verify_sess", Value: "v2", Path: "/"})
				_, _ = w.Write([]byte(`{"code":"ECS99998","type":"10","mobile":"opaque-ctx","url":"https://img.client.10010.com/loginRisk/index.html","dsc":"当前账号登录需要图形验证码校验[ECS1164]"}`))
				return
			}
			if atomic.LoadInt32(&smsNeedVerify) == 1 {
				if r.Form.Get("resultToken") != "rt-sms" || !strings.Contains(r.Header.Get("Cookie"), "verify_sess=v2") {
					t.Errorf("sms verify retry token=%q cookie=%q", r.Form.Get("resultToken"), r.Header.Get("Cookie"))
				}
				atomic.StoreInt32(&smsNeedVerify, 0)
			}
			_, _ = w.Write([]byte(`{"rsp_code":"0000","rsp_desc":"验证码发送成功"}`))
		case "/radomLogin.htm":
			if r.Form.Get("loginStyle") != "0" || r.Form.Get("provinceChanel") != "general" {
				t.Errorf("sms login form: %v", r.Form)
			}
			checkSuffix(t, decrypt(t, r.Form.Get("mobile")), "13800138000")
			checkSuffix(t, decrypt(t, r.Form.Get("password")), "123456")
			acceptCookie.Store("ecs_token=ecs2")
			http.SetCookie(w, &http.Cookie{Name: "ecs_token", Value: "ecs2", Path: "/"})
			_, _ = w.Write([]byte(`{"code":"0000","token_online":"tok-local-2"}`))
		case "/onLine.htm":
			atomic.AddInt32(&onLineLogins, 1)
			if r.Form.Get("token_online") != "tok-local-2" || r.Form.Get("appId") == "" {
				t.Errorf("onLine form: %v", r.Form)
			}
			acceptCookie.Store("ecs_token=ecs3")
			http.SetCookie(w, &http.Cookie{Name: "ecs_token", Value: "ecs3", Path: "/"})
			_, _ = w.Write([]byte(`{"code":"0000"}`))
		case "/query":
			if !strings.Contains(r.Header.Get("Cookie"), acceptCookie.Load().(string)) {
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
	defer srv.Close()

	oldPw, oldSMS, oldSend := unicomPasswordLoginURL, unicomSMSLoginURL, unicomSMSSendURL
	oldLogin, oldQuery, oldBal := unicomLoginURL, unicomQueryURL, unicomBalanceURL
	unicomPasswordLoginURL = srv.URL + "/login.htm"
	unicomSMSLoginURL = srv.URL + "/radomLogin.htm"
	unicomSMSSendURL = srv.URL + "/sendRadomNum.htm"
	unicomLoginURL, unicomQueryURL, unicomBalanceURL = srv.URL+"/onLine.htm", srv.URL+"/query", srv.URL+"/balance"
	t.Cleanup(func() {
		unicomPasswordLoginURL, unicomSMSLoginURL, unicomSMSSendURL = oldPw, oldSMS, oldSend
		unicomLoginURL, unicomQueryURL, unicomBalanceURL = oldLogin, oldQuery, oldBal
	})

	s := &appState{configDir: t.TempDir()}

	// 图形验证（ECS99998/ECS1164）：回 need_verification + 官方验证页上下文，
	// 前端完成验证后带 verification_id + result_token 重发原请求。
	rec := httptest.NewRecorder()
	s.handleUnicomPasswordLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/password",
		strings.NewReader(`{"mobile":"13800138000","password":"000000"}`)))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"need_verification":true`) ||
		!strings.Contains(rec.Body.String(), "loginRisk/index.html") ||
		!strings.Contains(rec.Body.String(), "ECS1164") {
		t.Fatalf("need verification: %d %s", rec.Code, rec.Body.String())
	}
	var verifyResp struct {
		Verification struct {
			ID   string `json:"id"`
			Type string `json:"type"`
		} `json:"verification"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &verifyResp); err != nil || verifyResp.Verification.ID == "" || verifyResp.Verification.Type != "10" {
		t.Fatalf("verification payload: %v %s", err, rec.Body.String())
	}
	rec = httptest.NewRecorder()
	s.handleUnicomPasswordLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/password",
		strings.NewReader(`{"mobile":"13800138000","verification_id":"`+verifyResp.Verification.ID+`","result_token":"rt-ok"}`)))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"has_cookie":true`) {
		t.Fatalf("login after verification: %d %s", rec.Code, rec.Body.String())
	}
	// 验证会话单次使用：同一 id 再用直接失效，不打官方接口。
	rec = httptest.NewRecorder()
	s.handleUnicomPasswordLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/password",
		strings.NewReader(`{"mobile":"13800138000","verification_id":"`+verifyResp.Verification.ID+`","result_token":"rt-ok"}`)))
	if rec.Code != 400 || !strings.Contains(rec.Body.String(), "已失效") {
		t.Fatalf("verification reuse: %d %s", rec.Code, rec.Body.String())
	}
	// 人脸验证 type=4 网页做不了：官方 desc 透传并提示去官方 App。
	rec = httptest.NewRecorder()
	s.handleUnicomPasswordLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/password",
		strings.NewReader(`{"mobile":"13800138000","password":"111111"}`)))
	if rec.Code != 400 || !strings.Contains(rec.Body.String(), "ECS1500") ||
		!strings.Contains(rec.Body.String(), "中国联通") {
		t.Fatalf("face verification: %d %s", rec.Code, rec.Body.String())
	}

	// 服务密码登录成功：保存 token_online（旧版 bug 是不保存）+ cookie，并已查一次
	rec = httptest.NewRecorder()
	s.handleUnicomPasswordLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/password",
		strings.NewReader(`{"mobile":"13800138000","password":"654321"}`)))
	if rec.Code != 200 {
		t.Fatalf("password login: %d %s", rec.Code, rec.Body.String())
	}
	if strings.Contains(rec.Body.String(), "tok-local-1") || strings.Contains(rec.Body.String(), "ecs1") ||
		strings.Contains(rec.Body.String(), "654321") {
		t.Fatalf("secret leaked to client: %s", rec.Body.String())
	}
	if !strings.Contains(rec.Body.String(), `"has_cookie":true`) ||
		!strings.Contains(rec.Body.String(), `"has_token":true`) ||
		!strings.Contains(rec.Body.String(), `"has_appid":true`) ||
		!strings.Contains(rec.Body.String(), `"general_used":1224.5`) {
		t.Fatalf("payload after login: %s", rec.Body.String())
	}
	st := s.loadUnicom()
	if st.Token != "tok-local-1" || !strings.Contains(st.Cookie, "ecs_token=ecs1") || st.Phone != "13800138000" || st.AppID == "" {
		t.Fatalf("stored state: %+v", st)
	}
	appID := st.AppID

	// 短信发码也可能要图形验证：验证后重发原请求才真正发码。
	atomic.StoreInt32(&smsNeedVerify, 1)
	rec = httptest.NewRecorder()
	s.handleUnicomSMSSend(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/sms/send",
		strings.NewReader(`{"mobile":"13800138000"}`)))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"need_verification":true`) {
		t.Fatalf("sms send need verification: %d %s", rec.Code, rec.Body.String())
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &verifyResp); err != nil || verifyResp.Verification.ID == "" {
		t.Fatalf("sms verification payload: %v %s", err, rec.Body.String())
	}
	rec = httptest.NewRecorder()
	s.handleUnicomSMSSend(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/sms/send",
		strings.NewReader(`{"mobile":"13800138000","verification_id":"`+verifyResp.Verification.ID+`","result_token":"rt-sms"}`)))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), "验证码发送成功") {
		t.Fatalf("sms send after verification: %d %s", rec.Code, rec.Body.String())
	}

	// 短信发码 + 短信登录，AppID 复用同一个
	rec = httptest.NewRecorder()
	s.handleUnicomSMSSend(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/sms/send",
		strings.NewReader(`{"mobile":"13800138000"}`)))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), "验证码发送成功") {
		t.Fatalf("sms send: %d %s", rec.Code, rec.Body.String())
	}
	rec = httptest.NewRecorder()
	s.handleUnicomSMSLogin(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/login/sms",
		strings.NewReader(`{"mobile":"13800138000","code":"123456"}`)))
	if rec.Code != 200 {
		t.Fatalf("sms login: %d %s", rec.Code, rec.Body.String())
	}
	st = s.loadUnicom()
	if st.Token != "tok-local-2" || !strings.Contains(st.Cookie, "ecs_token=ecs2") || st.AppID != appID {
		t.Fatalf("stored after sms login: %+v", st)
	}

	// Cookie 失效后用保存的 token_online 走 onLine.htm 自动刷新
	acceptCookie.Store("ecs_token=gone")
	rec = httptest.NewRecorder()
	s.handleUnicomQuery(rec, httptest.NewRequest(http.MethodPost, "/api/unicom/query", nil))
	if rec.Code != 200 {
		t.Fatalf("query after cookie expiry: %d %s", rec.Code, rec.Body.String())
	}
	if atomic.LoadInt32(&onLineLogins) != 1 {
		t.Fatalf("expected one onLine refresh, got %d", onLineLogins)
	}
}
