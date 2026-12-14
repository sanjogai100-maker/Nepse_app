package main

// Computed consolidating bases, fresh/trend/divergence signals, hot stocks,
// volume shockers, unusual/bulk trades and index contribution — all from
// stored candles/stocks/trades, matching the payloads the app parses.
// Definitions are documented in docs/calculations.md.

import (
	"encoding/json"
	"math"
	"net/http"
	"sort"
	"strconv"
	"time"
)

// ---------- consolidating ----------

type consolidatingRow struct {
	Symbol           string  `json:"symbol"`
	Name             string  `json:"name"`
	IconURL          string  `json:"iconUrl"`
	Sector           string  `json:"sector"`
	LTP              float64 `json:"ltp"`
	Change           float64 `json:"change"`
	ChangePercent    float64 `json:"changePercent"`
	Score            float64 `json:"score"`
	Type             string  `json:"type"`
	Readiness        string  `json:"readiness"`
	BaseDepthPct     float64 `json:"baseDepthPct"`
	BaseLengthBars   int     `json:"baseLengthBars"`
	PivotPoint       float64 `json:"pivotPoint"`
	PivotFloor       float64 `json:"pivotFloor"`
	DistFromPivotPct float64 `json:"distFromPivotPct"`
	TrendBias        string  `json:"trendBias"`
	VolumeTrend      string  `json:"volumeTrend"`
	Stage            int     `json:"stage"`
}

func linSlope(values []float64) float64 {
	n := float64(len(values))
	if n < 2 {
		return 0
	}
	mx := (n - 1) / 2
	my := 0.0
	for _, v := range values {
		my += v
	}
	my /= n
	num, den := 0.0, 0.0
	for i, v := range values {
		dx := float64(i) - mx
		num += dx * (v - my)
		den += dx * dx
	}
	if den == 0 {
		return 0
	}
	return num / den
}

func (s *server) computedConsolidating() ([]consolidatingRow, string, bool) {
	if s.db == nil {
		return nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, "", false
	}
	rows := []consolidatingRow{}
	date := ""
	total := 0
	for _, st := range stocks {
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil || len(cs) < 60 {
			continue
		}
		sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
		date = timeUnixDate(cs[len(cs)-1].Time)
		total++
		closes := closesOf(cs)
		// Choose the deepest lookback window (up to 150 bars) whose depth
		// stays within a tradable base (<= 30%).
		bestLen := 0
		var bestPivot, bestFloor, bestDepth float64
		for _, w := range []int{150, 120, 90, 60, 40} {
			if len(cs) < w {
				continue
			}
			window := cs[len(cs)-w:]
			hi, lo := window[0].High, window[0].Low
			for _, c := range window {
				hi = math.Max(hi, c.High)
				lo = math.Min(lo, c.Low)
			}
			if lo <= 0 {
				continue
			}
			depth := (hi - lo) / hi * 100
			if depth <= 30 {
				bestLen, bestPivot, bestFloor, bestDepth = w, hi, lo, depth
				break
			}
		}
		if bestLen == 0 {
			continue
		}
		price := st.LTP
		if price <= 0 {
			price = closes[len(closes)-1]
		}
		dist := 0.0
		if price > 0 {
			dist = (bestPivot - price) / price * 100
		}
		score := 100 - bestDepth*1.0 - math.Abs(dist)*0.83
		if score < 0 {
			score = 0
		}
		if score > 100 {
			score = 100
		}
		windowCloses := closes[len(closes)-bestLen:]
		slopePerBar := linSlope(windowCloses)
		avgPrice := 0.0
		for _, v := range windowCloses {
			avgPrice += v
		}
		avgPrice /= float64(len(windowCloses))
		slopePct := 0.0
		if avgPrice > 0 {
			slopePct = slopePerBar / avgPrice * 100
		}
		typ := "vcp"
		switch {
		case slopePct < -0.05:
			typ = "falling_wedge"
		case slopePct > 0.05:
			typ = "rising_wedge"
		}
		readiness := "forming"
		if dist >= 0 && dist < 3 {
			readiness = "coiling"
		}
		stage := 1
		switch {
		case bestLen >= 120:
			stage = 4
		case bestLen >= 90:
			stage = 3
		case bestLen >= 60:
			stage = 2
		}
		trendBias := "neutral"
		if len(closes) >= 50 {
			s20 := lastOf(smaSeries(closes, 20))
			s50 := lastOf(smaSeries(closes, 50))
			switch {
			case s20 > s50 && price > s50:
				trendBias = "bullish"
			case s20 < s50 && price < s50:
				trendBias = "bearish"
			}
		}
		volTrend := "unknown"
		if len(cs) >= 30 {
			recent := cs[len(cs)-10:]
			prior := cs[len(cs)-30 : len(cs)-10]
			avg := func(list []Candle) float64 {
				s := 0.0
				for _, c := range list {
					s += float64(c.Volume)
				}
				return s / float64(len(list))
			}
			ratio := 0.0
			if avg(prior) > 0 {
				ratio = avg(recent) / avg(prior)
			}
			switch {
			case ratio < 0.8:
				volTrend = "drying_up"
			case ratio > 1.2:
				volTrend = "expanding"
			default:
				volTrend = "stable"
			}
		}
		rows = append(rows, consolidatingRow{
			Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL, Sector: st.Sector,
			LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
			Score: round2(score), Type: typ, Readiness: readiness,
			BaseDepthPct: round2(bestDepth), BaseLengthBars: bestLen,
			PivotPoint: round2(bestPivot), PivotFloor: round2(bestFloor),
			DistFromPivotPct: round2(dist), TrendBias: trendBias,
			VolumeTrend: volTrend, Stage: stage,
		})
	}
	if len(rows) == 0 {
		return nil, "", false
	}
	sort.Slice(rows, func(i, j int) bool { return rows[i].Score > rows[j].Score })
	if len(rows) > 150 {
		rows = rows[:150]
	}
	return rows, date, true
}

