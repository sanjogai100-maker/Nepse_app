package main

// Computed breakout/breakdown, technical screener and support/resistance.
//
// These replace fixture snapshots with calculations over stored daily
// candles + stock quotes, using the same response shapes the app already
// parses. Definitions are documented in docs/calculations.md (speculated
// where the original service's internals are not recoverable).

import (
	"math"
	"sort"
)

type breakoutRow struct {
	Symbol                string  `json:"symbol"`
	Name                  string  `json:"name"`
	IconURL               string  `json:"iconUrl"`
	Sector                string  `json:"sector"`
	LTP                   float64 `json:"ltp"`
	Change                float64 `json:"change"`
	ChangePercent         float64 `json:"changePercent"`
	SignalDate            string  `json:"signalDate"`
	DaysAgo               int     `json:"daysAgo"`
	BreakoutClose         float64 `json:"breakoutClose"`
	Volume                int64   `json:"volume"`
	AvgVolume20d          int64   `json:"avgVolume20d"`
	VolumeSurgePct        float64 `json:"volumeSurgePct"`
	Turnover              float64 `json:"turnover"`
	Strength              int     `json:"strength"`
	Trend                 string  `json:"trend"`
	Type                  string  `json:"type"`
	PostBreakoutChangePct float64 `json:"postBreakoutChangePct"`
	ReversalPattern       *string `json:"reversalPattern"`
	Support               float64 `json:"support"`
	Resistance            float64 `json:"resistance"`
}

func trendLabel(closes []float64) string {
	if len(closes) < 200 {
		if len(closes) >= 50 {
			s50 := lastOf(smaSeries(closes, 50))
			if closes[len(closes)-1] > s50 {
				return "UPTREND"
			}
			return "DOWNTREND"
		}
		return "SIDEWAYS"
	}
	s50 := lastOf(smaSeries(closes, 50))
	s200 := lastOf(smaSeries(closes, 200))
	price := closes[len(closes)-1]
	switch {
	case price > s50 && s50 > s200:
		return "UPTREND"
	case price < s50 && s50 < s200:
		return "DOWNTREND"
	default:
		return "SIDEWAYS"
	}
}

