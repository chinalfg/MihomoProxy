package mobilebox

import (
	"compress/gzip"
	"crypto/sha256"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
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
		ID:      "preset-clash-rs",
		Name:    "Dance RS+Smart+钉钉直连",
		File:    "preset/dance-rs.gz",
		Version: "0.5.34-fix",
	},
}

// openPresetFile reads a bundled preset file; tests may replace it.
// The bundled core also ships as preset/dance-rs.gz.b64.NN (base64 text
// chunks) so it can travel through text-only repository pushes; when the raw
// .gz is absent the chunks are decoded transparently and callers see the
// same gzip stream.
var openPresetFile = func(name string) (io.ReadCloser, error) {
	f, err := embedded.Open(name)
	if err == nil {
		return f, nil
	}
	if strings.HasSuffix(name, ".gz") {
		var readers []io.Reader
		var closers []io.Closer
		for i := 0; ; i++ {
			part, partErr := embedded.Open(fmt.Sprintf("%s.b64.%02d", name, i))
			if partErr != nil {
				break
			}
			readers = append(readers, part)
			closers = append(closers, part)
		}
		if len(readers) > 0 {
			return &decodedPresetFile{
				Reader:  base64.NewDecoder(base64.StdEncoding, io.MultiReader(readers...)),
				closers: closers,
			}, nil
		}
	}
	return nil, err
}

type decodedPresetFile struct {
	io.Reader
	closers []io.Closer
}