// ---------- fresh signals ----------

type freshStock struct {
	Symbol        string  `json:"symbol"`
	Name          string  `json:"name"`
	IconURL       string  `json:"iconUrl"`
	LTP           float64 `json:"ltp"`
	Change        float64 `json:"change"`
	ChangePercent float64 `json:"changePercent"`
	Sector        string  `json:"sector"`
}

type freshGroup struct {
	Key    string       `json:"key"`
	Name   string       `json:"name"`
	Type   string       `json:"type"`
	Stocks []freshStock `json:"stocks"`
}

var freshGroupDefs = []struct {
	key, name, typ string
}{
	{"macd_buy", "MACD Buy", "bullish"},
	{"macd_sell", "MACD Sell", "bearish"},
	{"zlmacd_buy", "Zero Lag MACD Buy", "bullish"},
	{"zlmacd_sell", "Zero Lag MACD Sell", "bearish"},
	{"rsi_above_70", "RSI Above 70", "bearish"},
	{"rsi_below_30", "RSI Below 30", "bullish"},
	{"close_above_upper_bb", "Close Above Upper BB", "bearish"},
	{"close_below_lower_bb", "Close Below Lower BB", "bullish"},
	{"super_trend_buy", "Super Trend Buy", "bullish"},
	{"super_trend_sell", "Super Trend Sell", "bearish"},
	{"bb_squeeze", "Bollinger Band Squeeze", "neutral"},
	{"sma_5_20_golden_cross", "SMA 5 20 Golden Cross", "bullish"},
	{"sma_5_20_death_cross", "SMA 5 20 Death Cross", "bearish"},
	{"sma_20_bullish", "SMA 20 Bullish", "bullish"},
	{"sma_20_bearish", "SMA 20 Bearish", "bearish"},
	{"sma_50_bullish", "SMA 50 Bullish", "bullish"},
	{"sma_50_bearish", "SMA 50 Bearish", "bearish"},
}

