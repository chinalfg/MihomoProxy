package mobilebox

import (
	"archive/tar"
	"archive/zip"
	"bytes"
	"compress/gzip"
	"encoding/binary"
	"encoding/json"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"syscall"
	"testing"

	"gopkg.in/yaml.v3"
)

func fakeELF(machine uint16) []byte {
	buf := make([]byte, 64)
	copy(buf, []byte{0x7f, 'E', 'L', 'F', 2, 1, 1, 0})
	binary.LittleEndian.PutUint16(buf[16:], 2) // ET_EXEC
	binary.LittleEndian.PutUint16(buf[18:], machine)
	binary.LittleEndian.PutUint32(buf[20:], 1)
	binary.LittleEndian.PutUint16(buf[52:], 64)
	binary.LittleEndian.PutUint16(buf[54:], 56)
	binary.LittleEndian.PutUint16(buf[58:], 64)
	return buf
}

func TestInspectCoreELF(t *testing.T) {
	dir := t.TempDir()
	arm := filepath.Join(dir, "arm64")
	if err := os.WriteFile(arm, fakeELF(183), 0o755); err != nil {
		t.Fatal(err)
	}
	if got, err := inspectCoreELF(arm); err != nil || got != "arm64" {
		t.Fatalf("arm64: got %q err %v", got, err)
	}
	amd := filepath.Join(dir, "amd64")
	if err := os.WriteFile(amd, fakeELF(62), 0o755); err != nil {
		t.Fatal(err)
	}
	if got, err := inspectCoreELF(amd); err != nil || got != "amd64" {
		t.Fatalf("amd64: got %q err %v", got, err)
	}
	bad := filepath.Join(dir, "bad")
	if err := os.WriteFile(bad, []byte("not an elf"), 0o755); err != nil {
		t.Fatal(err)
	}
	if _, err := inspectCoreELF(bad); err == nil {
		t.Fatal("expected error for non-ELF file")
	}
}

func TestPatchConfigExternal(t *testing.T) {
	raw := []byte("mixed-port: 7890\nmode: rule\n")
	out, err := patchConfigWith(raw, 4, "mips", patchOptions{
		controller: "127.0.0.1:19090",
		secret:     "s3cret",
		mode:       "global",
	})
	if err != nil {
		t.Fatal(err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatal(err)
	}
	if doc["external-controller"] != "127.0.0.1:19090" || doc["secret"] != "s3cret" || doc["mode"] != "global" {
		t.Fatalf("unexpected doc: %s", out)
	}
	tun, _ := doc["tun"].(map[string]any)
	if fd, _ := tun["file-descriptor"].(int); fd != 4 {
		t.Fatalf("file-descriptor = %v, want 4", tun["file-descriptor"])
	}
	if tun["stack"] != "mips" || tun["enable"] != true {
		t.Fatalf("unexpected tun: %v", tun)
	}
}

// 导入的 mihomo 系内核：mips 栈名它不认要映射 mixed，Geo 数据走随包
// 的 country.mmdb/geosite.dat，不能让它启动时去 GitHub 下载。
func TestPatchConfigImportedCore(t *testing.T) {
	raw := []byte("mixed-port: 7890\ngeodata-mode: true\ngeoip-format: metadb\nrules:\n  - GEOIP,CN,DIRECT\n  - GEOSITE,cn,DIRECT\n  - MATCH,DIRECT\n")
	out, err := patchConfigWith(raw, 4, "tun", patchOptions{importedCore: true})
	if err != nil {
		t.Fatal(err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatal(err)
	}
	tun, _ := doc["tun"].(map[string]any)
	if tun["stack"] != "mixed" {
		t.Fatalf("imported stack = %v, want mixed", tun["stack"])
	}
	if doc["geodata-mode"] != false {
		t.Fatalf("geodata-mode = %v, want false without geoip.dat", doc["geodata-mode"])
	}
	if doc["geoip-format"] != "mmdb" {
		t.Fatalf("geoip-format = %v, want mmdb", doc["geoip-format"])
	}
	geox, _ := doc["geox-url"].(map[string]any)
	if mmdb, _ := geox["mmdb"].(string); !strings.Contains(mmdb, "jsdelivr") {
		t.Fatalf("geox-url.mmdb = %v, want jsdelivr mirror", geox["mmdb"])
	}
	// 已有 geoip.dat 时保留 geodata-mode；system/mixed 栈不映射。
	out, err = patchConfigWith(raw, 4, "tun", patchOptions{importedCore: true, geoipDat: true, tunStack: "system"})
	if err != nil {
		t.Fatal(err)
	}
	doc = nil
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatal(err)
	}
	tun, _ = doc["tun"].(map[string]any)
	if tun["stack"] != "system" || doc["geodata-mode"] != true {
		t.Fatalf("geoip.dat present: stack=%v geodata-mode=%v, want system/true", tun["stack"], doc["geodata-mode"])
	}
	// 内置 Dance RS 不受影响：mips 原样、不塞 geox-url。
	out, err = patchConfigWith([]byte("mixed-port: 7890\n"), 4, "tun", patchOptions{})
	if err != nil {
		t.Fatal(err)
	}
	doc = nil
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatal(err)
	}
	tun, _ = doc["tun"].(map[string]any)
	if tun["stack"] != "mips" {
		t.Fatalf("preset stack = %v, want mips", tun["stack"])
	}
	if _, ok := doc["geox-url"]; ok {
		t.Fatalf("preset config gained geox-url: %s", out)
	}
}

