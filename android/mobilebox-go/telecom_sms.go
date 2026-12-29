package mobilebox

import (
	"bytes"
	"crypto/aes"
	"crypto/md5"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	_ "image/jpeg"
	_ "image/png"
	"net/http"
	"strings"
	"time"
)

// Telecom SMS login (v2 interface family, appgologinsz.189.cn): slider
// captcha is solved locally by locating the dark notch, then an SMS code is
// sent to the phone. Protocol follows cn-carrier-monitor (MIT) /
// Pocket-Carrier. The SMS token only works with the v2 query family
// (appfuwuhd.189.cn), so queries branch on st.AuthMode.

var telecomV2Hosts = []string{
	"https://appgologinsz.189.cn",
	"https://appgologin.189.cn:9031",
}

const telecomV2QueryHost = "https://appfuwuhd.189.cn:443"

func telecomUID(phone string) string {
	sum := md5.Sum([]byte("CT_IOS_11_" + phone))
	return hex.EncodeToString(sum[:])
}

func telecomV2Header(code string) map[string]any {
	return map[string]any{
		"broadAccount":     "",
		"broadToken":       "",
		"fixedLineAccount": "",
		"fixedLineToken":   "",
		"provinceCode":     "",
		"code":             code,
		"source":           "120002",
		"sourcePassword":   "TiqmIZ",
		"userLoginName":    "",
		"clientType":       "#13.4.0#channel50#iPhone 11 Pro Max#",
		"token":            "",
		"timestamp":        time.Now().Format("20060102150405"),
		"shopId":           "20004",
	}
}

// telecomLoginV2 posts to /login/client/<code> and returns (responseData, data).
func telecomLoginV2(client *http.Client, code string, fieldData map[string]any, hdrExtra map[string]any) (map[string]any, map[string]any, error) {
	hdr := telecomV2Header(code)
	for k, v := range hdrExtra {
		hdr[k] = v
	}
	body := map[string]any{
		"headerInfos": hdr,
		"content":     map[string]any{"attach": "iPhone", "fieldData": fieldData},
	}
	var lastErr error
	for _, host := range telecomV2Hosts {
		res, err := telecomPost(client, host+"/login/client/"+code, body)
		if err != nil {
			lastErr = err
			continue
		}
		rd := telecomMap(res["responseData"])
		if rd == nil {
			rd = map[string]any{}
		}
		data := telecomMap(rd["data"])
		if data == nil {
			data = map[string]any{}
		}
		return rd, data, nil
	}
	return nil, nil, fmt.Errorf("电信登录接口不可达：%v", lastErr)
}

func aesECBEncryptB64(text string, key []byte) (string, error) {
	block, err := aes.NewCipher(key)
	if err != nil {
		return "", err
	}
	plain := []byte(text)
	pad := aes.BlockSize - len(plain)%aes.BlockSize
	for i := 0; i < pad; i++ {
		plain = append(plain, byte(pad))
	}
	out := make([]byte, len(plain))
	for i := 0; i < len(plain); i += aes.BlockSize {
		block.Encrypt(out[i:i+aes.BlockSize], plain[i:i+aes.BlockSize])
	}
	return base64.StdEncoding.EncodeToString(out), nil
}