func (s *server) computedFreshSignals() ([]freshGroup, map[string]any, string, bool) {
	if s.db == nil {
		return nil, nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, nil, "", false
	}
	byKey := map[string][]freshStock{}
	date := ""
	type sigHit struct {
		key, name, typ string
	}
	hitsBySymbol := map[string][]sigHit{}
	for _, st := range stocks {
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil || len(cs) < 60 {
			continue
		}
		sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
		date = timeUnixDate(cs[len(cs)-1].Time)
		closes := closesOf(cs)
		price := closes[len(closes)-1]
		fs := freshStock{Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL, LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent, Sector: st.Sector}
		add := func(key string) {
			byKey[key] = append(byKey[key], fs)
			for _, d := range freshGroupDefs {
				if d.key == key {
					hitsBySymbol[st.Symbol] = append(hitsBySymbol[st.Symbol], sigHit{key, d.name, d.typ})
				}
			}
		}
		// MACD cross within last 3 bars.
		ema12 := emaSeries(closes, 12)
		ema26 := emaSeries(closes, 26)
		macdLine := make([]float64, len(closes))
		for i := range closes {
			macdLine[i] = ema12[i] - ema26[i]
		}
		signalLine := emaSeries(macdLine, 9)
		switch crossState(macdLine, signalLine, 1) {
		case "bullish":
			add("macd_buy")
		case "bearish":
			add("macd_sell")
		}
		// Zero-lag MACD: zl = 2*macd - ema(macd,9); cross of its own signal.
		zl := make([]float64, len(closes))
		zlSigBase := emaSeries(macdLine, 9)
		for i := range closes {
			zl[i] = 2*macdLine[i] - zlSigBase[i]
		}
		zlSignal := emaSeries(zl, 9)
		switch crossState(zl, zlSignal, 1) {
		case "bullish":
			add("zlmacd_buy")
		case "bearish":
			add("zlmacd_sell")
		}
		rsi := lastOf(rsiSeries(closes, 14))
		if rsi > 70 {
			add("rsi_above_70")
		}
		if rsi < 30 {
			add("rsi_below_30")
		}
		// Bollinger (20,2)
		if len(closes) >= 125 {
			sma20 := lastOf(smaSeries(closes, 20))
			var variance float64
			for _, c := range closes[len(closes)-20:] {
				variance += (c - sma20) * (c - sma20)
			}
			sd := math.Sqrt(variance / 20)
			upper, lower := sma20+2*sd, sma20-2*sd
			if price > upper {
				add("close_above_upper_bb")
			}
			if price < lower {
				add("close_below_lower_bb")
			}
			// Squeeze: current bandwidth in the lowest quintile of last 120.
			bandwidths := make([]float64, 0, 120)
			smaAll := smaSeries(closes, 20)
			for i := 119; i < len(closes); i++ {
				var v float64
				for _, c := range closes[i-19 : i+1] {
					v += (c - smaAll[i]) * (c - smaAll[i])
				}
				s := math.Sqrt(v / 20)
				if smaAll[i] > 0 {
					bandwidths = append(bandwidths, 4*s/smaAll[i]*100)
				}
			}
			if len(bandwidths) >= 60 {
				sorted := append([]float64{}, bandwidths...)
				sort.Float64s(sorted)
				q20 := sorted[int(float64(len(sorted))*0.2)]
				cur := bandwidths[len(bandwidths)-1]
				if cur <= q20 {
					add("bb_squeeze")
				}
			}
		}
		// Supertrend flips within last 3 bars.
		if len(cs) >= 30 {
			prevDir := supertrendDir(cs[:len(cs)-1], 10, 3)
			curDir := supertrendDir(cs, 10, 3)
			// flip detection needs the direction 3 bars ago vs now
			if prevDir == "down" && curDir == "up" {
				add("super_trend_buy")
			} else if prevDir == "up" && curDir == "down" {
				add("super_trend_sell")
			}
		}
		// SMA crosses.
		sma5 := smaSeries(closes, 5)
		sma20s := smaSeries(closes, 20)
		switch crossState(sma5, sma20s, 1) {
		case "bullish":
			add("sma_5_20_golden_cross")
		case "bearish":
			add("sma_5_20_death_cross")
		}
		crossUp := func(series []float64, lookback int) bool {
			n := len(series)
			for back := 0; back < lookback && n-1-back >= 1; back++ {
				i := n - 1 - back
				if closes[i-1] <= series[i-1] && closes[i] > series[i] {
					return true
				}
			}
			return false
		}
		crossDown := func(series []float64, lookback int) bool {
			n := len(series)
			for back := 0; back < lookback && n-1-back >= 1; back++ {
				i := n - 1 - back
				if closes[i-1] >= series[i-1] && closes[i] < series[i] {
					return true
				}
			}
			return false
		}
		if crossUp(sma20s, 1) {
			add("sma_20_bullish")
		}
		if crossDown(sma20s, 1) {
			add("sma_20_bearish")
		}
		if len(closes) >= 50 {
			sma50s := smaSeries(closes, 50)
			if crossUp(sma50s, 1) {
				add("sma_50_bullish")
			}
			if crossDown(sma50s, 1) {
				add("sma_50_bearish")
			}
		}
	}
	if len(byKey) == 0 {
		return nil, nil, "", false
	}
	groups := make([]freshGroup, 0, len(freshGroupDefs))
	signalCounts := make([]map[string]any, 0, len(freshGroupDefs))
	bull, bear := 0, 0
	sectorHits := map[string]int{}
	stockBySymbol := map[string]Stock{}
	for _, st := range stocks {
		stockBySymbol[st.Symbol] = st
	}
	for _, def := range freshGroupDefs {
		list := byKey[def.key]
		if list == nil {
			list = []freshStock{}
		}
		groups = append(groups, freshGroup{Key: def.key, Name: def.name, Type: def.typ, Stocks: list})
		signalCounts = append(signalCounts, map[string]any{"key": def.key, "name": def.name, "type": def.typ, "count": len(list)})
		switch def.typ {
		case "bullish":
			bull += len(list)
		case "bearish":
			bear += len(list)
		}
		for _, fs := range list {
			sectorHits[fs.Sector]++
		}
	}
	type sectorCount struct {
		Sector string `json:"sector"`
		Count  int    `json:"count"`
	}
	var topSectors []sectorCount
	for sec, c := range sectorHits {
		topSectors = append(topSectors, sectorCount{sec, c})
	}
	sort.Slice(topSectors, func(i, j int) bool { return topSectors[i].Count > topSectors[j].Count })
	if len(topSectors) > 5 {
		topSectors = topSectors[:5]
	}
	type multi struct {
		Symbol      string              `json:"symbol"`
		Name        string              `json:"name"`
		SignalCount int                 `json:"signalCount"`
		Signals     []map[string]string `json:"signals"`
	}
	var multis []multi
	for sym, hits := range hitsBySymbol {
		if len(hits) < 3 {
			continue
		}
		sigs := make([]map[string]string, 0, len(hits))
		for _, h := range hits {
			sigs = append(sigs, map[string]string{"key": h.key, "name": h.name, "type": h.typ})
		}
		multis = append(multis, multi{Symbol: sym, Name: stockBySymbol[sym].Name, SignalCount: len(hits), Signals: sigs})
	}
	sort.Slice(multis, func(i, j int) bool { return multis[i].SignalCount > multis[j].SignalCount })
	if len(multis) > 10 {
		multis = multis[:10]
	}
	total := bull + bear
	bias := "neutral"
	bullPct, bearPct := 0.0, 0.0
	if total > 0 {
		bullPct = float64(bull) / float64(total) * 100
		bearPct = float64(bear) / float64(total) * 100
		if bullPct-bearPct > 5 {
			bias = "bullish"
		} else if bearPct-bullPct > 5 {
			bias = "bearish"
		}
	}
	summary := map[string]any{
		"signalCounts":      signalCounts,
		"sentiment":         map[string]any{"bullishOccurrences": bull, "bearishOccurrences": bear, "bullishPercent": round2(bullPct), "bearishPercent": round2(bearPct), "bias": bias},
		"topSectors":        topSectors,
		"multiSignalStocks": multis,
	}
	return groups, summary, date, true
}

// ---------- trend signals ----------

