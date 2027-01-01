package mobilebox

import (
	"encoding/base64"
	"encoding/json"
	"fmt"
	"net"
	"net/url"
	"strconv"
	"strings"

	"gopkg.in/yaml.v3"
)

// normalizeSubscription 把 base64 订阅或节点链接列表转成 Clash YAML。
// 已是 YAML 映射时原样返回。机场通用订阅（vmess/vless/ss/trojan 链接
// 整体 base64）以前会被当 YAML 解析直接报错。
func normalizeSubscription(content string) string {
	trimmed := strings.TrimSpace(content)
	if trimmed == "" {
		return content
	}
	var doc map[string]any
	if yaml.Unmarshal([]byte(trimmed), &doc) == nil && len(doc) > 0 {
		return content
	}
	text := trimmed
	if decoded, ok := decodeBase64Loose(trimmed); ok {
		text = decoded
	}
	var proxies []map[string]any
	seen := map[string]int{}
	for _, line := range strings.Split(text, "\n") {
		line = strings.TrimSpace(line)
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		p := parseNodeLink(line)
		if p == nil {
			continue
		}
		name, _ := p["name"].(string)
		if name == "" {
			name = fmt.Sprintf("节点-%d", len(proxies)+1)
		}
		// 去重必须连生成名一起登记：A、A、A-2 时第二个生成 A-2，
		// 第三个原名 A-2 若不查生成名就会重名进配置。
		if seen[name] > 0 {
			base := name
			for n := seen[base] + 1; ; n++ {
				candidate := fmt.Sprintf("%s-%d", base, n)
				if seen[candidate] == 0 {
					seen[base] = n
					name = candidate
					break
				}
			}
		}
		seen[name] = 1
		p["name"] = name
		proxies = append(proxies, p)
	}
	if len(proxies) == 0 {
		return content
	}
	names := make([]any, 0, len(proxies))
	plist := make([]any, 0, len(proxies))
	for _, p := range proxies {
		names = append(names, p["name"])
		plist = append(plist, p)
	}
	out := map[string]any{
		"proxies": plist,
		"proxy-groups": []any{
			map[string]any{"name": "国外代理", "type": "select", "proxies": append(names, "DIRECT")},
		},
		"rules": []any{"MATCH,国外代理"},
	}
	raw, err := yaml.Marshal(out)
	if err != nil {
		return content
	}
	return string(raw)
}

func decodeBase64Loose(s string) (string, bool) {
	compact := strings.Join(strings.Fields(s), "")
	if len(compact) < 16 {
		return "", false
	}
	for _, enc := range []*base64.Encoding{
		base64.StdEncoding, base64.RawStdEncoding,
		base64.URLEncoding, base64.RawURLEncoding,
	} {
		if raw, err := enc.DecodeString(compact); err == nil {
			text := string(raw)
			if strings.Contains(text, "://") {
				return text, true
			}
		}
	}
	return "", false
}

func b64decode(s string) (string, bool) {
	s = strings.TrimSpace(s)
	for _, enc := range []*base64.Encoding{
		base64.StdEncoding, base64.RawStdEncoding,
		base64.URLEncoding, base64.RawURLEncoding,
	} {
		if raw, err := enc.DecodeString(s); err == nil {
			return string(raw), true
		}
	}
	return "", false
}

func parseNodeLink(line string) map[string]any {
	scheme, _, ok := strings.Cut(line, "://")
	if !ok {
		return nil
	}
	switch strings.ToLower(scheme) {
	case "vmess":
		return parseVMess(line)
	case "vless", "trojan", "hysteria2", "hy2", "tuic":
		return parseURLNode(line, strings.ToLower(scheme))
	case "ss":
		return parseSS(line)
	case "socks", "socks5", "http", "https":
		return parseURLNode(line, strings.ToLower(scheme))
	}
	return nil
}

func parseVMess(line string) map[string]any {
	raw, ok := b64decode(strings.TrimPrefix(line, "vmess://"))
	if !ok {
		return nil
	}
	var v map[string]any
	if json.Unmarshal([]byte(raw), &v) != nil {
		return nil
	}
	get := func(k string) string {
		switch x := v[k].(type) {
		case string:
			return x
		case float64:
			return strconv.FormatInt(int64(x), 10)
		}
		return ""
	}
	port, _ := strconv.Atoi(get("port"))
	if get("add") == "" || port == 0 || get("id") == "" {
		return nil
	}
	aid, _ := strconv.Atoi(get("aid"))
	p := map[string]any{
		"name": get("ps"), "type": "vmess", "server": get("add"), "port": port,
		"uuid": get("id"), "alterId": aid, "cipher": "auto", "udp": true,
	}
	if scy := get("scy"); scy != "" {
		p["cipher"] = scy
	}
	network := get("net")
	if network == "" {
		network = "tcp"
	}
	p["network"] = network
	if get("tls") == "tls" {
		p["tls"] = true
		if sni := get("sni"); sni != "" {
			p["servername"] = sni
		} else if host := get("host"); host != "" {
			p["servername"] = host
		}
	}
	if get("type") == "http" && network == "tcp" {
		headers := map[string]any{}
		if host := get("host"); host != "" {
			headers["Host"] = []any{host}
		}
		p["http-opts"] = map[string]any{
			"method": "GET", "path": []any{orDefault(get("path"), "/")}, "headers": headers,
		}
	}
	switch network {
	case "ws":
		ws := map[string]any{"path": orDefault(get("path"), "/")}
		if host := get("host"); host != "" {
			ws["headers"] = map[string]any{"Host": host}
		}
		p["ws-opts"] = ws
	case "grpc":
		p["grpc-opts"] = map[string]any{"grpc-service-name": get("path")}
	case "h2":
		p["h2-opts"] = map[string]any{"path": orDefault(get("path"), "/"), "host": []any{get("host")}}
	}
	return p
}