func TestMaterializeGeoData(t *testing.T) {
	dir := t.TempDir()
	s := &appState{configDir: dir}
	if err := s.materializeGeoData(); err != nil {
		t.Fatal(err)
	}
	for _, name := range []string{"country.mmdb", "geosite.dat"} {
		st, err := os.Stat(filepath.Join(dir, name))
		if err != nil || st.Size() <= 64<<10 {
			t.Fatalf("%s: size=%v err=%v", name, st, err)
		}
	}
	// 已有文件不覆盖（用户/内核更新过的更新）。
	custom := bytes.Repeat([]byte("x"), 128<<10)
	if err := os.WriteFile(filepath.Join(dir, "country.mmdb"), custom, 0o644); err != nil {
		t.Fatal(err)
	}
	if err := s.materializeGeoData(); err != nil {
		t.Fatal(err)
	}
	got, err := os.ReadFile(filepath.Join(dir, "country.mmdb"))
	if err != nil || !bytes.Equal(got, custom) {
		t.Fatalf("existing country.mmdb overwritten: err=%v", err)
	}
}

func TestMemfdFromFile(t *testing.T) {
	dir := t.TempDir()
	src := filepath.Join(dir, "core")
	payload := []byte("hello core binary")
	if err := os.WriteFile(src, payload, 0o755); err != nil {
		t.Fatal(err)
	}
	f, err := memfdFromFile(src)
	if err != nil {
		t.Skipf("memfd not supported here: %v", err)
	}
	defer f.Close()
	if _, err := f.Seek(0, io.SeekStart); err != nil {
		t.Fatal(err)
	}
	got, err := io.ReadAll(f)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(got, payload) {
		t.Fatalf("memfd content = %q", got)
	}
}

