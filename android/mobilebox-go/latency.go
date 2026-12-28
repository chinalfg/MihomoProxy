package mobilebox

import (
	"fmt"
	"io"
	"net/http"
	"net/url"
	"sync"
	"time"
)

// 首页延迟卡：Baidu / Cloudflare / Google 三站实测延迟（毫秒）。
// 内核运行中走混合端口，按当前规则分流（百度多半直连、Google 走节点），
// 测的是真实访问路径；内核没跑时直连测。每次新建连接（含 TLS 握手），
// 计时到响应头到达为止，状态码不限（403 也算通）。
var latencyTargets = []struct {
	key string
	url string
}{
	{"baidu", "https://www.baidu.com/"},
	{"cloudflare", "https://cp.cloudflare.com/generate_204"},
	{"google", "https://www.google.com/generate_204"},
}

func measureLatency(client *http.Client, target string) (int64, bool) {
	req, err := http.NewRequest(http.MethodGet, target, nil)
	if err != nil {
		return 0, false
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (Linux; Android 14) MihomoBox")
	started := time.Now()
	resp, err := client.Do(req)
	if err != nil {
		return 0, false
	}
	ms := time.Since(started).Milliseconds()
	_, _ = io.Copy(io.Discard, io.LimitReader(resp.Body, 4096))
	_ = resp.Body.Close()
	if ms < 1 {
		ms = 1
	}
	return ms, true
}

func (s *appState) latency() map[string]any {
	running := s.isRunning()
	client := &http.Client{
		Timeout: 5 * time.Second,
		// 不跟随重定向：拿到响应头即算通，少一跳更接近真实延迟
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			return http.ErrUseLastResponse
		},
	}
	tr := &http.Transport{DisableKeepAlives: true}
	defer tr.CloseIdleConnections()
	if running {
		configs := s.ctlGet("/configs")
		port := int64Or(configs["mixed-port"], 0)
		if port == 0 {
			port = int64Or(configs["port"], 7890)
		}
		if port == 0 {
			port = 7890
		}
		if u, err := url.Parse(fmt.Sprintf("http://127.0.0.1:%d", port)); err == nil {
			tr.Proxy = http.ProxyURL(u)
		}
	}
	client.Transport = tr

	out := map[string]any{"running": running}
	var mu sync.Mutex
	var wg sync.WaitGroup
	for _, t := range latencyTargets {
		wg.Add(1)
		go func(key, target string) {
			defer wg.Done()
			ms, ok := measureLatency(client, target)
			mu.Lock()
			if ok {
				out[key] = ms
			} else {
				out[key] = nil
			}
			mu.Unlock()
		}(t.key, t.url)
	}
	wg.Wait()
	return out
}

func (s *appState) handleLatency(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, 200, s.latency())
}