// computedBreakouts scans the last 8 sessions for 20-day-high/low closes
// on surging volume.
func (s *server) computedBreakouts() (breakouts, breakdowns []breakoutRow, date string, ok bool) {
	if s.db == nil {
		return nil, nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, nil, "", false
	}
	for _, st := range stocks {
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil || len(cs) < 30 {
			continue
		}
		sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
		lastIdx := len(cs) - 1
		date = timeUnixDate(cs[lastIdx].Time)
		closes := closesOf(cs)
		var found *breakoutRow
		for idx := lastIdx; idx >= max(20, lastIdx-7); idx-- {
			window := cs[max(0, idx-20):idx]
			if len(window) < 20 {
				continue
			}
			levelHigh, levelLow := window[0].High, window[0].Low
			avgVol := 0.0
			for _, c := range window {
				levelHigh = math.Max(levelHigh, c.High)
				levelLow = math.Min(levelLow, c.Low)
				avgVol += float64(c.Volume)
			}
			avgVol /= float64(len(window))
			c := cs[idx]
			if avgVol <= 0 || float64(c.Volume) < 1.5*avgVol {
				continue
			}
			isBreakout := c.Close > levelHigh
			isBreakdown := c.Close < levelLow
			if !isBreakout && !isBreakdown {
				continue
			}
			surge := (float64(c.Volume)/avgVol - 1) * 100
			level := levelHigh
			if isBreakdown {
				level = levelLow
			}
			extension := 0.0
			if level > 0 {
				extension = math.Abs(c.Close-level) / level * 100
			}
			strength := int(40 + math.Min(35, surge/8) + math.Min(20, extension*4))
			if strength > 100 {
				strength = 100
			}
			postChange := 0.0
			if c.Close > 0 {
				postChange = (st.LTP - c.Close) / c.Close * 100
			}
			var reversal *string
			if isBreakout && postChange < -3 {
				v := "FAILED_BREAKOUT"
				reversal = &v
			}
			if isBreakdown && postChange > 3 {
				v := "FAILED_BREAKDOWN"
				reversal = &v
			}
			row := breakoutRow{
				Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL, Sector: st.Sector,
				LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
				SignalDate: timeUnixDate(c.Time), DaysAgo: lastIdx - idx,
				BreakoutClose: c.Close, Volume: int64(c.Volume), AvgVolume20d: int64(avgVol),
				VolumeSurgePct: round2(surge), Turnover: st.Turnover,
				Strength: strength, Trend: trendLabel(closes),
				PostBreakoutChangePct: round2(postChange), ReversalPattern: reversal,
			}
			if isBreakout {
				row.Type = "BREAKOUT"
				row.Resistance = level
				row.Support = levelLow
			} else {
				row.Type = "BREAKDOWN"
				row.Support = level
				row.Resistance = levelHigh
			}
			found = &row
			break
		}
		if found == nil {
			continue
		}
		if found.Type == "BREAKOUT" {
			breakouts = append(breakouts, *found)
		} else {
			breakdowns = append(breakdowns, *found)
		}
	}
	byStrength := func(rows []breakoutRow) {
		sort.Slice(rows, func(i, j int) bool {
			if rows[i].SignalDate != rows[j].SignalDate {
				return rows[i].SignalDate > rows[j].SignalDate
			}
			return rows[i].Strength > rows[j].Strength
		})
	}
	byStrength(breakouts)
	byStrength(breakdowns)
	if breakouts == nil {
		breakouts = []breakoutRow{}
	}
	if breakdowns == nil {
		breakdowns = []breakoutRow{}
	}
	return breakouts, breakdowns, date, true
}

func max(a, b int) int {
	if a > b {
		return a
	}
	return b
}

// --- Screener (computed) ---

type screenerRow struct {
	Symbol           string  `json:"symbol"`
	Name             string  `json:"name"`
	IconURL          string  `json:"iconUrl"`
	Sector           string  `json:"sector"`
	LTP              float64 `json:"ltp"`
	Change           float64 `json:"change"`
	ChangePercent    float64 `json:"changePercent"`
	RSI14            float64 `json:"rsi14"`
	ADX              float64 `json:"adx"`
	ATR              float64 `json:"atrPct"`
	Trend3M          string  `json:"trend3M"`
	MAStack          string  `json:"maStack"`
	SupertrendDir    string  `json:"supertrendDir"`
	MACDCross        string  `json:"macdCross"`
	StochCross       string  `json:"stochCross"`
	VolumeSpike      string  `json:"volumeSpike"`
	Volatility       float64 `json:"volatility"`
	BBBandwidth      float64 `json:"bbBandwidth"`
	Ret1w            float64 `json:"ret1w"`
	Ret1m            float64 `json:"ret1m"`
	Ret3m            float64 `json:"ret3m"`
	Ret1y            float64 `json:"ret1y"`
	AvgVolume20      int64   `json:"avgVolume20"`
	AvgTurnover20    float64 `json:"avgTurnover20"`
	Week52Level      float64 `json:"week52Level"`
	Beta1y           float64 `json:"beta1y"`
	Sharpe           float64 `json:"sharpe"`
	RelativeStrength float64 `json:"relativeStrength"`
	ADTrend          string  `json:"adTrend"`
	VolumeCrossover  string  `json:"volumeCrossover"`
	GoldenCross      string  `json:"goldenCross"`
	PriceVsSma20     string  `json:"priceVsSma20"`
	PriceVsSma50     string  `json:"priceVsSma50"`
	PriceVsSma200    string  `json:"priceVsSma200"`
	EMACross         string  `json:"emaCross"`
	Breakout         string  `json:"breakout"`
	New52w           string  `json:"new52w"`
	DistHigh         float64 `json:"distHigh"`
	DistLow          float64 `json:"distLow"`
	Streak           int     `json:"streak"`
}

