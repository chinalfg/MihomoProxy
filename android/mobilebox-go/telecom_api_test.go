package mobilebox

import "testing"

func TestTelecomTransAndParse(t *testing.T) {
	if got := telecomTrans("189"); got != "3:;" {
		t.Fatalf("trans=%q", got)
	}
	data := map[string]any{
		"flowInfo": map[string]any{
			"commonFlow":    map[string]any{"used": float64(102400), "balance": float64(102400)},
			"specialAmount": map[string]any{"used": float64(51200), "balance": float64(51200)},
		},
		"balanceInfo": map[string]any{"indexBalanceDataInfo": map[string]any{"balance": "12.34"}},
		"voiceInfo":   map[string]any{"voiceDataInfo": map[string]any{"used": float64(10), "total": float64(100), "balance": float64(90)}},
	}
	u, bal, vu, vt, err := parseTelecomData(data)
	if err != nil || u.GeneralUsed != 100 || u.GeneralTotal != 200 || u.FreeUsed != 50 || bal != "12.34" || vu != 10 || vt != 100 {
		t.Fatalf("u=%+v bal=%s vu=%v vt=%v err=%v", u, bal, vu, vt, err)
	}
	if _, err := telecomEncrypt("test"); err != nil {
		t.Fatal(err)
	}
}
