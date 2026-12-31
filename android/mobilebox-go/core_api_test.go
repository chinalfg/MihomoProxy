package mobilebox

import (
	"fmt"
	"math"
	"net"
	"net/http"
	"os"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

func TestCPUPercentWhole(t *testing.T) {
	// 截图场景：2 秒涨 15 tick = 单核 7.5%，8 核整机应约 0.9%，不是 7.5%。
	if got := cpuPercentWhole(15, 2*time.Second, 8); math.Abs(got-0.9375) > 1e-9 {
		t.Fatalf("idle whole-device cpu = %v, want 0.9375", got)
	}
	// 8 核全满：2 秒涨 1600 tick（16 CPU 秒）= 整机 100%，封顶不超。
	if got := cpuPercentWhole(1600, 2*time.Second, 8); got != 100 {
		t.Fatalf("full cpu = %v, want 100", got)
	}
	if got := cpuPercentWhole(99999, time.Second, 8); got != 100 {
		t.Fatalf("over cpu = %v, want capped 100", got)
	}
	if got := cpuPercentWhole(0, 2*time.Second, 8); got != 0 {
		t.Fatalf("zero delta = %v", got)
	}
	if got := cpuPercentWhole(-5, 2*time.Second, 8); got != 0 {
		t.Fatalf("negative delta = %v", got)
	}
	if got := cpuPercentWhole(100, 0, 8); got != 0 {
		t.Fatalf("zero elapsed = %v", got)
	}
	// 核数异常时按单核算，不除零。
	if got := cpuPercentWhole(100, time.Second, 0); got != 100 {
		t.Fatalf("numCPU=0 cpu = %v, want 100", got)
	}
}

func TestStatsNoCorePID(t *testing.T) {
	// 内核没跑（pid=0）回 0/0，不能拿后端自身进程冒充。
	s := &appState{cpuPID: 123, cpuTicks: 999, cpuHist: []float64{50}}
	if cpu, mem := s.stats(); cpu != 0 || mem != 0 {
		t.Fatalf("stats with no core = %v/%v, want 0/0", cpu, mem)
	}
	if s.cpuPID != 0 || s.cpuHist != nil {
		t.Fatalf("baseline not cleared: pid=%d hist=%v", s.cpuPID, s.cpuHist)
	}
	if pid := s.corePID(); pid != 0 {
		t.Fatalf("corePID = %d, want 0", pid)
	}
}

func TestStatsPIDChangeRebaselines(t *testing.T) {
	// 换进程（重启）首轮只重建基线回 CPU 0，旧 hist 不许带过来乱跳。
	s := &appState{cpuPID: 999999, cpuTicks: 1, cpuAt: time.Now(), cpuHist: []float64{88}}
	s.ext.pid = os.Getpid()
	cpu, mem := s.stats()
	if cpu != 0 {
		t.Fatalf("cpu after pid change = %v, want 0 (rebaseline)", cpu)
	}
	if mem <= 0 {
		t.Fatalf("mem = %v, want >0", mem)
	}
	if s.cpuPID != os.Getpid() || s.cpuHist != nil {
		t.Fatalf("baseline not rebuilt: pid=%d hist=%v", s.cpuPID, s.cpuHist)
	}
}

// 首页每秒流量轮询必须合并：并发请求只打一次内核 /connections，
// 900ms 内复用缓存，过期后才再打。
func TestTrafficSummaryCoalesces(t *testing.T) {
	var hits atomic.Int32
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	srv := &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		hits.Add(1)
		time.Sleep(50 * time.Millisecond)
		fmt.Fprint(w, `{"downloadTotal":1000,"uploadTotal":200,"connections":[{},{},{}]}`)
	})}
	go srv.Serve(ln)
	defer srv.Close()
	oldPort := ctlPort
	ctlPort = ln.Addr().(*net.TCPAddr).Port
	defer func() { ctlPort = oldPort; markCtlUp() }()
	markCtlUp()

	s := &appState{}
	s.runningFlag.Store(true)
	var wg sync.WaitGroup
	for i := 0; i < 8; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			if got := s.trafficSummary(); got.downloadTotal != 1000 || got.count != 3 {
				t.Errorf("summary = %+v", got)
			}
		}()
	}
	wg.Wait()
	if hits.Load() != 1 {
		t.Fatalf("concurrent polls hit core %d times, want 1", hits.Load())
	}
	_ = s.trafficSummary()
	if hits.Load() != 1 {
		t.Fatalf("cached poll hit core again: %d", hits.Load())
	}
	s.ovMu.Lock()
	s.ovConnsAt = time.Now().Add(-time.Second)
	s.ovMu.Unlock()
	_ = s.trafficSummary()
	if hits.Load() != 2 {
		t.Fatalf("stale cache did not refetch: hits=%d", hits.Load())
	}
}