func TestHandleCoresFlow(t *testing.T) {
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

	body := fakeELF(183)
	body = append(body, make([]byte, 1024)...)
	copy(body[128:], []byte("Mihomo Meta v1.19.12"))
	rec := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodPost, "/api/cores/import?name=mihomo-test", bytes.NewReader(body))
	s.handleCoreImport(rec, req)
	if rec.Code != 200 {
		t.Fatalf("import: %d %s", rec.Code, rec.Body.String())
	}
	var imported struct {
		Core coreEntry `json:"core"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &imported); err != nil {
		t.Fatal(err)
	}
	if imported.Core.ID == "" || imported.Core.Arch != "arm64" || imported.Core.Name != "mihomo-test" {
		t.Fatalf("unexpected import body: %s", rec.Body.String())
	}
	if imported.Core.Version == "" {
		t.Fatalf("expected probed version, got empty: %s", rec.Body.String())
	}

	// non-arm64 is rejected
	rec = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/api/cores/import?name=x", bytes.NewReader(append(fakeELF(62), make([]byte, 1024)...)))
	s.handleCoreImport(rec, req)
	if rec.Code != 400 {
		t.Fatalf("expected 400 for amd64, got %d %s", rec.Code, rec.Body.String())
	}

	// list contains the imported core and current is the sole bundled preset
	rec = httptest.NewRecorder()
	s.handleCores(rec, httptest.NewRequest(http.MethodGet, "/api/cores", nil))
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"current":"preset-clash-rs"`) || !strings.Contains(rec.Body.String(), imported.Core.ID) {
		t.Fatalf("list: %d %s", rec.Code, rec.Body.String())
	}

	// switch to imported core
	rec = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPut, "/api/cores/current", strings.NewReader(`{"id":"`+imported.Core.ID+`"}`))
	s.handleCoreCurrent(rec, req)
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"current":"`+imported.Core.ID+`"`) {
		t.Fatalf("switch: %d %s", rec.Code, rec.Body.String())
	}
	if got := s.coreID(); got != imported.Core.ID {
		t.Fatalf("coreID() = %s", got)
	}
	if entry, ok := s.selectedCore(); !ok || entry.ID != imported.Core.ID {
		t.Fatalf("selectedCore() = %v %v", entry, ok)
	}
	if info := s.currentCoreInfo(); info["name"] != "mihomo-test" {
		t.Fatalf("currentCoreInfo() = %v", info)
	}

	// unknown id rejected
	rec = httptest.NewRecorder()
	s.handleCoreCurrent(rec, httptest.NewRequest(http.MethodPut, "/api/cores/current", strings.NewReader(`{"id":"c_deadbeef"}`)))
	if rec.Code != 404 {
		t.Fatalf("unknown id: %d", rec.Code)
	}

	// delete falls back to the sole bundled preset and removes files
	rec = httptest.NewRecorder()
	s.handleCoreDelete(rec, httptest.NewRequest(http.MethodDelete, "/api/cores/"+imported.Core.ID, nil), imported.Core.ID)
	if rec.Code != 200 || !strings.Contains(rec.Body.String(), `"current":"preset-clash-rs"`) {
		t.Fatalf("delete: %d %s", rec.Code, rec.Body.String())
	}
	if got := s.coreID(); got != defaultCoreID() {
		t.Fatalf("coreID() after delete = %s", got)
	}
	if _, err := os.Stat(filepath.Join(s.coresDir, imported.Core.ID)); !os.IsNotExist(err) {
		t.Fatalf("core dir still exists: %v", err)
	}
	if rec := httptest.NewRecorder(); func() int {
		s.handleCoreDelete(rec, httptest.NewRequest(http.MethodDelete, "/api/cores/"+defaultCoreID(), nil), defaultCoreID())
		return rec.Code
	}() != 400 {
		t.Fatalf("bundled preset delete should be rejected: %d", rec.Code)
	}
}

func TestExternalCoreStartStop(t *testing.T) {
	ln, err := net.Listen("tcp4", "127.0.0.1:19090")
	if err != nil {
		t.Skipf("controller port busy: %v", err)
	}
	srv := &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/version" {
			_, _ = w.Write([]byte(`{"version":"v1.19.12"}`))
			return
		}
		w.WriteHeader(404)
	})}
	go func() { _ = srv.Serve(ln) }()
	defer srv.Close()

	dir := t.TempDir()
	s := &appState{
		profileState: map[string]any{"core_id": "ctest"},
		configDir:    dir,
		activePath:   filepath.Join(dir, "active.yaml"),
		coresDir:     filepath.Join(dir, "cores"),
		coreIndex:    filepath.Join(dir, "cores", "index.json"),
		secret:       "test-secret",
	}
	if err := os.MkdirAll(filepath.Join(s.coresDir, "ctest"), 0o700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(s.activePath, []byte("mixed-port: 7890\nmode: rule\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	bin := filepath.Join(s.coresDir, "ctest", "core")
	if err := os.WriteFile(bin, []byte("#!/bin/sh\nexec sleep 30\n"), 0o755); err != nil {
		t.Fatal(err)
	}
	s.cores = []coreEntry{{ID: "ctest", Name: "fake"}}

	devnull, err := os.OpenFile(os.DevNull, os.O_RDWR, 0)
	if err != nil {
		t.Fatal(err)
	}
	// startCore 接管传入的 fd；复制一份再关掉 devnull，避免测试持有的 *os.File
	// 把已关闭的 fd 号在 TempDir 清理时二次关闭。
	fd, err := syscall.Dup(int(devnull.Fd()))
	devnull.Close()
	if err != nil {
		t.Fatal(err)
	}
	if err := s.startCore(fd); err != nil {
		t.Fatalf("startCore: %v", err)
	}
	if !s.isRunning() {
		t.Fatal("expected running after startCore")
	}
	runCfg, err := os.ReadFile(filepath.Join(dir, "core-run.yaml"))
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(runCfg), "127.0.0.1:19090") || !strings.Contains(string(runCfg), "test-secret") {
		t.Fatalf("runtime config missing controller fields: %s", runCfg)
	}
	if cpu, mem := s.stats(); cpu < 0 || mem < 0 {
		t.Fatalf("stats: %v %v", cpu, mem)
	}
	s.stopCore()
	if s.isRunning() {
		t.Fatal("expected stopped after stopCore")
	}
}

func TestHandleCoreImportCompressed(t *testing.T) {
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

	body := fakeELF(183)
	body = append(body, make([]byte, 2048)...)
	copy(body[128:], []byte("Mihomo Meta v1.19.14 alpha-smart"))

	var gz bytes.Buffer
	w := gzip.NewWriter(&gz)
	if _, err := w.Write(body); err != nil {
		t.Fatal(err)
	}
	if err := w.Close(); err != nil {
		t.Fatal(err)
	}

	rec := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodPost, "/api/cores/import?name=mihomo-android-arm64-v8-alpha-smart.gz", bytes.NewReader(gz.Bytes()))
	s.handleCoreImport(rec, req)
	if rec.Code != 200 {
		t.Fatalf("gz import: %d %s", rec.Code, rec.Body.String())
	}
	var imported struct {
		Core coreEntry `json:"core"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &imported); err != nil {
		t.Fatal(err)
	}
	if imported.Core.Name != "mihomo-android-arm64-v8-alpha-smart" {
		t.Fatalf("name = %q", imported.Core.Name)
	}
	if imported.Core.Size != int64(len(body)) {
		t.Fatalf("size = %d, want %d", imported.Core.Size, len(body))
	}
	if imported.Core.Version == "" {
		t.Fatalf("version not detected: %+v", imported.Core)
	}

	// zip wrapper with the ELF inside
	var zbuf bytes.Buffer
	zw := zip.NewWriter(&zbuf)
	fw, err := zw.Create("mihomo-arm64")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := fw.Write(body); err != nil {
		t.Fatal(err)
	}
	if err := zw.Close(); err != nil {
		t.Fatal(err)
	}
	rec = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/api/cores/import?name=mihomo-arm64.zip", bytes.NewReader(zbuf.Bytes()))
	s.handleCoreImport(rec, req)
	if rec.Code != 200 {
		t.Fatalf("zip import: %d %s", rec.Code, rec.Body.String())
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &imported); err != nil {
		t.Fatal(err)
	}
	if imported.Core.Name != "mihomo-arm64" || imported.Core.Size != int64(len(body)) {
		t.Fatalf("zip core = %+v", imported.Core)
	}

	// garbage gzip is rejected with a clear message
	rec = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/api/cores/import?name=bad.gz", bytes.NewReader([]byte{0x1f, 0x8b, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}))
	s.handleCoreImport(rec, req)
	if rec.Code != 400 || !strings.Contains(rec.Body.String(), "gzip") {
		t.Fatalf("bad gz: %d %s", rec.Code, rec.Body.String())
	}

	// no temp leftovers in the cores dir
	entries, err := os.ReadDir(s.coresDir)
	if err != nil {
		t.Fatal(err)
	}
	for _, e := range entries {
		if strings.Contains(e.Name(), ".tmp") {
			t.Fatalf("leftover temp file: %s", e.Name())
		}
	}
}

