package main

import (
	"context"
	"encoding/json"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

// writeMinimalSeed builds a tiny seed directory covering every import path.
func writeMinimalSeed(t *testing.T) string {
	t.Helper()
	dir := t.TempDir()
	write := func(rel, body string) {
		t.Helper()
		p := filepath.Join(dir, rel)
		if err := os.MkdirAll(filepath.Dir(p), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(p, []byte(body), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	write("stocks.json", `[
		{"symbol":"NABIL","name":"Nabil Bank Limited","ltp":554,"change":-1.3,"changePercent":-0.23,"sector":"Commercial Banks","open":555,"high":555.9,"low":551,"previousClose":555.3,"turnover":18200000,"volume":32927,"transactions":216,"marketCap":149895771136,"floatCap":59958308122,"eps":33.89,"peRatio":16.3,"bookValue":233.9,"fiftyTwoWeekHigh":581,"fiftyTwoWeekLow":485,"oneYearYield":12.6,"listedShares":270569984,"publicShares":108227993,"promoterShares":162341991,"paidUpCapital":27056998400,"faceValue":100,"instrumentType":"EQ","fiscalYear":"082/083","lastUpdatedTime":"2026-12-11T14:59:59Z"},
		{"symbol":"ADBL","name":"Agricultural Development Bank Limited","ltp":360,"change":-4.6,"changePercent":-1.26,"sector":"Commercial Banks","open":365,"high":366,"low":358,"previousClose":364.6,"turnover":5200000,"volume":14400,"transactions":98,"marketCap":57600000000,"eps":12.1,"peRatio":29.7,"bookValue":180.5,"fiftyTwoWeekHigh":410,"fiftyTwoWeekLow":330,"oneYearYield":3.4,"listedShares":160000000,"publicShares":80000000,"promoterShares":80000000,"paidUpCapital":16000000000,"faceValue":100,"instrumentType":"EQ","fiscalYear":"082/083","lastUpdatedTime":"2026-12-11T14:59:59Z"}
	]`)
	write("homepage.json", `{
		"marketStatus":{"status":"CLOSE","time":"2026-12-11T15:00:00Z"},
		"marketSummary":[{"name":"Total Turnover Rs:","value":23400000}],
		"stockSummary":{"advanced":1,"declined":1,"unchanged":0,"positiveCircuit":0,"negativeCircuit":0},
		"indices":[{"name":"NEPSE","symbol":"NEPSE","currentValue":2591.5,"change":-9.84,"changePercent":-0.37,"sector":null}],
		"subIndices":[{"name":"Banking","symbol":"BANKING","currentValue":1607.61,"change":-8.44,"changePercent":-0.52,"sector":"Commercial Banks"}]
	}`)
	write("news.json", `[{"id":184037,"title":"Test headline","description":"Desc","imageUrl":"https://example.com/i.jpg","launchUrl":"https://example.com/n","createdDate":"2026-12-11T06:57:00Z","vendor":"artha-sansar","engagements":{"reactionCount":40,"commentCount":29,"shareCount":2}}]`)
	write("brokers.json", `[{"id":16,"code":"16","name":"Primo Securities (PVT) Ltd.","imageUrl":"","averageRating":4.5,"totalRatings":10,"thirtyDaysTurnover":123456,"latestTurnover":1000,"totalBranches":3,"averageShareTransferDays":1,"averageCashDepositDays":0}]`)
	write("nepseGraph.json", `{"points":[[1796947200,2591.5]]}`)
	write("stock_details/general_info.json", `{"NABIL":{"marketCap":149895771136,"floatCap":59958308122,"fiftyTwoWeekHighAdj":573,"average120Days":544.77,"allTimeHigh":2800,"allTimeHighDate":"2013-12-05","listingDate":"1985-11-24"}}`)
	write("stock_details/fundamentals.json", `{"NABIL":[{"fiscalYear":"083/084","quarter":"Q1","isAnnualReport":null,"isAudited":null,"values":{"eps":33.89,"net_worth":233.9,"roe":13.99}}]}`)
	// 60 rising daily candles for NABIL, 5 flat for ADBL.
	var candles strings.Builder
	candles.WriteString("[")
	for i := 0; i < 60; i++ {
		if i > 0 {
			candles.WriteString(",")
		}
		price := 500 + i
		candles.WriteString("[" + itoa(int64(1790000000+i*86400)) + "," + itoa(int64(price)) + "," + itoa(int64(price+5)) + "," + itoa(int64(price-3)) + "," + itoa(int64(price+2)) + ",1000]")
	}
	candles.WriteString("]")
	write("candles/NABIL.json", candles.String())
	write("candles/ADBL.json", `[[1790000000,360,362,358,361,500],[1790086400,361,363,359,360,600]]`)
	write("intraday/NABIL.json", `[[1796967720,550,552,549,551,10],[1796968440,551,553,550,552,20]]`)
	write("floorsheets/NABIL.json", `{"totalAmount":13200,"totalQty":1100,"totalTrades":2,"trades":[
		{"contractId":2026121103007301,"buyerBrokerId":"16","sellerBrokerId":"62","quantity":100,"rate":11,"amount":1100,"buyerBrokerName":"Primo Securities (PVT) Ltd.","sellerBrokerName":"Capital Max Securities Ltd","time":"2026-12-11T10:00:00Z"},
		{"contractId":2026121103007302,"buyerBrokerId":"62","sellerBrokerId":"16","quantity":1000,"rate":12.1,"amount":12100,"buyerBrokerName":"Capital Max Securities Ltd","sellerBrokerName":"Primo Securities (PVT) Ltd.","time":"2026-12-11T11:00:00Z"}
	]}`)
	write("technicals/NABIL.json", `{"symbol":"NABIL","averageSummary":"Buy","averages":[],"oscillators":[]}`)
	write("tools/hot.json", `{"stocks":[{"symbol":"NABIL"}]}`)
	write("tools/dividends.json", `[{"symbol":"NABIL","name":"Nabil Bank","bonus":0,"cash":12.3,"total":12.3,"fiscalYear":"082/083"}]`)
	return dir
}

func itoa(v int64) string {
	if v == 0 {
		return "0"
	}
	neg := v < 0
	if neg {
		v = -v
	}
	var b []byte
	for v > 0 {
		b = append([]byte{byte('0' + v%10)}, b...)
		v /= 10
	}
	if neg {
		return "-" + string(b)
	}
	return string(b)
}

func testServer(t *testing.T) (*server, *Store, string) {
	t.Helper()
	dir := writeMinimalSeed(t)
	seed, err := loadSeed(dir)
	if err != nil {
		t.Fatalf("loadSeed: %v", err)
	}
	store, err := openStore(filepath.Join(t.TempDir(), "test.db"))
	if err != nil {
		t.Fatalf("openStore: %v", err)
	}
	t.Cleanup(func() { store.Close() })
	if err := store.importSeedIfEmpty(dir, seed); err != nil {
		t.Fatalf("importSeedIfEmpty: %v", err)
	}
	s := &server{seed: seed, f: newFetcher("", store), seedDir: dir, db: store}
	return s, store, dir
}

func TestStoreSeedImport(t *testing.T) {
	_, store, _ := testServer(t)
	if got := store.stockCount(); got != 2 {
		t.Fatalf("stocks = %d, want 2", got)
	}
	if got := store.brokerCount(); got != 1 {
		t.Fatalf("brokers = %d, want 1", got)
	}
	if got := store.newsCount(); got != 1 {
		t.Fatalf("news = %d, want 1", got)
	}
	if got := store.tradeCount(); got != 2 {
		t.Fatalf("trades = %d, want 2", got)
	}
	st, ok := store.stockBySymbol("NABIL")
	if !ok || st.LTP != 554 {
		t.Fatalf("NABIL = %+v ok=%v", st, ok)
	}
	cs, err := store.candles("NABIL", false)
	if err != nil || len(cs) != 60 {
		t.Fatalf("candles = %d err=%v, want 60", len(cs), err)
	}
	if _, ok := store.section("NABIL", "general_info"); !ok {
		t.Fatal("general_info section missing")
	}
	if _, ok := store.fixture("hot.json"); !ok {
		t.Fatal("hot.json fixture missing")
	}
	news, err := store.newsList("artha-sansar", 10)
	if err != nil || len(news) != 1 || news[0].Engagements.ReactionCount != 40 {
		t.Fatalf("news = %+v err=%v", news, err)
	}
	// Second import is a no-op once seeded.
	seed2, _ := loadSeed("seed")
	_ = seed2
	if err := store.importSeedIfEmpty(filepath.Join(t.TempDir(), "nope"), mustSeed(t)); err != nil {
		t.Fatalf("re-import: %v", err)
	}
	if got := store.stockCount(); got != 2 {
		t.Fatalf("stocks after re-import = %d, want 2", got)
	}
}

func mustSeed(t *testing.T) *Seed {
	t.Helper()
	return &Seed{Stocks: []Stock{{Symbol: "ZZZ"}}}
}

func TestRecomputeDayFromTrades(t *testing.T) {
	s, store, _ := testServer(t)
	_ = s
	// Insert a fresh trading day for NABIL with known trades.
	rows := []storedTrade{
		{ContractID: 2026121200000001, BusinessDate: "20261212", Symbol: "NABIL", BuyerID: 16, SellerID: 62, BuyerName: "Primo", SellerName: "Capital Max", Qty: 100, Rate: 550, Amount: 55000, Time: "11:00:00"},
		{ContractID: 2026121200000002, BusinessDate: "20261212", Symbol: "NABIL", BuyerID: 58, SellerID: 16, BuyerName: "Naasa", SellerName: "Primo", Qty: 200, Rate: 560, Amount: 112000, Time: "11:00:30"},
		{ContractID: 2026121200000003, BusinessDate: "20261212", Symbol: "NABIL", BuyerID: 16, SellerID: 58, BuyerName: "Primo", SellerName: "Naasa", Qty: 50, Rate: 545, Amount: 27250, Time: "11:01:10"},
	}
	if _, err := store.insertTrades(rows); err != nil {
		t.Fatal(err)
	}
	n, err := store.recomputeDay("20261212")
	if err != nil || n != 1 {
		t.Fatalf("recomputeDay symbols=%d err=%v, want 1", n, err)
	}
	st, ok := store.stockBySymbol("NABIL")
	if !ok {
		t.Fatal("NABIL missing")
	}
	if st.LTP != 545 || st.Open != 550 || st.High != 560 || st.Low != 545 || st.Volume != 350 || st.Transactions != 3 || st.Turnover != 194250 {
		t.Fatalf("aggregates wrong: %+v", st)
	}
	// Daily candle for 2026-12-12 (NPT midnight) exists.
	cs, _ := store.candles("NABIL", false)
	found := false
	for _, c := range cs {
		if c.Close == 545 && c.Open == 550 && c.Volume == 350 {
			found = true
		}
	}
	if !found {
		t.Fatalf("daily recomputed candle missing: %+v", cs[len(cs)-3:])
	}
	// Minute candles: two distinct minutes (11:00 and 11:01).
	mc, _ := store.candles("NABIL", true)
	minutes := map[int64]bool{}
	for _, c := range mc {
		minutes[c.Time] = true
	}
	dayMinutes := 0
	for ts := range minutes {
		d := time.Unix(ts, 0).In(nepalLocation()).Format("20060102")
		if d == "20261212" {
			dayMinutes++
		}
	}
	if dayMinutes != 2 {
		t.Fatalf("minute candles for 20261212 = %d, want 2", dayMinutes)
	}
}

func TestSalterTokenAndObfuscatedID(t *testing.T) {
	p := nepseProve{AccessToken: strings.Repeat("A1b2C3d4E5f6G7h8", 8), Salt1: 100, Salt2: 259, Salt3: 300, Salt4: 400, Salt5: 500}
	out1, out2 := salterToken(p), salterToken(p)
	if out1 != out2 {
		t.Fatal("salterToken must be deterministic")
	}
	if len(out1) >= len(p.AccessToken) {
		t.Fatalf("salterToken should cut characters: %d -> %d", len(p.AccessToken), len(out1))
	}
	id1 := obfuscatedID(58, 11, p)
	id2 := obfuscatedID(58, 11, p)
	if id1 != id2 || id1 == 0 {
		t.Fatalf("obfuscatedID unstable: %d vs %d", id1, id2)
	}
	if obfuscatedID(58, 12, p) == id1 {
		t.Fatal("obfuscatedID should vary with the day")
	}
}

func TestCompareHandler(t *testing.T) {
	s, _, _ := testServer(t)
	req := httptest.NewRequest("GET", "/api/v1/compare?symbols=NABIL,ADBL", nil)
	rec := httptest.NewRecorder()
	s.handleCompare(rec, req)
	if rec.Code != 200 {
		t.Fatalf("status %d: %s", rec.Code, rec.Body.String())
	}
	var out struct {
		Count   int `json:"count"`
		Compare []struct {
			Symbol string  `json:"symbol"`
			PBV    float64 `json:"pbv"`
			Stock  struct {
				Symbol string `json:"symbol"`
			} `json:"stock"`
		} `json:"compare"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if out.Count != 2 || out.Compare[0].Symbol != "NABIL" || out.Compare[0].PBV <= 0 {
		t.Fatalf("unexpected compare payload: %s", rec.Body.String())
	}
	// >4 symbols refused, unknown symbol 404.
	req = httptest.NewRequest("GET", "/api/v1/compare?symbols=A,B,C,D,E", nil)
	rec = httptest.NewRecorder()
	s.handleCompare(rec, req)
	if rec.Code != 400 {
		t.Fatalf("5 symbols: status %d, want 400", rec.Code)
	}
	req = httptest.NewRequest("GET", "/api/v1/compare?symbols=NABIL,NOPE", nil)
	rec = httptest.NewRecorder()
	s.handleCompare(rec, req)
	if rec.Code != 404 {
		t.Fatalf("unknown symbol: status %d, want 404", rec.Code)
	}
}

func TestFloorsheetHandlerFromDB(t *testing.T) {
	s, store, _ := testServer(t)
	rows := []storedTrade{
		{ContractID: 2026121300000001, BusinessDate: "20261213", Symbol: "ADBL", BuyerID: 10, SellerID: 20, Qty: 10, Rate: 360, Amount: 3600, Time: "11:00:00"},
		{ContractID: 2026121300000002, BusinessDate: "20261213", Symbol: "ADBL", BuyerID: 20, SellerID: 10, Qty: 20, Rate: 361, Amount: 7220, Time: "11:01:00"},
		{ContractID: 2026121300000003, BusinessDate: "20261213", Symbol: "ADBL", BuyerID: 10, SellerID: 30, Qty: 30, Rate: 359, Amount: 10770, Time: "11:02:00"},
	}
	if _, err := store.insertTrades(rows); err != nil {
		t.Fatal(err)
	}
	req := httptest.NewRequest("GET", "/api/v1/floorsheet/ADBL?page=1&size=2", nil)
	req.SetPathValue("symbol", "ADBL")
	rec := httptest.NewRecorder()
	s.handleFloorsheet(rec, req)
	if rec.Code != 200 {
		t.Fatalf("status %d: %s", rec.Code, rec.Body.String())
	}
	var out struct {
		TotalTrades int `json:"totalTrades"`
		Page        int `json:"page"`
		Pages       int `json:"pages"`
		Trades      []struct {
			ContractID     int64  `json:"contractId"`
			BuyerBrokerID  string `json:"buyerBrokerId"`
			SellerMemberID string `json:"sellerMemberId"`
		} `json:"trades"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if out.TotalTrades != 3 || out.Pages != 2 || len(out.Trades) != 2 {
		t.Fatalf("pagination wrong: %+v", out)
	}
	if out.Trades[0].ContractID != 2026121300000003 { // newest first
		t.Fatalf("expected newest first, got %+v", out.Trades[0])
	}
}

func TestDividendsPageZeroNoPanic(t *testing.T) {
	s, _, _ := testServer(t)
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	req := httptest.NewRequest("GET", "/api/v1/dividends?page=0&size=10", nil).WithContext(ctx)
	rec := httptest.NewRecorder()
	s.handleDividends(rec, req) // upstream may answer or fail; fallback must not panic
	if rec.Code != 200 {
		t.Fatalf("status %d: %s (page=0 must clamp, not panic)", rec.Code, rec.Body.String())
	}
}

func TestScanStrongTrendsDerived(t *testing.T) {
	s, _, _ := testServer(t)
	req := httptest.NewRequest("GET", "/api/v1/tools/strong-trends", nil)
	req.SetPathValue("tool", "strong-trends")
	rec := httptest.NewRecorder()
	s.handleTool(rec, req)
	if rec.Code != 200 {
		t.Fatalf("status %d: %s", rec.Code, rec.Body.String())
	}
	var out struct {
		Derived bool `json:"derived"`
		Stocks  []struct {
			Symbol string         `json:"symbol"`
			Extra  map[string]any `json:"extra"`
		} `json:"stocks"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if !out.Derived {
		t.Fatalf("computed scans must be labelled derived: %s", rec.Body.String())
	}
	// NABIL rises monotonically: RSI pinned at 100, never a dip candidate.
	st := s.candleStatsFor("NABIL")
	if !st.OK || st.RSI14 != 100 {
		t.Fatalf("rising series RSI = %v (ok=%v), want 100", st.RSI14, st.OK)
	}
}

func TestPlayerChoicesFromTrades(t *testing.T) {
	s, _, _ := testServer(t)
	req := httptest.NewRequest("GET", "/api/v1/tools/player-choices", nil)
	req.SetPathValue("tool", "player-choices")
	rec := httptest.NewRecorder()
	s.handleTool(rec, req)
	if rec.Code != 200 {
		t.Fatalf("status %d: %s", rec.Code, rec.Body.String())
	}
	var out struct {
		Count  int `json:"count"`
		Stocks []struct {
			Symbol string `json:"symbol"`
		} `json:"stocks"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	// Seed import stored the two NABIL trades on 2026-12-11.
	if out.Count == 0 || out.Stocks[0].Symbol != "NABIL" {
		t.Fatalf("player choices = %s, want NABIL first", rec.Body.String())
	}
}
