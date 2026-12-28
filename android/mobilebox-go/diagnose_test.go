package mobilebox

import "testing"

func TestDiagnoseProxiesCounts(t *testing.T) {
	data := map[string]any{"proxies": map[string]any{
		"GLOBAL":     map[string]any{"type": "Selector", "all": []any{"香港", "DIRECT"}},
		"香港":         map[string]any{"type": "Selector", "all": []any{"hk1", "不存在的节点"}},
		"空组":         map[string]any{"type": "URLTest", "all": []any{}},
		"hk1":        map[string]any{"type": "ss"},
		"DIRECT":     map[string]any{"type": "direct"},
		"DNS_Hijack": map[string]any{"type": "dns"},
	}}
	keys, groups, nodes, unmatched, empty, names := diagnoseProxies(data)
	if keys != 6 || groups != 3 || nodes != 3 || unmatched != 1 {
		t.Fatalf("keys=%d groups=%d nodes=%d unmatched=%d", keys, groups, nodes, unmatched)
	}
	if len(empty) != 1 || empty[0] != "空组" || len(names) != 1 || names[0] != "不存在的节点" {
		t.Fatalf("empty=%v names=%v", empty, names)
	}
	// 全空（用户报的 0/0/0）不能崩
	keys, groups, nodes, unmatched, _, _ = diagnoseProxies(nil)
	if keys+groups+nodes+unmatched != 0 {
		t.Fatalf("nil payload counts %d %d %d %d", keys, groups, nodes, unmatched)
	}
}

func TestDiagnoseProvidersCounts(t *testing.T) {
	data := map[string]any{"providers": map[string]any{
		"机场":  map[string]any{"vehicleType": "HTTP", "proxies": []any{map[string]any{}, map[string]any{}}},
		"空订阅": map[string]any{"vehicleType": "HTTP", "proxies": []any{}},
	}}
	count, indexed, items := diagnoseProviders(data)
	if count != 2 || indexed != 2 || len(items) != 2 {
		t.Fatalf("count=%d indexed=%d items=%v", count, indexed, items)
	}
}
