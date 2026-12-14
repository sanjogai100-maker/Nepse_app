package main

import (
	"encoding/json"
	"fmt"
	"net/http/httptest"
	"testing"
)

func mustCandle(ts int64, o, h, l, c, v float64) Candle {
	return Candle{Time: ts, Open: o, High: h, Low: l, Close: c, Volume: v}
}

func findDef(name string) patternDef {
	for _, d := range patternDefs {
		if d.name == name {
			return d
		}
	}
	return patternDef{}
}

func TestPatternDetectors(t *testing.T) {
	base := int64(1790000000)
	declining := func() []Candle {
		cs := []Candle{}
		price := 600.0
		for i := 0; i < 7; i++ {
			cs = append(cs, mustCandle(base+int64(i*86400), price, price+2, price-6, price-5, 100))
			price -= 5
		}
		return cs
	}
	// Bullish engulfing after decline.
	cs := declining()
	cs = append(cs,
		mustCandle(base+7*86400, 560, 562, 555, 556, 100),
		mustCandle(base+8*86400, 554, 566, 553, 564, 100),
	)
	if !findDef("Bullish Engulfing").detect(cs) {
		t.Fatal("bullish engulfing not detected")
	}
	// Hammer after decline: long lower shadow, small upper.
	cs2 := declining()
	cs2 = append(cs2, mustCandle(base+7*86400, 560, 561, 548, 559, 100))
	if !findDef("Hammer").detect(cs2) {
		t.Fatal("hammer not detected")
	}
	// Doji.
	cs3 := []Candle{mustCandle(base, 100, 101, 99, 100.05, 50)}
	if !findDef("Doji").detect(cs3) {
		t.Fatal("doji not detected")
	}
	// Morning star.
	cs4 := []Candle{
		mustCandle(base+0*86400, 600, 602, 594, 595, 100),
		mustCandle(base+1*86400, 596, 597, 590, 592, 100),
		mustCandle(base+2*86400, 591, 592, 588, 591.5, 100),
		mustCandle(base+3*86400, 592, 600, 591, 599, 100),
	}
	if !findDef("Morning Star").detect(cs4) {
		t.Fatal("morning star not detected")
	}
	// Three white soldiers.
	cs5 := []Candle{
		mustCandle(base+0*86400, 100, 105, 99, 104, 100),
		mustCandle(base+1*86400, 104, 110, 103, 109, 100),
		mustCandle(base+2*86400, 109, 115, 108, 114, 100),
	}
	if !findDef("Three White Soldiers").detect(cs5) {
		t.Fatal("three white soldiers not detected")
	}
}

func TestTechnicalRatingComputed(t *testing.T) {
	s, _, _ := testServer(t)
	rating, ok := s.technicalRating("NABIL")
	if !ok {
		t.Fatal("NABIL rating not computed")
	}
	avgs, _ := rating["averages"].([]indicatorRow)
	if len(avgs) < 8 {
		t.Fatalf("averages = %d, want >=8 (10/20/30/50, EMA20/30/50, WMA20, HMA9)", len(avgs))
	}
	summary := rating["averageSummary"].(indSummary)
	if summary.Total != len(avgs) || summary.Buy+summary.Sell+summary.Neutral != summary.Total {
		t.Fatalf("summary mismatch: %+v vs %d rows", summary, len(avgs))
	}
	// Minimal seed NABIL candles rise monotonically → RSI pinned at 100 →
	// overbought → STRONG SELL (conventional oscillator semantics).
	osc, _ := rating["oscillators"].([]indicatorRow)
	found := false
	for _, o := range osc {
		if o.Name == "RSI (14)" {
			found = true
			if o.Value != 100 || o.Action != "STRONG SELL" {
				t.Fatalf("RSI row = %+v, want 100 STRONG SELL (overbought) on a monotonic rise", o)
			}
		}
	}
	if !found {
		t.Fatal("RSI oscillator missing")
	}
	// Unknown symbol with no candles → not computed.
	if _, ok := s.technicalRating("NOSUCH"); ok {
		t.Fatal("NOSUCH unexpectedly computed")
	}
}