type trendSignalRow struct {
	Symbol        string   `json:"symbol"`
	Name          string   `json:"name"`
	IconURL       string   `json:"iconUrl"`
	LTP           float64  `json:"ltp"`
	Change        float64  `json:"change"`
	ChangePercent float64  `json:"changePercent"`
	Positive      []string `json:"positive"`
	Negative      []string `json:"negative"`
}

func (s *server) computedTrendSignals() ([]trendSignalRow, string, bool) {
	if s.db == nil {
		return nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, "", false
	}
	rows := []trendSignalRow{}
	date := ""
	for _, st := range stocks {
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil || len(cs) < 60 {
			continue
		}
		sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
		date = timeUnixDate(cs[len(cs)-1].Time)
		closes := closesOf(cs)
		price := closes[len(closes)-1]
		sma5 := lastOf(smaSeries(closes, 5))
		sma20 := lastOf(smaSeries(closes, 20))
		sma50 := lastOf(smaSeries(closes, 50))
		ema9 := lastOf(emaSeries(closes, 9))
		ema21 := lastOf(emaSeries(closes, 21))
		ema55 := lastOf(emaSeries(closes, 55))
		_, plusDI, minusDI := adxSeries(cs, 14)
		pos := []string{}
		neg := []string{}
		// Exact phrasing from the original's signal templates.
		if sma50 > ema9 {
			pos = append(pos, "SMA50 is above EMA9")
		} else {
			neg = append(neg, "SMA50 is below EMA9")
		}
		if lastOf(plusDI) > lastOf(minusDI) {
			pos = append(pos, "Di+ is above Di-")
		} else {
			neg = append(neg, "Di+ is below Di-")
		}
		if price > sma5 {
			pos = append(pos, "Close is above SMA5")
		} else {
			neg = append(neg, "Close is below SMA5")
		}
		if sma20 > sma50 {
			pos = append(pos, "SMA20 is above SMA50")
		} else {
			neg = append(neg, "SMA20 is below SMA50")
		}
		if price > sma50 {
			pos = append(pos, "close is above SMA50")
		} else {
			neg = append(neg, "Close is below SMA50")
		}
		if ema21 > ema55 {
			pos = append(pos, "EMA21 is above EMA55")
		} else {
			neg = append(neg, "EMA21 is below EMA55")
		}
		if price > ema55 {
			pos = append(pos, "Close is above EMA55")
		} else {
			neg = append(neg, "Close is below EMA55")
		}
		if ema9 > ema21 {
			pos = append(pos, "EMA9 is above EMA21")
		} else {
			neg = append(neg, "EMA9 is below EMA21")
		}
		if price > ema9 {
			pos = append(pos, "Close is above EMA9")
		} else {
			neg = append(neg, "Close is below EMA9")
		}
		if price > ema21 {
			pos = append(pos, "Close is above EMA21")
		} else {
			neg = append(neg, "Close is below EMA21")
		}
		if sma5 > sma20 {
			pos = append(pos, "SMA5 is above SMA20")
		} else {
			neg = append(neg, "SMA5 is below SMA20")
		}
		if price > sma20 {
			pos = append(pos, "Close is above SMA20")
		} else {
			neg = append(neg, "Close is below SMA20")
		}
		rows = append(rows, trendSignalRow{
			Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL,
			LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
			Positive: pos, Negative: neg,
		})
	}
	if len(rows) == 0 {
		return nil, "", false
	}
	return rows, date, true
}

// ---------- RSI divergence ----------

type divergenceRow struct {
	Symbol         string  `json:"symbol"`
	Name           string  `json:"name"`
	IconURL        string  `json:"iconUrl"`
	LTP            float64 `json:"ltp"`
	Change         float64 `json:"change"`
	ChangePercent  float64 `json:"changePercent"`
	Sector         string  `json:"sector"`
	Type           string  `json:"type"`
	SignalDate     string  `json:"signalDate"`
	BarsAgo        int     `json:"barsAgo"`
	PriceChangePct float64 `json:"priceChangePct"`
	RSINow         float64 `json:"rsiNow"`
	RSIAtSignal    float64 `json:"rsiAtSignal"`
	RSIDelta       float64 `json:"rsiDelta"`
}

func swingPoints(cs []Candle, window int) (highIdx, lowIdx []int) {
	for i := window; i < len(cs)-window; i++ {
		isHigh, isLow := true, true
		for j := i - window; j <= i+window; j++ {
			if cs[j].High > cs[i].High {
				isHigh = false
			}
			if cs[j].Low < cs[i].Low {
				isLow = false
			}
		}
		if isHigh {
			highIdx = append(highIdx, i)
		}
		if isLow {
			lowIdx = append(lowIdx, i)
		}
	}
	return highIdx, lowIdx
}