func pctRet(closes []float64, bars int) float64 {
	if len(closes) <= bars || closes[len(closes)-1-bars] == 0 {
		return 0
	}
	return (closes[len(closes)-1] - closes[len(closes)-1-bars]) / closes[len(closes)-1-bars] * 100
}

func crossState(seriesA, seriesB []float64, lookback int) string {
	n := len(seriesA)
	if n < 2 {
		return "none"
	}
	for back := 0; back < lookback && n-1-back >= 1; back++ {
		i := n - 1 - back
		prevDiff := seriesA[i-1] - seriesB[i-1]
		curDiff := seriesA[i] - seriesB[i]
		if prevDiff <= 0 && curDiff > 0 {
			return "bullish"
		}
		if prevDiff >= 0 && curDiff < 0 {
			return "bearish"
		}
	}
	return "none"
}

// computedScreener builds screener rows for every symbol with enough candles.
// Market-relative fields use the NEPSE candle series when present in the DB.
func (s *server) computedScreener() ([]screenerRow, string, bool) {
	if s.db == nil {
		return nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, "", false
	}
	// Market series by date for beta / relative strength.
	marketByDate := map[string]float64{}
	var marketDates []string
	if mcs, err := s.db.candles("NEPSE", false); err == nil && len(mcs) > 60 {
		sort.Slice(mcs, func(i, j int) bool { return mcs[i].Time < mcs[j].Time })
		for _, c := range mcs {
			d := timeUnixDate(c.Time)
			marketByDate[d] = c.Close
			marketDates = append(marketDates, d)
		}
	}
	marketRet := func(bars int) float64 {
		if len(marketDates) <= bars {
			return 0
		}
		to := marketByDate[marketDates[len(marketDates)-1]]
		from := marketByDate[marketDates[len(marketDates)-1-bars]]
		if from == 0 {
			return 0
		}
		return (to - from) / from * 100
	}
	marketRet1m := marketRet(21)

	rows := make([]screenerRow, 0, 400)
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
		rsi := lastOf(rsiSeries(closes, 14))
		adx, _, _ := adxSeries(cs, 14)
		adxVal := lastOf(adx)
		adTrend := "flat"
		if len(adx) > 6 {
			if adxVal > adx[len(adx)-6] {
				adTrend = "rising"
			} else if adxVal < adx[len(adx)-6] {
				adTrend = "falling"
			}
		}
		atr := lastOf(atrSeries(cs, 14))
		atrPct := 0.0
		if price > 0 {
			atrPct = atr / price * 100
		}
		// Volatility: annualized stdev of daily returns.
		volatility := 0.0
		if len(closes) > 30 {
			rets := make([]float64, 0, len(closes)-1)
			for i := 1; i < len(closes); i++ {
				if closes[i-1] > 0 {
					rets = append(rets, (closes[i]-closes[i-1])/closes[i-1])
				}
			}
			if len(rets) > 2 {
				mean := 0.0
				for _, r := range rets {
					mean += r
				}
				mean /= float64(len(rets))
				variance := 0.0
				for _, r := range rets {
					variance += (r - mean) * (r - mean)
				}
				variance /= float64(len(rets) - 1)
				volatility = math.Sqrt(variance) * math.Sqrt(252) * 100
			}
		}
		sma20v := lastOf(smaSeries(closes, 20))
		sma50v := lastOf(smaSeries(closes, 50))
		sma200v := 0.0
		if len(closes) >= 200 {
			sma200v = lastOf(smaSeries(closes, 200))
		}
		maStack := "mixed"
		if sma200v > 0 {
			if sma20v > sma50v && sma50v > sma200v {
				maStack = "bullish"
			} else if sma20v < sma50v && sma50v < sma200v {
				maStack = "bearish"
			}
		}
		trend3m := "flat"
		if r := pctRet(closes, 63); r > 2 {
			trend3m = "up"
		} else if r < -2 {
			trend3m = "down"
		}
		ema12 := emaSeries(closes, 12)
		ema26 := emaSeries(closes, 26)
		macdLine := make([]float64, len(closes))
		for i := range closes {
			macdLine[i] = ema12[i] - ema26[i]
		}
		signal := emaSeries(macdLine, 9)
		// Stochastic %K/%D cross (14,3)
		stochK := make([]float64, len(cs))
		for i := range cs {
			loIdx := max(0, i-13)
			hi, lo := cs[loIdx].High, cs[loIdx].Low
			for j := loIdx; j <= i; j++ {
				hi = math.Max(hi, cs[j].High)
				lo = math.Min(lo, cs[j].Low)
			}
			if hi > lo {
				stochK[i] = (cs[i].Close - lo) / (hi - lo) * 100
			} else {
				stochK[i] = 50
			}
		}
		stochD := smaSeries(stochK, 3)
		// Volume stats
		avgVol20 := 0.0
		avgTurn20 := 0.0
		n20 := min(20, len(cs))
		for _, c := range cs[len(cs)-n20:] {
			avgVol20 += float64(c.Volume)
			avgTurn20 += c.Close * float64(c.Volume)
		}
		avgVol20 /= float64(n20)
		avgTurn20 /= float64(n20)
		lastVol := float64(cs[len(cs)-1].Volume)
		vol5 := 0.0
		for _, c := range cs[max(0, len(cs)-5):] {
			vol5 += float64(c.Volume)
		}
		vol5 /= float64(min(5, len(cs)))
		volSpike := "normal"
		if avgVol20 > 0 {
			ratio := lastVol / avgVol20
			switch {
			case ratio >= 2.5:
				volSpike = "spike"
			case ratio >= 1.5:
				volSpike = "high"
			}
		}
		volCross := "none"
		if vol5 > avgVol20*1.05 {
			volCross = "bullish"
		} else if vol5 < avgVol20*0.95 {
			volCross = "bearish"
		}
		// Bollinger bandwidth
		bbw := 0.0
		if sma20v > 0 {
			var variance float64
			for _, c := range closes[len(closes)-20:] {
				variance += (c - sma20v) * (c - sma20v)
			}
			sd := math.Sqrt(variance / 20)
			bbw = (4 * sd) / sma20v * 100
		}
		// 52w level
		window := closes
		if len(window) > 252 {
			window = window[len(window)-252:]
		}
		hi52, lo52 := window[0], window[0]
		for _, v := range window {
			hi52 = math.Max(hi52, v)
			lo52 = math.Min(lo52, v)
		}
		weekLevel := 0.0
		if hi52 > lo52 {
			weekLevel = (price - lo52) / (hi52 - lo52) * 100
		}
		new52w := "none"
		if price >= hi52 {
			new52w = "high"
		} else if price <= lo52 && lo52 > 0 {
			new52w = "low"
		}
		distHigh, distLow := 0.0, 0.0
		if hi52 > 0 {
			distHigh = (price - hi52) / hi52 * 100
		}
		if lo52 > 0 {
			distLow = (price - lo52) / lo52 * 100
		}
		// Beta vs market (daily returns, last 252 aligned dates)
		beta := 0.0
		if len(marketByDate) > 60 {
			type pair struct{ a, b float64 }
			var pairs []pair
			prevClose, prevMkt := 0.0, 0.0
			for _, c := range cs[max(0, len(cs)-252):] {
				d := timeUnixDate(c.Time)
				mkt, ok := marketByDate[d]
				if ok && prevClose > 0 && prevMkt > 0 {
					pairs = append(pairs, pair{(c.Close - prevClose) / prevClose, (mkt - prevMkt) / prevMkt})
				}
				if ok {
					prevMkt = mkt
				}
				prevClose = c.Close
			}
			if len(pairs) > 30 {
				meanA, meanB := 0.0, 0.0
				for _, p := range pairs {
					meanA += p.a
					meanB += p.b
				}
				meanA /= float64(len(pairs))
				meanB /= float64(len(pairs))
				num, den := 0.0, 0.0
				for _, p := range pairs {
					num += (p.a - meanA) * (p.b - meanB)
					den += (p.b - meanB) * (p.b - meanB)
				}
				if den > 0 {
					beta = num / den
				}
			}
		}
		// Sharpe (annualized, rf=0)
		sharpe := 0.0
		if volatility > 0 && len(closes) > 30 {
			rets := make([]float64, 0, len(closes)-1)
			for i := 1; i < len(closes); i++ {
				if closes[i-1] > 0 {
					rets = append(rets, (closes[i]-closes[i-1])/closes[i-1])
				}
			}
			mean := 0.0
			for _, r := range rets {
				mean += r
			}
			mean /= float64(len(rets))
			sharpe = mean * 252 / (volatility / 100)
		}
		// golden/death cross within last 20 bars
		golden := "none"
		if len(closes) >= 200 {
			s50 := smaSeries(closes, 50)
			s200 := smaSeries(closes, 200)
			golden = crossState(s50, s200, 20)
			if golden == "bullish" {
				golden = "golden"
			} else if golden == "bearish" {
				golden = "death"
			} else {
				golden = "none"
			}
		}
		ema20 := emaSeries(closes, 20)
		ema50 := emaSeries(closes, 50)
		// streak
		streak := 0
		for i := len(closes) - 1; i > 0; i-- {
			if streak == 0 {
				if closes[i] > closes[i-1] {
					streak = 1
				} else if closes[i] < closes[i-1] {
					streak = -1
				} else {
					break
				}
			} else if streak > 0 && closes[i] > closes[i-1] {
				streak++
			} else if streak < 0 && closes[i] < closes[i-1] {
				streak--
			} else {
				break
			}
		}
		// breakout (close above prior-20 high within 5 sessions)
		breakout := "none"
		for idx := len(cs) - 1; idx >= max(20, len(cs)-5); idx-- {
			w := cs[max(0, idx-20):idx]
			hi := w[0].High
			for _, c := range w {
				hi = math.Max(hi, c.High)
			}
			if cs[idx].Close > hi {
				breakout = "breakout"
				break
			}
		}
		vsSma := func(v float64) string {
			if v == 0 {
				return "none"
			}
			if price > v {
				return "above"
			}
			return "below"
		}
		rows = append(rows, screenerRow{
			Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL, Sector: st.Sector,
			LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
			RSI14: round2(rsi), ADX: round2(adxVal), ATR: round2(atrPct),
			Trend3M: trend3m, MAStack: maStack, SupertrendDir: supertrendDir(cs, 10, 3),
			MACDCross:   crossState(macdLine, signal, 5),
			StochCross:  crossState(stochK, stochD, 5),
			VolumeSpike: volSpike, Volatility: round2(volatility), BBBandwidth: round2(bbw),
			Ret1w: round2(pctRet(closes, 5)), Ret1m: round2(pctRet(closes, 21)),
			Ret3m: round2(pctRet(closes, 63)), Ret1y: round2(pctRet(closes, 252)),
			AvgVolume20: int64(avgVol20), AvgTurnover20: round2(avgTurn20),
			Week52Level: round2(weekLevel), Beta1y: round2(beta), Sharpe: round2(sharpe),
			RelativeStrength: round2(pctRet(closes, 21) - marketRet1m),
			ADTrend:          adTrend, VolumeCrossover: volCross, GoldenCross: golden,
			PriceVsSma20: vsSma(sma20v), PriceVsSma50: vsSma(sma50v), PriceVsSma200: vsSma(sma200v),
			EMACross: crossState(ema20, ema50, 5), Breakout: breakout, New52w: new52w,
			DistHigh: round2(distHigh), DistLow: round2(distLow), Streak: streak,
		})
	}
	if len(rows) == 0 {
		return nil, "", false
	}
	sort.Slice(rows, func(i, j int) bool { return rows[i].Symbol < rows[j].Symbol })
	return rows, date, true
}