func TestComputedBreakoutDetection(t *testing.T) {
	s, store, _ := testServer(t)
	// Seed NABIL has 60 rising candles starting 1790000000 step 86400, vol 1000,
	// closes 502..561. Append 20 flat candles at 560 (vol 1000), then a spike
	// close at 600 on 10x volume.
	lastTs := int64(1790000000 + 59*86400)
	var extra []Candle
	for i := 1; i <= 20; i++ {
		extra = append(extra, mustCandle(lastTs+int64(i)*86400, 560, 562, 558, 560, 1000))
	}
	extra = append(extra, mustCandle(lastTs+21*86400, 560, 605, 559, 600, 10000))
	if err := store.insertCandles(extra, "NABIL", false); err != nil {
		t.Fatal(err)
	}
	breakouts, _, _, ok := s.computedBreakouts()
	if !ok {
		t.Fatal("computedBreakouts not ok")
	}
	found := false
	for _, b := range breakouts {
		if b.Symbol == "NABIL" {
			found = true
			if b.Type != "BREAKOUT" || b.BreakoutClose != 600 || b.VolumeSurgePct <= 0 {
				t.Fatalf("unexpected NABIL breakout row: %+v", b)
			}
		}
	}
	if !found {
		t.Fatalf("NABIL breakout not found in %d breakouts", len(breakouts))
	}
}

func TestComputedScreenerFields(t *testing.T) {
	s, _, _ := testServer(t)
	rows, _, ok := s.computedScreener()
	if !ok {
		t.Fatal("screener not computed")
	}
	var nabil *screenerRow
	for i := range rows {
		if rows[i].Symbol == "NABIL" {
			nabil = &rows[i]
		}
	}
	if nabil == nil {
		t.Fatal("NABIL missing from screener (60 candles expected >= 60 threshold)")
	}
	if nabil.RSI14 != 100 {
		t.Fatalf("NABIL rsi14 = %v, want 100 on monotonic rise", nabil.RSI14)
	}
	if nabil.Ret1m <= 0 {
		t.Fatalf("ret1m = %v, want positive on a rising series", nabil.Ret1m)
	}
}

func TestBacktestHandlerSynthetic(t *testing.T) {
	s, store, _ := testServer(t)
	// V-shaped series: 40 down, 40 up.
	var cs []Candle
	price := 600.0
	for i := 0; i < 80; i++ {
		if i < 40 {
			price -= 5
		} else {
			price += 6
		}
		cs = append(cs, mustCandle(int64(1790000000+i*86400), price, price+2, price-2, price, 1000))
	}
	if err := store.insertCandles(cs, "TESTBT", false); err != nil {
		t.Fatal(err)
	}
	req := httptest.NewRequest("GET", "/api/v1/backtest?symbol=TESTBT&strategy=sma_cross&fast=5&slow=20&capital=100000", nil)
	rec := httptest.NewRecorder()
	s.handleBacktest(rec, req)
	if rec.Code != 200 {
		t.Fatalf("status %d: %s", rec.Code, rec.Body.String())
	}
	var out struct {
		FinalValue float64 `json:"finalValue"`
		Trades     []struct {
			Side string `json:"side"`
		} `json:"trades"`
		EquityCurve []map[string]any `json:"equityCurve"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if fmt.Sprintf("%v", out.FinalValue) == "0" || len(out.EquityCurve) == 0 {
		t.Fatalf("empty backtest: %s", rec.Body.String())
	}
	buys := 0
	for _, tr := range out.Trades {
		if tr.Side == "BUY" {
			buys++
		}
	}
	if buys == 0 {
		t.Fatalf("expected at least one BUY on the upturn leg: %s", rec.Body.String())
	}
}

func TestIndustryAverageEndpoint(t *testing.T) {
	s, _, _ := testServer(t)
	req := httptest.NewRequest("GET", "/api/v1/fundamentals/industry-average?symbol=NABIL&fiscalYear=083/084&quarter=Q1", nil)
	rec := httptest.NewRecorder()
	s.handleIndustryAverage(rec, req)
	if rec.Code != 200 {
		t.Fatalf("status %d: %s", rec.Code, rec.Body.String())
	}
	var out struct {
		TotalStocks int `json:"totalStocksInIndustry"`
		Metrics     map[string]struct {
			IndustryAverageValue float64 `json:"industryAverageValue"`
			Count                int     `json:"count"`
		} `json:"metrics"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &out); err != nil {
		t.Fatal(err)
	}
	if out.TotalStocks != 2 {
		t.Fatalf("totalStocksInIndustry = %d, want 2 (both seed stocks are Commercial Banks)", out.TotalStocks)
	}
	if m, ok := out.Metrics["eps"]; !ok || m.Count != 1 || m.IndustryAverageValue != 33.89 {
		t.Fatalf("eps industry metric = %+v ok=%v, want avg 33.89 count 1", m, ok)
	}
}

