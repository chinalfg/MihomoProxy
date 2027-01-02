package mobilebox

import (
	"net/url"
	"strings"
)

// 内置测速地址按节点名分派（2027-01-02 起默认双地址）：
//   - 国外/代理节点（默认）：https://www.gstatic.com/generate_204
//   - 国内/直连/免流节点：http://connect.rom.miui.com/generate_204
//
// 国外地址测国内出口必然超时（国内直连打不通 Google），免流节点会被
// 误标成坏节点；国内地址测国外节点则反映不了翻墙质量。自定义测速
// 地址入口已移除，统一按节点名关键词分派。
const (
	defaultDelayProbeURL  = "https://www.gstatic.com/generate_204"
	domesticDelayProbeURL = "http://connect.rom.miui.com/generate_204"
)

// domesticProbeKeywords 节点名（含整组批量时的组名）命中任一关键词
// 即按国内节点测速。注意不收单独的 "cn"：香港 CN2 线路节点是国外出口。
var domesticProbeKeywords = []string{
	"direct", "直连", "国内", "免流", "回国", "中国", "china", "cmcc",
	"chinanet", "chinaunicom", "chinatelecom", "unicom", "telecom",
	"移动", "联通", "电信",
}

func isDomesticProbeName(name string) bool {
	low := strings.ToLower(name)
	for _, k := range domesticProbeKeywords {
		if strings.Contains(low, k) {
			return true
		}
	}
	return false
}

// rewriteDelayProbe 在转发测速请求时按节点改写 url 参数。兼容：
//   - 逐节点：proxies/<name>/delay
//   - 整组批量：group/<name>/delay（App 整组测速走这里，内核内部
//     并发测全组，单次请求出全组结果，替代旧的逐节点 4 并发慢链路；
//     组名按国内分派，组内成员多为同名场景如「免流」组）
//
// 路径形态兼容完整请求路径（/api/mihomo/...）、带斜杠路径与去掉前缀
// 后的 suffix。地址按节点名分派，不分配置开关。
func (s *appState) rewriteDelayProbe(escapedPath, rawQuery string) string {
	clean := strings.TrimPrefix(escapedPath, "/api/mihomo/")
	clean = strings.TrimPrefix(clean, "/")
	const delaySuffix = "/delay"
	var rawName string
	switch {
	case strings.HasPrefix(clean, "proxies/") && strings.HasSuffix(clean, delaySuffix):
		rawName = strings.TrimSuffix(strings.TrimPrefix(clean, "proxies/"), delaySuffix)
	case strings.HasPrefix(clean, "group/") && strings.HasSuffix(clean, delaySuffix):
		rawName = strings.TrimSuffix(strings.TrimPrefix(clean, "group/"), delaySuffix)
	default:
		return rawQuery
	}
	q, err := url.ParseQuery(rawQuery)
	if err != nil {
		return rawQuery
	}
	name, err := url.PathUnescape(rawName)
	if err != nil {
		name = rawName
	}
	target := defaultDelayProbeURL
	if isDomesticProbeName(name) {
		target = domesticDelayProbeURL
	}
	orig := q.Get("url")
	if target != orig {
		s.appendLog("info", "[app] delay probe: "+name+" -> "+target)
	}
	q.Set("url", target)
	return q.Encode()
}