func (s *server) computedDivergence() ([]divergenceRow, string, bool) {
	if s.db == nil {
		return nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, "", false
	}
	rows := []divergenceRow{}
	date := ""
	for _, st := range stocks {
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil || len(cs) < 60 {
			continue
		}
		sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
		date = timeUnixDate(cs[len(cs)-1].Time)
		closes := closesOf(cs)
		rsi := rsiSeries(closes, 14)
		highIdx, lowIdx := swingPoints(cs, 5)
		lastIdx := len(cs) - 1
		// Bearish: last two swing highs — price higher, RSI lower.
		if len(highIdx) >= 2 {
			h1, h2 := highIdx[len(highIdx)-2], highIdx[len(highIdx)-1]
			if h2 > h1 && h1 >= max(0, lastIdx-60) && lastIdx-h2 <= 33 {
				if cs[h2].High > cs[h1].High && rsi[h2] < rsi[h1]-2 {
					rows = append(rows, divergenceRow{
						Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL,
						LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent, Sector: st.Sector,
						Type: "bearish", SignalDate: timeUnixDate(cs[h2].Time), BarsAgo: lastIdx - h2,
						PriceChangePct: round2((cs[h2].High - cs[h1].High) / cs[h1].High * 100),
						RSINow:         round2(rsi[h2]), RSIAtSignal: round2(rsi[h1]), RSIDelta: round2(rsi[h2] - rsi[h1]),
					})
					continue
				}
			}
		}
		// Bullish: last two swing lows — price lower, RSI higher.
		if len(lowIdx) >= 2 {
			l1, l2 := lowIdx[len(lowIdx)-2], lowIdx[len(lowIdx)-1]
			if l2 > l1 && l1 >= max(0, lastIdx-60) && lastIdx-l2 <= 33 {
				if cs[l2].Low < cs[l1].Low && rsi[l2] > rsi[l1]+2 {
					rows = append(rows, divergenceRow{
						Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL,
						LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent, Sector: st.Sector,
						Type: "bullish", SignalDate: timeUnixDate(cs[l2].Time), BarsAgo: lastIdx - l2,
						PriceChangePct: round2((cs[l2].Low - cs[l1].Low) / cs[l1].Low * 100),
						RSINow:         round2(rsi[l2]), RSIAtSignal: round2(rsi[l1]), RSIDelta: round2(rsi[l2] - rsi[l1]),
					})
				}
			}
		}
	}
	if len(rows) == 0 {
		return nil, "", false
	}
	sort.Slice(rows, func(i, j int) bool { return rows[i].BarsAgo < rows[j].BarsAgo })
	return rows, date, true
}

// ---------- hot stocks / volume shockers ----------

type hotRow struct {
	Symbol        string  `json:"symbol"`
	Name          string  `json:"name"`
	IconURL       string  `json:"iconUrl"`
	LTP           float64 `json:"ltp"`
	Change        float64 `json:"change"`
	ChangePercent float64 `json:"changePercent"`
	Volume        int64   `json:"volume"`
	Turnover      float64 `json:"turnover"`
	VolumePercent float64 `json:"volumePercent"`
	Sector        string  `json:"sector"`
}

func (s *server) computedHot() ([]hotRow, string, bool) {
	if s.db == nil {
		return nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, "", false
	}
	totalVol := 0.0
	for _, st := range stocks {
		totalVol += float64(st.Volume)
	}
	if totalVol <= 0 {
		return nil, "", false
	}
	sorted := append([]Stock{}, stocks...)
	sort.Slice(sorted, func(i, j int) bool { return sorted[i].Volume > sorted[j].Volume })
	rows := []hotRow{}
	for i, st := range sorted {
		if i >= 20 {
			break
		}
		rows = append(rows, hotRow{
			Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL,
			LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
			Volume: st.Volume, Turnover: st.Turnover,
			VolumePercent: round2(float64(st.Volume) / totalVol * 100),
			Sector:        st.Sector,
		})
	}
	date := ""
	if s.db != nil {
		if v, ok := s.db.metaGet("market_status"); ok {
			var status map[string]any
			if json.Unmarshal([]byte(v), &status) == nil {
				if t, ok := status["time"].(string); ok {
					date = t[:min(10, len(t))]
				}
			}
		}
	}
	return rows, date, true
}

type shockerRow struct {
	Symbol          string  `json:"symbol"`
	Name            string  `json:"name"`
	IconURL         string  `json:"iconUrl"`
	Sector          string  `json:"sector"`
	LTP             float64 `json:"ltp"`
	Change          float64 `json:"change"`
	ChangePercent   float64 `json:"changePercent"`
	Volume          int64   `json:"volume"`
	AverageVolume   int64   `json:"averageVolume"`
	VolDiffPercent  float64 `json:"volDiffPercent"`
	Signal          string  `json:"signal"`
	ConsecutiveDays int     `json:"consecutiveDays"`
}

func (s *server) computedVolumeShockers() ([]shockerRow, map[string]any, string, bool) {
	if s.db == nil {
		return nil, nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, nil, "", false
	}
	rows := []shockerRow{}
	date := ""
	counts := map[string]int{}
	for _, st := range stocks {
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil || len(cs) < 25 {
			continue
		}
		sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
		date = timeUnixDate(cs[len(cs)-1].Time)
		last := cs[len(cs)-1]
		prior := cs[len(cs)-21 : len(cs)-1]
		avg := 0.0
		for _, c := range prior {
			avg += float64(c.Volume)
		}
		avg /= float64(len(prior))
		if avg <= 0 {
			continue
		}
		diff := (float64(last.Volume)/avg - 1) * 100
		if diff < 100 {
			continue
		}
		signal := "Distribution"
		if st.Change > 0 {
			signal = "Accumulation"
		}
		if diff >= 300 {
			signal = "Climax"
		}
		cons := 0
		for i := len(cs) - 2; i >= max(0, len(cs)-21); i-- {
			if float64(cs[i].Volume) >= 1.5*avg {
				cons++
			} else {
				break
			}
		}
		counts[signal]++
		rows = append(rows, shockerRow{
			Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL, Sector: st.Sector,
			LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
			Volume: int64(last.Volume), AverageVolume: int64(math.Round(avg)),
			VolDiffPercent: round2(diff), Signal: signal, ConsecutiveDays: cons,
		})
	}
	if len(rows) == 0 {
		return nil, nil, "", false
	}
	sort.Slice(rows, func(i, j int) bool { return rows[i].VolDiffPercent > rows[j].VolDiffPercent })
	if len(rows) > 100 {
		rows = rows[:100]
	}
	summary := map[string]any{
		"accumulation": counts["Accumulation"],
		"climax":       counts["Climax"],
		"distribution": counts["Distribution"],
		"total":        len(rows),
	}
	return rows, summary, date, true
}

