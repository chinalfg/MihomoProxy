package mobilebox

import (
	"bytes"
	"context"
	"crypto/rand"
	"debug/elf"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"sync"
	"time"

	C "github.com/metacubex/mihomo/constant"
	"golang.org/x/sys/unix"
)

const (
	coreBuiltin   = "builtin"
	maxCoreSize   = 160 << 20
	coreReadyWait = 6 * time.Second
)

// coreEntry describes an imported, mihomo-compatible core binary stored under
// dataDir/cores/<id>/core.
type coreEntry struct {
	ID         string `json:"id"`
	Name       string `json:"name"`
	Arch       string `json:"arch"`
	Version    string `json:"version"`
	Size       int64  `json:"size"`
	ImportedAt string `json:"imported_at"`
}

// extCoreState tracks the optional external core child process. All fields are
// guarded by appState.coreMu.
type extCoreState struct {
	cmd      *exec.Cmd
	fd       *os.File
	done     chan struct{}
	pid      int
	stopping bool
}

// ---------------------------------------------------------------- storage

func (s *appState) initCores() {
	if s.coresDir == "" {
		return
	}
	_ = os.MkdirAll(s.coresDir, 0o700)
	raw, err := os.ReadFile(s.coreIndex)
	if err != nil {
		return
	}
	var list []coreEntry
	if json.Unmarshal(raw, &list) != nil {
		return
	}
	valid := make([]coreEntry, 0, len(list))
	for _, e := range list {
		if e.ID == "" || e.ID == coreBuiltin {
			continue
		}
		if _, err := os.Stat(filepath.Join(s.coresDir, e.ID, "core")); err == nil {
			valid = append(valid, e)
		}
	}
	s.cores = valid
}

// saveCoresLocked persists the index; callers must hold appState.mu.
func (s *appState) saveCoresLocked() {
	if s.coresDir == "" || s.coreIndex == "" {
		return
	}
	raw, err := json.MarshalIndent(s.cores, "", "  ")
	if err == nil {
		_ = os.WriteFile(s.coreIndex, raw, 0o600)
	}
}

func (s *appState) findCore(id string) (coreEntry, bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	for _, e := range s.cores {
		if e.ID == id {
			return e, true
		}
	}
	return coreEntry{}, false
}

// coreID returns the selected core id, falling back to the builtin core when
// the stored entry is empty or no longer exists.
func (s *appState) coreID() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.coreIDLocked()
}

func (s *appState) coreIDLocked() string {
	id, _ := s.profileState["core_id"].(string)
	if id == "" || id == coreBuiltin {
		return coreBuiltin
	}
	for _, e := range s.cores {
		if e.ID == id {
			return id
		}
	}
	return coreBuiltin
}

func (s *appState) currentCoreInfo() map[string]any {
	id := s.coreID()
	if id == coreBuiltin {
		return map[string]any{"id": coreBuiltin, "name": "内置内核", "builtin": true}
	}
	if e, ok := s.findCore(id); ok {
		return map[string]any{"id": e.ID, "name": e.Name, "builtin": false}
	}
	return map[string]any{"id": coreBuiltin, "name": "内置内核", "builtin": true}
}

// selectedCore returns the imported core the user picked, if any.
func (s *appState) selectedCore() (coreEntry, bool) {
	id := s.coreID()
	if id == coreBuiltin {
		return coreEntry{}, false
	}
	return s.findCore(id)
}

func (s *appState) savedMode() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	mode, _ := s.profileState["mode"].(string)
	return mode
}

// ---------------------------------------------------------------- HTTP API

func (s *appState) handleCores(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	s.mu.Lock()
	list := make([]coreEntry, len(s.cores))
	copy(list, s.cores)
	s.mu.Unlock()
	writeJSON(w, 200, map[string]any{
		"current": s.coreID(),
		"builtin": map[string]any{
			"id":      coreBuiltin,
			"name":    "内置内核",
			"version": C.Version,
			"arch":    "arm64",
			"builtin": true,
		},
		"cores": list,
	})
}