// locateNotch finds the slider notch x in the background image: the darkest
// region under the piece mask. Returns (x, pieceWidth, bgWidth).
func locateNotch(bgB64, pieceB64 string) (int, int, int, error) {
	decode := func(s string) (image.Image, error) {
		raw, err := base64.StdEncoding.DecodeString(s)
		if err != nil {
			return nil, err
		}
		img, _, err := image.Decode(bytes.NewReader(raw))
		return img, err
	}
	bg, err := decode(bgB64)
	if err != nil {
		return 0, 0, 0, err
	}
	pc, err := decode(pieceB64)
	if err != nil {
		return 0, 0, 0, err
	}
	gray := func(img image.Image, x, y int) float64 {
		r, g, b, _ := img.At(x, y).RGBA()
		return float64(r>>8)*0.299 + float64(g>>8)*0.587 + float64(b>>8)*0.114
	}
	pb := pc.Bounds()
	x0, y0, x1, y1 := pb.Max.X, pb.Max.Y, pb.Min.X, pb.Min.Y
	for y := pb.Min.Y; y < pb.Max.Y; y++ {
		for x := pb.Min.X; x < pb.Max.X; x++ {
			_, _, _, a := pc.At(x, y).RGBA()
			if a>>8 > 128 {
				if x < x0 {
					x0 = x
				}
				if y < y0 {
					y0 = y
				}
				if x > x1 {
					x1 = x
				}
				if y > y1 {
					y1 = y
				}
			}
		}
	}
	if x1 < x0 || y1 < y0 {
		return 0, 0, 0, errors.New("滑块图为空")
	}
	pw, ph := x1-x0+1, y1-y0+1
	type pt struct{ x, y int }
	var mask []pt
	for y := 0; y < ph; y += 2 {
		for x := 0; x < pw; x += 2 {
			_, _, _, a := pc.At(x0+x, y0+y).RGBA()
			if a>>8 > 128 {
				mask = append(mask, pt{x, y})
			}
		}
	}
	if len(mask) == 0 {
		return 0, 0, 0, errors.New("滑块图为空")
	}
	bb := bg.Bounds()
	bgW, bgH := bb.Dx(), bb.Dy()
	bestX, bestScore := -1, -1e18
	yStart := y0 - 8
	if yStart < 0 {
		yStart = 0
	}
	yEnd := y0 + 8
	if yEnd > bgH-ph {
		yEnd = bgH - ph
	}
	for y := yStart; y <= yEnd; y++ {
		for x := 0; x+pw <= bgW; x += 2 {
			total := 0.0
			for _, m := range mask {
				total += gray(bg, bb.Min.X+x+m.x, bb.Min.Y+y+m.y)
			}
			score := -total / float64(len(mask))
			if score > bestScore {
				bestScore, bestX = score, x
			}
		}
	}
	if bestX < 0 {
		return 0, 0, 0, errors.New("未找到滑块缺口")
	}
	return bestX, pw, bgW, nil
}