func parseSS(line string) map[string]any {
	rest := strings.TrimPrefix(line, "ss://")
	name := ""
	if i := strings.Index(rest, "#"); i >= 0 {
		name, _ = url.PathUnescape(rest[i+1:])
		rest = rest[:i]
	}
	if i := strings.Index(rest, "?"); i >= 0 {
		rest = rest[:i]
	}
	var userinfo, hostport string
	if at := strings.LastIndex(rest, "@"); at >= 0 {
		userinfo, hostport = rest[:at], rest[at+1:]
		if decoded, ok := b64decode(userinfo); ok && strings.Contains(decoded, ":") {
			userinfo = decoded
		} else if unesc, err := url.PathUnescape(userinfo); err == nil {
			userinfo = unesc
		}
	} else {
		decoded, ok := b64decode(rest)
		if !ok {
			return nil
		}
		at := strings.LastIndex(decoded, "@")
		if at < 0 {
			return nil
		}
		userinfo, hostport = decoded[:at], decoded[at+1:]
	}
	cipher, password, ok := strings.Cut(userinfo, ":")
	if !ok {
		return nil
	}
	host, portStr, err := net.SplitHostPort(hostport)
	if err != nil {
		return nil
	}
	port, _ := strconv.Atoi(portStr)
	if host == "" || port == 0 {
		return nil
	}
	return map[string]any{
		"name": name, "type": "ss", "server": host, "port": port,
		"cipher": cipher, "password": password, "udp": true,
	}
}

func parseURLNode(line, scheme string) map[string]any {
	u, err := url.Parse(line)
	if err != nil || u.Host == "" {
		return nil
	}
	port, _ := strconv.Atoi(u.Port())
	host := u.Hostname()
	q := u.Query()
	name, _ := url.PathUnescape(u.Fragment)
	p := map[string]any{"name": name, "server": host, "port": port, "udp": true}
	switch scheme {
	case "vless":
		p["type"] = "vless"
		p["uuid"] = u.User.Username()
		if flow := q.Get("flow"); flow != "" {
			p["flow"] = flow
		}
		applyTransport(p, q)
		security := q.Get("security")
		if security == "tls" || security == "reality" {
			p["tls"] = true
			if sni := q.Get("sni"); sni != "" {
				p["servername"] = sni
			}
			if fp := q.Get("fp"); fp != "" {
				p["client-fingerprint"] = fp
			}
			if security == "reality" {
				reality := map[string]any{"public-key": q.Get("pbk")}
				if sid := q.Get("sid"); sid != "" {
					reality["short-id"] = sid
				}
				p["reality-opts"] = reality
			}
		}
	case "trojan":
		p["type"] = "trojan"
		p["password"] = u.User.Username()
		if sni := q.Get("sni"); sni != "" {
			p["sni"] = sni
		}
		applyTransport(p, q)
	case "hysteria2", "hy2":
		p["type"] = "hysteria2"
		p["password"] = u.User.Username()
		if sni := q.Get("sni"); sni != "" {
			p["sni"] = sni
		}
		if obfs := q.Get("obfs"); obfs != "" {
			p["obfs"] = obfs
			p["obfs-password"] = q.Get("obfs-password")
		}
	case "tuic":
		p["type"] = "tuic"
		p["uuid"] = u.User.Username()
		if pw, ok := u.User.Password(); ok {
			p["password"] = pw
		}
		if sni := q.Get("sni"); sni != "" {
			p["sni"] = sni
		}
		if cc := q.Get("congestion_control"); cc != "" {
			p["congestion-controller"] = cc
		}
		if alpn := q.Get("alpn"); alpn != "" {
			p["alpn"] = []any{alpn}
		}
	case "socks", "socks5":
		p["type"] = "socks5"
		if u.User != nil {
			p["username"] = u.User.Username()
			if pw, ok := u.User.Password(); ok {
				p["password"] = pw
			}
		}
	case "http", "https":
		p["type"] = "http"
		if scheme == "https" {
			p["tls"] = true
		}
		if u.User != nil {
			p["username"] = u.User.Username()
			if pw, ok := u.User.Password(); ok {
				p["password"] = pw
			}
		}
	}
	if port == 0 {
		switch scheme {
		case "vless", "trojan", "hysteria2", "hy2", "tuic", "https":
			p["port"] = 443
		case "socks", "socks5":
			p["port"] = 1080
		default:
			p["port"] = 80
		}
	}
	if host == "" {
		return nil
	}
	return p
}

func applyTransport(p map[string]any, q url.Values) {
	network := q.Get("type")
	if network == "" {
		network = "tcp"
	}
	p["network"] = network
	if network == "http" || (network == "tcp" && q.Get("headerType") == "http") {
		headers := map[string]any{}
		if host := q.Get("host"); host != "" {
			headers["Host"] = []any{host}
		}
		p["http-opts"] = map[string]any{
			"method": "GET", "path": []any{orDefault(q.Get("path"), "/")}, "headers": headers,
		}
	}
	switch network {
	case "ws":
		ws := map[string]any{"path": orDefault(q.Get("path"), "/")}
		if host := q.Get("host"); host != "" {
			ws["headers"] = map[string]any{"Host": host}
		}
		p["ws-opts"] = ws
	case "grpc":
		p["grpc-opts"] = map[string]any{"grpc-service-name": q.Get("serviceName")}
	case "xhttp", "splithttp":
		p["xhttp-opts"] = map[string]any{"path": orDefault(q.Get("path"), "/"), "host": q.Get("host")}
	}
}

func orDefault(s, def string) string {
	if s == "" {
		return def
	}
	return s
}