// ---------- unusual / bulk trades (from stored trades) ----------

type unusualRow struct {
	Symbol           string  `json:"symbol"`
	IconURL          string  `json:"iconUrl"`
	LTP              float64 `json:"ltp"`
	Change           float64 `json:"change"`
	ChangePercent    float64 `json:"changePercent"`
	BuyerBrokerID    string  `json:"buyerBrokerId"`
	BuyerBrokerName  string  `json:"buyerBrokerName"`
	SellerBrokerID   string  `json:"sellerBrokerId"`
	SellerBrokerName string  `json:"sellerBrokerName"`
	PriceFrom        float64 `json:"priceFrom"`
	PriceTo          float64 `json:"priceTo"`
	Volume           int64   `json:"volume"`
	Turnover         float64 `json:"turnover"`
	Time             string  `json:"time"`
}

func (s *server) computedUnusualTrades() ([]unusualRow, string, bool) {
	if s.db == nil {
		return nil, "", false
	}
	date := s.db.latestTradeDate()
	trades, err := s.db.tradesForDate(date)
	if err != nil || len(trades) == 0 {
		return nil, "", false
	}
	stocksBySymbol := map[string]Stock{}
	if all, err := s.db.allStocks(); err == nil {
		for _, st := range all {
			stocksBySymbol[st.Symbol] = st
		}
	}
	rows := []unusualRow{}
	prevRate := map[string]float64{}
	for _, t := range trades {
		from, hasPrev := prevRate[t.Symbol]
		if !hasPrev {
			if st, ok := stocksBySymbol[t.Symbol]; ok && st.PreviousClose > 0 {
				from = st.PreviousClose
				hasPrev = true
			}
		}
		if hasPrev && from > 0 {
			jump := math.Abs(t.Rate-from) / from * 100
			if jump >= 3 {
				st := stocksBySymbol[t.Symbol]
				rows = append(rows, unusualRow{
					Symbol: t.Symbol, IconURL: st.IconURL,
					LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
					BuyerBrokerID: itoa64(int64(t.BuyerID)), BuyerBrokerName: t.BuyerName,
					SellerBrokerID: itoa64(int64(t.SellerID)), SellerBrokerName: t.SellerName,
					PriceFrom: from, PriceTo: t.Rate, Volume: t.Qty, Turnover: t.Amount, Time: t.Time,
				})
			}
		}
		prevRate[t.Symbol] = t.Rate
	}
	if len(rows) == 0 {
		return nil, "", false
	}
	sort.Slice(rows, func(i, j int) bool { return rows[i].Turnover > rows[j].Turnover })
	if len(rows) > 200 {
		rows = rows[:200]
	}
	return rows, date, true
}

type bulkRow struct {
	Symbol           string  `json:"symbol"`
	Name             string  `json:"name"`
	IconURL          string  `json:"iconUrl"`
	Quantity         int64   `json:"quantity"`
	Rate             float64 `json:"rate"`
	Amount           float64 `json:"amount"`
	BuyerBrokerID    string  `json:"buyerBrokerId"`
	BuyerBrokerName  string  `json:"buyerBrokerName"`
	SellerBrokerID   string  `json:"sellerBrokerId"`
	SellerBrokerName string  `json:"sellerBrokerName"`
	Time             string  `json:"time"`
}

func itoa64(v int64) string {
	if v == 0 {
		return ""
	}
	return strconv.FormatInt(v, 10)
}

func (s *server) computedBulkTrades() ([]bulkRow, bool) {
	if s.db == nil {
		return nil, false
	}
	date := s.db.latestTradeDate()
	trades, err := s.db.tradesForDate(date)
	if err != nil || len(trades) == 0 {
		return nil, false
	}
	stocksBySymbol := map[string]Stock{}
	if all, err := s.db.allStocks(); err == nil {
		for _, st := range all {
			stocksBySymbol[st.Symbol] = st
		}
	}
	rows := []bulkRow{}
	for _, t := range trades {
		if t.Qty < 3000 {
			continue
		}
		st := stocksBySymbol[t.Symbol]
		rows = append(rows, bulkRow{
			Symbol: t.Symbol, Name: st.Name, IconURL: st.IconURL,
			Quantity: t.Qty, Rate: t.Rate, Amount: t.Amount,
			BuyerBrokerID: itoa64(int64(t.BuyerID)), BuyerBrokerName: t.BuyerName,
			SellerBrokerID: itoa64(int64(t.SellerID)), SellerBrokerName: t.SellerName,
			Time: t.Time,
		})
	}
	if len(rows) == 0 {
		return nil, false
	}
	sort.Slice(rows, func(i, j int) bool { return rows[i].Amount > rows[j].Amount })
	if len(rows) > 200 {
		rows = rows[:200]
	}
	return rows, true
}

