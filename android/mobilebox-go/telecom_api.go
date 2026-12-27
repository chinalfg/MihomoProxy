package mobilebox

import (
	"bytes"
	"crypto/rand"
	"crypto/rsa"
	"crypto/tls"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"time"
)

// China Telecom （中国电信） app flow query. Protocol follows the public
// interfaces used by ChinaTelecomMonitor-style projects: service-password
// login at appgologin.189.cn, usage query at appfuwu.189.cn. Credentials and
// the login token stay on-device in config/telecom.json (0600).

var (
	telecomLoginURL = "https://appgologin.189.cn:9031/login/client/userLoginNormal"
	telecomQueryURL = "https://appfuwu.189.cn:9021/query/qryImportantData"
)

const telecomClientType = "#12.2.0#channel50#iPhone 14 Pro#"

const telecomPubKeyPEM = `-----BEGIN PUBLIC KEY-----
MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDBkLT15ThVgz6/NOl6s8GNPofd
WzWbCkWnkaAm7O2LjkM1H7dMvzkiqdxU02jamGRHLX/ZNMCXHnPcW/sDhiFCBN18
qFvy8g6VYb9QtroI09e176s+ZCtiv7hbin2cCTj99iUpnEloZm19lwHyo69u5UMi
PMpq0/XKBO8lYhN/gwIDAQAB
-----END PUBLIC KEY-----`

type telecomStore struct {
	Phone        string       `json:"phone"`
	Password     string       `json:"password"`
	Token        string       `json:"token"`
	ProvinceCode string       `json:"province_code"`
	CityCode     string       `json:"city_code"`
	QueriedAt    int64        `json:"queried_at"`
	Balance      string       `json:"balance"`
	VoiceUsed    float64      `json:"voice_used"`
	VoiceTotal   float64      `json:"voice_total"`
	First        *unicomUsage `json:"first"`
	Prev         *unicomUsage `json:"prev"`
	Current      *unicomUsage `json:"current"`
	LastError    string       `json:"last_error"`
	AuthMode     string       `json:"auth_mode"`
	SMSKey       string       `json:"sms_key"`
	SMSIsCT      string       `json:"sms_isct"`
	UserID       string       `json:"user_id"`
}

func (s *appState) telecomFile() string {
	return filepath.Join(s.configDir, "telecom.json")
}

func (s *appState) loadTelecom() telecomStore {
	var st telecomStore
	if s.configDir == "" {
		return st
	}
	if raw, err := os.ReadFile(s.telecomFile()); err == nil {
		_ = json.Unmarshal(raw, &st)
	}
	return st
}

func (s *appState) saveTelecom(st telecomStore) {
	if s.configDir == "" {
		return
	}
	raw, err := json.MarshalIndent(st, "", "  ")
	if err != nil {
		return
	}
	_ = os.MkdirAll(s.configDir, 0o700)
	s.writeFileAtomic(s.telecomFile(), raw)
}

func telecomPayload(st telecomStore) map[string]any {
	return map[string]any{
		"configured":  st.Phone != "" && (st.Password != "" || st.Token != ""),
		"has_token":   st.Token != "",
		"phone":       maskPhone(st.Phone),
		"queried_at":  st.QueriedAt,
		"balance":     st.Balance,
		"voice_used":  st.VoiceUsed,
		"voice_total": st.VoiceTotal,
		"error":       st.LastError,
		"current":     st.Current,
		"first":       st.First,
		"prev":        st.Prev,
	}
}