func (d *decodedPresetFile) Close() error {
	var err error
	for _, c := range d.closers {
		if e := c.Close(); err == nil {
			err = e
		}
	}
	return err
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
		// Base64-decoded preset: read the stream and parse the trailer.
		raw, err := io.ReadAll(io.LimitReader(f, maxCoreSize+1))
		if err != nil || len(raw) < 18 {
			return 0
		}
		return int64(binary.LittleEndian.Uint32(raw[len(raw)-4:]))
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

// runtimeLibPreset is the NDK C++ shared runtime needed by Rust cores linked
// against BoringSSL. Android's linker64 loads external cores outside the app
// namespace, so the library must sit next to the core and be reachable through
// LD_LIBRARY_PATH.
const runtimeLibPreset = "preset/libcxx-shared.gz"

// materializeRuntimeLibs unpacks libc++_shared.so into the core directory.
func (s *appState) materializeRuntimeLibs(id string) error {
	dir := filepath.Join(s.coresDir, id)
	target := filepath.Join(dir, "libc++_shared.so")
	if st, err := os.Stat(target); err == nil && st.Size() > 512 {
		return nil
	}
	src, err := openPresetFile(runtimeLibPreset)
	if err != nil {
		return err
	}
	defer src.Close()
	gz, err := gzip.NewReader(src)
	if err != nil {
		return err
	}
	defer gz.Close()
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(dir, "libcxx-*.tmp")
	if err != nil {
		return err
	}
	tmpPath := tmp.Name()
	n, copyErr := io.Copy(tmp, io.LimitReader(gz, maxCoreSize+1))
	closeErr := tmp.Close()
	if copyErr != nil || closeErr != nil || n <= 512 {
		_ = os.Remove(tmpPath)
		return fmt.Errorf("解压 C++ 运行库失败: %v %v", copyErr, closeErr)
	}
	if err := os.Chmod(tmpPath, 0o644); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	if err := os.Rename(tmpPath, target); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	return nil
}

// geoDataPresets are the GeoIP/GeoSite databases bundled for imported
// mihomo-family cores. Dance RS carries its own GeoIP database and needs
// neither file, but an imported core fatal-exits at startup when
// country.mmdb / geosite.dat are missing and it cannot download them
// (GitHub direct from CN usually fails). Stored as .gz.b64.NN shards like
// the preset core so they travel through text-only repository pushes.
var geoDataPresets = []struct{ File, Name string }{
	{"preset/country.mmdb.gz", "country.mmdb"},
	{"preset/geosite.dat.gz", "geosite.dat"},
}

// materializeGeoData unpacks the bundled Geo databases into the config
// directory (the core's -d home) when they are missing or truncated.
// Existing files are left alone: the user or the core may have updated
// them to something newer than the bundle.
func (s *appState) materializeGeoData() error {
	if s.configDir == "" {
		return errors.New("配置目录未初始化")
	}
	if err := os.MkdirAll(s.configDir, 0o700); err != nil {
		return err
	}
	var firstErr error
	for _, g := range geoDataPresets {
		target := filepath.Join(s.configDir, g.Name)
		if st, err := os.Stat(target); err == nil && st.Size() > 64<<10 {
			continue
		}
		if err := unpackPresetGzip(g.File, target); err != nil && firstErr == nil {
			firstErr = fmt.Errorf("%s: %w", g.Name, err)
		}
	}
	return firstErr
}

func unpackPresetGzip(name, target string) error {
	src, err := openPresetFile(name)
	if err != nil {
		return err
	}
	defer src.Close()
	gz, err := gzip.NewReader(src)
	if err != nil {
		return errors.New("随包 Geo 数据损坏")
	}
	defer gz.Close()
	dir := filepath.Dir(target)
	tmp, err := os.CreateTemp(dir, "geo-*.tmp")
	if err != nil {
		return err
	}
	tmpPath := tmp.Name()
	n, copyErr := io.Copy(tmp, io.LimitReader(gz, 64<<20))
	closeErr := tmp.Close()
	if copyErr != nil || closeErr != nil || n <= 64<<10 {
		_ = os.Remove(tmpPath)
		return fmt.Errorf("解压 Geo 数据失败: %v %v", copyErr, closeErr)
	}
	if err := os.Chmod(tmpPath, 0o644); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	if err := os.Rename(tmpPath, target); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	return nil
}

// presetStampPath stores the SHA-256 of the bundled gzip that produced the
// currently unpacked core, so an app upgrade replaces the cached binary.
func (s *appState) presetStampPath(id string) string {
	return filepath.Join(s.coresDir, id, "core.sha256")
}

func presetBundleHash(name string) (string, error) {
	f, err := openPresetFile(name)
	if err != nil {
		return "", err
	}
	defer f.Close()
	h := sha256.New()
	if _, err := io.Copy(h, f); err != nil {
		return "", err
	}
	return hex.EncodeToString(h.Sum(nil)), nil
}

func (s *appState) presetUpToDate(id, want string) bool {
	if want == "" {
		return false
	}
	raw, err := os.ReadFile(s.presetStampPath(id))
	return err == nil && strings.TrimSpace(string(raw)) == want
}

// materializePreset unpacks the bundled gzip into cores/<id>/core. It is
// idempotent and safe to call from concurrent goroutines; when the bundled
// archive changes (app upgrade), the unpacked core is replaced atomically.
func (s *appState) materializePreset(id string) error {
	p, ok := findPreset(id)
	if !ok {
		return errors.New("内置内核不存在")
	}
	if s.coresDir == "" {
		return errors.New("内核目录未初始化")
	}
	want, hashErr := presetBundleHash(p.File)
	final := s.presetPath(id)
	st, statErr := os.Stat(final)
	if statErr == nil && st.Size() > 512 && hashErr == nil && s.presetUpToDate(id, want) {
		return nil
	}
	s.presetMu.Lock()
	defer s.presetMu.Unlock()
	if st, err := os.Stat(final); err == nil && st.Size() > 512 && hashErr == nil && s.presetUpToDate(id, want) {
		return nil
	}
	updated := statErr == nil && st.Size() > 512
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
	// Write the stamp only after the binary is in place, so a crash cannot
	// make a stale core look up to date.
	if hashErr == nil {
		_ = os.WriteFile(s.presetStampPath(id), []byte(want+"\n"), 0o600)
	}
	version := p.Version
	if probed := probeCoreVersion(final); probed != "" {
		version = probed
	}
	s.updateCoreMeta(p.ID, n, version, arch)
	if updated {
		s.appendLog("info", "[app] 预置内核已升级: "+p.Name+" ("+version+")")
	} else {
		s.appendLog("info", "[app] 解压预置内核: "+p.Name)
	}
	if err := s.materializeRuntimeLibs(id); err != nil {
		s.appendLog("warn", "[app] C++ 运行库准备失败: "+err.Error())
	}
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

// syncPresetUpdates replaces an already-unpacked preset core when the bundled
// archive changed, before the VPN starts so the upgraded binary takes effect
// immediately. First-time extraction is left to warmPresets in the background.
func (s *appState) syncPresetUpdates() {
	for _, p := range corePresets {
		want, err := presetBundleHash(p.File)
		if err != nil || s.presetUpToDate(p.ID, want) {
			continue
		}
		if st, err := os.Stat(s.presetPath(p.ID)); err == nil && st.Size() > 512 {
			if err := s.materializePreset(p.ID); err != nil {
				s.appendLog("warn", "[app] 预置内核更新失败: "+err.Error())
			}
		}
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

// defaultCoreID is the sole bundled core used when no core is explicitly selected.
func defaultCoreID() string {
	if len(corePresets) > 0 {
		return corePresets[0].ID
	}
	return coreBuiltin
}