// ---------- index contribution ----------

func (s *server) computedContribution() (map[string]any, bool) {
	if s.db == nil {
		return nil, false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, false
	}
	mains, subs, _ := s.db.indices()
	var nepse *IndexItem
	for i := range mains {
		if mains[i].Symbol == "NEPSE" {
			nepse = &mains[i]
		}
	}
	if nepse == nil {
		return nil, false
	}
	if nepse.CurrentValue <= 0 || nepse.Change == 0 {
		return nil, false
	}
	totalFloat := 0.0
	floatOf := func(st Stock) float64 {
		if st.FloatCap > 0 {
			return st.FloatCap
		}
		return marketFloatCapOf(st)
	}
	for _, st := range stocks {
		totalFloat += floatOf(st)
	}
	if totalFloat <= 0 {
		return nil, false
	}
	type stockContrib struct {
		row          map[string]any
		contribution float64
	}
	var pos, neg []stockContrib
	sectorContrib := map[string]float64{}
	sectorTurnover := map[string]float64{}
	sectorMeta := map[string]IndexItem{}
	for _, sub := range subs {
		sectorMeta[sub.Name] = sub
	}
	// Map stock sector -> sub-index name via stored indices sector labels.
	sectorIndexByLabel := map[string]IndexItem{}
	for _, sub := range subs {
		if sub.Sector != nil && *sub.Sector != "" {
			sectorIndexByLabel[*sub.Sector] = sub
		}
	}
	for _, st := range stocks {
		sectorTurnover[st.Sector] += st.Turnover
		if idx, ok := sectorIndexByLabel[st.Sector]; ok {
			sectorMeta[idx.Name] = idx
		}
	}
	for _, st := range stocks {
		if floatOf(st) <= 0 || st.ChangePercent == 0 {
			continue
		}
		contrib := (st.ChangePercent / 100) * (floatOf(st) / totalFloat) * nepse.CurrentValue / 100 * 100 / 100
		// points = change% × float weight × indexValue/100
		contrib = (st.ChangePercent) * (floatOf(st) / totalFloat) * nepse.CurrentValue / 100
		pct := 0.0
		if nepse.Change != 0 {
			pct = contrib / math.Abs(nepse.Change) * 100
			if nepse.Change < 0 && contrib > 0 {
				// contributionPercent in the original is signed by the
				// share of the index move magnitude.
			}
		}
		row := map[string]any{
			"symbol": st.Symbol, "name": st.Name, "iconUrl": st.IconURL,
			"close": st.LTP, "change": st.Change, "changePercent": st.ChangePercent,
			"contribution": round4(contrib), "contributionPercent": round2(pct),
			"turnover": st.Turnover,
		}
		sectorContrib[st.Sector] += contrib
		if contrib > 0 {
			pos = append(pos, stockContrib{row, contrib})
		} else if contrib < 0 {
			neg = append(neg, stockContrib{row, contrib})
		}
	}
	sort.Slice(pos, func(i, j int) bool { return pos[i].contribution > pos[j].contribution })
	sort.Slice(neg, func(i, j int) bool { return neg[i].contribution < neg[j].contribution })
	if len(pos) > 30 {
		pos = pos[:30]
	}
	if len(neg) > 30 {
		neg = neg[:30]
	}
	posStocks := make([]map[string]any, 0, len(pos))
	for _, p := range pos {
		posStocks = append(posStocks, p.row)
	}
	negStocks := make([]map[string]any, 0, len(neg))
	for _, n := range neg {
		negStocks = append(negStocks, n.row)
	}
	var posSectors, negSectors []map[string]any
	for sector, contrib := range sectorContrib {
		idx, hasIdx := sectorIndexByLabel[sector]
		name := sector
		changePts, changePct := 0.0, 0.0
		if hasIdx {
			name = idx.Name
			changePts = idx.Change
			changePct = idx.ChangePercent
		}
		pct := 0.0
		if nepse.Change != 0 {
			pct = contrib / math.Abs(nepse.Change) * 100
		}
		row := map[string]any{
			"name": name, "contribution": round4(contrib), "contributionPercent": round2(pct),
			"change": changePts, "changePercent": changePct, "turnover": sectorTurnover[sector],
		}
		if contrib > 0 {
			posSectors = append(posSectors, row)
		} else if contrib < 0 {
			negSectors = append(negSectors, row)
		}
	}
	sort.Slice(posSectors, func(i, j int) bool {
		return posSectors[i]["contribution"].(float64) > posSectors[j]["contribution"].(float64)
	})
	sort.Slice(negSectors, func(i, j int) bool {
		return negSectors[i]["contribution"].(float64) < negSectors[j]["contribution"].(float64)
	})
	date := ""
	if v, ok := s.db.metaGet("market_status"); ok {
		var status map[string]any
		if json.Unmarshal([]byte(v), &status) == nil {
			if t, ok := status["time"].(string); ok {
				date = t
			}
		}
	}
	return map[string]any{
		"date": date, "symbol": "NEPSE", "name": "NEPSE Index",
		"currentValue": nepse.CurrentValue, "change": nepse.Change, "changePercent": nepse.ChangePercent,
		"positiveSectors": posSectors, "negativeSectors": negSectors,
		"positiveStocks": posStocks, "negativeStocks": negStocks,
		"derived": true,
		"note":    "Contribution = change% × float-cap weight × index/100 (points); sectors sum their stocks.",
	}, true
}