func TestComputedEnginesSmoke(t *testing.T) {
	s, store, _ := testServer(t)
	hot, _, ok := s.computedHot()
	if !ok || len(hot) == 0 || hot[0].Symbol != "NABIL" {
		t.Fatalf("hot = %+v ok=%v, want NABIL first by volume", hot, ok)
	}
	if hot[0].VolumePercent <= 0 {
		t.Fatalf("hot volumePercent = %v, want > 0", hot[0].VolumePercent)
	}
	trend, _, ok := s.computedTrendSignals()
	if !ok || len(trend) == 0 {
		t.Fatalf("trend ok=%v rows=%d", ok, len(trend))
	}
	var nabil *trendSignalRow
	for i := range trend {
		if trend[i].Symbol == "NABIL" {
			nabil = &trend[i]
		}
	}
	if nabil == nil {
		t.Fatal("NABIL missing from trend signals")
	}
	found := false
	for _, p := range nabil.Positive {
		if p == "Close is above SMA20" {
			found = true
		}
	}
	if !found {
		t.Fatalf("NABIL trend positives = %v, want 'Close is above SMA20' on a rising series", nabil.Positive)
	}
	cs, _ := store.candles("NABIL", false)
	spike := cs[len(cs)-1]
	spike.Volume = 500000
	spike.Time = cs[len(cs)-1].Time + 86400
	if err := store.insertCandles([]Candle{spike}, "NABIL", false); err != nil {
		t.Fatal(err)
	}
	shockers, _, _, ok := s.computedVolumeShockers()
	if !ok {
		t.Fatal("shockers not computed")
	}
	foundSpike := false
	for _, r := range shockers {
		if r.Symbol == "NABIL" {
			foundSpike = true
			if r.VolDiffPercent < 4000 {
				t.Fatalf("NABIL volDiff = %v%%, want huge after 50x spike", r.VolDiffPercent)
			}
		}
	}
	if !foundSpike {
		t.Fatal("spiked NABIL missing from volume shockers")
	}
	groups, _, _, ok := s.computedFreshSignals()
	if !ok || len(groups) == 0 {
		t.Fatalf("fresh groups ok=%v", ok)
	}
	keys := map[string]bool{}
	for _, g := range groups {
		keys[g.Key] = true
	}
	if !keys["macd_buy"] && !keys["sma_20_bullish"] {
		t.Fatalf("expected macd_buy or sma_20_bullish group on rising seed, got %v", keys)
	}
	if _, _, ok2 := s.computedConsolidating(); !ok2 {
		t.Fatal("consolidating not computed on minimal seed")
	}
	unusual, _, ok := s.computedUnusualTrades()
	if !ok {
		t.Fatal("unusual trades not computed")
	}
	foundJump := false
	for _, u := range unusual {
		if u.Symbol == "NABIL" && u.PriceFrom == 11 && u.PriceTo == 12.1 {
			foundJump = true
		}
	}
	if !foundJump {
		t.Fatalf("expected 11->12.1 jump flagged unusual, got %+v", unusual)
	}
	if _, ok := s.computedBulkTrades(); ok {
		t.Fatal("bulk trades unexpectedly found below qty threshold")
	}
	_, _ = s.computedContribution()
}
