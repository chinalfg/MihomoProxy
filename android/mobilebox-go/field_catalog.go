package mobilebox

import (
	_ "embed"
	"net/http"
)

// fieldCatalogJSON 是字段目录化编辑的目录定义（十区：global/dns/sniffer/listeners/
// proxies/proxy-providers/proxy-groups/rule-providers/rules/sub-rules），
// 两壳（Web/原生）按同一 schema 渲染表单。schema 见 field_catalog.json 本身：
// sections.<区>.groups[].fields[]，字段 type 取值
// bool3/bool/text/number/select/list/object/map/payload。
//
//go:embed field_catalog.json
var fieldCatalogJSON []byte

// handleFieldCatalog 返回字段目录 JSON 原文（GET /api/field-catalog）。
func handleFieldCatalog(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-cache")
	_, _ = w.Write(fieldCatalogJSON)
}
