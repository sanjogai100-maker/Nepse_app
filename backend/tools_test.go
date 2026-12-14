package main

import (
	"encoding/json"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
)

func TestNormalizeToolName(t *testing.T) {
	cases := map[string]string{
		"Top Gainers":          "top-gainers",
		" support_resistance ": "support-resistance",
		"bulk--transactions":   "bulk-transactions",
		"Hot  Stocks":          "hot-stocks",
		"Sectorwise Summary":   "sectorwise-summary",
	}
	for in, want := range cases {
		if got := normalizeToolName(in); got != want {
			t.Errorf("normalizeToolName(%q) = %q, want %q", in, got, want)
		}
	}
}

func TestNewToolListIncludesExtras(t *testing.T) {
	stocks := []Stock{
		{Symbol: "NABIL", Name: "Nabil Bank", LTP: 600, Change: 3, ChangePercent: 0.5, MarketCap: 200},
	}
	out := newToolList("Test", stocks, func(st Stock) map[string]any {
		return map[string]any{"marketCap": st.MarketCap}
	})
	rows, ok := out["stocks"].([]ToolStock)
	if !ok || len(rows) != 1 {
		t.Fatalf("unexpected stocks payload: %#v", out["stocks"])
	}
	if rows[0].Symbol != "NABIL" || rows[0].Extra["marketCap"] != 200.0 {
		t.Fatalf("unexpected row: %#v", rows[0])
	}
}

func TestSectorSummaryAggregates(t *testing.T) {
	s := &server{seed: &Seed{Stocks: []Stock{
		{Symbol: "A", Sector: "Banks", Turnover: 10, ChangePercent: 2, MarketCap: 100},
		{Symbol: "B", Sector: "Banks", Turnover: 30, ChangePercent: -1, MarketCap: 50},
		{Symbol: "C", Sector: "Hydro", Turnover: 20, ChangePercent: 4, MarketCap: 80},
	}}}
	rows := s.sectorSummary()
	if len(rows) != 2 {
		t.Fatalf("want 2 sectors, got %d", len(rows))
	}
	if rows[0].Sector != "Banks" || rows[0].Stocks != 2 || rows[0].Turnover != 40 {
		t.Fatalf("unexpected first sector: %#v", rows[0])
	}
	if rows[0].AvgChangePercent != 0.5 {
		t.Fatalf("bad average: %#v", rows[0])
	}
}

func TestHandleToolComputedGainers(t *testing.T) {
	s := &server{seed: &Seed{Stocks: []Stock{
		{Symbol: "LOSS", ChangePercent: -3},
		{Symbol: "GAIN", ChangePercent: 5},
	}}}
	req := httptest.NewRequest("GET", "/api/v1/tools/gainers", nil)
	req.SetPathValue("tool", "gainers")
	rec := httptest.NewRecorder()
	s.handleTool(rec, req)
	if rec.Code != 200 {
		t.Fatalf("status %d: %s", rec.Code, rec.Body.String())
	}
	var out struct {
		Title  string      `json:"title"`
		Stocks []ToolStock `json:"stocks"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if out.Title != "Top Gainers" || len(out.Stocks) != 2 || out.Stocks[0].Symbol != "GAIN" {
		t.Fatalf("unexpected payload: %#v", out)
	}
}

func TestServeToolFixture(t *testing.T) {
	dir := t.TempDir()
	if err := os.MkdirAll(filepath.Join(dir, "tools"), 0o755); err != nil {
		t.Fatal(err)
	}
	body := []byte(`{"stocks":[{"symbol":"NABIL"}]}`)
	if err := os.WriteFile(filepath.Join(dir, "tools", "hot.json"), body, 0o644); err != nil {
		t.Fatal(err)
	}
	s := &server{seedDir: dir}
	req := httptest.NewRequest("GET", "/api/v1/tools/hot-stocks", nil)
	req.SetPathValue("tool", "hot-stocks")
	rec := httptest.NewRecorder()
	s.handleTool(rec, req)
	if rec.Code != 200 {
		t.Fatalf("status %d: %s", rec.Code, rec.Body.String())
	}
	var out struct {
		Stocks []map[string]any `json:"stocks"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if len(out.Stocks) != 1 || out.Stocks[0]["symbol"] != "NABIL" {
		t.Fatalf("unexpected fixture payload: %s", rec.Body.String())
	}
}

func TestBundledCandlesAndFloorsheet(t *testing.T) {
	dir := t.TempDir()
	if err := os.MkdirAll(filepath.Join(dir, "candles"), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.MkdirAll(filepath.Join(dir, "floorsheets"), 0o755); err != nil {
		t.Fatal(err)
	}
	candles := `[[1700000000,10,12,9,11,100],[1700086400,11,13,10,12,200]]`
	if err := os.WriteFile(filepath.Join(dir, "candles", "TEST.json"), []byte(candles), 0o644); err != nil {
		t.Fatal(err)
	}
	sheet := `{"totalAmount":13200,"totalQty":1100,"totalTrades":2,"trades":[{"contractId":1,"buyerBrokerId":"16","sellerBrokerId":"62","quantity":100,"rate":11,"amount":1100,"buyerBrokerName":"Buyer","sellerBrokerName":"Seller","time":"2026-12-11T10:00:00Z"}]}`
	if err := os.WriteFile(filepath.Join(dir, "floorsheets", "TEST.json"), []byte(sheet), 0o644); err != nil {
		t.Fatal(err)
	}
	s := &server{seedDir: dir}
	cs, err := s.bundledCandles("candles", "TEST")
	if err != nil || len(cs) != 2 || cs[1].Close != 12 {
		t.Fatalf("candles: %#v err=%v", cs, err)
	}
	fs, err := s.bundledFloorsheet("TEST")
	if err != nil || len(fs.Trades) != 1 || fs.Trades[0].BuyerMemberID != "16" || fs.TotalTrades != 2 {
		t.Fatalf("floorsheet: %#v err=%v", fs, err)
	}
}
