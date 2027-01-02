package mobilebox

import (
	"archive/tar"
	"archive/zip"
	"bytes"
	"compress/gzip"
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

	"golang.org/x/sys/unix"
)

const (
	coreBuiltin = "builtin"
	maxCoreSize = 160 << 20
	// 内核启动要同步拉 proxy-providers/rule-providers（无缓存时每个 http
	// provider 超时 10s），controller 在其后才监听；6s 会误杀正在启动的
	// 内核（选免流覆写实测 6s 超时失败、第二次缓存后才起）。放宽到 30s，
	// 进程提前退出仍立即报错，不等满。
	coreReadyWait = 30 * time.Second
	androidLinker = "/system/bin/linker64"
)

// errCoreTooLarge is returned when an uploaded (or decompressed) core exceeds
// maxCoreSize.
var errCoreTooLarge = errors.New("内核文件过大（上限 160 MB）")

// coreEntry describes an imported, mihomo-compatible core binary stored under
// dataDir/cores/<id>/core.
type coreEntry struct {
	ID         string `json:"id"`
	Name       string `json:"name"`
	Arch       string `json:"arch"`
	Version    string `json:"version"`
	Size       int64  `json:"size"`
	ImportedAt string `json:"imported_at"`
	Preset     bool   `json:"preset,omitempty"`
}

// extCoreState tracks the optional external core child process. All fields are
// guarded by appState.coreMu.
type extCoreState struct {
	cmd      *exec.Cmd
	fd       *os.File
	done     chan struct{}
	pid      int // 内核进程 pid（su 拉起时取 pidfile，不是 su 的 pid）
	stopping bool
	mode     string // 本次启动的接管方式 tun/ebpf/tproxy
	root     *rootProbe
	rules    bool // TProxy iptables 规则已下发（停机/死亡必须清理）
}

// ---------------------------------------------------------------- storage

func (s *appState) initCores() {
	if s.coresDir == "" {
		return
	}
	_ = os.MkdirAll(s.coresDir, 0o700)
	var list []coreEntry
	if raw, err := os.ReadFile(s.coreIndex); err == nil {
		_ = json.Unmarshal(raw, &list)
	}
	valid := make([]coreEntry, 0, len(list)+len(corePresets))
	// Bundled cores come first, then user-imported ones. They are always
	// present in the list, whether or not their binary was unpacked yet.
	for _, p := range corePresets {
		valid = append(valid, s.presetCoreEntry(p))
	}
	for _, e := range list {
		if e.ID == "" || e.ID == coreBuiltin || e.Preset {
			continue
		}
		if _, ok := findPreset(e.ID); ok {
			continue
		}
		if _, err := os.Stat(filepath.Join(s.coresDir, e.ID, "core")); err == nil {
			valid = append(valid, e)
		}
	}
	s.cores = valid
	// 旧版本用户可能停留在内置内核或被移除的 Go 预置内核上；升级后自动迁移到唯一内核。
	if s.profileState != nil {
		if id, _ := s.profileState["core_id"].(string); id == coreBuiltin || id == "preset-mihomo-smart" {
			s.profileState["core_id"] = defaultCoreID()
		}
	}
}

