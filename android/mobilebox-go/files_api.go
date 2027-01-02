package mobilebox

import (
	"bytes"
	"io"
	"net/http"
	"os"
	"path"
	"path/filepath"
	"sort"
	"strings"
	"unicode/utf8"
)

// 文件管理后端：App 数据目录内的浏览 / 查看 / 删除。
// 路径一律用相对数据目录的斜杠路径，拒绝绝对路径、.. 穿越和
// 符号链接逃逸；凭据与运行状态文件不给看内容、也不给删。

const fileContentLimit = 256 << 10

// protectedFilePaths 内容与删除都拒绝的相对路径。
var protectedFilePaths = map[string]bool{
	"config/state.json":          true,
	"config/telecom.json":        true,
	"config/unicom.json":         true,
	"config/unicom_overlay.json": true,
	"config/active.yaml":         true,
	"config/core-run.yaml":       true,
	"config/core.pid":            true,
	"profiles/index.json":        true,
	"cores/index.json":           true,
}

// protectedTopDirs 顶层目录本身不给删（里面普通文件可删）。
var protectedTopDirs = map[string]bool{
	"config": true, "profiles": true, "cores": true,
}

// cleanRelPath 把请求 path 规范成相对斜杠路径（根为 ""）。
func cleanRelPath(raw string) (string, bool) {
	raw = strings.TrimSpace(strings.ReplaceAll(raw, "\\", "/"))
	if raw == "" || raw == "." || raw == "/" {
		return "", true
	}
	if strings.HasPrefix(raw, "/") {
		return "", false
	}
	cleaned := path.Clean(raw)
	if cleaned == "." {
		return "", true
	}
	if cleaned == ".." || strings.HasPrefix(cleaned, "../") {
		return "", false
	}
	return cleaned, true
}

// resolveDataPath 返回相对路径在数据目录内的真实绝对路径，
// 并校验符号链接解析后仍在数据目录内。文件不存在时 ok=false。
func (s *appState) resolveDataPath(rel string) (string, bool) {
	if s.dataDir == "" {
		return "", false
	}
	root, err := filepath.EvalSymlinks(s.dataDir)
	if err != nil {
		root = s.dataDir
	}
	abs := filepath.Join(root, filepath.FromSlash(rel))
	real, err := filepath.EvalSymlinks(abs)
	if err != nil {
		return "", false
	}
	if real != root && !strings.HasPrefix(real, root+string(filepath.Separator)) {
		return "", false
	}
	return real, true
}

func (s *appState) handleFiles(w http.ResponseWriter, r *http.Request) {
	rel, ok := cleanRelPath(r.URL.Query().Get("path"))
	if !ok {
		writeErr(w, 400, "路径不合法")
		return
	}
	if r.Method == http.MethodDelete {
		s.deleteFile(w, rel)
		return
	}
	abs, ok := s.resolveDataPath(rel)
	if !ok {
		writeErr(w, 404, "目录不存在")
		return
	}
	info, err := os.Stat(abs)
	if err != nil || !info.IsDir() {
		writeErr(w, 400, "不是目录")
		return
	}
	entries, err := os.ReadDir(abs)
	if err != nil {
		writeErr(w, 500, "读取目录失败: "+err.Error())
		return
	}
	type item struct {
		Name  string `json:"name"`
		Path  string `json:"path"`
		Dir   bool   `json:"dir"`
		Size  int64  `json:"size"`
		Mtime int64  `json:"mtime"`
	}
	items := []item{}
	for _, e := range entries {
		childRel := e.Name()
		if rel != "" {
			childRel = rel + "/" + e.Name()
		}
		it := item{Name: e.Name(), Path: childRel, Dir: e.IsDir()}
		if fi, err := e.Info(); err == nil {
			it.Mtime = fi.ModTime().Unix()
			if !e.IsDir() {
				it.Size = fi.Size()
			}
		}
		items = append(items, it)
	}
	sort.Slice(items, func(i, j int) bool {
		if items[i].Dir != items[j].Dir {
			return items[i].Dir
		}
		return strings.ToLower(items[i].Name) < strings.ToLower(items[j].Name)
	})
	parent := ""
	hasParent := rel != ""
	if hasParent {
		if idx := strings.LastIndex(rel, "/"); idx >= 0 {
			parent = rel[:idx]
		}
	}
	writeJSON(w, 200, map[string]any{
		"path": rel, "parent": parent, "hasParent": hasParent, "items": items,
	})
}

func (s *appState) deleteFile(w http.ResponseWriter, rel string) {
	if rel == "" || protectedTopDirs[rel] {
		writeErr(w, 400, "这个目录不能删")
		return
	}
	if protectedFilePaths[rel] {
		writeErr(w, 403, "这是运行/凭据文件，不能删")
		return
	}
	root, err := filepath.EvalSymlinks(s.dataDir)
	if err != nil {
		root = s.dataDir
	}
	abs := filepath.Join(root, filepath.FromSlash(rel))
	info, err := os.Lstat(abs)
	if err != nil {
		writeErr(w, 404, "文件不存在")
		return
	}
	// 符号链接只删链接本身，不跟随目标；其余先校验真实路径不逃逸。
	if info.Mode()&os.ModeSymlink != 0 {
		err = os.Remove(abs)
	} else if _, ok := s.resolveDataPath(rel); !ok {
		writeErr(w, 400, "路径不合法")
		return
	} else if info.IsDir() {
		err = os.RemoveAll(abs)
	} else {
		err = os.Remove(abs)
	}
	if err != nil {
		writeErr(w, 500, "删除失败: "+err.Error())
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true, "path": rel})
}

func (s *appState) handleFileContent(w http.ResponseWriter, r *http.Request) {
	rel, ok := cleanRelPath(r.URL.Query().Get("path"))
	if !ok || rel == "" {
		writeErr(w, 400, "路径不合法")
		return
	}
	if protectedFilePaths[rel] {
		writeErr(w, 403, "这是运行/凭据文件，不显示内容")
		return
	}
	abs, ok := s.resolveDataPath(rel)
	if !ok {
		writeErr(w, 404, "文件不存在")
		return
	}
	f, err := os.Open(abs)
	if err != nil {
		writeErr(w, 404, "文件不存在")
		return
	}
	defer f.Close()
	info, err := f.Stat()
	if err != nil || info.IsDir() {
		writeErr(w, 400, "不是文件")
		return
	}
	raw, err := io.ReadAll(io.LimitReader(f, fileContentLimit+1))
	if err != nil {
		writeErr(w, 500, "读取失败: "+err.Error())
		return
	}
	truncated := len(raw) > fileContentLimit
	if truncated {
		raw = raw[:fileContentLimit]
		// 截断可能切碎末尾多字节字符，去掉不完整尾巴免得误判二进制。
		for len(raw) > 0 && !utf8.Valid(raw) {
			raw = raw[:len(raw)-1]
		}
	}
	binary := bytes.IndexByte(raw, 0) >= 0 || !utf8.Valid(raw)
	content := ""
	if !binary {
		content = string(raw)
	}
	writeJSON(w, 200, map[string]any{
		"path": rel, "size": info.Size(),
		"binary": binary, "truncated": truncated, "content": content,
	})
}
