package mobilebox

import (
	"bytes"
	"crypto/rand"
	"crypto/rsa"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"
)

// Endpoints of the China Unicom "手机营业厅" (app) flow query. These are the
// same public interfaces used by FlowLite / unicom style projects; they may
// change when the app updates.
var (
	unicomLoginURL   = "https://m.client.10010.com/mobileService/onLine.htm"
	unicomQueryURL   = "https://m.client.10010.com/servicequerybusiness/operationservice/queryOcsPackageFlowLeftContentRevisedInJune"
	unicomBalanceURL = "https://m.client.10010.com/servicequerybusiness/balancenew/accountBalancenew.htm"
	// 本地直连联通官方登录接口（服务密码 / 短信验证码），不经任何第三方。
	unicomPasswordLoginURL = "https://m.client.10010.com/mobileService/login.htm"
	unicomSMSLoginURL      = "https://m.client.10010.com/mobileService/radomLogin.htm"
	unicomSMSSendURL       = "https://m.client.10010.com/mobileService/sendRadomNum.htm"
	unicomDebugHook        func(kind, url string) // tests only
)

const (
	unicomUA        = "Mozilla/5.0 (iPhone; CPU iPhone OS 15_0 like Mac OS X) AppleWebKit/605.1.15"
	unicomCookieTTL = 7200 // refresh login after 2h
	unicomCookieMin = 600  // refresh when less than 10min left
)

var errUnicomCookie = errors.New("登录状态已失效")

// unicomUsage is one aggregation of the operator's flow buckets, in MB.
type unicomUsage struct {
	GeneralUsed   float64 `json:"general_used"`
	GeneralTotal  float64 `json:"general_total"`
	FreeUsed      float64 `json:"free_used"`
	FreeTotal     float64 `json:"free_total"`
	FreeUnlimited bool    `json:"free_unlimited"`
	At            int64   `json:"at"`
}

// unicomStore is persisted at config/unicom.json.
type unicomStore struct {
	AppID     string       `json:"appid"`
	Token     string       `json:"token_online"`
	Phone     string       `json:"phone"`
	Cookie    string       `json:"cookie"`
	CookieAt  int64        `json:"cookie_at"`
	QueriedAt int64        `json:"queried_at"`
	Package   string       `json:"package"`
	Balance   string       `json:"balance"`
	First     *unicomUsage `json:"first"`
	Prev      *unicomUsage `json:"prev"`
	Current   *unicomUsage `json:"current"`
	LastError string       `json:"last_error"`
}

func (s *appState) unicomFile() string {
	return filepath.Join(s.configDir, "unicom.json")
}

func (s *appState) loadUnicom() unicomStore {
	var st unicomStore
	if s.configDir == "" {
		return st
	}
	if raw, err := os.ReadFile(s.unicomFile()); err == nil {
		_ = json.Unmarshal(raw, &st)
	}
	return st
}

func (s *appState) saveUnicom(st unicomStore) {
	if s.configDir == "" {
		return
	}
	raw, err := json.MarshalIndent(st, "", "  ")
	if err != nil {
		return
	}
	_ = os.MkdirAll(s.configDir, 0o700)
	s.writeFileAtomic(s.unicomFile(), raw)
}

func maskSecret(v string, keep int) string {
	if v == "" {
		return ""
	}
	r := []rune(v)
	if len(r) <= keep*2 {
		if len(r) <= 2 {
			return strings.Repeat("*", len(r))
		}
		return string(r[:1]) + strings.Repeat("*", len(r)-2) + string(r[len(r)-1:])
	}
	return string(r[:keep]) + "…" + string(r[len(r)-keep:])
}

func maskPhone(v string) string {
	v = strings.TrimSpace(v)
	if len(v) < 7 {
		return v
	}
	return v[:3] + "****" + v[len(v)-4:]
}

func (s *appState) unicomPayload(st unicomStore) map[string]any {
	now := time.Now().Unix()
	fresh := st.Cookie != "" && now-st.CookieAt < unicomCookieTTL-unicomCookieMin
	return map[string]any{
		"configured":   (st.AppID != "" && st.Token != "") || st.Cookie != "",
		"has_cookie":   st.Cookie != "",
		"appid":        maskSecret(st.AppID, 4),
		"has_appid":    st.AppID != "",
		"has_token":    st.Token != "",
		"phone":        maskPhone(st.Phone),
		"cookie_fresh": fresh,
		"cookie_at":    st.CookieAt,
		"queried_at":   st.QueriedAt,
		"package":      st.Package,
		"balance":      st.Balance,
		"error":        st.LastError,
		"current":      st.Current,
		"first":        st.First,
		"prev":         st.Prev,
	}
}

// handleUnicom 只读：AppID 与 token_online 由本地登录（服务密码 / 短信）
// 成功后自动保存，不再提供手动填写凭据的入口。payload 只回脱敏 AppID 与
// has_appid / has_token 状态位，绝不回传 token 值。
func (s *appState) handleUnicom(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	s.unicomMu.Lock()
	st := s.loadUnicom()
	s.unicomMu.Unlock()
	writeJSON(w, 200, s.unicomPayload(st))
}

