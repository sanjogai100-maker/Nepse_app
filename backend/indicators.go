package main

// Technical indicator engine.
//
// Computes the same rating shape the original app's technical-ratings
// endpoint returns (averages + oscillators with BUY/SELL/NEUTRAL actions
// and summaries), for any symbol with stored daily candles — not just the
// 30 symbols that happen to have a bundled snapshot. The exact action
// thresholds of the original service are not recoverable from the binary,
// so these are documented approximations (see docs/calculations.md):
// averages compare LTP to the moving average with a neutral band and a
// strong band; oscillators use each indicator's conventional thresholds.
// Values themselves (SMA/EMA/WMA/HMA/RSI/MACD/ADX/CCI/…) are exact.

import (
	"math"
	"sort"
	"time"
)

type indSeries struct {
	symbol  string
	name    string
	candles []Candle
	closes  []float64
	highs   []float64
	lows    []float64
	volumes []float64
}

func closesOf(cs []Candle) []float64 {
	out := make([]float64, len(cs))
	for i, c := range cs {
		out[i] = c.Close
	}
	return out
}

func smaSeries(values []float64, n int) []float64 {
	out := make([]float64, len(values))
	sum := 0.0
	for i, v := range values {
		sum += v
		if i >= n {
			sum -= values[i-n]
		}
		if i >= n-1 {
			out[i] = sum / float64(n)
		}
	}
	return out
}

func emaSeries(values []float64, n int) []float64 {
	if len(values) == 0 {
		return nil
	}
	out := make([]float64, len(values))
	k := 2.0 / float64(n+1)
	seed := smaSeries(values, n)
	for i := range values {
		if i < n-1 {
			out[i] = values[i]
			continue
		}
		if i == n-1 {
			out[i] = seed[i]
			continue
		}
		out[i] = values[i]*k + out[i-1]*(1-k)
	}
	return out
}

func wmaSeries(values []float64, n int) []float64 {
	out := make([]float64, len(values))
	denom := float64(n*(n+1)) / 2
	for i := range values {
		if i < n-1 {
			out[i] = values[i]
			continue
		}
		sum := 0.0
		for j := 0; j < n; j++ {
			sum += values[i-n+1+j] * float64(j+1)
		}
		out[i] = sum / denom
	}
	return out
}

func hmaSeries(values []float64, n int) []float64 {
	if len(values) == 0 {
		return nil
	}
	half := n / 2
	if half < 1 {
		half = 1
	}
	slow := wmaSeries(values, n)
	fast := wmaSeries(values, half)
	diff := make([]float64, len(values))
	for i := range values {
		diff[i] = 2*fast[i] - slow[i]
	}
	root := int(math.Sqrt(float64(n)))
	if root < 1 {
		root = 1
	}
	return wmaSeries(diff, root)
}

func lastOf(series []float64) float64 {
	if len(series) == 0 {
		return 0
	}
	return series[len(series)-1]
}

func avgAction(price, value float64) string {
	if value == 0 {
		return "NEUTRAL"
	}
	pct := (price - value) / value * 100
	switch {
	case pct >= 5:
		return "STRONG BUY"
	case pct >= 0.7:
		return "BUY"
	case pct <= -5:
		return "STRONG SELL"
	case pct <= -0.7:
		return "SELL"
	default:
		return "NEUTRAL"
	}
}

func bucketAction(action string) string {
	switch action {
	case "STRONG BUY", "BUY":
		return "buy"
	case "STRONG SELL", "SELL":
		return "sell"
	default:
		return "neutral"
	}
}

type indicatorRow struct {
	Name   string  `json:"name"`
	Action string  `json:"action"`
	Value  float64 `json:"value"`
}

type indSummary struct {
	Buy     int `json:"buy"`
	Neutral int `json:"neutral"`
	Sell    int `json:"sell"`
	Total   int `json:"total"`
}

