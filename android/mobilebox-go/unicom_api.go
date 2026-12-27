package mobilebox

import (
	"bytes"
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
	"time"
)

// Endpoints of the China Unicom "手机营业厅" (app) flow query. These are the
// same public interfaces used by FlowLite / unicom style projects; they may
// change when the app updates.
var (
	unicomLoginURL   = "https://m.client.10010.com/mobileService/onLine.htm"
	unicomQueryURL   = "https://m.client.10010.com/servicequerybusiness/operationservice/queryOcsPackageFlowLeftContentRevisedInJune"
	unicomBalanceURL = "https://m.client.10010.com/servicequerybusiness/balancenew/accountBalancenew.htm"
	// third-party helper (get-cookie.mxzu.net) that performs the Unicom SMS
	// login and hands back the cookie
	unicomOnlineAPI = "https://get-cookie.mxzu.net/api"
	unicomDebugHook func(kind, url string) // tests only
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

func (s *appState) handleUnicom(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		s.unicomMu.Lock()
		st := s.loadUnicom()
		s.unicomMu.Unlock()
		writeJSON(w, 200, s.unicomPayload(st))
	case http.MethodPut:
		var body struct {
			AppID string  `json:"appid"`
			Token string  `json:"token_online"`
			Phone *string `json:"phone"` // 指针区分未提交与清空：只存 token 不能清掉手机号
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		s.unicomMu.Lock()
		st := s.loadUnicom()
		prevID, prevToken := st.AppID, st.Token
		if v := strings.TrimSpace(body.AppID); v != "" {
			st.AppID = v
		}
		if v := strings.TrimSpace(body.Token); v != "" {
			st.Token = v
		}
		digits := ""
		phoneRaw := ""
		if body.Phone != nil {
			phoneRaw = *body.Phone
		}
		for _, c := range phoneRaw {
			if c >= '0' && c <= '9' {
				digits += string(c)
			}
		}
		if body.Phone != nil && digits == "" {
			st.Phone = ""
		} else if len(digits) >= 11 {
			st.Phone = digits
		}
		// credentials changed -> drop cached cookie so the next query logs in again
		if st.AppID != prevID || st.Token != prevToken {
			st.Cookie = ""
			st.CookieAt = 0
			st.LastError = ""
		}
		s.saveUnicom(st)
		s.unicomMu.Unlock()
		writeJSON(w, 200, s.unicomPayload(st))
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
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
		writeErr(w, 400, "请先在线获取 Cookie，或填写并保存 AppID 与 token_online")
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
			return errors.New("登录状态已失效，请重新在线获取 Cookie")
		}
		cookie, err := unicomLogin(login, st.AppID, st.Token)
		if err != nil {
			return err
		}
		st.Cookie, st.CookieAt = cookie, now
	} else if hasCreds && now-st.CookieAt >= unicomCookieTTL-unicomCookieMin {
		// only AppID/token_online credentials can be refreshed silently; a
		// cookie obtained through the online SMS login waits for the user
		cookie, err := unicomLogin(login, st.AppID, st.Token)
		if err == nil {
			st.Cookie, st.CookieAt = cookie, now
		}
	}

	raw, err := unicomFetchFlow(query, st.Cookie)
	if errors.Is(err, errUnicomCookie) {
		if !hasCreds {
			return errors.New("Cookie 已失效，请重新在线获取")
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

// ---------------------------------------------------------------- online cookie helper

// handleUnicomOnlineAppID asks get-cookie.mxzu.net for a fresh appId.
func (s *appState) handleUnicomOnlineAppID(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	client := &http.Client{Timeout: 12 * time.Second}
	req, err := http.NewRequest(http.MethodGet, unicomOnlineAPI+"/getAppid", nil)
	if err != nil {
		writeErr(w, 500, err.Error())
		return
	}
	req.Header.Set("User-Agent", unicomUA)
	resp, err := client.Do(req)
	if err != nil {
		writeErr(w, 502, "获取 AppID 失败："+err.Error())
		return
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	var out struct {
		Code int    `json:"code"`
		Msg  string `json:"msg"`
		Data string `json:"data"`
	}
	if err := json.Unmarshal(body, &out); err != nil || out.Code != 200 || out.Data == "" {
		if out.Msg == "" {
			out.Msg = "获取 AppID 失败"
		}
		writeErr(w, 502, out.Msg)
		return
	}
	writeJSON(w, 200, map[string]any{"appid": out.Data})
}

// handleUnicomOnlineLogin performs the SMS login through get-cookie.mxzu.net
// and stores the returned cookie for later flow queries.
func (s *appState) handleUnicomOnlineLogin(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	var body struct {
		Mobile string `json:"mobile"`
		Code   string `json:"code"`
		AppID  string `json:"appid"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	mobile, code, appid := strings.TrimSpace(body.Mobile), strings.TrimSpace(body.Code), strings.TrimSpace(body.AppID)
	if mobile == "" || code == "" || appid == "" {
		writeErr(w, 400, "请填写手机号、验证码和 AppID")
		return
	}
	payload, _ := json.Marshal(map[string]string{
		"mobile":   mobile,
		"platform": "unicom",
		"code":     code,
		"appId":    appid,
	})
	client := &http.Client{Timeout: 25 * time.Second}
	req, err := http.NewRequest(http.MethodPost, unicomOnlineAPI+"/login", bytes.NewReader(payload))
	if err != nil {
		writeErr(w, 500, err.Error())
		return
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("User-Agent", unicomUA)
	resp, err := client.Do(req)
	if err != nil {
		writeErr(w, 502, "登录请求失败："+err.Error())
		return
	}
	defer resp.Body.Close()
	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 2<<20))
	var out struct {
		Code   int    `json:"code"`
		Msg    string `json:"msg"`
		Cookie string `json:"cookie"`
		Token  string `json:"token"`
	}
	if err := json.Unmarshal(raw, &out); err != nil {
		writeErr(w, 502, "登录服务返回异常")
		return
	}
	if out.Code != 200 || out.Cookie == "" {
		msg := out.Msg
		if msg == "" {
			msg = "登录失败"
		}
		writeErr(w, 400, msg)
		return
	}
	now := time.Now().Unix()
	s.unicomMu.Lock()
	st := s.loadUnicom()
	st.Cookie = out.Cookie
	st.CookieAt = now
	// remember the phone so shared-plan buckets can be attributed correctly
	digits := ""
	for _, c := range mobile {
		if c >= '0' && c <= '9' {
			digits += string(c)
		}
	}
	if len(digits) >= 11 {
		st.Phone = digits
	}
	st.LastError = ""
	if st.AppID == "" {
		st.AppID = appid
	}
	s.saveUnicom(st)
	s.unicomMu.Unlock()
	s.appendLog("info", "[app] unicom cookie updated via online login")
	writeJSON(w, 200, s.unicomPayload(st))
}
