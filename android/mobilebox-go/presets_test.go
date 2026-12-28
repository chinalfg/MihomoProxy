package mobilebox

import (
	"bytes"
	"compress/gzip"
	"encoding/binary"
	"io"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

// withPreset swaps the preset registry for the duration of a test.
func withPreset(t *testing.T, presets []corePreset, opener func(string) (io.ReadCloser, error)) {
	t.Helper()
	oldPresets, oldOpener := corePresets, openPresetFile
	corePresets = presets
	openPresetFile = opener
	t.Cleanup(func() {
		corePresets = oldPresets
		openPresetFile = oldOpener
	})
}

// 调用版：不内置内核，新装列表为空；老用户已解压的预置内核转导入保留。
func TestNoBundledCoreAndLegacyMigration(t *testing.T) {
	dir := t.TempDir()
	s := &appState{
		profileState: map[string]any{},
		coresDir:     filepath.Join(dir, "cores"),
		coreIndex:    filepath.Join(dir, "cores", "index.json"),
	}
	if err := os.MkdirAll(s.coresDir, 0o700); err != nil {
		t.Fatal(err)
	}
	s.initCores()
	if len(s.cores) != 0 || s.coreID() != "" {
		t.Fatalf("fresh install should have no core, got %+v current=%q", s.cores, s.coreID())
	}
	if _, ok := s.selectedCore(); ok {
		t.Fatal("no core should be selected on fresh install")
	}

	// 老用户：cores/preset-clash-rs/core 已解压，转成导入条目保留且可删。
	legacyDir := filepath.Join(s.coresDir, "preset-clash-rs")
	if err := os.MkdirAll(legacyDir, 0o700); err != nil {
		t.Fatal(err)
	}
	elf := append(fakeELF(183), make([]byte, 4096)...)
	if err := os.WriteFile(filepath.Join(legacyDir, "core"), elf, 0o755); err != nil {
		t.Fatal(err)
	}
	s2 := &appState{
		profileState: map[string]any{"core_id": "preset-clash-rs"},
		coresDir:     s.coresDir,
		coreIndex:    s.coreIndex,
	}
	s2.initCores()
	e, ok := s2.findCore("preset-clash-rs")
	if !ok || e.Preset || e.Name != "Dance RS+Smart+钉钉直连" {
		t.Fatalf("legacy preset not migrated as imported: %+v ok=%v", e, ok)
	}
	if s2.coreID() != "preset-clash-rs" {
		t.Fatalf("migrated core should stay selected, got %q", s2.coreID())
	}
}

func TestPresetMaterialize(t *testing.T) {
	elf := fakeELF(183)
	elf = append(elf, make([]byte, 4096)...)
	copy(elf[128:], []byte("Mihomo Meta v1.19.14 alpha-smart"))
	var gz bytes.Buffer
	w := gzip.NewWriter(&gz)
	if _, err := w.Write(elf); err != nil {
		t.Fatal(err)
	}
	if err := w.Close(); err != nil {
		t.Fatal(err)
	}
	data := gz.Bytes()
	presets := []corePreset{{ID: "preset-test", Name: "测试预置内核", File: "preset/test.gz", Version: "alpha-smart-test"}}
	withPreset(t, presets, func(string) (io.ReadCloser, error) {
		return testPresetFile{bytes.NewReader(data)}, nil
	})

	dir := t.TempDir()
	s := &appState{
		profileState: map[string]any{},
		coresDir:     filepath.Join(dir, "cores"),
		coreIndex:    filepath.Join(dir, "cores", "index.json"),
	}
	if err := os.MkdirAll(s.coresDir, 0o700); err != nil {
		t.Fatal(err)
	}
	s.initCores()
	if got := s.presetCoreEntry(presets[0]).Size; got != int64(len(elf)) {
		t.Fatalf("packed size = %d, want %d", got, len(elf))
	}

	// extracting twice is a no-op
	for i := 0; i < 2; i++ {
		if err := s.materializePreset("preset-test"); err != nil {
			t.Fatalf("materialize #%d: %v", i, err)
		}
	}
	final := filepath.Join(s.coresDir, "preset-test", "core")
	st, err := os.Stat(final)
	if err != nil {
		t.Fatal(err)
	}
	if st.Size() != int64(len(elf)) {
		t.Fatalf("unpacked size = %d, want %d", st.Size(), len(elf))
	}
	if st.Mode().Perm()&0o111 == 0 {
		t.Fatalf("unpacked core is not executable: %v", st.Mode())
	}
	// entry metadata is refreshed
	found := false
	for _, e := range s.cores {
		if e.ID == "preset-test" {
			found = true
			if e.Size != int64(len(elf)) || e.Version == "" || !e.Preset {
				t.Fatalf("entry not refreshed: %+v", e)
			}
		}
	}
	if !found {
		t.Fatal("preset entry disappeared")
	}
	// no temp leftovers
	entries, err := os.ReadDir(filepath.Join(s.coresDir, "preset-test"))
	if err != nil {
		t.Fatal(err)
	}
	for _, e := range entries {
		if strings.Contains(e.Name(), ".tmp") {
			t.Fatalf("leftover temp: %s", e.Name())
		}
	}
}

func TestPresetUnpackedSize(t *testing.T) {
	payload := bytes.Repeat([]byte("x"), 12345)
	var gz bytes.Buffer
	w := gzip.NewWriter(&gz)
	_, _ = w.Write(payload)
	_ = w.Close()
	data := gz.Bytes()
	withPreset(t, nil, func(string) (io.ReadCloser, error) {
		return testPresetFile{bytes.NewReader(data)}, nil
	})
	if got := presetUnpackedSize("preset/any.gz"); got != int64(len(payload)) {
		t.Fatalf("presetUnpackedSize = %d, want %d", got, len(payload))
	}
	_ = binary.LittleEndian
}

func TestPresetUpgradeReplacesCachedCore(t *testing.T) {
	makeGz := func(marker string) []byte {
		elf := fakeELF(183)
		elf = append(elf, make([]byte, 4096)...)
		copy(elf[128:], []byte("Mihomo Meta v1.19.14 "+marker))
		var gz bytes.Buffer
		w := gzip.NewWriter(&gz)
		if _, err := w.Write(elf); err != nil {
			t.Fatal(err)
		}
		if err := w.Close(); err != nil {
			t.Fatal(err)
		}
		return gz.Bytes()
	}
	v1, v2 := makeGz("old-build"), makeGz("new-build-0.5.2")
	presets := []corePreset{{ID: "preset-test", Name: "测试预置内核", File: "preset/test.gz", Version: "0.5.2"}}
	current := v1
	withPreset(t, presets, func(string) (io.ReadCloser, error) {
		return testPresetFile{bytes.NewReader(current)}, nil
	})

	dir := t.TempDir()
	s := &appState{
		profileState: map[string]any{},
		coresDir:     filepath.Join(dir, "cores"),
		coreIndex:    filepath.Join(dir, "cores", "index.json"),
	}
	if err := os.MkdirAll(s.coresDir, 0o700); err != nil {
		t.Fatal(err)
	}
	s.initCores()
	if err := s.materializePreset("preset-test"); err != nil {
		t.Fatal(err)
	}
	final := filepath.Join(s.coresDir, "preset-test", "core")
	got, err := os.ReadFile(final)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Contains(got, []byte("old-build")) {
		t.Fatal("v1 not unpacked")
	}

	// App upgrade: the bundled archive changes while the cached core remains.
	current = v2
	s.syncPresetUpdates()
	got, err = os.ReadFile(final)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Contains(got, []byte("new-build-0.5.2")) {
		t.Fatal("cached core was not replaced after preset upgrade")
	}
	// Subsequent calls are a no-op.
	before, _ := os.Stat(final)
	s.syncPresetUpdates()
	after, _ := os.Stat(final)
	if before.ModTime() != after.ModTime() {
		t.Fatal("preset unexpectedly re-extracted")
	}
}

func TestPresetRuntimeLibs(t *testing.T) {
	lib := append(fakeELF(183), make([]byte, 4096)...)
	copy(lib[128:], []byte("LIBCXX_SHARED_MARKER"))
	var gz bytes.Buffer
	w := gzip.NewWriter(&gz)
	if _, err := w.Write(lib); err != nil {
		t.Fatal(err)
	}
	if err := w.Close(); err != nil {
		t.Fatal(err)
	}
	data := gz.Bytes()
	withPreset(t, nil, func(name string) (io.ReadCloser, error) {
		if name != runtimeLibPreset {
			return nil, os.ErrNotExist
		}
		return testPresetFile{bytes.NewReader(data)}, nil
	})
	dir := t.TempDir()
	s := &appState{coresDir: filepath.Join(dir, "cores")}
	if err := s.materializeRuntimeLibs("preset-test"); err != nil {
		t.Fatal(err)
	}
	got, err := os.ReadFile(filepath.Join(s.coresDir, "preset-test", "libc++_shared.so"))
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Contains(got, []byte("LIBCXX_SHARED_MARKER")) {
		t.Fatal("runtime library not unpacked")
	}
	entries, err := os.ReadDir(filepath.Join(s.coresDir, "preset-test"))
	if err != nil {
		t.Fatal(err)
	}
	for _, e := range entries {
		if strings.Contains(e.Name(), ".tmp") {
			t.Fatalf("leftover temp: %s", e.Name())
		}
	}
}

// testPresetFile is a readable, seekable, closable in-memory file.
type testPresetFile struct{ *bytes.Reader }

func (testPresetFile) Close() error { return nil }

func (s *appState) findCoreMust(t *testing.T, id string) coreEntry {
	t.Helper()
	e, ok := s.findCore(id)
	if !ok {
		t.Fatalf("core %s missing", id)
	}
	return e
}