// handleCoreImport accepts a raw executable body (POST /api/cores/import?name=x),
// validates that it is an arm64 ELF and stores it in the cores directory.
func (s *appState) handleCoreImport(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	if s.coresDir == "" {
		writeErr(w, 500, "内核目录未初始化")
		return
	}
	name := cleanCoreName(r.URL.Query().Get("name"))
	r.Body = http.MaxBytesReader(w, r.Body, maxCoreSize)
	tmp, err := os.CreateTemp(s.coresDir, "import-*.tmp")
	if err != nil {
		writeErr(w, 500, "无法写入内核目录: "+err.Error())
		return
	}
	tmpPath := tmp.Name()
	n, copyErr := io.Copy(tmp, r.Body)
	closeErr := tmp.Close()
	if copyErr != nil {
		_ = os.Remove(tmpPath)
		var mbe *http.MaxBytesError
		if errors.As(copyErr, &mbe) {
			writeErr(w, 413, "内核文件过大（上限 160 MB）")
			return
		}
		writeErr(w, 400, "上传中断: "+copyErr.Error())
		return
	}
	if closeErr != nil {
		_ = os.Remove(tmpPath)
		writeErr(w, 500, "保存内核失败: "+closeErr.Error())
		return
	}
	if n < 512 {
		_ = os.Remove(tmpPath)
		writeErr(w, 400, "文件太小，不是有效的内核")
		return
	}
	arch, err := inspectCoreELF(tmpPath)
	if err != nil {
		_ = os.Remove(tmpPath)
		writeErr(w, 400, err.Error())
		return
	}
	if arch != "arm64" {
		_ = os.Remove(tmpPath)
		writeErr(w, 400, fmt.Sprintf("当前 App 为 arm64，仅支持 arm64 内核（检测到 %s）", arch))
		return
	}
	id := newCoreID()
	dir := filepath.Join(s.coresDir, id)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		_ = os.Remove(tmpPath)
		writeErr(w, 500, "创建内核目录失败: "+err.Error())
		return
	}
	final := filepath.Join(dir, "core")
	if err := os.Rename(tmpPath, final); err != nil {
		_ = os.Remove(tmpPath)
		_ = os.RemoveAll(dir)
		writeErr(w, 500, "保存内核失败: "+err.Error())
		return
	}
	if err := os.Chmod(final, 0o755); err != nil {
		_ = os.RemoveAll(dir)
		writeErr(w, 500, "设置执行权限失败: "+err.Error())
		return
	}
	entry := coreEntry{
		ID:         id,
		Name:       name,
		Arch:       arch,
		Version:    probeCoreVersion(final),
		Size:       n,
		ImportedAt: time.Now().Format(timeFmt),
	}
	s.mu.Lock()
	s.cores = append(s.cores, entry)
	s.saveCoresLocked()
	s.mu.Unlock()
	s.appendLog("info", "[app] imported core: "+name+" ("+arch+", "+entry.Version+")")
	writeJSON(w, 200, map[string]any{"ok": true, "core": entry})
}

func (s *appState) handleCoreCurrent(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPut && r.Method != http.MethodPost {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	var body struct {
		ID string `json:"id"`
	}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		writeErr(w, 400, "请求格式错误")
		return
	}
	id := strings.TrimSpace(body.ID)
	if id == "" {
		id = coreBuiltin
	}
	if id != coreBuiltin {
		if _, ok := s.findCore(id); !ok {
			writeErr(w, 404, "内核不存在")
			return
		}
	}
	prev := s.coreID()
	s.mu.Lock()
	if s.profileState == nil {
		s.profileState = map[string]any{}
	}
	s.profileState["core_id"] = id
	s.saveState()
	s.mu.Unlock()
	restarted := false
	if prev != id {
		restarted = s.triggerRestart()
	}
	s.appendLog("info", "[app] core -> "+id)
	writeJSON(w, 200, map[string]any{"current": id, "restarted": restarted})
}