func (s *appState) handleUnicomQuery(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	// 网络查询期间不持 unicomMu：否则页面的 GET /api/unicom 会跟着卡住，
	// 运营商接口慢时整页一直「正在读取…」。
	s.unicomMu.Lock()
	st := s.loadUnicom()
	s.unicomMu.Unlock()
	if st.Cookie == "" && (st.AppID == "" || st.Token == "") {
		writeErr(w, 400, "请先用服务密码或短信验证码登录联通")
		return
	}
	if err := s.unicomDoQuery(&st); err != nil {
		st.LastError = err.Error()
		s.unicomMu.Lock()
		s.saveUnicom(st)
		s.unicomMu.Unlock()
		writeErr(w, 502, err.Error())
		return
	}
	s.unicomMu.Lock()
	s.saveUnicom(st)
	s.unicomMu.Unlock()
	writeJSON(w, 200, s.unicomPayload(st))
}

func (s *appState) handleUnicomReset(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	s.unicomMu.Lock()
	st := s.loadUnicom()
	st.First = nil
	st.Prev = nil
	st.LastError = ""
	s.saveUnicom(st)
	s.unicomMu.Unlock()
	writeJSON(w, 200, s.unicomPayload(st))
}

// ---------------------------------------------------------------- query flow

func (s *appState) unicomDoQuery(st *unicomStore) error {
	now := time.Now().Unix()
	login := newUnicomClient(false)
	query := newUnicomClient(true)

	hasCreds := st.AppID != "" && st.Token != ""
	if st.Cookie == "" {
		if !hasCreds {
			return errors.New("登录状态已失效，请重新登录联通")
		}
		cookie, err := unicomLogin(login, st.AppID, st.Token)
		if err != nil {
			return err
		}
		st.Cookie, st.CookieAt = cookie, now
	} else if hasCreds && now-st.CookieAt >= unicomCookieTTL-unicomCookieMin {
		// only AppID/token_online credentials can be refreshed silently; a
		// cookie without a token waits for the user to log in again
		cookie, err := unicomLogin(login, st.AppID, st.Token)
		if err == nil {
			st.Cookie, st.CookieAt = cookie, now
		}
	}

	raw, err := unicomFetchFlow(query, st.Cookie)
	if errors.Is(err, errUnicomCookie) {
		if !hasCreds {
			return errors.New("Cookie 已失效，请重新登录联通")
		}
		cookie, lerr := unicomLogin(login, st.AppID, st.Token)
		if lerr != nil {
			return lerr
		}
		st.Cookie, st.CookieAt = cookie, now
		raw, err = unicomFetchFlow(query, cookie)
	}
	if err != nil {
		return err
	}
	usage, pkg, err := unicomParseFlow(raw, st.Phone)
	if err != nil {
		return err
	}
	usage.At = now
	if pkg != "" {
		st.Package = pkg
	}
	if bal, err := unicomBalance(query, st.Cookie); err == nil && bal != "" {
		st.Balance = bal
	}
	prev := st.Current
	if st.First == nil {
		first := usage
		st.First = &first
	}
	cur := usage
	st.Current = &cur
	st.Prev = prev
	st.QueriedAt = now
	st.LastError = ""
	return nil
}

func newUnicomClient(followRedirect bool) *http.Client {
	c := &http.Client{Timeout: 12 * time.Second}
	if !followRedirect {
		c.CheckRedirect = func(req *http.Request, via []*http.Request) error {
			return http.ErrUseLastResponse
		}
	}
	return c
}

