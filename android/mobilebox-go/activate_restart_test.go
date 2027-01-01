package mobilebox

import (
	"errors"
	"os"
	"path/filepath"
	"sync/atomic"
	"testing"
)

type fakeCallbacks struct {
	restarts atomic.Int32
	err      error
}

func (f *fakeCallbacks) StartVPN() error   { return nil }
func (f *fakeCallbacks) StopVPN() error    { return nil }
func (f *fakeCallbacks) RestartVPN() error { f.restarts.Add(1); return f.err }

// 切换配置且内核运行中：必须触发重启并等完成才回报 restarted。
func TestActivateProfileRestartsRunningCore(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	other := filepath.Join(filepath.Dir(path), "other.yaml")
	if err := os.WriteFile(other, []byte(syncedSample), 0o600); err != nil {
		t.Fatal(err)
	}
	cb := &fakeCallbacks{}
	s.cb = cb
	s.setRunning(true)
	restarted, _, err := s.activateProfile("other")
	if err != nil {
		t.Fatal(err)
	}
	if !restarted || cb.restarts.Load() != 1 {
		t.Fatalf("restarted=%v restarts=%d", restarted, cb.restarts.Load())
	}
	if s.activeName() != "other" {
		t.Fatalf("active=%s", s.activeName())
	}
}

// 内核未运行：只切换不启动。
func TestActivateProfileStoppedCoreNoRestart(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	other := filepath.Join(filepath.Dir(path), "other.yaml")
	if err := os.WriteFile(other, []byte(syncedSample), 0o600); err != nil {
		t.Fatal(err)
	}
	cb := &fakeCallbacks{}
	s.cb = cb
	restarted, _, err := s.activateProfile("other")
	if err != nil || restarted || cb.restarts.Load() != 0 {
		t.Fatalf("restarted=%v restarts=%d err=%v", restarted, cb.restarts.Load(), err)
	}
}

// 重启失败明示，不假装切好。
func TestActivateProfileRestartFailureSurfaces(t *testing.T) {
	s, path := structureTestState(t, syncedSample)
	other := filepath.Join(filepath.Dir(path), "other.yaml")
	if err := os.WriteFile(other, []byte(syncedSample), 0o600); err != nil {
		t.Fatal(err)
	}
	s.cb = &fakeCallbacks{err: errors.New("boom")}
	s.setRunning(true)
	if _, _, err := s.activateProfile("other"); err == nil {
		t.Fatal("expected restart error")
	}
}