func (s *appState) handleCoreDelete(w http.ResponseWriter, r *http.Request, id string) {
	if r.Method != http.MethodDelete {
		writeErr(w, 405, "Method Not Allowed")
		return
	}
	id = strings.TrimSpace(id)
	if id == "" || id == coreBuiltin {
		writeErr(w, 400, "内置内核不可删除")
		return
	}
	wasCurrent := false
	s.mu.Lock()
	idx := -1
	for i, e := range s.cores {
		if e.ID == id {
			idx = i
			break
		}
	}
	if idx < 0 {
		s.mu.Unlock()
		writeErr(w, 404, "内核不存在")
		return
	}
	s.cores = append(s.cores[:idx], s.cores[idx+1:]...)
	s.saveCoresLocked()
	if cur, _ := s.profileState["core_id"].(string); cur == id {
		s.profileState["core_id"] = coreBuiltin
		s.saveState()
		wasCurrent = true
	}
	s.mu.Unlock()
	_ = os.RemoveAll(filepath.Join(s.coresDir, id))
	restarted := false
	if wasCurrent {
		restarted = s.triggerRestart()
	}
	s.appendLog("info", "[app] deleted core: "+id)
	writeJSON(w, 200, map[string]any{"ok": true, "current": s.coreID(), "restarted": restarted})
}

// ---------------------------------------------------------------- validation

func inspectCoreELF(path string) (string, error) {
	f, err := elf.Open(path)
	if err != nil {
		return "", errors.New("不是有效的 ELF 文件")
	}
	defer f.Close()
	if f.Type != elf.ET_EXEC && f.Type != elf.ET_DYN {
		return "", errors.New("不是可执行文件")
	}
	switch f.Machine {
	case elf.EM_AARCH64:
		return "arm64", nil
	case elf.EM_ARM:
		return "arm", nil
	case elf.EM_X86_64:
		return "amd64", nil
	case elf.EM_386:
		return "x86", nil
	default:
		return strings.ToLower(f.Machine.String()), nil
	}
}

// coreVersionPattern matches the usual version banner embedded in mihomo /
// Clash.Meta style binaries, so an imported core can be labelled even when the
// OS refuses to run it just to probe `-v`.
var coreVersionPattern = regexp.MustCompile(`(?i)(mihomo|clash[ ._-]?meta|clash|alpha-smart)[^\x00\r\n]{0,24}?v?\d+\.\d+(?:\.\d+)?(?:[-+][0-9A-Za-z._-]+)?`)

func probeCoreVersion(path string) string {
	ctx, cancel := context.WithTimeout(context.Background(), 1500*time.Millisecond)
	defer cancel()
	out, _ := exec.CommandContext(ctx, path, "-v").CombinedOutput()
	if line := firstNonEmptyLine(string(out)); line != "" {
		return trimVersionText(line)
	}
	return scanCoreVersion(path)
}

func firstNonEmptyLine(text string) string {
	for _, line := range strings.Split(text, "\n") {
		if line = strings.TrimSpace(line); line != "" {
			return line
		}
	}
	return ""
}

func trimVersionText(text string) string {
	text = strings.TrimSpace(strings.ReplaceAll(text, "\r", " "))
	if len(text) > 96 {
		text = text[:96]
	}
	return text
}

func scanCoreVersion(path string) string {
	f, err := os.Open(path)
	if err != nil {
		return ""
	}
	defer f.Close()
	const chunk = 4 << 20
	buf := make([]byte, chunk+512)
	carry := 0
	for {
		n, err := f.Read(buf[carry : carry+chunk])
		if n <= 0 {
			break
		}
		data := buf[:carry+n]
		if m := coreVersionPattern.Find(data); m != nil {
			return trimVersionText(string(m))
		}
		if len(data) > 512 {
			copy(buf, data[len(data)-512:])
			carry = 512
		} else {
			carry = len(data)
		}
		if err != nil {
			break
		}
	}
	return ""
}

func cleanCoreName(raw string) string {
	name := strings.TrimSpace(strings.ReplaceAll(raw, "\\", "/"))
	name = filepath.Base(name)
	name = strings.Trim(name, ". ")
	if name == "" || name == "." || name == "/" {
		return "core"
	}
	if runes := []rune(name); len(runes) > 60 {
		name = string(runes[:60])
	}
	return name
}

func newCoreID() string {
	buf := make([]byte, 4)
	if _, err := rand.Read(buf); err != nil {
		return fmt.Sprintf("c%08x", uint32(time.Now().UnixNano()))
	}
	return "c" + hex.EncodeToString(buf)
}