// telecomSendSMS solves the slider and asks Telecom to text a login code.
func telecomSendSMS(st *telecomStore) error {
	client := telecomClient()
	uid := telecomUID(st.Phone)
	p1 := map[string]any{
		"deviceUid": uid, "imsi": "", "key": st.SMSKey, "payType": "",
		"phoneNum": telecomTrans(st.Phone), "salesProdId": "", "scene": "55",
		"signSignatureString": "", "validationCode": "",
	}
	_, data1, err := telecomLoginV2(client, "getLoginRandomCode", p1, nil)
	if err != nil {
		return err
	}
	if v := unicomStr(data1["key"]); v != "" {
		st.SMSKey = v
	}
	if v, ok := data1["isChinatelecom"]; ok && v != nil {
		st.SMSIsCT = fmt.Sprint(v)
	}
	for attempt := 0; attempt < 5; attempt++ {
		p2 := map[string]any{
			"account": telecomTrans(st.Phone), "clientType": "1",
			"deviceUid": telecomTrans(uid), "scene": "1",
		}
		_, d, err := telecomLoginV2(client, "getSliderVerificationPicture", p2, nil)
		if err != nil {
			return err
		}
		bg := unicomStr(d["backgroundImg"])
		if bg == "" {
			bg = unicomStr(d["bigImg"])
		}
		slider := unicomStr(d["sliderImg"])
		if slider == "" {
			slider = unicomStr(d["smallImg"])
		}
		key := unicomStr(d["key"])
		extra := unicomStr(d["extra"])
		if bg == "" || slider == "" || key == "" || extra == "" {
			continue
		}
		hx, pw, bw, err := locateNotch(bg, slider)
		if err != nil || bw <= pw {
			continue
		}
		dist := float64(hx) / float64(bw-pw)
		kb, err := base64.StdEncoding.DecodeString(extra)
		if err != nil {
			continue
		}
		stMs := time.Now().UnixMilli()
		n := 15
		var trackParts []string
		for i := 1; i <= n; i++ {
			trackParts = append(trackParts, fmt.Sprintf("%.3f#0.000#%d", (float64(hx)*float64(i)/float64(n))/float64(bw-pw), stMs+int64(i*40)))
		}
		enc := func(s string) string {
			v, _ := aesECBEncryptB64(s, kb)
			return v
		}
		vp := map[string]any{
			"account": telecomTrans(st.Phone), "clientType": "1",
			"deviceUid":    telecomTrans(uid),
			"distance":     enc(fmt.Sprintf("%.4f", dist)),
			"endTime":      enc(fmt.Sprintf("%d", stMs+600)),
			"startTime":    enc(fmt.Sprintf("%d", stMs)),
			"key":          key,
			"scene":        "1",
			"shopId":       "20004",
			"slidingTrack": enc(strings.Join(trackParts, "%")),
		}
		_, j, err := telecomLoginV2(client, "verificationSliderPicture", vp, nil)
		if err != nil {
			return err
		}
		sign := unicomStr(j["signSignatureString"])
		if sign == "" {
			time.Sleep(500 * time.Millisecond)
			continue
		}
		p3 := map[string]any{
			"deviceUid": uid, "imsi": "", "key": st.SMSKey, "payType": "",
			"phoneNum": telecomTrans(st.Phone), "salesProdId": "", "scene": "55",
			"signSignatureString": sign, "validationCode": "",
		}
		hdr3, data3, err := telecomLoginV2(client, "getLoginRandomCode", p3, nil)
		if err != nil {
			return err
		}
		if v := unicomStr(data3["key"]); v != "" {
			st.SMSKey = v
		}
		if v, ok := data3["isChinatelecom"]; ok && v != nil {
			st.SMSIsCT = fmt.Sprint(v)
		}
		code := unicomStr(hdr3["resultCode"])
		desc := unicomStr(hdr3["resultDesc"])
		if code == "0" || code == "0000" || strings.Contains(desc, "成功") ||
			strings.Contains(desc, "60s") || strings.Contains(desc, "重复获取") {
			return nil
		}
		time.Sleep(500 * time.Millisecond)
	}
	return errors.New("自动过滑块或下发短信失败，请稍后再试")
}

// telecomSMSLogin submits the SMS code (loginType=2) and stores the token.
func telecomSMSLogin(st *telecomStore, code string) error {
	client := telecomClient()
	uid := telecomUID(st.Phone)
	ts := time.Now().Format("20060102150405")
	pad := func(s string, n int) string {
		if len(s) > n {
			s = s[:n]
		}
		return s + strings.Repeat("$", n-len(s))
	}
	modelPrefix := "iPhone 11 "
	plain := modelPrefix + "16.1." + uid[:12] + st.Phone + ts + pad(code, 6) + pad("0", 4) + pad("0.000000", 2)
	cipher, err := telecomEncrypt(plain)
	if err != nil {
		return err
	}
	isct := st.SMSIsCT
	if isct == "" {
		isct = "1"
	}
	fd := map[string]any{
		"accountType":                "",
		"authentication":             base64.StdEncoding.EncodeToString([]byte(telecomTrans(code))),
		"clientType":                 "1",
		"deviceUid":                  uid,
		"isChinatelecom":             isct,
		"loginAuthCipherAsymmertric": cipher,
		"loginType":                  "2",
		"phoneNum":                   telecomTrans(st.Phone),
		"signSignatureString":        "",
		"systemVersion":              "16.1.1",
	}
	hdr, data, err := telecomLoginV2(client, "userLoginNormal", fd, map[string]any{
		"userLoginName": telecomTrans(st.Phone), "timestamp": ts,
	})
	if err != nil {
		return err
	}
	login := telecomMap(data["loginSuccessResult"])
	token := ""
	if login != nil {
		token = unicomStr(login["token"])
	}
	if token == "" {
		reason := ""
		if fail := telecomMap(data["loginFailResult"]); fail != nil {
			reason = unicomStr(fail["reason"])
		}
		if reason == "" {
			reason = unicomStr(hdr["resultDesc"])
		}
		if reason == "" {
			reason = "登录未成功"
		}
		return errors.New("电信短信登录失败：" + reason)
	}
	st.Token = token
	st.AuthMode = "sms"
	if v := unicomStr(login["provinceCode"]); v != "" {
		st.ProvinceCode = v
	}
	if v := unicomStr(login["cityCode"]); v != "" {
		st.CityCode = v
	}
	if v := unicomStr(login["userId"]); v != "" {
		st.UserID = v
	}
	return nil
}

