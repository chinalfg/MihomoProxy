package mobilebox

import (
	"bytes"
	"compress/gzip"
	"encoding/binary"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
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

func TestPresetIsListedAndNotDeletable(t *testing.T) {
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

	rec := httptest.NewRecorder()
	s.handleCores(rec, httptest.NewRequest(http.MethodGet, "/api/cores", nil))
	if rec.Code != 200 {
		t.Fatalf("list: %d %s", rec.Code, rec.Body.String())
	}
	var body struct {
		Cores []coreEntry `json:"cores"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &body); err != nil {
		t.Fatal(err)
	}
	var preset *coreEntry
	var rustPreset *coreEntry
	for i := range body.Cores {
		switch body.Cores[i].ID {
		case "preset-mihomo-smart":
			preset = &body.Cores[i]
		case "preset-clash-rs":
			rustPreset = &body.Cores[i]
		}
	}
	if preset == nil {
		t.Fatalf("bundled mihomo core missing from %s", rec.Body.String())
	}
	if rustPreset == nil || rustPreset.Arch != "arm64" || rustPreset.Size < 1<<20 {
		t.Fatalf("bundled clash-rs core missing or invalid: %+v", rustPreset)
	}
	if preset.Name != "Mihomo Smart + eBPF + 钉钉直连" || preset.Arch != "arm64" {
		t.Fatalf("unexpected preset entry: %+v", *preset)
	}
	if preset.Size < 50<<20 {
		t.Fatalf("expected unpacked size from gzip trailer, got %d", preset.Size)
	}

	// bundled cores cannot be removed
	rec = httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodDelete, "/api/cores/"+preset.ID, nil)
	s.handleCoreDelete(rec, req, preset.ID)
	if rec.Code != 400 || !strings.Contains(rec.Body.String(), "不可删除") {
		t.Fatalf("delete preset: %d %s", rec.Code, rec.Body.String())
	}

	// presets are never persisted into the imported index
	s.saveCoresLocked()
	raw, err := os.ReadFile(s.coreIndex)
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(raw), preset.ID) {
		t.Fatalf("preset leaked into index: %s", raw)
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

// TestPresetRealCore unpacks the bundled mihomo-smart core once to make sure
// the shipped archive is sane (arm64 ELF, version detectable).
func TestPresetRealCore(t *testing.T) {
	if testing.Short() {
		t.Skip("skipping 70MB extraction in -short mode")
	}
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
	entry, ok := s.findCore("preset-mihomo-smart")
	if !ok {
		t.Fatal("bundled mihomo-smart core not registered")
	}
	if entry.Name != "Mihomo Smart + eBPF + 钉钉直连" {
		t.Fatalf("unexpected name: %q", entry.Name)
	}
	if err := s.materializePreset(entry.ID); err != nil {
		t.Fatalf("materialize: %v", err)
	}
	st, err := os.Stat(filepath.Join(s.coresDir, entry.ID, "core"))
	if err != nil {
		t.Fatal(err)
	}
	if st.Size() < 20<<20 {
		t.Fatalf("unexpected core size: %d", st.Size())
	}
	if version := s.findCoreMust(t, entry.ID).Version; version == "" {
		t.Fatal("version not detected")
	} else {
		t.Logf("version=%q size=%d", version, st.Size())
	}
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