// saveCoresLocked persists the index; callers must hold appState.mu.
func (s *appState) saveCoresLocked() {
	if s.coresDir == "" || s.coreIndex == "" {
		return
	}
	persisted := make([]coreEntry, 0, len(s.cores))
	for _, e := range s.cores {
		if !e.Preset {
			persisted = append(persisted, e)
		}
	}
	raw, err := json.MarshalIndent(persisted, "", "  ")
	if err == nil {
		s.writeFileAtomic(s.coreIndex, raw)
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
	if id == "" {
		return defaultCoreID()
	}
	for _, e := range s.cores {
		if e.ID == id {
			return id
		}
	}
	return defaultCoreID()
}

func (s *appState) currentCoreInfo() map[string]any {
	id := s.coreID()
	if e, ok := s.findCore(id); ok {
		return map[string]any{"id": e.ID, "name": e.Name, "builtin": e.Preset}
	}
	return map[string]any{"id": id, "name": "Dance RS", "builtin": true}
}

// selectedCore returns the imported core the user picked, if any.
func (s *appState) selectedCore() (coreEntry, bool) {
	return s.findCore(s.coreID())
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
		"cores":   list,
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
	// Official mihomo Android builds are shipped as .gz archives, so unwrap
	// gzip / zip before validating the ELF.
	expanded, size, expErr := expandCoreUpload(tmpPath, s.coresDir)
	if expErr != nil {
		_ = os.Remove(tmpPath)
		if errors.Is(expErr, errCoreTooLarge) {
			writeErr(w, 413, expErr.Error())
			return
		}
		writeErr(w, 400, expErr.Error())
		return
	}
	if expanded != tmpPath {
		_ = os.Remove(tmpPath)
		tmpPath = expanded
	}
	n = size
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
	// Rust 内核 -v 探测需要 libc++_shared.so 在同目录；导入时就备好，
	// 否则探测必失败、版本显示未知（启动时还会再补一次）。
	_ = s.materializeRuntimeLibs(id)
	entry := coreEntry{
		ID:         id,
		Name:       name,
		Arch:       arch,
		Version:    probeCoreVersion(final),
		Size:       n,
		ImportedAt: time.Now().Format(timeFmt),
	}
	s.mu.Lock()
	// 同名重复导入（升级内核常见）清掉旧的非当前条目，避免列表里
	// 一堆同名内核、点到旧版还以为导入没生效。
	curID, _ := s.profileState["core_id"].(string)
	kept := s.cores[:0]
	var staleDirs []string
	for _, e := range s.cores {
		if !e.Preset && e.Name == entry.Name && e.ID != curID {
			staleDirs = append(staleDirs, filepath.Join(s.coresDir, e.ID))
			continue
		}
		kept = append(kept, e)
	}
	s.cores = append(kept, entry)
	s.saveCoresLocked()
	s.mu.Unlock()
	for _, d := range staleDirs {
		_ = os.RemoveAll(d)
	}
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
	if id == "" || id == coreBuiltin {
		id = defaultCoreID()
	}
	if _, ok := s.findCore(id); !ok {
		writeErr(w, 404, "内核不存在")
		return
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
	restartErr := ""
	if prev != id && s.isRunning() {
		var rerr error
		restarted, rerr = s.triggerRestartAndWait(45 * time.Second)
		if rerr != nil {
			restartErr = rerr.Error()
		}
	}
	s.appendLog("info", "[app] core -> "+id)
	writeJSON(w, 200, map[string]any{"current": id, "restarted": restarted, "restarting": false, "restart_error": restartErr})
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
	if s.cores[idx].Preset {
		s.mu.Unlock()
		writeErr(w, 400, "内置内核不可删除，可在列表中直接切换")
		return
	}
	s.cores = append(s.cores[:idx], s.cores[idx+1:]...)
	s.saveCoresLocked()
	if cur, _ := s.profileState["core_id"].(string); cur == id {
		s.profileState["core_id"] = defaultCoreID()
		s.saveState()
		wasCurrent = true
	}
	s.mu.Unlock()
	_ = os.RemoveAll(filepath.Join(s.coresDir, id))
	restarted := false
	restartErr := ""
	if wasCurrent && s.isRunning() {
		var rerr error
		restarted, rerr = s.triggerRestartAndWait(45 * time.Second)
		if rerr != nil {
			restartErr = rerr.Error()
		}
	}
	s.appendLog("info", "[app] deleted core: "+id)
	writeJSON(w, 200, map[string]any{"ok": true, "current": s.coreID(), "restarted": restarted, "restarting": false, "restart_error": restartErr})
}

// ---------------------------------------------------------------- upload unwrap

// expandCoreUpload detects a gzip or zip wrapper around the uploaded core and
// extracts the inner ELF into a temp file in dir. Plain files are returned
// untouched.
func expandCoreUpload(path, dir string) (string, int64, error) {
	f, err := os.Open(path)
	if err != nil {
		return path, 0, err
	}
	head := make([]byte, 512)
	n, _ := io.ReadFull(f, head)
	_ = f.Close()
	if n >= 6 && bytes.Equal(head[:6], []byte{0xfd, '7', 'z', 'X', 'Z', 0}) {
		return path, 0, errors.New("不支持 xz 压缩包，请换 gz / zip / tar.gz 或裸内核文件")
	}
	if n >= 4 && bytes.Equal(head[:4], []byte{0x28, 0xb5, 0x2f, 0xfd}) {
		return path, 0, errors.New("不支持 zst 压缩包，请换 gz / zip / tar.gz 或裸内核文件")
	}
	if n >= 2 && head[0] == 0x1f && head[1] == 0x8b {
		out, size, err := gunzipCore(path, dir)
		if err != nil {
			return path, 0, err
		}
		// sing-box 等发行包是 .tar.gz：gunzip 后还是 tar，要再抽 ELF，
		// 旧版直接拿 tar 去验 ELF，报「不是有效的 ELF 文件」导入失败。
		if isTarFile(out) {
			tarOut, tarSize, tarErr := untarCore(out, dir)
			_ = os.Remove(out)
			if tarErr != nil {
				return path, 0, tarErr
			}
			return tarOut, tarSize, nil
		}
		return out, size, nil
	}
	if n >= 4 && head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4 {
		return unzipCore(path, dir)
	}
	if isTarHead(head[:n]) {
		return untarCore(path, dir)
	}
	st, err := os.Stat(path)
	if err != nil {
		return path, 0, err
	}
	return path, st.Size(), nil
}

// isTarHead reports whether the first 512 bytes look like a tar header
// (ustar magic at offset 257, or a plausible old-v7 header checksum).
func isTarHead(head []byte) bool {
	if len(head) >= 262 && string(head[257:262]) == "ustar" {
		return true
	}
	return false
}

func isTarFile(path string) bool {
	f, err := os.Open(path)
	if err != nil {
		return false
	}
	defer f.Close()
	head := make([]byte, 512)
	n, _ := io.ReadFull(f, head)
	return isTarHead(head[:n])
}

// untarCore extracts the core ELF from a tar archive: the largest regular
// ELF member that is not a shared library.
func untarCore(path, dir string) (string, int64, error) {
	src, err := os.Open(path)
	if err != nil {
		return path, 0, err
	}
	defer src.Close()
	tr := tar.NewReader(src)
	var bestPath string
	var bestSize int64
	cleanup := func() {
		if bestPath != "" {
			_ = os.Remove(bestPath)
		}
	}
	for {
		hdr, err := tr.Next()
		if err == io.EOF {
			break
		}
		if err != nil {
			cleanup()
			return path, 0, errors.New("tar 压缩包损坏")
		}
		if hdr.Typeflag != tar.TypeReg || hdr.Size <= 0 || hdr.Size > maxCoreSize {
			continue
		}
		if strings.HasSuffix(strings.ToLower(hdr.Name), ".so") {
			continue
		}
		out, err := os.CreateTemp(dir, "core-tar-*.tmp")
		if err != nil {
			cleanup()
			return path, 0, err
		}
		n, copyErr := io.Copy(out, io.LimitReader(tr, maxCoreSize+1))
		closeErr := out.Close()
		if copyErr != nil || closeErr != nil || n > maxCoreSize {
			_ = os.Remove(out.Name())
			continue
		}
		if !isELFFile(out.Name()) {
			_ = os.Remove(out.Name())
			continue
		}
		if n > bestSize {
			cleanup()
			bestPath, bestSize = out.Name(), n
		} else {
			_ = os.Remove(out.Name())
		}
	}
	if bestPath == "" {
		return path, 0, errors.New("压缩包内没有找到可执行内核（ELF 文件）")
	}
	return bestPath, bestSize, nil
}

func isELFFile(path string) bool {
	f, err := os.Open(path)
	if err != nil {
		return false
	}
	defer f.Close()
	head := make([]byte, 4)
	if _, err := io.ReadFull(f, head); err != nil {
		return false
	}
	return head[0] == 0x7f && head[1] == 'E' && head[2] == 'L' && head[3] == 'F'
}

func gunzipCore(path, dir string) (string, int64, error) {
	src, err := os.Open(path)
	if err != nil {
		return path, 0, err
	}
	defer src.Close()
	gz, err := gzip.NewReader(src)
	if err != nil {
		return path, 0, errors.New("gzip 压缩包损坏")
	}
	defer gz.Close()
	out, err := os.CreateTemp(dir, "core-gz-*.tmp")
	if err != nil {
		return path, 0, err
	}
	n, copyErr := io.Copy(out, io.LimitReader(gz, maxCoreSize+1))
	closeErr := out.Close()
	if n > maxCoreSize {
		_ = os.Remove(out.Name())
		return path, 0, errCoreTooLarge
	}
	if copyErr != nil {
		_ = os.Remove(out.Name())
		return path, 0, errors.New("gzip 解压失败: " + copyErr.Error())
	}
	if closeErr != nil {
		_ = os.Remove(out.Name())
		return path, 0, closeErr
	}
	return out.Name(), n, nil
}

func unzipCore(path, dir string) (string, int64, error) {
	zr, err := zip.OpenReader(path)
	if err != nil {
		return path, 0, errors.New("zip 压缩包损坏")
	}
	defer zr.Close()
	// 选最大的非 .so ELF：旧版取第一个 ELF，包里 .so 排前面时会把
	// 共享库当内核导入，切换后根本起不来。
	var pick *zip.File
	for _, zf := range zr.File {
		if zf.FileInfo().IsDir() || zf.UncompressedSize64 == 0 || zf.UncompressedSize64 > maxCoreSize {
			continue
		}
		if strings.HasSuffix(strings.ToLower(zf.Name), ".so") {
			continue
		}
		if isELFMember(zf) && (pick == nil || zf.UncompressedSize64 > pick.UncompressedSize64) {
			pick = zf
		}
	}
	if pick == nil {
		return path, 0, errors.New("压缩包内没有找到可执行内核（ELF 文件）")
	}
	rc, err := pick.Open()
	if err != nil {
		return path, 0, errors.New("zip 解压失败: " + err.Error())
	}
	defer rc.Close()
	out, err := os.CreateTemp(dir, "core-zip-*.tmp")
	if err != nil {
		return path, 0, err
	}
	n, copyErr := io.Copy(out, io.LimitReader(rc, maxCoreSize+1))
	closeErr := out.Close()
	if n > maxCoreSize {
		_ = os.Remove(out.Name())
		return path, 0, errCoreTooLarge
	}
	if copyErr != nil {
		_ = os.Remove(out.Name())
		return path, 0, errors.New("zip 解压失败: " + copyErr.Error())
	}
	if closeErr != nil {
		_ = os.Remove(out.Name())
		return path, 0, closeErr
	}
	return out.Name(), n, nil
}

func isELFMember(zf *zip.File) bool {
	rc, err := zf.Open()
	if err != nil {
		return false
	}
	defer rc.Close()
	head := make([]byte, 4)
	if _, err := io.ReadFull(rc, head); err != nil {
		return false
	}
	return head[0] == 0x7f && head[1] == 'E' && head[2] == 'L' && head[3] == 'F'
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
var coreVersionPattern = regexp.MustCompile(`(?i)(dance[ ._-]?rs|mihomo|clash[ ._-]?meta|clash|alpha-smart)[^\x00\r\n]{0,24}?v?\d+\.\d+(?:\.\d+)?(?:[-+][0-9A-Za-z._-]+)?`)

// coreTagPattern matches fork build tags such as alpha-smart-71f9b98-ebpf-zero
// that carry a commit hash instead of a semantic version.
var coreTagPattern = regexp.MustCompile(`(?i)(mihomo|clash[ ._-]?meta|clash|alpha-smart)-[0-9a-f]{7,16}(?:[-+][0-9A-Za-z._-]+)?`)

type limitedWriter struct {
	w *bytes.Buffer
	n int
}

func (l *limitedWriter) Write(p []byte) (int, error) {
	if l.n <= 0 {
		return len(p), nil // 丢弃超限输出，但不让子进程因管道阻塞
	}
	if len(p) > l.n {
		_, _ = l.w.Write(p[:l.n])
		l.n = 0
		return len(p), nil
	}
	l.n -= len(p)
	return l.w.Write(p)
}

func probeCoreVersion(path string) string {
	if line := runCoreVersion(path); line != "" {
		return line
	}
	return scanCoreVersion(path)
}

func runCoreVersion(path string) string {
	try := func(name string, args ...string) string {
		ctx, cancel := context.WithTimeout(context.Background(), 1500*time.Millisecond)
		defer cancel()
		cmd := exec.CommandContext(ctx, name, args...)
		// Rust cores need libc++_shared.so next to the binary (same as start).
		cmd.Env = append(os.Environ(), "LD_LIBRARY_PATH="+filepath.Dir(path))
		// 输出封顶 64KB：坏内核在超时内狂输出不能把内存打爆
		var buf bytes.Buffer
		cmd.Stdout = &limitedWriter{w: &buf, n: 64 << 10}
		cmd.Stderr = cmd.Stdout
		_ = cmd.Run()
		out := buf.Bytes()
		line := firstNonEmptyLine(string(out))
		if strings.Contains(line, "CANNOT LINK") {
			return ""
		}
		return trimVersionText(line)
	}
	if line := try(path, "-v"); line != "" {
		return line
	}
	if runtime.GOOS == "android" {
		// Android 10+ refuses to exec files from the app data dir; let the
		// system linker load the binary instead.
		if line := try(androidLinker, path, "-v"); line != "" {
			return line
		}
	}
	return ""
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
		if m := coreTagPattern.Find(data); m != nil {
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
	for {
		lower := strings.ToLower(name)
		trimmed := false
		for _, suf := range []string{".gz", ".gzip", ".zip", ".xz", ".tgz", ".tar", ".zst"} {
			if strings.HasSuffix(lower, suf) && len(name) > len(suf) {
				name = strings.TrimSpace(name[:len(name)-len(suf)])
				trimmed = true
				break
			}
		}
		if !trimmed || name == "" {
			break
		}
	}
	if name == "" {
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
	mu         sync.Mutex
	text       string
	ebpfOK     bool
	ebpfFail   string
	tproxyFail string
}

func (b *lastLineBox) set(v string) {
	b.mu.Lock()
	b.text = v
	switch classifyTakeoverLog(v) {
	case "ebpf-ok":
		b.ebpfOK = true
	case "ebpf-fail":
		b.ebpfFail = v
	case "tproxy-fail":
		b.tproxyFail = v
	}
	b.mu.Unlock()
}

func (b *lastLineBox) get() string {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.text
}

// takeoverState 返回 eBPF 是否已加载、eBPF/TProxy 失败日志行。
func (b *lastLineBox) takeoverState() (ebpfOK bool, ebpfFail, tproxyFail string) {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.ebpfOK, b.ebpfFail, b.tproxyFail
}

// stripLogANSI removes CSI color sequences emitted by Rust tracing colors.
func stripLogANSI(s string) string {
	if !strings.ContainsRune(s, 0x1b) {
		return s
	}
	var b strings.Builder
	b.Grow(len(s))
	for i := 0; i < len(s); i++ {
		if s[i] == 0x1b && i+1 < len(s) && s[i+1] == '[' {
			j := i + 2
			for j < len(s) {
				c := s[j]
				if (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') {
					break
				}
				j++
			}
			i = j
			continue
		}
		b.WriteByte(s[i])
	}
	return b.String()
}

// coreLineLevel detects the tracing level from a core log line, falling back
// to the stream's default level when no level tag is present.
func coreLineLevel(line, fallback string) string {
	for _, p := range []struct{ tag, level string }{
		{" ERROR ", "error"},
		{" WARN ", "warning"},
		{" INFO ", "info"},
		{" DEBUG ", "debug"},
		{" TRACE ", "debug"},
	} {
		if strings.Contains(line, p.tag) {
			return p.level
		}
	}
	return fallback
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
		line := strings.TrimRight(stripLogANSI(string(w.buf[:idx])), "\r")
		w.buf = w.buf[idx+1:]
		if strings.TrimSpace(line) != "" {
			if w.last != nil {
				w.last.set(line)
			}
			w.s.appendLog(coreLineLevel(line, w.level), "[core] "+line)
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
	if entry.Preset {
		if err := s.materializePreset(entry.ID); err != nil {
			return fmt.Errorf("准备内置内核失败: %w", err)
		}
	}
	// Rust/C++ cores need libc++_shared.so beside the binary when launched via
	// /system/bin/linker64.
	if err := s.materializeRuntimeLibs(entry.ID); err != nil {
		s.appendLog("warn", "[app] C++ 运行库准备失败: "+err.Error())
	}
	if !entry.Preset {
		// 导入的 mihomo 系内核没内置 Geo 数据，缺 country.mmdb /
		// geosite.dat 会联网下载、下载失败直接退出。启动前把随包
		// 的两份落到配置目录（已有不覆盖）。
		if err := s.materializeGeoData(); err != nil {
			s.appendLog("warn", "[app] Geo 数据准备失败: "+err.Error())
		}
	}
	bin := filepath.Join(s.coresDir, entry.ID, "core")
	if _, err := os.Stat(bin); err != nil {
		return fmt.Errorf("内核文件不存在: %s", entry.Name)
	}
	raw, err := os.ReadFile(s.activePath)
	if err != nil {
		return fmt.Errorf("读取配置失败: %w", err)
	}
	runPath := filepath.Join(s.configDir, "core-run.yaml")

	// eBPF/TProxy 接管不建 VPN TUN，fd<=0 时不传描述符给内核。
	// 放在所有提前 return 的读取/校验之后，避免失败时泄漏 *os.File。
	var tunFile *os.File
	if fd > 0 {
		tunFile = os.NewFile(uintptr(fd), "tun")
		if tunFile == nil {
			return errors.New("无效的 TUN 文件描述符")
		}
	}

	mode := s.takeoverMode()
	var root *rootProbe
	strategies := []string{"file"}
	if mode != "tun" {
		// eBPF/TProxy 必须 root：没 root 直接失败，不再假启动。
		// 顺带清掉上次残留的 TProxy 规则（App 被杀时规则还在）。
		probe, err := probeRoot()
		if err != nil {
			if tunFile != nil {
				_ = tunFile.Close()
			}
			return err
		}
		root = probe
		if out, err := runRoot(root.su, tproxyCleanupScript(), 15*time.Second); err != nil {
			s.appendLog("warn", "[app] 清理残留 TProxy 规则失败: "+err.Error()+" "+strings.TrimSpace(out))
		}
		s.appendLog("info", "[app] 接管方式 "+mode+"，经 su 以 root 启动内核")
		strategies = []string{"su"}
	} else if runtime.GOOS == "android" {
		// Android 10+ refuses to exec files from the app data directory (W^X),
		// so let the system linker64 load the core instead; plain exec is kept
		// as a fallback. memfd no longer works on Android 14+
		// (MFD_NOEXEC_SEAL), so it is not tried here.
		strategies = []string{"linker64", "file"}
	}
	var lastErr error
	for _, strategy := range strategies {
		cmd, last, cleanup, err := s.prepareExternalStart(bin, raw, runPath, tunFile, strategy, root, !entry.Preset)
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
		if strategy == "su" {
			// su 的 pid 不是内核 pid：shell exec 前把 $$ 写进 pidfile，
			// exec 后同 pid 即内核。等它出现，CPU/内存与停机都按它算。
			pidPath := filepath.Join(s.configDir, "core.pid")
			for i := 0; i < 40; i++ {
				if pid := readPidFile(pidPath); pid > 0 {
					s.ext.pid = pid
					break
				}
				select {
				case <-done:
					i = 40
				default:
					time.Sleep(50 * time.Millisecond)
				}
			}
		}
		s.ext.stopping = false
		s.ext.mode = mode
		s.ext.root = root
		s.ext.rules = false
		s.lastFD = fd
		go s.awaitExternalCore(cmd, done)
		if err := s.waitExternalReady(done, last, mode); err != nil {
			return err
		}
		if mode == "tproxy" {
			// 内核就绪后再下发规则，避免流量被送进未监听的端口。
			out, err := runRoot(root.su, tproxySetupScript(os.Getuid()), 20*time.Second)
			if err != nil || !strings.Contains(out, "MBOX_TPROXY_OK") {
				s.appendLog("error", "[app] TProxy 规则下发失败: "+strings.TrimSpace(out))
				// 脚本中途失败可能已装一半规则，先清干净再停内核。
				_, _ = runRoot(root.su, tproxyCleanupScript(), 15*time.Second)
				s.killExternalCoreLocked()
				s.setRunning(false)
				if err == nil {
					err = errors.New("iptables 规则未生效")
				}
				return fmt.Errorf("TProxy 接管失败（iptables 规则下发）: %w", err)
			}
			s.ext.rules = true
			if strings.Contains(out, "V6_FAIL") {
				s.appendLog("warn", "[app] TProxy IPv6 规则下发失败，IPv6 流量将直连")
			}
			s.appendLog("info", "[app] TProxy 规则已下发（OUTPUT 标记 -> PREROUTING TPROXY :7893，DNS 劫持 1053）")
		}
		return nil
	}
	if tunFile != nil {
		_ = tunFile.Close()
	}
	if lastErr == nil {
		lastErr = errors.New("无法启动外部内核")
	}
	return fmt.Errorf("启动外部内核失败: %w", lastErr)
}

// prepareExternalStart builds the child command and writes its runtime config.
// It returns the shared "last log line" box and a cleanup function for
// temporary descriptors created here.
func (s *appState) prepareExternalStart(bin string, raw []byte, runPath string, tunFile *os.File, strategy string, root *rootProbe, importedCore bool) (*exec.Cmd, *lastLineBox, func(), error) {
	files := []*os.File{}
	cleanup := func() {}
	if strategy == "memfd" {
		memFile, err := memfdFromFile(bin)
		if err != nil {
			return nil, nil, cleanup, fmt.Errorf("准备内存内核失败: %w", err)
		}
		cleanup = func() { _ = memFile.Close() }
		files = append(files, memFile)
	}
	if tunFile != nil {
		files = append(files, tunFile)
	}
	childFD := 3 + len(files) - 1
	geoipDat := false
	if st, err := os.Stat(filepath.Join(s.configDir, "geoip.dat")); err == nil && st.Size() > 64<<10 {
		geoipDat = true
	}
	patched, err := patchConfigWith(raw, childFD, s.takeoverMode(), patchOptions{
		importedCore: importedCore,
		geoipDat:     geoipDat,
		controller:   fmt.Sprintf("%s:%d", ctlHost, ctlPort),
		secret:       s.secret,
		mode:         s.savedMode(),
		overrides:    s.cfgOverrides(),
		host:         s.hostOverride(),
		syncSNI:      s.hostSyncSNI(),
		kernel:       s.kernelSettings(),
		tunStack:     s.tunStackType(),
		dnsHijack:    boolPtr(s.vpnSettings()["dns_hijack"]),
		allowIpv6:    boolPtr(s.vpnSettings()["allow_ipv6"]),
		probeURL:     s.customDelayProbeURL(),
		bypassUID:    os.Getuid(),
		ebpfCgroup: func() string {
			if root != nil {
				return root.cgroup
			}
			return ""
		}(),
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
	args := []string{"-d", s.configDir, "-f", runPath}
	switch strategy {
	case "memfd":
		path = "/proc/self/fd/3"
	case "linker64":
		if _, err := os.Stat(androidLinker); err != nil {
			return nil, nil, cleanup, errors.New("系统缺少 " + androidLinker)
		}
		// /system/bin/linker64 <core> ... : the kernel only execs the system
		// linker, which then maps and runs the core from the app data dir.
		path = androidLinker
		args = append([]string{bin}, args...)
	case "su":
		// eBPF/TProxy：经 su 以 root 拉起。shell 先写 pidfile 再 exec，
		// exec 后 pid 不变即内核 pid；LD_LIBRARY_PATH 指向内核目录
		// （libc++_shared.so 在那里）。配置/内核都在 App 数据目录，
		// root 可读。
		if root == nil || root.su == "" {
			return nil, nil, cleanup, errors.New("eBPF/TProxy 需要 root：su 不可用")
		}
		pidPath := filepath.Join(s.configDir, "core.pid")
		_ = os.Remove(pidPath)
		script := "echo $$ > " + shellQuote(pidPath) +
			"; LD_LIBRARY_PATH=" + shellQuote(filepath.Dir(bin)) +
			" exec " + shellQuote(androidLinker) + " " + shellQuote(bin) +
			" -d " + shellQuote(s.configDir) + " -f " + shellQuote(runPath)
		path = root.su
		args = []string{"-c", script}
	}
	cmd := exec.Command(path, args...)
	cmd.ExtraFiles = files
	if strategy == "linker64" {
		// /system/bin/linker64 resolves DT_NEEDED outside the app namespace;
		// point it at the core directory where libc++_shared.so is unpacked.
		libDir := filepath.Dir(bin)
		env := os.Environ()
		merged := false
		for i, kv := range env {
			if strings.HasPrefix(kv, "LD_LIBRARY_PATH=") {
				env[i] = "LD_LIBRARY_PATH=" + libDir + string(os.PathListSeparator) + strings.TrimPrefix(kv, "LD_LIBRARY_PATH=")
				merged = true
				break
			}
		}
		if !merged {
			env = append(env, "LD_LIBRARY_PATH="+libDir)
		}
		cmd.Env = env
	}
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
	rules, root := s.ext.rules, s.ext.root
	s.ext.cmd = nil
	s.ext.done = nil
	s.ext.pid = 0
	s.ext.stopping = false
	s.ext.mode = ""
	s.ext.root = nil
	s.ext.rules = false
	if s.ext.fd != nil {
		_ = s.ext.fd.Close()
		s.ext.fd = nil
	}
	wasRunning := s.running
	s.setRunning(false)
	s.startedAt = time.Time{}
	s.lastFD = 0
	s.cpuPID = 0
	s.cpuTicks = 0
	s.cpuAt = time.Time{}
	s.cpuHist = nil
	s.coreMu.Unlock()
	if rules && root != nil {
		// 内核死了规则还指向 7893 会全机断网，立刻清掉。
		if out, err := runRoot(root.su, tproxyCleanupScript(), 15*time.Second); err != nil {
			s.appendLog("warn", "[app] 内核退出后清理 TProxy 规则失败: "+err.Error()+" "+strings.TrimSpace(out))
		} else {
			s.appendLog("info", "[app] TProxy 规则已清理")
		}
	}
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

func (s *appState) waitExternalReady(done chan struct{}, last *lastLineBox, mode string) error {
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
	select {
	case <-done:
		return errors.New("外部内核启动失败（进程提前退出，请查看实时日志）")
	default:
	}
	// 接管真生效校验：控制接口活着不等于流量被接管。eBPF 加载失败
	// 内核只告警照常 ready，以前就是这样假运行的；现在直接报错停机。
	if mode == "ebpf" {
		deadline := time.Now().Add(5 * time.Second)
		for {
			ok, fail, _ := last.takeoverState()
			if ok {
				s.appendLog("info", "[app] eBPF 重定向已加载")
				break
			}
			if fail != "" {
				s.killExternalCoreLocked()
				return fmt.Errorf("eBPF 接管失败: %s", fail)
			}
			select {
			case <-done:
				return errors.New("外部内核启动失败（进程提前退出，请查看实时日志）")
			default:
			}
			if time.Now().After(deadline) {
				s.killExternalCoreLocked()
				return errors.New("eBPF 接管失败：内核未报告 eBPF 加载成功（导入的内核可能不支持 eBPF，请用内置 Dance RS）")
			}
			time.Sleep(100 * time.Millisecond)
		}
	}
	if mode == "tproxy" || mode == "ebpf" {
		if _, _, fail := last.takeoverState(); fail != "" {
			s.killExternalCoreLocked()
			return fmt.Errorf("TProxy 接管失败: %s", fail)
		}
	}
	s.setRunning(true)
	s.coreGen.Add(1)
	s.startedAt = time.Now()
	s.cpuPID = 0
	s.cpuTicks = 0
	s.cpuAt = time.Time{}
	s.cpuHist = nil
	s.appendLog("info", "外部内核已启动")
	return nil
}

// cleanupTproxyRulesLocked 清理 TProxy iptables 规则。调用方持 coreMu。
func (s *appState) cleanupTproxyRulesLocked() {
	if s.ext.root == nil {
		s.ext.rules = false
		return
	}
	out, err := runRoot(s.ext.root.su, tproxyCleanupScript(), 15*time.Second)
	if err != nil {
		s.appendLog("warn", "[app] 清理 TProxy 规则失败: "+err.Error()+" "+strings.TrimSpace(out))
		return // 保留 rules 标记，停机时可重试
	}
	s.ext.rules = false
	s.appendLog("info", "[app] TProxy 规则已清理")
}

// killExternalCoreLocked terminates the child process. Callers must hold
// appState.coreMu.
func (s *appState) killExternalCoreLocked() {
	cmd := s.ext.cmd
	if cmd == nil {
		if s.ext.rules {
			s.cleanupTproxyRulesLocked()
		}
		return
	}
	s.ext.stopping = true
	done := s.ext.done
	// 先清规则再杀内核：停机后流量立刻恢复直连，不指向死端口。
	if s.ext.rules {
		s.cleanupTproxyRulesLocked()
	}
	if s.ext.root != nil && s.ext.pid > 0 {
		// root 内核普通 uid 杀不掉，经 su 发 TERM（内核收到后 detach
		// eBPF 再退出），超时再 KILL。只杀 su 本身会留下孤儿内核。
		_, _ = runRoot(s.ext.root.su, fmt.Sprintf("kill -TERM %d 2>/dev/null; true", s.ext.pid), 10*time.Second)
		if done != nil {
			select {
			case <-done:
			case <-time.After(3 * time.Second):
				_, _ = runRoot(s.ext.root.su, fmt.Sprintf("kill -KILL %d 2>/dev/null; true", s.ext.pid), 10*time.Second)
			}
		}
	}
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
	s.ext.mode = ""
	s.ext.root = nil
	if s.ext.fd != nil {
		_ = s.ext.fd.Close()
		s.ext.fd = nil
	}
}