func (s *appState) handleTelecom(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		s.unicomMu.Lock()
		st := s.loadTelecom()
		s.unicomMu.Unlock()
		writeJSON(w, 200, telecomPayload(st))
	case http.MethodPut:
		var body struct {
			Phone    string `json:"phone"`
			Password string `json:"password"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			writeErr(w, 400, "请求格式错误")
			return
		}
		s.unicomMu.Lock()
		st := s.loadTelecom()
		digits := ""
		for _, c := range body.Phone {
			if c >= '0' && c <= '9' {
				digits += string(c)
			}
		}
		if len(digits) >= 11 {
			if digits != st.Phone {
				st.Token = ""
			}
			st.Phone = digits
		}
		if v := strings.TrimSpace(body.Password); v != "" {
			if v != st.Password {
				st.Token = ""
			}
			st.Password = v
		}
		st.LastError = ""
		s.saveTelecom(st)
		s.unicomMu.Unlock()
		writeJSON(w, 200, telecomPayload(st))
	default:
		writeErr(w, 405, "Method Not Allowed")
	}
}

func (s *appState) handleTelecomQuery(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	// 网络查询期间不持 unicomMu，避免 GET /api/telecom 被慢查询堵住。
	s.unicomMu.Lock()
	st := s.loadTelecom()
	s.unicomMu.Unlock()
	if st.Phone == "" || (st.Password == "" && st.Token == "") {
		writeErr(w, 400, "请先填写电信手机号与服务密码，或短信登录")
		return
	}
	if err := telecomDoQuery(&st); err != nil {
		st.LastError = err.Error()
		s.unicomMu.Lock()
		s.saveTelecom(st)
		s.unicomMu.Unlock()
		writeErr(w, 502, err.Error())
		return
	}
	s.unicomMu.Lock()
	s.saveTelecom(st)
	s.unicomMu.Unlock()
	writeJSON(w, 200, telecomPayload(st))
}

func (s *appState) handleTelecomReset(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	s.unicomMu.Lock()
	st := s.loadTelecom()
	st.First = nil
	st.Prev = nil
	st.LastError = ""
	s.saveTelecom(st)
	s.unicomMu.Unlock()
	writeJSON(w, 200, telecomPayload(st))
}

// transNumber is the app's Caesar (+2) obfuscation for phone/password fields.
func telecomTrans(s string) string {
	var b strings.Builder
	for _, c := range s {
		b.WriteRune(c + 2)
	}
	return b.String()
}

func telecomEncrypt(plain string) (string, error) {
	block, _ := pem.Decode([]byte(telecomPubKeyPEM))
	if block == nil {
		return "", errors.New("公钥解析失败")
	}
	pubAny, err := x509.ParsePKIXPublicKey(block.Bytes)
	if err != nil {
		return "", err
	}
	pub, ok := pubAny.(*rsa.PublicKey)
	if !ok {
		return "", errors.New("公钥类型错误")
	}
	ct, err := rsa.EncryptPKCS1v15(rand.Reader, pub, []byte(plain))
	if err != nil {
		return "", err
	}
	return base64.StdEncoding.EncodeToString(ct), nil
}

func telecomClient() *http.Client {
	tr := &http.Transport{
		Proxy:           http.ProxyFromEnvironment,
		TLSClientConfig: &tls.Config{MinVersion: tls.VersionTLS10},
	}
	return &http.Client{Timeout: 15 * time.Second, Transport: tr}
}

func telecomPost(client *http.Client, url string, body any) (map[string]any, error) {
	raw, err := json.Marshal(body)
	if err != nil {
		return nil, err
	}
	req, err := http.NewRequest(http.MethodPost, url, bytes.NewReader(raw))
	if err != nil {
		return nil, err
	}
	req.Header.Set("Accept", "application/json")
	req.Header.Set("Content-Type", "application/json; charset=UTF-8")
	req.Header.Set("User-Agent", "P216011001")
	resp, err := client.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return nil, err
	}
	var out map[string]any
	if err := json.Unmarshal(data, &out); err != nil {
		return nil, fmt.Errorf("电信接口返回异常（HTTP %d）", resp.StatusCode)
	}
	return out, nil
}

func telecomHeader(code, phone, token, ts string) map[string]any {
	return map[string]any{
		"code":           code,
		"clientType":     telecomClientType,
		"timestamp":      ts,
		"shopId":         "20002",
		"source":         "110003",
		"sourcePassword": "Sid98s",
		"userLoginName":  telecomTrans(phone),
		"token":          token,
	}
}

func telecomLogin(client *http.Client, st *telecomStore) error {
	ts := time.Now().Format("20060102150405")
	encStr := fmt.Sprintf("iPhone 14 15.4.0%s%s%s%s0$$$0.", st.Phone, st.Phone, ts, st.Password)
	cipher, err := telecomEncrypt(encStr)
	if err != nil {
		return err
	}
	header := telecomHeader("userLoginNormal", st.Phone, "", ts)
	header["broadAccount"] = ""
	header["broadToken"] = ""
	header["fixedLineAccount"] = ""
	header["fixedLineToken"] = ""
	header["provinceCode"] = ""
	body := map[string]any{
		"content": map[string]any{
			"fieldData": map[string]any{
				"accountType":                "",
				"androidId":                  "",
				"authentication":             telecomTrans(st.Password),
				"deviceUid":                  "3" + st.Phone,
				"isChinatelecom":             "0",
				"loginAuthCipher":            "",
				"loginAuthCipherAsymmertric": cipher,
				"loginType":                  "4",
				"phoneNum":                   telecomTrans(st.Phone),
				"signSignatureString":        "",
				"systemVersion":              "15.4.0",
			},
			"attach": "iPhone",
		},
		"headerInfos": header,
	}
	res, err := telecomPost(client, telecomLoginURL, body)
	if err != nil {
		return err
	}
	data := telecomMap(res["responseData"])
	if data == nil {
		return errors.New("电信登录失败：接口无数据")
	}
	if code := unicomStr(data["resultCode"]); code != "" && code != "0000" && code != "0" {
		msg := unicomStr(data["resultMsg"])
		if msg == "" {
			msg = "结果码 " + code
		}
		return errors.New("电信登录失败：" + msg)
	}
	inner := telecomMap(data["data"])
	if inner == nil {
		inner = data
	}
	login := telecomMap(inner["loginSuccessResult"])
	if login == nil {
		login = inner
	}
	token := unicomStr(login["token"])
	if token == "" {
		token = unicomStr(inner["token"])
	}
	if token == "" {
		return errors.New("电信登录失败：未拿到 token（可能需要短信验证或设备未信任）")
	}
	st.Token = token
	if v := unicomStr(login["provinceCode"]); v != "" {
		st.ProvinceCode = v
	}
	if v := unicomStr(login["cityCode"]); v != "" {
		st.CityCode = v
	}
	return nil
}

func telecomMap(v any) map[string]any {
	m, _ := v.(map[string]any)
	return m
}

func telecomQuery(client *http.Client, st *telecomStore) (map[string]any, error) {
	ts := time.Now().Format("200601021504") + "00"
	prov := st.ProvinceCode
	if prov == "" {
		prov = "600101"
	}
	city := st.CityCode
	if city == "" {
		city = "8441900"
	}
	body := map[string]any{
		"content": map[string]any{
			"fieldData": map[string]any{
				"provinceCode":   prov,
				"cityCode":       city,
				"shopId":         "20002",
				"isChinatelecom": "0",
				"account":        telecomTrans(st.Phone),
			},
			"attach": "test",
		},
		"headerInfos": telecomHeader("userFluxPackage", st.Phone, st.Token, ts),
	}
	return telecomPost(client, telecomQueryURL, body)
}

// parseTelecomData converts qryImportantData responseData.data into usage (MB).
func parseTelecomData(data map[string]any) (usage unicomUsage, balance string, voiceUsed, voiceTotal float64, err error) {
	flow := telecomMap(data["flowInfo"])
	if flow == nil {
		return usage, "", 0, 0, errors.New("电信查询失败：无流量数据（登录可能已失效）")
	}
	kb2mb := func(v any) float64 { return unicomNum(v) / 1024 }
	common := telecomMap(flow["commonFlow"])
	special := telecomMap(flow["specialAmount"])
	if common != nil {
		usage.GeneralUsed = kb2mb(common["used"])
		usage.GeneralTotal = usage.GeneralUsed + kb2mb(common["balance"])
	}
	if special != nil {
		usage.FreeUsed = kb2mb(special["used"])
		usage.FreeTotal = usage.FreeUsed + kb2mb(special["balance"])
	}
	if bal := telecomMap(data["balanceInfo"]); bal != nil {
		if idx := telecomMap(bal["indexBalanceDataInfo"]); idx != nil {
			balance = numText(idx["balance"])
		}
	}
	if voice := telecomMap(data["voiceInfo"]); voice != nil {
		if vd := telecomMap(voice["voiceDataInfo"]); vd != nil {
			voiceUsed = unicomNum(vd["used"])
			voiceTotal = unicomNum(vd["total"])
			if voiceTotal == 0 {
				voiceTotal = voiceUsed + unicomNum(vd["balance"])
			}
		}
	}
	usage.At = time.Now().Unix()
	return usage, balance, voiceUsed, voiceTotal, nil
}

func telecomDoQuery(st *telecomStore) error {
	if st.AuthMode == "sms" && st.Token != "" {
		return telecomQueryV2(st)
	}
	client := telecomClient()
	if st.Token == "" {
		if err := telecomLogin(client, st); err != nil {
			return err
		}
	}
	res, err := telecomQuery(client, st)
	if err != nil {
		return err
	}
	data := telecomMap(telecomMap(res["responseData"])["data"])
	if data == nil || telecomMap(data["flowInfo"]) == nil {
		// token may have expired: relogin once and retry
		st.Token = ""
		if err := telecomLogin(client, st); err != nil {
			return err
		}
		res, err = telecomQuery(client, st)
		if err != nil {
			return err
		}
		data = telecomMap(telecomMap(res["responseData"])["data"])
		if data == nil {
			return errors.New("电信查询失败：接口无数据")
		}
	}
	usage, balance, vu, vt, err := parseTelecomData(data)
	if err != nil {
		return err
	}
	if st.Current != nil {
		prev := *st.Current
		st.Prev = &prev
	}
	cur := usage
	st.Current = &cur
	if st.First == nil {
		first := usage
		st.First = &first
	}
	st.Balance = balance
	st.VoiceUsed = vu
	st.VoiceTotal = vt
	st.QueriedAt = usage.At
	st.LastError = ""
	return nil
}