func summarize(rows []indicatorRow) indSummary {
	s := indSummary{Total: len(rows)}
	for _, r := range rows {
		switch bucketAction(r.Action) {
		case "buy":
			s.Buy++
		case "sell":
			s.Sell++
		default:
			s.Neutral++
		}
	}
	return s
}

// --- Wilder helpers ---

func wilderSmooth(values []float64, n int) []float64 {
	out := make([]float64, len(values))
	if len(values) < n+1 {
		copy(out, values)
		return out
	}
	sum := 0.0
	for i := 1; i <= n; i++ {
		sum += values[i]
	}
	out[n] = sum / float64(n)
	for i := n + 1; i < len(values); i++ {
		out[i] = (out[i-1]*float64(n-1) + values[i]) / float64(n)
	}
	for i := 0; i < n; i++ {
		out[i] = out[n]
	}
	return out
}

func rsiSeries(closes []float64, period int) []float64 {
	out := make([]float64, len(closes))
	if len(closes) < period+1 {
		return out
	}
	gains := make([]float64, len(closes))
	losses := make([]float64, len(closes))
	for i := 1; i < len(closes); i++ {
		d := closes[i] - closes[i-1]
		if d > 0 {
			gains[i] = d
		} else {
			losses[i] = -d
		}
	}
	avgGain := wilderSmooth(gains, period)
	avgLoss := wilderSmooth(losses, period)
	for i := range closes {
		if avgLoss[i] == 0 {
			out[i] = 100
		} else {
			rs := avgGain[i] / avgLoss[i]
			out[i] = 100 - 100/(1+rs)
		}
	}
	return out
}

func trueRanges(cs []Candle) []float64 {
	out := make([]float64, len(cs))
	for i, c := range cs {
		if i == 0 {
			out[i] = c.High - c.Low
			continue
		}
		prevClose := cs[i-1].Close
		out[i] = math.Max(c.High-c.Low, math.Max(math.Abs(c.High-prevClose), math.Abs(c.Low-prevClose)))
	}
	return out
}

func atrSeries(cs []Candle, period int) []float64 {
	tr := trueRanges(cs)
	return wilderSmooth(tr, period)
}

// adx computation returning ADX, +DI, -DI series (Wilder).
func adxSeries(cs []Candle, period int) (adx, plusDI, minusDI []float64) {
	n := len(cs)
	adx = make([]float64, n)
	plusDI = make([]float64, n)
	minusDI = make([]float64, n)
	if n < period+2 {
		return adx, plusDI, minusDI
	}
	plusDM := make([]float64, n)
	minusDM := make([]float64, n)
	for i := 1; i < n; i++ {
		up := cs[i].High - cs[i-1].High
		down := cs[i-1].Low - cs[i].Low
		if up > down && up > 0 {
			plusDM[i] = up
		}
		if down > up && down > 0 {
			minusDM[i] = down
		}
	}
	atr := atrSeries(cs, period)
	sPlus := wilderSmooth(plusDM, period)
	sMinus := wilderSmooth(minusDM, period)
	dx := make([]float64, n)
	for i := range cs {
		if atr[i] > 0 {
			plusDI[i] = 100 * sPlus[i] / atr[i]
			minusDI[i] = 100 * sMinus[i] / atr[i]
		}
		sum := plusDI[i] + minusDI[i]
		if sum > 0 {
			dx[i] = 100 * math.Abs(plusDI[i]-minusDI[i]) / sum
		}
	}
	adx = wilderSmooth(dx, period)
	return adx, plusDI, minusDI
}

func cciLast(cs []Candle, period int) float64 {
	if len(cs) < period {
		return 0
	}
	tps := make([]float64, len(cs))
	for i, c := range cs {
		tps[i] = (c.High + c.Low + c.Close) / 3
	}
	window := tps[len(tps)-period:]
	mean := 0.0
	for _, v := range window {
		mean += v
	}
	mean /= float64(period)
	md := 0.0
	for _, v := range window {
		md += math.Abs(v - mean)
	}
	md /= float64(period)
	if md == 0 {
		return 0
	}
	return (window[period-1] - mean) / (0.015 * md)
}