func unicomLogin(client *http.Client, appID, token string) (string, error) {
	form := url.Values{}
	form.Set("isFirstInstall", "1")
	form.Set("reqtime", strconv.FormatInt(time.Now().UnixMilli(), 10))
	form.Set("deviceOS", "android15")
	form.Set("netWay", "Wifi")
	form.Set("version", "android@12.0500")
	form.Set("pushPlatform", "OPPO")
	form.Set("token_online", token)
	form.Set("provinceChanel", "general")
	form.Set("appId", appID)
	form.Set("simOperator", "5,中国联通,460,01,cn@5,--,460,01,cn")
	form.Set("deviceModel", "PKB110")
	form.Set("step", "bindlist")
	form.Set("deviceBrand", "OPPO")
	form.Set("flushkey", "1")
	req, err := http.NewRequest(http.MethodPost, unicomLoginURL, strings.NewReader(form.Encode()))
	if err != nil {
		return "", err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	req.Header.Set("User-Agent", unicomUA)
	if unicomDebugHook != nil {
		unicomDebugHook("login", unicomLoginURL)
	}
	resp, err := client.Do(req)
	if err != nil {
		return "", fmt.Errorf("登录请求失败: %w", err)
	}
	defer resp.Body.Close()
	_, _ = io.Copy(io.Discard, io.LimitReader(resp.Body, 64<<10))
	cookies := resp.Cookies()
	if len(cookies) == 0 {
		return "", errors.New("登录失败：接口未返回 Cookie（token_online 可能已失效或 AppID 不匹配）")
	}
	parts := make([]string, 0, len(cookies))
	for _, c := range cookies {
		parts = append(parts, c.Name+"="+c.Value)
	}
	return strings.Join(parts, "; "), nil
}

func unicomFetchFlow(client *http.Client, cookie string) ([]byte, error) {
	req, err := http.NewRequest(http.MethodPost, unicomQueryURL, strings.NewReader(""))
	if err != nil {
		return nil, err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	req.Header.Set("Cookie", cookie)
	req.Header.Set("User-Agent", unicomUA)
	if unicomDebugHook != nil {
		unicomDebugHook("query", unicomQueryURL)
	}
	resp, err := client.Do(req)
	if err != nil {
		return nil, fmt.Errorf("查询请求失败: %w", err)
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 8<<20))
	if err != nil {
		return nil, errors.New("读取查询结果失败")
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("查询失败（HTTP %d）", resp.StatusCode)
	}
	text := strings.TrimSpace(string(body))
	if text == "" {
		return nil, errUnicomCookie
	}
	if _, err := strconv.ParseInt(text, 10, 64); err == nil {
		// a bare number is the API's "not logged in" reply
		return nil, errUnicomCookie
	}
	var doc map[string]any
	dec := json.NewDecoder(bytes.NewReader(body))
	dec.UseNumber()
	if err := dec.Decode(&doc); err != nil {
		return nil, errors.New("解析流量数据失败")
	}
	if code, _ := doc["code"].(string); code != "" && code != "0000" {
		return nil, errUnicomCookie
	}
	if _, ok1 := doc["packageName"]; !ok1 {
		if _, ok2 := doc["shareData"]; !ok2 {
			if _, ok3 := doc["resources"]; !ok3 {
				return nil, errUnicomCookie
			}
		}
	}
	return body, nil
}

func unicomBalance(client *http.Client, cookie string) (string, error) {
	req, err := http.NewRequest(http.MethodPost, unicomBalanceURL, strings.NewReader(""))
	if err != nil {
		return "", err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	req.Header.Set("Cookie", cookie)
	req.Header.Set("User-Agent", unicomUA)
	resp, err := client.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return "", err
	}
	var doc map[string]any
	dec := json.NewDecoder(bytes.NewReader(body))
	dec.UseNumber()
	if err := dec.Decode(&doc); err != nil {
		return "", err
	}
	if code, _ := doc["code"].(string); code != "" && code != "0000" {
		return "", errors.New("余额查询失败")
	}
	return numText(doc["canusefeecust"], doc["curntbalancecust"]), nil
}

// ---------------------------------------------------------------- parsing

func unicomNum(v any) float64 {
	switch n := v.(type) {
	case json.Number:
		f, _ := n.Float64()
		return f
	case float64:
		return n
	case string:
		f, _ := strconv.ParseFloat(strings.TrimSpace(n), 64)
		return f
	case nil:
		return 0
	default:
		return 0
	}
}

func unicomStr(v any) string {
	switch s := v.(type) {
	case string:
		return strings.TrimSpace(s)
	case json.Number:
		return s.String()
	case nil:
		return ""
	default:
		return strings.TrimSpace(fmt.Sprint(v))
	}
}

func numText(v ...any) string {
	for _, item := range v {
		if s := strings.TrimSpace(unicomStr(item)); s != "" {
			return s
		}
	}
	return ""
}

func round2(v float64) float64 {
	if v < 0 {
		v = 0
	}
	return float64(int64(v*100+0.5)) / 100
}

// classifyUnicomFlow maps a package to "general" (通用 + 区域) or "free"
// (定向免流). ok=false means it is not a data bucket (voice / sms).
func classifyUnicomFlow(flowType, resourceType string) (kind string, ok bool) {
	switch flowType {
	case "1", "2", "3":
	default:
		return "", false
	}
	if resourceType == "02" || resourceType == "03" {
		return "", false
	}
	if flowType == "1" {
		return "general", true
	}
	if resourceType == "13" || strings.EqualFold(resourceType, "I3") {
		return "free", true
	}
	return "general", true
}

func phoneMatches(card, phone string) bool {
	digits := func(s string) string {
		var b strings.Builder
		for _, c := range s {
			if c >= '0' && c <= '9' {
				b.WriteRune(c)
			}
		}
		return b.String()
	}
	a, b := digits(card), digits(phone)
	if a == "" || b == "" {
		return false
	}
	if len(a) > 11 {
		a = a[len(a)-11:]
	}
	if len(b) > 11 {
		b = b[len(b)-11:]
	}
	return strings.HasSuffix(a, b) || strings.HasSuffix(b, a)
}

// unicomParseFlow aggregates the raw query response into general / free usage.
func unicomParseFlow(raw []byte, phone string) (unicomUsage, string, error) {
	var doc map[string]any
	dec := json.NewDecoder(bytes.NewReader(raw))
	dec.UseNumber()
	if err := dec.Decode(&doc); err != nil {
		return unicomUsage{}, "", errors.New("解析流量数据失败")
	}
	var usage unicomUsage
	pkgName := unicomStr(doc["packageName"])

	addPackage := func(p map[string]any, forceFree bool) bool {
		if p == nil {
			return false
		}
		flowType := unicomStr(p["flowType"])
		resourceType := unicomStr(p["resourceType"])
		if flowType == "" || resourceType == "" {
			return false
		}
		kind, ok := classifyUnicomFlow(flowType, resourceType)
		if !ok {
			return false
		}
		used := unicomNum(p["use"])
		total := unicomNum(p["total"])
		if kind == "general" && phone != "" {
			if cards, ok := p["viceCardlist"].([]any); ok {
				for _, item := range cards {
					card, _ := item.(map[string]any)
					if card == nil {
						continue
					}
					if phoneMatches(unicomStr(card["usernumber"]), phone) {
						used = unicomNum(card["use"])
						break
					}
				}
			}
		}
		if forceFree {
			kind = "free"
			usage.FreeUnlimited = true
		}
		if kind == "free" {
			usage.FreeUsed += used
			if total > 0 {
				usage.FreeTotal += total
			}
		} else {
			usage.GeneralUsed += used
			usage.GeneralTotal += total
		}
		return true
	}

	details := func(v any) []map[string]any {
		arr, _ := v.([]any)
		out := make([]map[string]any, 0, len(arr))
		for _, item := range arr {
			if m, ok := item.(map[string]any); ok {
				out = append(out, m)
			}
		}
		return out
	}

	// 1. shared buckets (family plans): shareData.details, per-card usage
	hasShare := false
	if share, ok := doc["shareData"].(map[string]any); ok && len(share) > 0 {
		hasShare = true
		for _, p := range details(share["details"]) {
			addPackage(p, false)
		}
		// shareData may also wrap its own "details" groups
		for _, group := range details(share["shareData"]) {
			for _, p := range details(group["details"]) {
				addPackage(p, false)
			}
		}
	}

	// 2. unshared (when sharing) or plain resources; only one of them carries data
	_ = hasShare
	for _, key := range []string{"unshared", "resources"} {
		groups := details(doc[key])
		if len(groups) == 0 {
			continue
		}
		for _, group := range groups {
			if det, ok := group["details"]; ok {
				for _, p := range details(det) {
					addPackage(p, false)
				}
				continue
			}
			if _, ok := group["flowType"]; ok {
				addPackage(group, false)
			}
		}
		break
	}

	// 3. public-free buckets (MlResources): always directed and unlimited
	for _, group := range details(doc["MlResources"]) {
		if det, ok := group["details"]; ok {
			for _, p := range details(det) {
				addPackage(p, true)
			}
			continue
		}
		if _, ok := group["flowType"]; ok {
			addPackage(group, true)
		}
	}

	if usage.FreeUnlimited {
		usage.FreeTotal = 0
	}
	usage.GeneralUsed = round2(usage.GeneralUsed)
	usage.GeneralTotal = round2(usage.GeneralTotal)
	usage.FreeUsed = round2(usage.FreeUsed)
	usage.FreeTotal = round2(usage.FreeTotal)
	return usage, pkgName, nil
}

// ---------------------------------------------------------------- local login
//
// 本地直连联通官方登录接口，不经任何第三方服务器：
//   - AppID 本机按联通 App 的格式生成一次并存 unicom.json 固定复用
//     （频繁换 AppID 会触发「设备登录过多」一类风控）；
//   - 服务密码登录 POST login.htm、短信发码 sendRadomNum.htm、
//     短信登录 radomLogin.htm，手机号/密码/验证码用联通 App 内置的
//     RSA 公钥加密（PKCS1v15，值后拼 6 位随机数字）；
//   - 成功后保存 appId + token_online + phone + cookie，后续走
//     onLine.htm 自动刷新。密码/验证码不落盘、不写日志、不回显。
//   - 官方要求图形/身份验证时返回 ECS99998/ECS99999 + type + url
//     （img.client.10010.com/loginRisk/index.html）+ mobile 上下文，
//     不是图片验证码输入框：前端内嵌官方验证页，把完整上下文
//     postMessage 给它，用户完成验证后页面回 resultToken，后端复用
//     原请求密文与会话 Cookie、加 resultToken 重发原请求。
//     待恢复请求只存后端内存 5 分钟、单次使用，不落盘。
//     流程出处：yatotm/unicomvue server/src/upstream/verification.js
//     与 src/composables/useOperatorVerification.js（实网验证过
//     login.htm 图形验证后 code=0）；短信发码/登录同样可能触发。

// unicomLoginPublicKey 是联通 App 内置的登录 RSA 公钥（SPKI DER base64）。
// 变量而非常量，方便测试换成自备密钥对断言密文格式。
var unicomLoginPublicKey = mustParseUnicomPublicKey(
	"MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDc+CZK9bBA9IU+gZUOc6FUGu7yO9WpTNB0PzmgFBh96Mg1WrovD1oqZ+eIF4LjvxKXGOdI79JRdve9NPhQo07+uqGQgE4imwNnRx7PFtCRryiIEcUoavuNtuRVoBAm6qdB0SrctgaqGfLgKvZHOnwTjyNqjBUxzMeQlEC2czEMSwIDAQAB")

func mustParseUnicomPublicKey(b64 string) *rsa.PublicKey {
	der, err := base64.StdEncoding.DecodeString(b64)
	if err != nil {
		panic(err)
	}
	pub, err := x509.ParsePKIXPublicKey(der)
	if err != nil {
		panic(err)
	}
	key, ok := pub.(*rsa.PublicKey)
	if !ok {
		panic("unicom login key is not RSA")
	}
	return key
}

// generateUnicomAppID 按联通 App 的 AppID 格式本地生成：固定 hex 模板里
// 嵌 5 位随机数字。只生成一次并持久化复用，不需要任何服务器。
func generateUnicomAppID() string {
	digit := func() byte {
		var b [1]byte
		if _, err := rand.Read(b[:]); err != nil {
			return '0'
		}
		return '0' + b[0]%10
	}
	return string([]byte{
		digit(), 'f', digit(), 'a', 'f',
		digit(), digit(), 'a', 'd',
		digit(),
	}) + "912d306b5053abf90c7ebbb695887bc" +
		"870ae0706d573c348539c26c5c0a878641fcc0d3e90acb9be1e6ef858a" +
		"59af546f3c826988332376b7d18c8ea2398ee3a9c3db947e2471d32a49612"
}

// ensureUnicomAppID 返回已保存的 AppID，没有则本地生成并落盘复用。
func (s *appState) ensureUnicomAppID() string {
	s.unicomMu.Lock()
	defer s.unicomMu.Unlock()
	st := s.loadUnicom()
	if st.AppID == "" {
		st.AppID = generateUnicomAppID()
		s.saveUnicom(st)
	}
	return st.AppID
}

func unicomRandomSuffix() string {
	var b [3]byte
	if _, err := rand.Read(b[:]); err != nil {
		return "000000"
	}
	n := (int(b[0])<<16 | int(b[1])<<8 | int(b[2])) % 1000000
	return fmt.Sprintf("%06d", n)
}

// unicomEncryptCredential 用联通登录公钥加密「值 + 6 位随机数字」。
func unicomEncryptCredential(value, suffix string) (string, error) {
	cipher, err := rsa.EncryptPKCS1v15(rand.Reader, unicomLoginPublicKey, []byte(value+suffix))
	if err != nil {
		return "", err
	}
	return base64.StdEncoding.EncodeToString(cipher), nil
}

func unicomLoginForm(appID, mobile, secret string, sms bool) (url.Values, error) {
	suffix := unicomRandomSuffix()
	encMobile, err := unicomEncryptCredential(mobile, suffix)
	if err != nil {
		return nil, err
	}
	encSecret, err := unicomEncryptCredential(secret, suffix)
	if err != nil {
		return nil, err
	}
	now := time.Now().In(time.FixedZone("CST", 8*3600))
	form := url.Values{}
	form.Set("version", "android@11.0802")
	form.Set("mobile", encMobile)
	form.Set("password", encSecret)
	form.Set("reqtime", now.Format("2006-01-02 15:04:05"))
	form.Set("timestamp", now.Format("20060102150405"))
	form.Set("deviceModel", "Android")
	form.Set("deviceBrand", "")
	form.Set("deviceOS", "android13")
	form.Set("netWay", "Wifi")
	form.Set("isR4", "0")
	form.Set("appId", appID)
	form.Set("deviceId", appID)
	form.Set("deviceCode", appID)
	if len(appID) >= 24 {
		form.Set("androidId", appID[8:24])
	}
	form.Set("keyVersion", "")
	form.Set("isFirstInstall", "1")
	form.Set("provinceChanel", "general")
	if sms {
		form.Set("loginStyle", "0")
	} else {
		form.Set("simCount", "1")
	}
	return form, nil
}

type unicomLoginResult struct {
	Token  string
	Cookie string
}

// unicomOfficialMessage 取官方响应里的 desc 类字段原文透传给用户。
func unicomOfficialMessage(doc map[string]any, fallback string) string {
	for _, key := range []string{"rsp_desc", "dsc", "desc", "msg", "message"} {
		if v := unicomStr(doc[key]); v != "" {
			return v
		}
	}
	return fallback
}

func unicomLoginError(doc map[string]any, fallback string) error {
	code := unicomStr(doc["code"])
	if code == "" {
		code = unicomStr(doc["rsp_code"])
	}
	msg := unicomOfficialMessage(doc, fallback)
	if code == "ECS99998" || code == "ECS99999" {
		// 风控：不自动重试，把官方 desc 原样报给用户并提示解风控路径。
		return fmt.Errorf("%s（%s，请先在「中国联通」App 完成验证再试）", msg, code)
	}
	return errors.New(msg)
}

func unicomSuccessCode(code string) bool {
	switch strings.TrimSpace(code) {
	case "0", "0000", "00", "success":
		return true
	}
	return false
}

// unicomPostOfficial POST 表单到联通官方接口，返回 JSON 与 Set-Cookie。
// cookieHeader 非空时带上（验证重试要复用原会话 Cookie）。
func unicomPostOfficial(client *http.Client, target string, form url.Values, cookieHeader string) (map[string]any, []*http.Cookie, error) {
	req, err := http.NewRequest(http.MethodPost, target, strings.NewReader(form.Encode()))
	if err != nil {
		return nil, nil, err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	if cookieHeader != "" {
		req.Header.Set("Cookie", cookieHeader)
	}
	req.Header.Set("User-Agent", unicomUA)
	if unicomDebugHook != nil {
		unicomDebugHook("official-login", target)
	}
	resp, err := client.Do(req)
	if err != nil {
		return nil, nil, fmt.Errorf("联通官方接口请求失败: %w", err)
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(io.LimitReader(resp.Body, 2<<20))
	var doc map[string]any
	dec := json.NewDecoder(bytes.NewReader(body))
	dec.UseNumber()
	if err := dec.Decode(&doc); err != nil {
		return nil, nil, errors.New("联通官方接口返回异常")
	}
	return doc, resp.Cookies(), nil
}

// unicomVerifyBrowserTypes 是官方验证页（loginRisk H5）能处理的
// 验证 type 集合（unicomvue verification.js 同表）；type=4 是人脸，
// 只能在中国联通 App 内完成。
var unicomVerifyBrowserTypes = map[string]bool{
	"1": true, "2": true, "3": true, "5": true, "6": true, "7": true,
	"8": true, "10": true, "12": true, "13": true, "15": true,
	"16": true, "24": true, "34": true, "124": true, "134": true,
	"102": true, "103": true, "1024": true, "1034": true,
}

type unicomVerifyChallenge struct {
	Type    string
	URL     string
	Context map[string]any
}

// unicomParseVerifyChallenge 识别 ECS99998/ECS99999 身份验证要求。
// 只认官方验证页地址与完整上下文，其余返回 nil 走普通错误透传。
func unicomParseVerifyChallenge(doc map[string]any) *unicomVerifyChallenge {
	code := unicomStr(doc["code"])
	if code == "" {
		code = unicomStr(doc["rsp_code"])
	}
	if code != "ECS99998" && code != "ECS99999" {
		return nil
	}
	typ := unicomStr(doc["type"])
	rawURL := unicomStr(doc["url"])
	if !unicomVerifyBrowserTypes[typ] || unicomStr(doc["mobile"]) == "" {
		return nil
	}
	u, err := url.Parse(rawURL)
	if err != nil || u.Scheme != "https" || u.Host != "img.client.10010.com" ||
		u.Path != "/loginRisk/index.html" || u.User != nil {
		return nil
	}
	return &unicomVerifyChallenge{Type: typ, URL: rawURL, Context: doc}
}

// 待恢复的验证请求：原表单密文 + 会话 Cookie，只存内存、5 分钟、
// 单次使用，绑定动作与手机号。密码明文不在里面（只有 RSA 密文）。
type unicomPendingVerify struct {
	action  string // password / sms / send
	mobile  string
	appID   string
	target  string
	form    url.Values
	cookies string
	expires time.Time
}

var (
	unicomVerifyMu      sync.Mutex
	unicomVerifyPending = map[string]*unicomPendingVerify{}
)

func unicomStorePendingVerify(pv *unicomPendingVerify) string {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		return ""
	}
	id := fmt.Sprintf("%x", b[:])
	pv.expires = time.Now().Add(5 * time.Minute)
	unicomVerifyMu.Lock()
	defer unicomVerifyMu.Unlock()
	now := time.Now()
	for k, v := range unicomVerifyPending {
		if v.expires.Before(now) {
			delete(unicomVerifyPending, k)
		}
	}
	if len(unicomVerifyPending) >= 16 {
		return ""
	}
	unicomVerifyPending[id] = pv
	return id
}

func unicomTakePendingVerify(id, action, mobile string) *unicomPendingVerify {
	unicomVerifyMu.Lock()
	defer unicomVerifyMu.Unlock()
	pv := unicomVerifyPending[id]
	if pv == nil {
		return nil
	}
	delete(unicomVerifyPending, id)
	if pv.expires.Before(time.Now()) || pv.action != action || pv.mobile != mobile {
		return nil
	}
	return pv
}

// unicomMergeCookieHeader 把 Set-Cookie 合进已有 Cookie 头（同名覆盖）。
func unicomMergeCookieHeader(existing string, cookies []*http.Cookie) string {
	order := []string{}
	vals := map[string]string{}
	for _, part := range strings.Split(existing, ";") {
		part = strings.TrimSpace(part)
		if i := strings.Index(part, "="); i > 0 {
			name := part[:i]
			if _, ok := vals[name]; !ok {
				order = append(order, name)
			}
			vals[name] = part[i+1:]
		}
	}
	for _, c := range cookies {
		if _, ok := vals[c.Name]; !ok {
			order = append(order, c.Name)
		}
		vals[c.Name] = c.Value
	}
	parts := make([]string, 0, len(order))
	for _, name := range order {
		parts = append(parts, name+"="+vals[name])
	}
	return strings.Join(parts, "; ")
}

// unicomWriteVerifyChallenge 把验证要求回给前端内嵌官方验证页。
func unicomWriteVerifyChallenge(w http.ResponseWriter, doc map[string]any, ch *unicomVerifyChallenge, id string) {
	writeJSON(w, 200, map[string]any{
		"need_verification": true,
		"message":           unicomOfficialMessage(doc, "请完成联通官方身份验证"),
		"verification": map[string]any{
			"id":      id,
			"url":     ch.URL,
			"type":    ch.Type,
			"context": ch.Context,
		},
	})
}

// unicomAttemptLogin 发一次官方登录请求（form 已含或不含 resultToken）。
// 返回成功结果；官方要求验证时返回 challenge 与合并后的会话 Cookie，
// 调用方暂存原 form 后让前端走官方验证页。
func unicomAttemptLogin(client *http.Client, target string, form url.Values, cookieHeader string) (unicomLoginResult, *unicomVerifyChallenge, string, error) {
	doc, cookies, err := unicomPostOfficial(client, target, form, cookieHeader)
	if err != nil {
		return unicomLoginResult{}, nil, "", err
	}
	merged := unicomMergeCookieHeader(cookieHeader, cookies)
	code := unicomStr(doc["code"])
	if code == "" {
		code = unicomStr(doc["rsp_code"])
	}
	if !unicomSuccessCode(code) {
		if ch := unicomParseVerifyChallenge(doc); ch != nil {
			return unicomLoginResult{}, ch, merged, nil
		}
		return unicomLoginResult{}, nil, "", unicomLoginError(doc, "登录失败")
	}
	token := unicomStr(doc["token_online"])
	if token == "" {
		token = unicomStr(doc["onlin_token"])
	}
	seen := map[string]bool{}
	for _, c := range cookies {
		seen[c.Name] = true
		if token == "" && c.Name == "onlin_token" {
			token = c.Value
		}
	}
	if ecs := unicomStr(doc["ecs_token"]); ecs != "" && !seen["ecs_token"] {
		merged = unicomMergeCookieHeader(merged, []*http.Cookie{{Name: "ecs_token", Value: ecs}})
	}
	if merged == "" && token == "" {
		return unicomLoginResult{}, nil, "", errors.New("登录失败：官方接口未返回 Cookie 与 token_online")
	}
	return unicomLoginResult{Token: token, Cookie: merged}, nil, "", nil
}

func unicomDigits(v string) string {
	var b strings.Builder
	for _, c := range v {
		if c >= '0' && c <= '9' {
			b.WriteRune(c)
		}
	}
	return b.String()
}

// handleUnicomLocalLogin 服务密码 / 短信验证码本地直连官方登录：
// 保存 appId + token_online + phone + cookie 后立即查一次流量验证。
// 官方要求图形/身份验证时回 need_verification，前端内嵌官方验证页
// 拿到 resultToken 后带 verification_id 重发（不需再传密码）。
func (s *appState) handleUnicomLocalLogin(w http.ResponseWriter, r *http.Request, sms bool) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	var body struct {
		Mobile         string `json:"mobile"`
		Password       string `json:"password"`
		Code           string `json:"code"`
		VerificationID string `json:"verification_id"`
		ResultToken    string `json:"result_token"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	mobile := unicomDigits(body.Mobile)
	if len(mobile) != 11 {
		writeErr(w, 400, "请填写 11 位联通手机号")
		return
	}
	action := "password"
	target := unicomPasswordLoginURL
	if sms {
		action = "sms"
		target = unicomSMSLoginURL
	}
	var form url.Values
	cookieHeader := ""
	appID := ""
	if body.VerificationID != "" {
		// 验证后重试：复用原请求密文与会话 Cookie，只加 resultToken。
		if strings.TrimSpace(body.ResultToken) == "" {
			writeErr(w, 400, "验证未完成，请重新登录")
			return
		}
		pv := unicomTakePendingVerify(body.VerificationID, action, mobile)
		if pv == nil {
			writeErr(w, 400, "联通验证已失效，请重新登录")
			return
		}
		form = pv.form
		form.Set("resultToken", strings.TrimSpace(body.ResultToken))
		cookieHeader = pv.cookies
		appID = pv.appID
		target = pv.target
	} else {
		secret := strings.TrimSpace(body.Password)
		if sms {
			secret = unicomDigits(body.Code)
		}
		if secret == "" {
			if sms {
				writeErr(w, 400, "请填写短信验证码")
			} else {
				writeErr(w, 400, "请填写服务密码")
			}
			return
		}
		appID = s.ensureUnicomAppID()
		var err error
		form, err = unicomLoginForm(appID, mobile, secret, sms)
		if err != nil {
			writeErr(w, 500, "登录加密失败")
			return
		}
	}
	client := &http.Client{Timeout: 25 * time.Second}
	res, ch, mergedCookies, err := unicomAttemptLogin(client, target, form, cookieHeader)
	if err != nil {
		// 官方 desc 原样透传；错误里不带手机号/密码/验证码。
		writeErr(w, 400, err.Error())
		return
	}
	if ch != nil {
		// 暂存原请求（去掉 resultToken）等前端完成官方验证。
		pendingForm := url.Values{}
		for k, v := range form {
			if k != "resultToken" {
				pendingForm[k] = append([]string(nil), v...)
			}
		}
		id := unicomStorePendingVerify(&unicomPendingVerify{
			action: action, mobile: mobile, appID: appID,
			target: target, form: pendingForm, cookies: mergedCookies,
		})
		if id == "" {
			writeErr(w, 400, "联通验证会话繁忙，请稍后再试")
			return
		}
		s.appendLog("info", "[app] unicom login needs official verification type="+ch.Type)
		unicomWriteVerifyChallenge(w, ch.Context, ch, id)
		return
	}
	now := time.Now().Unix()
	s.unicomMu.Lock()
	st := s.loadUnicom()
	st.AppID = appID
	if res.Token != "" {
		st.Token = res.Token
	}
	st.Phone = mobile
	st.Cookie = res.Cookie
	st.CookieAt = now
	st.LastError = ""
	s.saveUnicom(st)
	s.unicomMu.Unlock()
	// 立即查一次流量验证 Cookie 可用（复用现有查询路径）。
	if qerr := s.unicomDoQuery(&st); qerr != nil {
		st.LastError = qerr.Error()
	}
	s.unicomMu.Lock()
	s.saveUnicom(st)
	s.unicomMu.Unlock()
	s.appendLog("info", "[app] unicom local login ok")
	writeJSON(w, 200, s.unicomPayload(st))
}

func (s *appState) handleUnicomPasswordLogin(w http.ResponseWriter, r *http.Request) {
	s.handleUnicomLocalLogin(w, r, false)
}

func (s *appState) handleUnicomSMSLogin(w http.ResponseWriter, r *http.Request) {
	s.handleUnicomLocalLogin(w, r, true)
}

// handleUnicomSMSSend 本地直连官方 sendRadomNum.htm 发短信验证码。
// 只发一次、不自动重试；官方要求验证时同样走官方验证页后重发原请求。
func (s *appState) handleUnicomSMSSend(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	var body struct {
		Mobile         string `json:"mobile"`
		VerificationID string `json:"verification_id"`
		ResultToken    string `json:"result_token"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	mobile := unicomDigits(body.Mobile)
	if len(mobile) != 11 {
		writeErr(w, 400, "请填写 11 位联通手机号")
		return
	}
	var form url.Values
	cookieHeader := ""
	appID := ""
	if body.VerificationID != "" {
		if strings.TrimSpace(body.ResultToken) == "" {
			writeErr(w, 400, "验证未完成，请重新发送")
			return
		}
		pv := unicomTakePendingVerify(body.VerificationID, "send", mobile)
		if pv == nil {
			writeErr(w, 400, "联通验证已失效，请重新发送")
			return
		}
		form = pv.form
		form.Set("resultToken", strings.TrimSpace(body.ResultToken))
		cookieHeader = pv.cookies
		appID = pv.appID
	} else {
		appID = s.ensureUnicomAppID()
		suffix := unicomRandomSuffix()
		encMobile, err := unicomEncryptCredential(mobile, suffix)
		if err != nil {
			writeErr(w, 500, "登录加密失败")
			return
		}
		now := time.Now().In(time.FixedZone("CST", 8*3600))
		form = url.Values{}
		form.Set("version", "android@11.0802")
		form.Set("mobile", encMobile)
		form.Set("reqtime", now.Format("2006-01-02 15:04:05"))
		form.Set("timestamp", now.Format("20060102150405"))
		form.Set("deviceModel", "Android")
		form.Set("deviceOS", "android13")
		form.Set("netWay", "Wifi")
		form.Set("appId", appID)
		form.Set("deviceId", appID)
		form.Set("deviceCode", appID)
		if len(appID) >= 24 {
			form.Set("androidId", appID[8:24])
		}
		form.Set("keyVersion", "")
		form.Set("isFirstInstall", "1")
		form.Set("send_flag", "")
		form.Set("loginCodeLen", "6")
	}
	client := &http.Client{Timeout: 25 * time.Second}
	doc, cookies, err := unicomPostOfficial(client, unicomSMSSendURL, form, cookieHeader)
	if err != nil {
		writeErr(w, 502, err.Error())
		return
	}
	code := unicomStr(doc["rsp_code"])
	if code == "" {
		code = unicomStr(doc["code"])
	}
	if !unicomSuccessCode(code) {
		if ch := unicomParseVerifyChallenge(doc); ch != nil {
			pendingForm := url.Values{}
			for k, v := range form {
				if k != "resultToken" {
					pendingForm[k] = append([]string(nil), v...)
				}
			}
			id := unicomStorePendingVerify(&unicomPendingVerify{
				action: "send", mobile: mobile, appID: appID,
				target: unicomSMSSendURL, form: pendingForm,
				cookies: unicomMergeCookieHeader(cookieHeader, cookies),
			})
			if id == "" {
				writeErr(w, 400, "联通验证会话繁忙，请稍后再试")
				return
			}
			s.appendLog("info", "[app] unicom sms send needs official verification type="+ch.Type)
			unicomWriteVerifyChallenge(w, doc, ch, id)
			return
		}
		writeErr(w, 400, unicomLoginError(doc, "验证码发送失败").Error())
		return
	}
	writeJSON(w, 200, map[string]any{
		"ok":      true,
		"message": unicomOfficialMessage(doc, "验证码已发送"),
	})
}