func TestHandleCoreImportRejectsUnknownGzipPayload(t *testing.T) {
	dir := t.TempDir()
	s := &appState{
		profileState: map[string]any{},
		coresDir:     filepath.Join(dir, "cores"),
		coreIndex:    filepath.Join(dir, "cores", "index.json"),
	}
	if err := os.MkdirAll(s.coresDir, 0o700); err != nil {
		t.Fatal(err)
	}
	var gz bytes.Buffer
	w := gzip.NewWriter(&gz)
	_, _ = w.Write(bytes.Repeat([]byte("not an executable payload; "), 64))
	_ = w.Close()
	rec := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodPost, "/api/cores/import?name=text.gz", bytes.NewReader(gz.Bytes()))
	s.handleCoreImport(rec, req)
	if rec.Code != 400 || !strings.Contains(rec.Body.String(), "ELF") {
		t.Fatalf("non-elf gz: %d %s", rec.Code, rec.Body.String())
	}
}

func TestCoreLogWriterStripsAnsiAndDetectsLevel(t *testing.T) {
	st := &appState{}
	w := &coreLogWriter{s: st, level: "error", last: &lastLineBox{}}
	raw := "\x1b[2m2026-12-23T09:20:46.688180Z\x1b[0m \x1b[33m WARN\x1b[0m \x1b[2mdance_rs::tun::tcp\x1b[0m\x1b[2m:\x1b[0m TUN TCP socket pool exhausted\n"
	if _, err := w.Write([]byte(raw)); err != nil {
		t.Fatalf("write: %v", err)
	}
	if len(st.logs) != 1 {
		t.Fatalf("logs = %d, want 1", len(st.logs))
	}
	got := st.logs[0]
	if got.Level != "warning" {
		t.Fatalf("level = %q, want warning", got.Level)
	}
	if strings.ContainsRune(got.Msg, 0x1b) {
		t.Fatalf("msg still contains ANSI escape: %q", got.Msg)
	}
	if !strings.Contains(got.Msg, "TUN TCP socket pool exhausted") {
		t.Fatalf("msg = %q", got.Msg)
	}
	// 无级别标记的 stderr 仍回退为 error
	w2 := &coreLogWriter{s: st, level: "error", last: &lastLineBox{}}
	if _, err := w2.Write([]byte("fatal: something broke\n")); err != nil {
		t.Fatalf("write: %v", err)
	}
	if st.logs[len(st.logs)-1].Level != "error" {
		t.Fatalf("fallback level = %q", st.logs[len(st.logs)-1].Level)
	}
}

