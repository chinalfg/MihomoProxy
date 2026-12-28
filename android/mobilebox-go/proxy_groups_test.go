package mobilebox

import (
	"encoding/json"
	"testing"
)

func TestTrimProxyGroups(t *testing.T) {
	raw := json.RawMessage(`{
		"节点A":{"name":"节点A","type":"VMess","now":"节点A","history":[{"delay":123}],"alive":true},
		"香港":{"name":"香港","type":"Selector","now":"节点A","all":["节点A","DIRECT"],"history":[]},
		"GLOBAL":{"name":"GLOBAL","type":"Selector","now":"香港","all":["香港","DIRECT"],"history":[]},
		"隐藏组":{"name":"隐藏组","type":"Selector","now":"","all":["DIRECT"],"hidden":true,"history":[]},
		"节点B":{"name":"节点B","type":"Trojan","now":"节点B","history":[],"alive":true}
	}`)
	groups, delays := trimProxyGroups(raw)
	if len(groups) != 2 {
		t.Fatalf("groups=%d want 2: %+v", len(groups), groups)
	}
	if groups[0].Name != "GLOBAL" || groups[1].Name != "香港" {
		t.Fatalf("order=%s,%s want GLOBAL,香港", groups[0].Name, groups[1].Name)
	}
	if delays["节点A"] != 123 || len(delays) != 1 {
		t.Fatalf("delays=%v want only 节点A=123", delays)
	}
}