// --- Support / resistance (swing-pivot clusters) ---

type srRow struct {
	Symbol        string  `json:"symbol"`
	Name          string  `json:"name"`
	IconURL       string  `json:"iconUrl"`
	Sector        string  `json:"sector"`
	LTP           float64 `json:"ltp"`
	Change        float64 `json:"change"`
	ChangePercent float64 `json:"changePercent"`
	Support       float64 `json:"support"`
	Resistance    float64 `json:"resistance"`
	Position      string  `json:"position"`
	RewardPercent float64 `json:"rewardPercent"`
	RiskPercent   float64 `json:"riskPercent"`
	RiskReward    float64 `json:"riskRewardRatio"`
}

func clusterLevels(levels []float64) []float64 {
	if len(levels) == 0 {
		return nil
	}
	sort.Float64s(levels)
	var out []float64
	start := levels[0]
	sum := levels[0]
	count := 1
	for _, v := range levels[1:] {
		if start > 0 && (v-start)/start <= 0.015 {
			sum += v
			count++
		} else {
			out = append(out, sum/float64(count))
			start, sum, count = v, v, 1
		}
	}
	out = append(out, sum/float64(count))
	return out
}

func (s *server) computedSupportResistance() ([]srRow, string, bool) {
	if s.db == nil {
		return nil, "", false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, "", false
	}
	rows := make([]srRow, 0, 300)
	date := ""
	for _, st := range stocks {
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil || len(cs) < 120 {
			continue
		}
		sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
		date = timeUnixDate(cs[len(cs)-1].Time)
		window := cs
		if len(window) > 180 {
			window = window[len(window)-180:]
		}
		var highs, lows []float64
		for i := 2; i < len(window)-2; i++ {
			if window[i].High >= window[i-1].High && window[i].High >= window[i+1].High &&
				window[i].High >= window[i-2].High && window[i].High >= window[i+2].High {
				highs = append(highs, window[i].High)
			}
			if window[i].Low <= window[i-1].Low && window[i].Low <= window[i+1].Low &&
				window[i].Low <= window[i-2].Low && window[i].Low <= window[i+2].Low {
				lows = append(lows, window[i].Low)
			}
		}
		price := st.LTP
		if price <= 0 {
			price = cs[len(cs)-1].Close
		}
		resLevels := clusterLevels(highs)
		supLevels := clusterLevels(lows)
		resistance := 0.0
		for _, l := range resLevels {
			if l > price {
				resistance = l
				break
			}
		}
		support := 0.0
		for i := len(supLevels) - 1; i >= 0; i-- {
			if supLevels[i] < price {
				support = supLevels[i]
				break
			}
		}
		position := "Between S and R"
		if resistance == 0 {
			// No pivot cluster above price: price is above resistance.
			// Surface the highest cluster as the (broken) resistance.
			if len(resLevels) > 0 {
				resistance = resLevels[len(resLevels)-1]
			} else {
				resistance = price * 1.05
			}
			position = "Above Resistance"
		}
		if support == 0 {
			if len(supLevels) > 0 {
				support = supLevels[0]
			} else {
				support = price * 0.95
			}
			position = "Below Support"
		}
		reward := (resistance - price) / price * 100
		risk := (price - support) / price * 100
		rr := 0.0
		if risk > 0 {
			rr = reward / risk
		}
		rows = append(rows, srRow{
			Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL, Sector: st.Sector,
			LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
			Support: round2(support), Resistance: round2(resistance), Position: position,
			RewardPercent: round2(reward), RiskPercent: round2(risk), RiskReward: round2(rr),
		})
	}
	if len(rows) == 0 {
		return nil, "", false
	}
	sort.Slice(rows, func(i, j int) bool { return rows[i].RiskReward > rows[j].RiskReward })
	return rows, date, true
}