func TestPatchConfigHostOverride(t *testing.T) {
	raw := []byte(`mixed-port: 7890
proxies:
  - {name: vmess-ws, type: vmess, server: 203.0.113.9, port: 443, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, tls: true, network: ws, ws-opts: {path: /ws, headers: {host: old.example.com}}}
  - {name: vless-ws, type: vless, server: 203.0.113.9, port: 443, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, tls: true, network: ws, ws-opts: {path: /ws}}
  - {name: trojan-01, type: trojan, server: 203.0.113.9, port: 443, password: pw}
  - {name: vmess-http, type: vmess, server: 203.0.113.10, port: 80, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, network: tcp, http-opts: {method: GET, path: [/a], headers: {host: [old.example.com]}}}
  - {name: vmess-http2, type: vmess, server: 203.0.113.11, port: 80, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, network: http}
  - {name: ss-plain, type: ss, server: 203.0.113.12, port: 8388, cipher: aes-256-gcm, password: pw}
  - {name: vmess-ws-nohost, type: vmess, server: 203.0.113.13, port: 443, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, tls: true, network: ws}
  - {name: http-plain, type: http, server: 203.0.113.14, port: 8080}
  - {name: vmess-websocket, type: vmess, server: 203.0.113.15, port: 443, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, tls: true, network: websocket}
  - {name: vmess-ws-nullopts, type: vmess, server: 203.0.113.16, port: 443, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, tls: true, ws-opts: null}
  - {name: vmess-http-nullopts, type: vmess, server: 203.0.113.17, port: 80, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, http-opts: null}
  - {name: http-stale-opts, type: http, server: 203.0.113.18, port: 8080, http-opts: null}
  - {name: vmess-http-stale-ws, type: vmess, server: 203.0.113.19, port: 80, uuid: 2d30816d-c036-4786-a4f4-165a03c47b6b, network: http, ws-opts: {path: /x}}
proxy-providers:
  airport: {type: http, url: "https://example.com/sub", override: {override-expr: [".udp = true"]}}
  plain: {type: http, url: "https://example.com/sub2"}
`)
	out, err := patchConfigWith(raw, 7, "gvisor", patchOptions{host: "front.example", syncSNI: true})
	if err != nil {
		t.Fatalf("patchConfigWith: %v", err)
	}
	var doc map[string]any
	if err := yaml.Unmarshal(out, &doc); err != nil {
		t.Fatal(err)
	}
	proxies, _ := doc["proxies"].([]any)
	if len(proxies) != 13 {
		t.Fatalf("proxies = %d, want 13", len(proxies))
	}
	byName := map[string]map[string]any{}
	for _, item := range proxies {
		p := item.(map[string]any)
		byName[p["name"].(string)] = p
	}

	// WS 节点：Host 覆盖且不留旧的小写 host，SNI 同步开启时写 servername/sni
	wsNode := byName["vmess-ws"]
	ws := wsNode["ws-opts"].(map[string]any)
	headers := ws["headers"].(map[string]any)
	if len(headers) != 1 || headers["Host"] != "front.example" {
		t.Fatalf("vmess-ws headers = %v, want single Host=front.example", headers)
	}
	if ws["path"] != "/ws" {
		t.Fatalf("vmess-ws path lost: %v", ws)
	}
	if wsNode["servername"] != "front.example" || wsNode["sni"] != "front.example" {
		t.Fatalf("vmess-ws sni override missing: %v", wsNode)
	}

	// 非 WS 且非 HTTP 伪装节点不再强加 ws-opts
	if _, ok := byName["trojan-01"]["ws-opts"]; ok {
		t.Fatalf("trojan should not get ws-opts: %v", byName["trojan-01"])
	}

	// HTTP 伪装节点：http-opts.headers.Host 同样被覆盖，且不添加 ws-opts
	httpNode := byName["vmess-http"]
	if _, ok := httpNode["ws-opts"]; ok {
		t.Fatalf("http masquerade node should not get ws-opts: %v", httpNode)
	}
	httpOpts := httpNode["http-opts"].(map[string]any)
	hHeaders := httpOpts["headers"].(map[string]any)
	if len(hHeaders) != 1 {
		t.Fatalf("http headers still contain duplicate Host keys: %v", hHeaders)
	}
	hVal, _ := hHeaders["Host"].([]any)
	if len(hVal) != 1 || hVal[0] != "front.example" {
		t.Fatalf("http-opts Host = %v, want [front.example]", hHeaders["Host"])
	}
	if httpNode["servername"] != "front.example" {
		t.Fatalf("http node servername missing: %v", httpNode)
	}

	// network: http 且原本无 http-opts 的节点自动补齐
	http2 := byName["vmess-http2"]["http-opts"].(map[string]any)
	if http2 == nil || http2["path"] == nil {
		t.Fatalf("vmess-http2 http-opts not created properly: %v", http2)
	}

	// 纯 SS 节点不被 Host 覆盖污染
	if _, ok := byName["ss-plain"]["ws-opts"]; ok {
		t.Fatalf("ss node should not get ws-opts: %v", byName["ss-plain"])
	}
	if _, ok := byName["ss-plain"]["servername"]; ok {
		t.Fatalf("ss node should not get servername: %v", byName["ss-plain"])
	}

	// 机场不带 Host 的 vmess+ws：自动补 ws-opts.headers.Host
	noHost := byName["vmess-ws-nohost"]["ws-opts"].(map[string]any)["headers"].(map[string]any)
	if noHost["Host"] != "front.example" {
		t.Fatalf("vmess-ws-nohost Host not added: %v", noHost)
	}
	// 纯 HTTP 协议节点：顶层 headers.Host 自动补上
	httpPlain := byName["http-plain"]["headers"].(map[string]any)
	if httpPlain["Host"] != "front.example" {
		t.Fatalf("http-plain Host not added: %v", httpPlain)
	}
	// network: websocket 别名、无 Host：同样补 ws-opts.headers.Host
	websocket := byName["vmess-websocket"]["ws-opts"].(map[string]any)["headers"].(map[string]any)
	if websocket["Host"] != "front.example" {
		t.Fatalf("vmess-websocket Host not added: %v", websocket)
	}
	// ws-opts 写成空值、无 network：按键存在判断，补出 headers.Host
	nullWS := byName["vmess-ws-nullopts"]["ws-opts"].(map[string]any)["headers"].(map[string]any)
	if nullWS["Host"] != "front.example" {
		t.Fatalf("vmess-ws-nullopts Host not added: %v", nullWS)
	}
	// http-opts 写成空值：补出 http-opts.headers.Host（数组形式）
	nullHTTP := byName["vmess-http-nullopts"]["http-opts"].(map[string]any)["headers"].(map[string]any)
	if v, _ := nullHTTP["Host"].([]any); len(v) != 1 || v[0] != "front.example" {
		t.Fatalf("vmess-http-nullopts Host not added: %v", nullHTTP)
	}
	// 纯 HTTP 节点带残留空 http-opts：Host 仍写顶层 headers
	staleHTTP := byName["http-stale-opts"]["headers"].(map[string]any)
	if staleHTTP["Host"] != "front.example" {
		t.Fatalf("http-stale-opts Host not added: %v", staleHTTP)
	}
	// network: http 带残留 ws-opts：Host 写进真正生效的 http-opts
	staleWS := byName["vmess-http-stale-ws"]["http-opts"].(map[string]any)["headers"].(map[string]any)
	if v, _ := staleWS["Host"].([]any); len(v) != 1 || v[0] != "front.example" {
		t.Fatalf("vmess-http-stale-ws Host not added: %v", staleWS)
	}
	// proxy-providers 节点：注入 override-expr，原有规则保留且排在前面
	providers := doc["proxy-providers"].(map[string]any)
	airport := providers["airport"].(map[string]any)["override"].(map[string]any)
	exprs, _ := airport["override-expr"].([]any)
	if len(exprs) < 3 || exprs[0] != ".udp = true" {
		t.Fatalf("provider override-expr = %v", exprs)
	}
	joined := ""
	for _, e := range exprs {
		joined += e.(string) + "\n"
	}
	for _, want := range []string{`select(.network == "ws")`, `select(.network == "websocket")`, `select(.network == "WS")`, `select(.network == "http")`, `select(.network == "HTTP")`, `select(.type == "http")`, `select(.type == "HTTP")`, `"front.example"`} {
		if !strings.Contains(joined, want) {
			t.Fatalf("provider exprs missing %q: %s", want, joined)
		}
	}
	if _, ok := providers["plain"].(map[string]any)["override"]; !ok {
		t.Fatalf("plain provider override not created: %v", providers["plain"])
	}

	// 不开启同步 SNI 时只写 Host 头，不改 SNI。
	out2, err := patchConfigWith(raw, 7, "gvisor", patchOptions{host: "front.example", syncSNI: false})
	if err != nil {
		t.Fatalf("patchConfigWith without sni: %v", err)
	}
	var doc2 map[string]any
	if err := yaml.Unmarshal(out2, &doc2); err != nil {
		t.Fatal(err)
	}
	first := doc2["proxies"].([]any)[0].(map[string]any)
	if first["servername"] != nil || first["sni"] != nil {
		t.Fatalf("sni should stay untouched: %v", first)
	}
}

