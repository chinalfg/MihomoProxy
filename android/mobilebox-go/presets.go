package mobilebox

import (
	"compress/gzip"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
)

// corePreset describes a core binary that ships inside the app package. The
// file is stored gzip-compressed under preset/ and unpacked into
// dataDir/cores/<id>/core on demand, so the core shows up in the kernel manager
// without any network access.
type corePreset struct {
	ID      string
	Name    string // label shown in the kernel manager
	File    string // path inside the embedded filesystem
	Version string // shown until the binary has been unpacked and probed
}

var corePresets = []corePreset{
	{
		ID:      "preset-mihomo-smart",
		Name:    "Mihomo Smart + eBPF + 钉钉直连",
		File:    "preset/mihomo-smart-ebpf.gz",
		Version: "alpha-smart-71f9b98-ebpf-zero",
	},
	{
		ID:      "preset-clash-rs",
		Name:    "Clash RS (Rust · 低内存)",
		File:    "preset/clash-rs.gz",
		Version: "0.5.2",
	},
}

// openPresetFile reads a bundled preset file; tests may replace it.
var openPresetFile = func(name string) (io.ReadCloser, error) {
	return embedded.Open(name)
}

func findPreset(id string) (corePreset, bool) {
	for _, p := range corePresets {
		if p.ID == id {
			return p, true
		}
	}
	return corePreset{}, false
}

func (s *appState) presetPath(id string) string {
	return filepath.Join(s.coresDir, id, "core")
}

// presetCoreEntry builds the kernel-manager row for a bundled core. Size comes
// from the gzip trailer when the binary is still packed, and from the unpacked
// file once it exists.
func (s *appState) presetCoreEntry(p corePreset) coreEntry {
	e := coreEntry{
		ID:      p.ID,
		Name:    p.Name,
		Arch:    "arm64",
		Version: p.Version,
		Preset:  true,
	}
	if st, err := os.Stat(s.presetPath(p.ID)); err == nil && st.Size() > 0 {
		e.Size = st.Size()
		return e
	}
	e.Size = presetUnpackedSize(p.File)
	return e
}

// presetUnpackedSize reads the ISIZE field (last 4 bytes) of the gzip stream,
// which records the original length modulo 2^32. Our bundled cores are far
// below 4 GiB, so this is exact enough to display a size before unpacking.
func presetUnpackedSize(name string) int64 {
	f, err := openPresetFile(name)
	if err != nil {
		return 0
	}
	defer f.Close()
	seekable, ok := f.(io.ReadSeeker)
	if !ok {
		return 0
	}
	end, err := seekable.Seek(0, io.SeekEnd)
	if err != nil || end < 18 {
		return 0
	}
	if _, err := seekable.Seek(end-4, io.SeekStart); err != nil {
		return 0
	}
	tail := make([]byte, 4)
	if _, err := io.ReadFull(seekable, tail); err != nil {
		return 0
	}
	return int64(binary.LittleEndian.Uint32(tail))
}

// materializePreset unpacks the bundled gzip into cores/<id>/core. It is
// idempotent and safe to call from concurrent goroutines.
func (s *appState) materializePreset(id string) error {
	p, ok := findPreset(id)
	if !ok {
		return errors.New("内置内核不存在")
	}
	if s.coresDir == "" {
		return errors.New("内核目录未初始化")
	}
	final := s.presetPath(id)
	if st, err := os.Stat(final); err == nil && st.Size() > 512 {
		return nil
	}
	s.presetMu.Lock()
	defer s.presetMu.Unlock()
	if st, err := os.Stat(final); err == nil && st.Size() > 512 {
		return nil
	}
	src, err := openPresetFile(p.File)
	if err != nil {
		return fmt.Errorf("预置内核文件缺失: %w", err)
	}
	defer src.Close()
	gz, err := gzip.NewReader(src)
	if err != nil {
		return errors.New("预置内核压缩包损坏")
	}
	defer gz.Close()

	dir := filepath.Dir(final)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(dir, "preset-*.tmp")
	if err != nil {
		return err
	}
	tmpPath := tmp.Name()
	n, copyErr := io.Copy(tmp, io.LimitReader(gz, maxCoreSize+1))
	closeErr := tmp.Close()
	if n > maxCoreSize {
		_ = os.Remove(tmpPath)
		return errCoreTooLarge
	}
	if copyErr != nil {
		_ = os.Remove(tmpPath)
		return errors.New("预置内核解压失败: " + copyErr.Error())
	}
	if closeErr != nil {
		_ = os.Remove(tmpPath)
		return closeErr
	}
	arch, err := inspectCoreELF(tmpPath)
	if err != nil {
		_ = os.Remove(tmpPath)
		return fmt.Errorf("预置内核无效: %w", err)
	}
	if arch != "arm64" {
		_ = os.Remove(tmpPath)
		return fmt.Errorf("预置内核架构不匹配（%s）", arch)
	}
	if err := os.Chmod(tmpPath, 0o755); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	if err := os.Rename(tmpPath, final); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	version := p.Version
	if probed := probeCoreVersion(final); probed != "" {
		version = probed
	}
	s.updateCoreMeta(p.ID, n, version, arch)
	s.appendLog("info", "[app] 解压预置内核: "+p.Name)
	return nil
}

// updateCoreMeta refreshes size/version of an already listed core entry.
func (s *appState) updateCoreMeta(id string, size int64, version, arch string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	for i := range s.cores {
		if s.cores[i].ID != id {
			continue
		}
		if size > 0 {
			s.cores[i].Size = size
		}
		if version != "" {
			s.cores[i].Version = version
		}
		if arch != "" {
			s.cores[i].Arch = arch
		}
		if !s.cores[i].Preset {
			s.saveCoresLocked()
		}
		return
	}
}

// warmPresets unpacks bundled cores in the background so switching to one does
// not have to wait for the extraction.
func (s *appState) warmPresets() {
	for _, p := range corePresets {
		if err := s.materializePreset(p.ID); err != nil {
			s.appendLog("warn", "[app] 预置内核准备失败: "+err.Error())
		}
	}
}