func round4(v float64) float64 { return math.Round(v*10000) / 10000 }

func marketFloatCapOf(st Stock) float64 {
	if st.ListedShares > 0 {
		return st.MarketCap * float64(st.PublicShares) / float64(st.ListedShares)
	}
	return 0
}

// ---------- computed-first handlers (fixture fallback) ----------

func (s *server) writeComputedConsolidating(w http.ResponseWriter) {
	payload := cachedComputed("consolidating", 10*time.Minute, func() map[string]any {
		rows, date, ok := s.computedConsolidating()
		if !ok {
			return nil
		}
		avgScore := 0.0
		typeCounts := map[string]int{}
		for _, r := range rows {
			avgScore += r.Score
			typeCounts[r.Type]++
		}
		if len(rows) > 0 {
			avgScore /= float64(len(rows))
		}
		breakdownsToday := 0
		Payload := map[string]any{
			"summary": map[string]any{
				"asOfDate":            date + "T00:00:00",
				"avgScore":            round2(avgScore),
				"breakoutsToday":      breakdownsToday,
				"consolidatingStocks": len(rows),
				"totalStocks":         len(rows),
				"typeBreakdown":       typeCounts,
			},
			"stocks":  rows,
			"derived": true,
			"note":    "Bases from stored candles: tightest window (<=30% depth) up to 150 bars; wedge/VCP by close slope.",
		}
		return Payload
	})
	if payload == nil {
		s.serveToolFixture(w, "consolidating.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedFresh(w http.ResponseWriter) {
	payload := cachedComputed("fresh-signals", 10*time.Minute, func() map[string]any {
		groups, summary, date, ok := s.computedFreshSignals()
		if !ok {
			return nil
		}
		return map[string]any{"date": date + "T00:00:00", "summary": summary, "groups": groups, "derived": true, "note": "Crosses/flips within the last 3 bars and level signals, computed from stored candles."}
	})
	if payload == nil {
		s.serveToolFixture(w, "fresh_signals.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedTrend(w http.ResponseWriter) {
	payload := cachedComputed("trend-signals", 10*time.Minute, func() map[string]any {
		rows, date, ok := s.computedTrendSignals()
		if !ok {
			return nil
		}
		return map[string]any{"date": date, "stocks": rows, "derived": true, "note": "Rule votes from SMA/EMA/DI positions vs close (original phrasing)."}
	})
	if payload == nil {
		s.serveToolFixture(w, "trend_signals.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedDivergence(w http.ResponseWriter) {
	payload := cachedComputed("divergence", 10*time.Minute, func() map[string]any {
		rows, date, ok := s.computedDivergence()
		if !ok {
			return nil
		}
		return map[string]any{"date": date, "signals": rows, "derived": true, "note": "RSI divergence between the last two swing pivots (window 5) of stored candles."}
	})
	if payload == nil {
		s.serveToolFixture(w, "divergence.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedHot(w http.ResponseWriter) {
	payload := cachedComputed("hot", 10*time.Minute, func() map[string]any {
		rows, date, ok := s.computedHot()
		if !ok {
			return nil
		}
		return map[string]any{"date": date + " to " + date, "stocks": rows, "derived": true, "note": "Top 20 by traded volume; volumePercent is share of total traded quantity."}
	})
	if payload == nil {
		s.serveToolFixture(w, "hot.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedShockers(w http.ResponseWriter) {
	payload := cachedComputed("volume-shockers", 10*time.Minute, func() map[string]any {
		rows, summary, date, ok := s.computedVolumeShockers()
		if !ok {
			return nil
		}
		return map[string]any{"date": date, "summary": summary, "stocks": rows, "derived": true, "note": "Latest volume vs prior-20 average (Climax >=300% surge; Accumulation/Distribution by direction)."}
	})
	if payload == nil {
		s.serveToolFixture(w, "volume_shockers.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedUnusual(w http.ResponseWriter) {
	payload := cachedComputed("unusual-trades", 10*time.Minute, func() map[string]any {
		rows, date, ok := s.computedUnusualTrades()
		if !ok {
			return nil
		}
		return map[string]any{"date": date, "trades": rows, "derived": true, "note": "Trades jumping >=5% vs the previous trade in the same symbol (first vs previous close)."}
	})
	if payload == nil {
		s.serveToolFixture(w, "unusual_trades.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedBulk(w http.ResponseWriter) {
	rows, ok := func() ([]bulkRow, bool) {
		cached := cachedComputed("bulk-transactions", 10*time.Minute, func() map[string]any {
			rows, ok := s.computedBulkTrades()
			if !ok {
				return nil
			}
			return map[string]any{"rows": rows}
		})
		if cached == nil {
			return nil, false
		}
		r, _ := cached["rows"].([]bulkRow)
		return r, r != nil
	}()
	if !ok {
		s.serveToolFixture(w, "bulk_transactions.json")
		return
	}
	writeJSON(w, http.StatusOK, rows)
}

func (s *server) writeComputedContribution(w http.ResponseWriter) {
	payload := cachedComputed("contribution", 10*time.Minute, func() map[string]any {
		payload, _ := s.computedContribution()
		return payload
	})
	if payload == nil {
		s.serveToolFixture(w, "contribution.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}