func TestHandleCoreImportTarGzAndZipSkipsSharedLib(t *testing.T) {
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
	body := append(fakeELF(183), make([]byte, 4096)...)
	copy(body[128:], []byte("Mihomo Meta v1.19.14"))

	// .tar.gz（sing-box 式发行包）：tar 里混着 .so 和说明文件
	var tarBuf bytes.Buffer
	tw := tar.NewWriter(&tarBuf)
	so := append(fakeELF(183), make([]byte, 8192)...)
	for name, data := range map[string][]byte{
		"sing-box-1.0/libcronet.so": so,
		"sing-box-1.0/LICENSE":      []byte("text"),
		"sing-box-1.0/sing-box":     body,
	} {
		if err := tw.WriteHeader(&tar.Header{Name: name, Mode: 0o755, Size: int64(len(data))}); err != nil {
			t.Fatal(err)
		}
		if _, err := tw.Write(data); err != nil {
			t.Fatal(err)
		}
	}
	if err := tw.Close(); err != nil {
		t.Fatal(err)
	}
	var gz bytes.Buffer
	gw := gzip.NewWriter(&gz)
	if _, err := gw.Write(tarBuf.Bytes()); err != nil {
		t.Fatal(err)
	}
	if err := gw.Close(); err != nil {
		t.Fatal(err)
	}
	rec := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodPost, "/api/cores/import?name=sing-box-android-arm64.tar.gz", bytes.NewReader(gz.Bytes()))
	s.handleCoreImport(rec, req)
	if rec.Code != 200 {
		t.Fatalf("tar.gz import: %d %s", rec.Code, rec.Body.String())
	}
	var imported struct {
		Core coreEntry `json:"core"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &imported); err != nil {
		t.Fatal(err)
	}
	if imported.Core.Name != "sing-box-android-arm64" || imported.Core.Size != int64(len(body)) {
		t.Fatalf("tar.gz core = %+v, want size %d", imported.Core, len(body))
	}

	// zip 里 .so 排在内核前面也不能选错
	var zbuf bytes.Buffer
	zw := zip.NewWriter(&zbuf)
	fw, _ := zw.Create("libfoo.so")
	_, _ = fw.Write(so)
	fw, _ = zw.Create("mihomo")
	_, _ = fw.Write(body)
	if err := zw.Close(); err != nil {
		t.Fatal(err)
	}
	rec = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/api/cores/import?name=mihomo.zip", bytes.NewReader(zbuf.Bytes()))
	s.handleCoreImport(rec, req)
	if rec.Code != 200 {
		t.Fatalf("zip import: %d %s", rec.Code, rec.Body.String())
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &imported); err != nil {
		t.Fatal(err)
	}
	if imported.Core.Size != int64(len(body)) {
		t.Fatalf("zip picked wrong member: %+v, want size %d", imported.Core, len(body))
	}

	// xz 明确报错，不再是「不是有效的 ELF」
	rec = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/api/cores/import?name=mihomo.xz", bytes.NewReader(append([]byte{0xfd, '7', 'z', 'X', 'Z', 0}, make([]byte, 1024)...)))
	s.handleCoreImport(rec, req)
	if rec.Code != 400 || !strings.Contains(rec.Body.String(), "xz") {
		t.Fatalf("xz: %d %s", rec.Code, rec.Body.String())
	}
}

func TestApplyCustomHostFullCoverageRuntime(t *testing.T) {
	var doc map[string]any
	if err := yaml.Unmarshal([]byte(hostFullCoverageSample), &doc); err != nil {
		t.Fatal(err)
	}
	applyCustomHost(doc["proxies"], "front.example", true)
	byName := map[string]map[string]any{}
	for _, item := range doc["proxies"].([]any) {
		p := item.(map[string]any)
		byName[p["name"].(string)] = p
	}
	if v, _ := byName["vless-h2"]["h2-opts"].(map[string]any)["host"].([]any); len(v) != 1 || v[0] != "front.example" {
		t.Fatalf("runtime h2 host = %v", byName["vless-h2"])
	}
	xhttp := byName["vless-xhttp"]["xhttp-opts"].(map[string]any)
	if xhttp["host"] != "front.example" ||
		xhttp["download-settings"].(map[string]any)["host"] != "front.example" {
		t.Fatalf("runtime xhttp host = %v", xhttp)
	}
	if byName["cns-node"]["headers"].(map[string]any)["Host"] != "front.example" {
		t.Fatalf("runtime cns Host = %v", byName["cns-node"])
	}
	if byName["ss-plugin"]["plugin-opts"].(map[string]any)["host"] != "front.example" {
		t.Fatalf("runtime ss plugin host = %v", byName["ss-plugin"])
	}
	if byName["vless-grpc"]["servername"] != "front.example" {
		t.Fatalf("runtime grpc SNI = %v", byName["vless-grpc"])
	}
	if _, ok := byName["ss-plain"]["plugin-opts"]; ok {
		t.Fatalf("runtime plain ss polluted: %v", byName["ss-plain"])
	}
}