// ---------------------------------------------------------------- external process

type lastLineBox struct {
	mu   sync.Mutex
	text string
}

func (b *lastLineBox) set(v string) {
	b.mu.Lock()
	b.text = v
	b.mu.Unlock()
}

func (b *lastLineBox) get() string {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.text
}

// coreLogWriter turns a child process' stdout/stderr into in-app log lines.
type coreLogWriter struct {
	s     *appState
	level string
	last  *lastLineBox
	mu    sync.Mutex
	buf   []byte
}

func (w *coreLogWriter) Write(p []byte) (int, error) {
	w.mu.Lock()
	w.buf = append(w.buf, p...)
	for {
		idx := bytes.IndexByte(w.buf, '\n')
		if idx < 0 {
			break
		}
		line := strings.TrimRight(string(w.buf[:idx]), "\r")
		w.buf = w.buf[idx+1:]
		if strings.TrimSpace(line) != "" {
			if w.last != nil {
				w.last.set(line)
			}
			w.s.appendLog(w.level, "[core] "+line)
		}
	}
	if len(w.buf) > 8192 {
		w.buf = w.buf[len(w.buf)-4096:]
	}
	w.mu.Unlock()
	return len(p), nil
}

// startExternalCore launches the imported core as a child process and hands it
// the VPN TUN fd. Callers must hold appState.coreMu.
func (s *appState) startExternalCore(fd int, entry coreEntry) error {
	bin := filepath.Join(s.coresDir, entry.ID, "core")
	if _, err := os.Stat(bin); err != nil {
		return fmt.Errorf("内核文件不存在: %s", entry.Name)
	}
	raw, err := os.ReadFile(s.activePath)
	if err != nil {
		return fmt.Errorf("读取配置失败: %w", err)
	}
	tunFile := os.NewFile(uintptr(fd), "tun")
	if tunFile == nil {
		return errors.New("无效的 TUN 文件描述符")
	}
	runPath := filepath.Join(s.configDir, "core-run.yaml")

	strategies := []string{"file", "memfd"}
	if runtime.GOOS == "android" {
		// Android 10+ refuses to exec files from the app data directory, so try
		// an fd/memfd launch first and fall back to a plain exec.
		strategies = []string{"memfd", "file"}
	}
	var lastErr error
	for _, strategy := range strategies {
		cmd, last, cleanup, err := s.prepareExternalStart(bin, raw, runPath, tunFile, strategy)
		if err != nil {
			lastErr = err
			continue
		}
		s.appendLog("info", "starting external core: "+entry.Name+" ("+strategy+")")
		if err := cmd.Start(); err != nil {
			cleanup()
			lastErr = err
			continue
		}
		// let the child own its copies; the parent keeps tunFile for cleanup
		if strategy == "memfd" {
			cleanup()
		}
		// wait until the controller answers or the process exits
		done := make(chan struct{})
		s.ext.cmd = cmd
		s.ext.fd = tunFile
		s.ext.done = done
		s.ext.pid = cmd.Process.Pid
		s.ext.stopping = false
		s.lastFD = fd
		go s.awaitExternalCore(cmd, done)
		return s.waitExternalReady(done, last)
	}
	_ = tunFile.Close()
	if lastErr == nil {
		lastErr = errors.New("无法启动外部内核")
	}
	return fmt.Errorf("启动外部内核失败: %w", lastErr)
}