func stochRSILast(closes []float64, rsiPeriod, kPeriod int) float64 {
	rsi := rsiSeries(closes, rsiPeriod)
	if len(rsi) < kPeriod+1 {
		return 50
	}
	window := rsi[len(rsi)-kPeriod:]
	lo, hi := window[0], window[0]
	for _, v := range window {
		lo = math.Min(lo, v)
		hi = math.Max(hi, v)
	}
	if hi == lo {
		return 50
	}
	k := (window[len(window)-1] - lo) / (hi - lo) * 100
	// Smooth %K with a 3-period mean (the "3" in STOCH RSI 14,3,3).
	if len(rsi) >= kPeriod+3 {
		ks := make([]float64, 0, 3)
		for end := len(rsi) - 2; end <= len(rsi); end++ {
			w := rsi[end-kPeriod : end]
			l2, h2 := w[0], w[0]
			for _, v := range w {
				l2 = math.Min(l2, v)
				h2 = math.Max(h2, v)
			}
			if h2 > l2 {
				ks = append(ks, (w[len(w)-1]-l2)/(h2-l2)*100)
			} else {
				ks = append(ks, 50)
			}
		}
		if len(ks) == 3 {
			return (ks[0] + ks[1] + ks[2]) / 3
		}
	}
	return k
}

func williamsLast(cs []Candle, period int) float64 {
	if len(cs) < period {
		return -50
	}
	window := cs[len(cs)-period:]
	hi, lo := window[0].High, window[0].Low
	for _, c := range window {
		hi = math.Max(hi, c.High)
		lo = math.Min(lo, c.Low)
	}
	if hi == lo {
		return -50
	}
	return -100 * (hi - window[len(window)-1].Close) / (hi - lo)
}

func ultimateOscillator(cs []Candle) float64 {
	if len(cs) < 29 {
		return 50
	}
	bpFor := func(i int) (bp, tr float64) {
		low := math.Min(cs[i].Low, cs[i-1].Close)
		return cs[i].Close - low, math.Max(cs[i].High, cs[i-1].Close) - low
	}
	avg := func(period int) float64 {
		bp, tr := 0.0, 0.0
		for i := len(cs) - period; i < len(cs); i++ {
			b, t := bpFor(i)
			bp += b
			tr += t
		}
		if tr == 0 {
			return 0.5
		}
		return bp / tr
	}
	return 100 * (4*avg(7) + 2*avg(14) + avg(28)) / 7
}

func awesomeOscillator(cs []Candle) float64 {
	if len(cs) < 35 {
		return 0
	}
	medians := make([]float64, len(cs))
	for i, c := range cs {
		medians[i] = (c.High + c.Low) / 2
	}
	s5 := lastOf(smaSeries(medians, 5))
	s34 := lastOf(smaSeries(medians, 34))
	return s5 - s34
}

func supertrendDir(cs []Candle, period int, mult float64) string {
	if len(cs) < period+2 {
		return "none"
	}
	atr := atrSeries(cs, period)
	hl2 := make([]float64, len(cs))
	for i, c := range cs {
		hl2[i] = (c.High + c.Low) / 2
	}
	upper := make([]float64, len(cs))
	lower := make([]float64, len(cs))
	trend := make([]int, len(cs)) // 1 up, -1 down
	for i := range cs {
		basicUpper := hl2[i] + mult*atr[i]
		basicLower := hl2[i] - mult*atr[i]
		if i == 0 {
			upper[i], lower[i], trend[i] = basicUpper, basicLower, 1
			continue
		}
		if cs[i].Close > upper[i-1] {
			trend[i] = 1
		} else if cs[i].Close < lower[i-1] {
			trend[i] = -1
		} else {
			trend[i] = trend[i-1]
		}
		if trend[i] == 1 {
			lower[i] = math.Max(basicLower, lower[i-1])
			upper[i] = basicUpper
		} else {
			upper[i] = math.Min(basicUpper, upper[i-1])
			lower[i] = basicLower
		}
	}
	if trend[len(trend)-1] > 0 {
		return "up"
	}
	return "down"
}