func telecomServiceV2(client *http.Client, st *telecomStore, path, code string, fieldData map[string]any) (map[string]any, error) {
	body := map[string]any{
		"headerInfos": map[string]any{
			"broadAccount": "", "clientType": "#13.4.0#channel50#iPhone 11 Pro Max#",
			"fixedLineToken": "", "userLoginName": telecomTrans(st.Phone),
			"timestamp": time.Now().Format("20060102150405"), "broadToken": "",
			"fixedLineAccount": "", "provinceCode": st.ProvinceCode,
			"source": "120002", "code": code, "sourcePassword": "TiqmIZ",
			"token": st.Token, "shopId": "20004",
		},
		"content": map[string]any{"fieldData": fieldData, "attach": "iPhone"},
	}
	res, err := telecomPost(client, telecomV2QueryHost+"/"+path, body)
	if err != nil {
		return nil, err
	}
	rd := telecomMap(res["responseData"])
	if rd == nil {
		return nil, errors.New("电信查询失败：接口无数据（登录可能已失效）")
	}
	return rd, nil
}

// telecomQueryV2 fetches balance + flow packages + voice for SMS tokens.
func telecomQueryV2(st *telecomStore) error {
	client := telecomClient()
	// balance
	rdBal, err := telecomServiceV2(client, st, "query/queryPhoneBillBalance", "queryPhoneBillBalance", map[string]any{
		"account": telecomTrans(st.Phone), "queryFlag": "1",
		"provinceCode": st.ProvinceCode, "cityCode": st.CityCode,
		"shopId": "20004", "accessAuth": "0", "developCode": "",
		"isChinatelecom": "1", "netType": "",
	})
	if err != nil {
		return err
	}
	bal := telecomMap(rdBal["data"])
	if bal == nil || (bal["chargeBean"] == nil && bal["totalArrears"] == nil && bal["billExpense"] == nil) {
		return errors.New("电信查询失败：余额响应异常（登录可能已失效，请重新短信登录）")
	}
	bean := telecomMap(bal["chargeBean"])
	if bean != nil {
		st.Balance = numText(bean["charge"])
	}
	// flow packages (KB)
	usage := unicomUsage{At: time.Now().Unix()}
	rdPkg, err := telecomServiceV2(client, st, "query/userPackage", "userPackage", map[string]any{
		"account": telecomTrans(st.Phone), "billingCycle": time.Now().Format("200601"),
		"queryFlag": "0", "shopId": "20004", "clientType": "1",
	})
	if err != nil {
		// 流量包查询失败不能当 0 流量写成功：会显示 0 且流量通知不再重试
		return fmt.Errorf("电信流量查询失败: %v", err)
	}
	{
		data := telecomMap(rdPkg["data"])
		off := telecomMap(data["productOFFRatable"])
		pkgs, _ := off["ratableResourcePackages"].([]any)
		for _, p := range pkgs {
			pkg := telecomMap(p)
			subs, _ := pkg["productInfos"].([]any)
			if len(subs) == 0 {
				usage.GeneralUsed += unicomNum(pkg["usageAmount"]) / 1024
				usage.GeneralTotal += (unicomNum(pkg["usageAmount"]) + unicomNum(pkg["balanceAmount"])) / 1024
				continue
			}
			for _, s := range subs {
				sub := telecomMap(s)
				name := unicomStr(sub["productOFFName"])
				used := unicomNum(sub["usageAmount"]) / 1024
				total := used + unicomNum(sub["balanceAmount"])/1024
				if strings.Contains(name, "定向") || strings.Contains(name, "专属") {
					usage.FreeUsed += used
					usage.FreeTotal += total
				} else {
					usage.GeneralUsed += used
					usage.GeneralTotal += total
				}
			}
		}
	}
	// voice
	rdUsage, err := telecomServiceV2(client, st, "query/qryUserUsage", "qryUserUsage", map[string]any{
		"account": telecomTrans(st.Phone), "queryFlag": "1", "clientType": "1",
		"cityCode": st.CityCode, "provinceCode": st.ProvinceCode,
		"isChinatelecom": "1", "netType": "", "userId": st.UserID,
		"developCode": "", "isNewUser": "0", "phoneType": "0",
		"shopId": "20004", "isFromInternational": "0",
	})
	if err == nil {
		data := telecomMap(rdUsage["data"])
		pkgs, _ := data["ratableResourcePackages"].([]any)
		if len(pkgs) > 0 {
			pkg := telecomMap(pkgs[0])
			prog := telecomMap(pkg["usageProgress"])
			st.VoiceUsed = unicomNum(prog["leftBottomTitle"])
			st.VoiceTotal = unicomNum(prog["rightBottomTitle"])
		}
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
	st.QueriedAt = usage.At
	st.LastError = ""
	return nil
}

func (s *appState) handleTelecomSMSSend(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	var body struct {
		Phone string `json:"phone"`
	}
	_ = json.NewDecoder(r.Body).Decode(&body)
	s.unicomMu.Lock()
	defer s.unicomMu.Unlock()
	st := s.loadTelecom()
	digits := ""
	for _, c := range body.Phone {
		if c >= '0' && c <= '9' {
			digits += string(c)
		}
	}
	if len(digits) >= 11 {
		st.Phone = digits
	}
	if st.Phone == "" {
		writeErr(w, 400, "请先填写电信手机号")
		return
	}
	if err := telecomSendSMS(&st); err != nil {
		st.LastError = err.Error()
		s.saveTelecom(st)
		writeErr(w, 502, err.Error())
		return
	}
	s.saveTelecom(st)
	writeJSON(w, 200, telecomPayload(st))
}

func (s *appState) handleTelecomSMSLogin(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	var body struct {
		Phone string `json:"phone"`
		Code  string `json:"code"`
	}
	_ = json.NewDecoder(r.Body).Decode(&body)
	s.unicomMu.Lock()
	defer s.unicomMu.Unlock()
	st := s.loadTelecom()
	digits := ""
	for _, c := range body.Phone {
		if c >= '0' && c <= '9' {
			digits += string(c)
		}
	}
	if len(digits) >= 11 {
		st.Phone = digits
	}
	code := strings.TrimSpace(body.Code)
	if st.Phone == "" || code == "" {
		writeErr(w, 400, "请填写手机号与短信验证码")
		return
	}
	if err := telecomSMSLogin(&st, code); err != nil {
		st.LastError = err.Error()
		s.saveTelecom(st)
		writeErr(w, 502, err.Error())
		return
	}
	if err := telecomQueryV2(&st); err != nil {
		st.LastError = err.Error()
		s.saveTelecom(st)
		writeErr(w, 502, err.Error())
		return
	}
	s.saveTelecom(st)
	writeJSON(w, 200, telecomPayload(st))
}