// prepareExternalStart builds the child command and writes its runtime config.
// It returns the shared "last log line" box and a cleanup function for
// temporary descriptors created here.
func (s *appState) prepareExternalStart(bin string, raw []byte, runPath string, tunFile *os.File, strategy string) (*exec.Cmd, *lastLineBox, func(), error) {
	files := []*os.File{}
	cleanup := func() {}
	if strategy == "memfd" {
		memFile, err := memfdFromFile(bin)
		if err != nil {
			return nil, nil, cleanup, fmt.Errorf("准备内存内核失败: %w", err)
		}
		cleanup = func() { _ = memFile.Close() }
		files = append(files, memFile, tunFile)
	} else {
		files = append(files, tunFile)
	}
	childFD := 3 + len(files) - 1
	patched, err := patchConfigWith(raw, childFD, s.tunStack(), patchOptions{
		controller: fmt.Sprintf("%s:%d", ctlHost, ctlPort),
		secret:     s.secret,
		mode:       s.savedMode(),
	})
	if err != nil {
		cleanup()
		return nil, nil, cleanup, err
	}
	if err := os.WriteFile(runPath, patched, 0o600); err != nil {
		cleanup()
		return nil, nil, cleanup, err
	}
	path := bin
	if strategy == "memfd" {
		path = "/proc/self/fd/3"
	}
	cmd := exec.Command(path, "-d", s.configDir, "-f", runPath)
	cmd.ExtraFiles = files
	last := &lastLineBox{}
	cmd.Stdout = &coreLogWriter{s: s, level: "info", last: last}
	cmd.Stderr = &coreLogWriter{s: s, level: "error", last: last}
	return cmd, last, cleanup, nil
}

// memfdFromFile copies the core binary into an anonymous memory file so it can
// be executed on Android without a writable/executable path.
func memfdFromFile(path string) (*os.File, error) {
	src, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer src.Close()
	fd, err := unix.MemfdCreate("mobilebox-core", 0)
	if err != nil {
		return nil, err
	}
	f := os.NewFile(uintptr(fd), "memfd-core")
	if _, err := io.Copy(f, src); err != nil {
		_ = f.Close()
		return nil, err
	}
	if err := unix.Fchmod(fd, 0o755); err != nil {
		_ = f.Close()
		return nil, err
	}
	return f, nil
}

// awaitExternalCore reaps the child and resets the state it owned.
func (s *appState) awaitExternalCore(cmd *exec.Cmd, done chan struct{}) {
	werr := cmd.Wait()
	close(done)
	s.coreMu.Lock()
	if s.ext.cmd != cmd {
		s.coreMu.Unlock()
		return
	}
	stopping := s.ext.stopping
	s.ext.cmd = nil
	s.ext.done = nil
	s.ext.pid = 0
	s.ext.stopping = false
	if s.ext.fd != nil {
		_ = s.ext.fd.Close()
		s.ext.fd = nil
	}
	wasRunning := s.running
	s.running = false
	s.startedAt = time.Time{}
	s.lastFD = 0
	s.cpuTicks = 0
	s.cpuAt = time.Time{}
	s.coreMu.Unlock()
	if stopping {
		s.appendLog("info", "external core stopped")
		return
	}
	if wasRunning || werr != nil {
		msg := "外部内核已退出"
		if werr != nil {
			msg += ": " + werr.Error()
		}
		s.appendLog("error", msg)
	}
}

func (s *appState) waitExternalReady(done chan struct{}, last *lastLineBox) error {
	deadline := time.Now().Add(coreReadyWait)
	for {
		select {
		case <-done:
			if line := last.get(); line != "" {
				return fmt.Errorf("外部内核启动失败: %s", line)
			}
			return errors.New("外部内核启动失败（进程提前退出，请查看实时日志）")
		default:
		}
		if s.ctlGet("/version") != nil {
			break
		}
		if time.Now().After(deadline) {
			s.killExternalCoreLocked()
			return errors.New("外部内核启动超时（控制接口未就绪）")
		}
		time.Sleep(150 * time.Millisecond)
	}
	s.running = true
	s.startedAt = time.Now()
	s.cpuTicks = 0
	s.cpuAt = time.Time{}
	s.appendLog("info", "外部内核已启动")
	return nil
}

// killExternalCoreLocked terminates the child process. Callers must hold
// appState.coreMu.
func (s *appState) killExternalCoreLocked() {
	cmd := s.ext.cmd
	if cmd == nil {
		return
	}
	s.ext.stopping = true
	done := s.ext.done
	if cmd.Process != nil {
		_ = cmd.Process.Kill()
	}
	if done != nil {
		select {
		case <-done:
		case <-time.After(3 * time.Second):
		}
	}
	s.ext.cmd = nil
	s.ext.done = nil
	s.ext.pid = 0
	s.ext.stopping = false
	if s.ext.fd != nil {
		_ = s.ext.fd.Close()
		s.ext.fd = nil
	}
}