// technicalRating computes the full rating payload for one symbol.
// ok=false when there are too few candles for the longest averages.
func (s *server) technicalRating(symbol string) (map[string]any, bool) {
	if s.db == nil {
		return nil, false
	}
	cs, err := s.db.candles(symbol, false)
	if err != nil || len(cs) < 30 {
		return nil, false
	}
	sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
	closes := closesOf(cs)
	price := closes[len(closes)-1]
	lastDate := time.Unix(cs[len(cs)-1].Time, 0).In(nepalLocation()).Format("2006-01-02")

	type avgSpec struct {
		name string
		vals []float64
	}
	specs := []avgSpec{
		{"SMA 10", smaSeries(closes, 10)},
		{"SMA 20", smaSeries(closes, 20)},
		{"SMA 30", smaSeries(closes, 30)},
		{"SMA 50", smaSeries(closes, 50)},
	}
	if len(closes) >= 100 {
		specs = append(specs, avgSpec{"SMA 100", smaSeries(closes, 100)})
	}
	if len(closes) >= 200 {
		specs = append(specs, avgSpec{"SMA 200", smaSeries(closes, 200)})
	}
	specs = append(specs,
		avgSpec{"EMA 20", emaSeries(closes, 20)},
		avgSpec{"EMA 30", emaSeries(closes, 30)},
		avgSpec{"EMA 50", emaSeries(closes, 50)},
	)
	if len(closes) >= 100 {
		specs = append(specs, avgSpec{"EMA 100", emaSeries(closes, 100)})
	}
	if len(closes) >= 200 {
		specs = append(specs, avgSpec{"EMA 200", emaSeries(closes, 200)})
	}
	specs = append(specs,
		avgSpec{"WMA 20", wmaSeries(closes, 20)},
		avgSpec{"HMA 9", hmaSeries(closes, 9)},
	)
	var averages []indicatorRow
	for _, sp := range specs {
		v := lastOf(sp.vals)
		if v > 0 {
			averages = append(averages, indicatorRow{Name: sp.name, Action: avgAction(price, v), Value: round2(v)})
		}
	}

	// Oscillators.
	var oscillators []indicatorRow
	adx, plusDI, minusDI := adxSeries(cs, 14)
	adxVal := lastOf(adx)
	adxAction := "NEUTRAL"
	if adxVal >= 25 {
		if lastOf(plusDI) >= lastOf(minusDI) {
			adxAction = "STRONG BUY"
		} else {
			adxAction = "STRONG SELL"
		}
	} else if adxVal >= 20 {
		if lastOf(plusDI) >= lastOf(minusDI) {
			adxAction = "BUY"
		} else {
			adxAction = "SELL"
		}
	}
	oscillators = append(oscillators, indicatorRow{"ADX (14)", adxAction, round2(adxVal)})

	cci := cciLast(cs, 20)
	cciAction := "NEUTRAL"
	if cci > 100 {
		cciAction = "BUY"
	} else if cci < -100 {
		cciAction = "SELL"
	}
	oscillators = append(oscillators, indicatorRow{"CCI (20)", cciAction, round2(cci)})

	// MACD
	ema12 := emaSeries(closes, 12)
	ema26 := emaSeries(closes, 26)
	macdLine := make([]float64, len(closes))
	for i := range closes {
		macdLine[i] = ema12[i] - ema26[i]
	}
	signal := emaSeries(macdLine, 9)
	macdVal := lastOf(macdLine)
	hist := macdVal - lastOf(signal)
	macdAction := "NEUTRAL"
	if hist > 0 {
		if price > 0 && hist/price*100 > 0.5 {
			macdAction = "STRONG BUY"
		} else {
			macdAction = "BUY"
		}
	} else if hist < 0 {
		if price > 0 && -hist/price*100 > 0.5 {
			macdAction = "STRONG SELL"
		} else {
			macdAction = "SELL"
		}
	}
	oscillators = append(oscillators, indicatorRow{"MACD (12,26,9)", macdAction, round2(macdVal)})

	rsi := lastOf(rsiSeries(closes, 14))
	rsiAction := "NEUTRAL"
	switch {
	case rsi < 30:
		rsiAction = "STRONG BUY"
	case rsi < 45:
		rsiAction = "BUY"
	case rsi > 70:
		rsiAction = "STRONG SELL"
	case rsi > 55:
		rsiAction = "SELL"
	}
	oscillators = append(oscillators, indicatorRow{"RSI (14)", rsiAction, round2(rsi)})

	srsi := stochRSILast(closes, 14, 14)
	srsiAction := "NEUTRAL"
	switch {
	case srsi < 20:
		srsiAction = "STRONG BUY"
	case srsi < 40:
		srsiAction = "BUY"
	case srsi > 80:
		srsiAction = "STRONG SELL"
	case srsi > 60:
		srsiAction = "SELL"
	}
	oscillators = append(oscillators, indicatorRow{"STOCH RSI (14,3,3)", srsiAction, round2(srsi)})

	uo := ultimateOscillator(cs)
	uoAction := "NEUTRAL"
	if uo > 65 {
		uoAction = "BUY"
	} else if uo < 35 {
		uoAction = "SELL"
	}
	oscillators = append(oscillators, indicatorRow{"ULT OSC (7, 14, 28)", uoAction, round2(uo)})

	wr := williamsLast(cs, 14)
	wrAction := "NEUTRAL"
	if wr < -80 {
		wrAction = "BUY"
	} else if wr > -20 {
		wrAction = "SELL"
	}
	oscillators = append(oscillators, indicatorRow{"WILL % (14)", wrAction, round2(wr)})

	dmiVal := lastOf(minusDI) - lastOf(plusDI)
	dmiAction := "NEUTRAL"
	if dmiVal > 5 {
		dmiAction = "SELL"
	} else if dmiVal < -5 {
		dmiAction = "BUY"
	}
	oscillators = append(oscillators, indicatorRow{"DMI (14)", dmiAction, round2(dmiVal)})

	roc := 0.0
	if len(closes) > 10 && closes[len(closes)-11] > 0 {
		roc = (price - closes[len(closes)-11]) / closes[len(closes)-11] * 100
	}
	rocAction := "NEUTRAL"
	if roc > 1 {
		rocAction = "BUY"
	} else if roc < -1 {
		rocAction = "SELL"
	}
	oscillators = append(oscillators, indicatorRow{"ROC (10)", rocAction, round2(roc)})

	ao := awesomeOscillator(cs)
	aoAction := "NEUTRAL"
	if ao > 0 {
		if price > 0 && ao/price*100 > 0.5 {
			aoAction = "STRONG BUY"
		} else {
			aoAction = "BUY"
		}
	} else if ao < 0 {
		if price > 0 && -ao/price*100 > 0.5 {
			aoAction = "STRONG SELL"
		} else {
			aoAction = "SELL"
		}
	}
	oscillators = append(oscillators, indicatorRow{"AO", aoAction, round2(ao)})

	hma9 := lastOf(hmaSeries(closes, 9))
	oscillators = append(oscillators, indicatorRow{"HMA (9)", avgAction(price, hma9), round2(hma9)})

	name := symbol
	if st, ok := s.stockBySymbol(symbol); ok && st.Name != "" {
		name = st.Name
	}
	return map[string]any{
		"symbol":            symbol,
		"name":              name,
		"date":              lastDate + "T00:00:00",
		"averages":          averages,
		"averageSummary":    summarize(averages),
		"oscillators":       oscillators,
		"oscillatorSummary": summarize(oscillators),
	}, true
}

func round2(v float64) float64 {
	return math.Round(v*100) / 100
}
