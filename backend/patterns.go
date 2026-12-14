package main

// Candlestick pattern detection over stored daily candles.
//
// Detects formations on the latest session using conventional definitions
// (documented in docs/calculations.md). Trend context uses the 10 candles
// before the pattern. Output shape matches the original's
// candlestick-patterns payload: groups[{type,pattern,summary,image,count,
// stocks[{symbol,name,iconUrl,ltp,change,changePercent,high,low}]}].

import (
	"math"
	"sort"
	"time"
)

type patternDef struct {
	name    string
	typ     string // bullish | bearish | indecision
	summary string
	detect  func(cs []Candle) bool
}

func candleBody(c Candle) float64  { return math.Abs(c.Close - c.Open) }
func candleRange(c Candle) float64 { return c.High - c.Low }
func isBull(c Candle) bool         { return c.Close >= c.Open }
func isBear(c Candle) bool         { return c.Close < c.Open }
func upperShadow(c Candle) float64 { return c.High - math.Max(c.Open, c.Close) }
func lowerShadow(c Candle) float64 { return math.Min(c.Open, c.Close) - c.Low }

func trendBefore(cs []Candle, idx int) int {
	// 1 up, -1 down, 0 flat — compares close at idx-1 vs idx-6.
	if idx < 6 {
		return 0
	}
	a, b := cs[idx-1].Close, cs[idx-6].Close
	if b == 0 {
		return 0
	}
	chg := (a - b) / b * 100
	if chg > 1 {
		return 1
	}
	if chg < -1 {
		return -1
	}
	return 0
}

var patternDefs = []patternDef{
	{name: "Bullish Engulfing", typ: "bullish", summary: "A two-candle pattern where a small bearish candle is completely covered by a larger bullish candle, indicating a strong shift from selling to buying pressure and a potential trend reversal.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		p, c := cs[n-2], cs[n-1]
		return isBear(p) && isBull(c) && c.Open <= p.Close && c.Close >= p.Open && candleBody(c) > candleBody(p)
	}},
	{name: "Bearish Engulfing", typ: "bearish", summary: "A two-candle pattern where a small bullish candle is completely covered by a larger bearish candle, signalling selling pressure overwhelming buyers.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		p, c := cs[n-2], cs[n-1]
		return isBull(p) && isBear(c) && c.Open >= p.Close && c.Close <= p.Open && candleBody(c) > candleBody(p)
	}},
	{name: "Bullish Harami", typ: "bullish", summary: "A small bullish candle inside the body of a preceding large bearish candle, suggesting selling momentum may be stalling.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		p, c := cs[n-2], cs[n-1]
		return isBear(p) && isBull(c) && c.Open >= p.Close && c.Close <= p.Open && candleBody(c) < candleBody(p)
	}},
	{name: "Bearish Harami", typ: "bearish", summary: "A small bearish candle inside the body of a preceding large bullish candle, suggesting buying momentum may be stalling.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		p, c := cs[n-2], cs[n-1]
		return isBull(p) && isBear(c) && c.Open <= p.Close && c.Close >= p.Open && candleBody(c) < candleBody(p)
	}},
	{name: "Piercing Pattern", typ: "bullish", summary: "A bullish candle opens below the previous low and closes above the midpoint of the prior bearish body, hinting at a reversal.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		p, c := cs[n-2], cs[n-1]
		if !isBear(p) || !isBull(c) {
			return false
		}
		mid := (p.Open + p.Close) / 2
		return c.Open < p.Low && c.Close > mid && c.Close < p.Open
	}},
	{name: "Dark Cloud Cover", typ: "bearish", summary: "A bearish candle opens above the previous high and closes below the midpoint of the prior bullish body, hinting at a reversal.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		p, c := cs[n-2], cs[n-1]
		if !isBull(p) || !isBear(c) {
			return false
		}
		mid := (p.Open + p.Close) / 2
		return c.Open > p.High && c.Close < mid && c.Close > p.Open
	}},
	{name: "Morning Star", typ: "bullish", summary: "A three-candle reversal: a long bearish candle, a small-bodied middle candle, then a bullish candle closing back into the first body.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 3 {
			return false
		}
		a, b, c := cs[n-3], cs[n-2], cs[n-1]
		mid := (a.Open + a.Close) / 2
		return isBear(a) && candleBody(a) > 0 && candleBody(b) < candleBody(a)*0.6 && isBull(c) && c.Close > mid
	}},
	{name: "Evening Star", typ: "bearish", summary: "A three-candle reversal: a long bullish candle, a small-bodied middle candle, then a bearish candle closing back into the first body.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 3 {
			return false
		}
		a, b, c := cs[n-3], cs[n-2], cs[n-1]
		mid := (a.Open + a.Close) / 2
		return isBull(a) && candleBody(a) > 0 && candleBody(b) < candleBody(a)*0.6 && isBear(c) && c.Close < mid
	}},
	{name: "Three White Soldiers", typ: "bullish", summary: "Three consecutive long bullish candles each closing higher than the last, showing sustained buying pressure.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 3 {
			return false
		}
		a, b, c := cs[n-3], cs[n-2], cs[n-1]
		return isBull(a) && isBull(b) && isBull(c) && b.Close > a.Close && c.Close > b.Close &&
			b.Open >= a.Open && c.Open >= b.Open
	}},
	{name: "Three Black Crows", typ: "bearish", summary: "Three consecutive long bearish candles each closing lower than the last, showing sustained selling pressure.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 3 {
			return false
		}
		a, b, c := cs[n-3], cs[n-2], cs[n-1]
		return isBear(a) && isBear(b) && isBear(c) && b.Close < a.Close && c.Close < b.Close &&
			b.Open <= a.Open && c.Open <= b.Open
	}},
	{name: "Hammer", typ: "bullish", summary: "A candle with a long lower shadow and small upper shadow after a decline, suggesting sellers are losing control.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && lowerShadow(c) >= 2*candleBody(c) && upperShadow(c) <= 0.1*r && trendBefore(cs, n-1) <= 0
	}},
	{name: "Hanging Man", typ: "bearish", summary: "A hammer-shaped candle after an advance — the long lower shadow shows sellers probing, a possible top warning.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && lowerShadow(c) >= 2*candleBody(c) && upperShadow(c) <= 0.1*r && trendBefore(cs, n-1) > 0
	}},
	{name: "Shooting Star", typ: "bearish", summary: "A candle with a long upper shadow and small lower shadow after an advance, suggesting buyers failed to hold gains.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && upperShadow(c) >= 2*candleBody(c) && lowerShadow(c) <= 0.1*r && trendBefore(cs, n-1) >= 0
	}},
	{name: "Inverted Hammer", typ: "bullish", summary: "A candle with a long upper shadow after a decline; buyers probed higher and may be attempting a bottom.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && upperShadow(c) >= 2*candleBody(c) && lowerShadow(c) <= 0.1*r && trendBefore(cs, n-1) < 0
	}},
	{name: "Doji", typ: "indecision", summary: "Open and close are nearly equal — indecision between buyers and sellers at this level.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 1 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && candleBody(c) <= 0.1*r
	}},
	{name: "Dragonfly Doji", typ: "bullish", summary: "A doji with a long lower shadow: sellers pushed price down but buyers recovered it to the open by the close.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 1 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && candleBody(c) <= 0.1*r && lowerShadow(c) >= 0.6*r
	}},
	{name: "Gravestone Doji", typ: "bearish", summary: "A doji with a long upper shadow: buyers pushed price up but sellers forced it back to the open by the close.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 1 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && candleBody(c) <= 0.1*r && upperShadow(c) >= 0.6*r
	}},
	{name: "Long Legged Doji", typ: "indecision", summary: "A doji with long shadows on both sides — strong two-way indecision.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 1 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && candleBody(c) <= 0.1*r && upperShadow(c) >= 0.3*r && lowerShadow(c) >= 0.3*r
	}},
	{name: "Spinning Top", typ: "indecision", summary: "A small body with shadows on both sides, showing hesitation after the prior move.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 1 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && candleBody(c) <= 0.3*r && candleBody(c) > 0.1*r
	}},
	{name: "Bullish Marubozu", typ: "bullish", summary: "A full-bodied bullish candle with little/no shadows — buyers controlled the session start to finish.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 1 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && isBull(c) && candleBody(c) >= 0.9*r
	}},
	{name: "Bearish Marubozu", typ: "bearish", summary: "A full-bodied bearish candle with little/no shadows — sellers controlled the session start to finish.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 1 {
			return false
		}
		c := cs[n-1]
		r := candleRange(c)
		return r > 0 && isBear(c) && candleBody(c) >= 0.9*r
	}},
	{name: "Tweezer Bottom", typ: "bullish", summary: "Two sessions print nearly identical lows after a decline, marking a potential support level.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		a, b := cs[n-2], cs[n-1]
		if a.Low == 0 {
			return false
		}
		return math.Abs(a.Low-b.Low)/a.Low <= 0.002 && trendBefore(cs, n-2) < 0
	}},
	{name: "Tweezer Top", typ: "bearish", summary: "Two sessions print nearly identical highs after an advance, marking potential resistance.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		a, b := cs[n-2], cs[n-1]
		if a.High == 0 {
			return false
		}
		return math.Abs(a.High-b.High)/a.High <= 0.002 && trendBefore(cs, n-2) > 0
	}},
	{name: "Rising Window", typ: "bullish", summary: "Price gaps up leaving an unfilled window between consecutive ranges — bullish energy.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		a, b := cs[n-2], cs[n-1]
		return b.Low > a.High && a.High > 0
	}},
	{name: "Falling Window", typ: "bearish", summary: "Price gaps down leaving an unfilled window between consecutive ranges — bearish energy.", detect: func(cs []Candle) bool {
		n := len(cs)
		if n < 2 {
			return false
		}
		a, b := cs[n-2], cs[n-1]
		return b.High < a.Low && a.Low > 0
	}},
}

type patternStock struct {
	Symbol        string  `json:"symbol"`
	Name          string  `json:"name"`
	IconURL       string  `json:"iconUrl"`
	LTP           float64 `json:"ltp"`
	Change        float64 `json:"change"`
	ChangePercent float64 `json:"changePercent"`
	High          float64 `json:"high"`
	Low           float64 `json:"low"`
}

type patternGroup struct {
	Type    string         `json:"type"`
	Pattern string         `json:"pattern"`
	Summary string         `json:"summary"`
	Image   string         `json:"image"`
	Count   int            `json:"count"`
	Stocks  []patternStock `json:"stocks"`
}

// computedCandlestickPatterns runs every detector over stored candles.
func (s *server) computedCandlestickPatterns() ([]patternGroup, bool) {
	if s.db == nil {
		return nil, false
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		return nil, false
	}
	groups := make([]patternGroup, 0, len(patternDefs))
	byDef := make(map[string][]patternStock, len(patternDefs))
	for _, st := range stocks {
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil || len(cs) < 6 {
			continue
		}
		sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
		last := cs[len(cs)-1]
		if last.Volume <= 0 && st.Volume > 0 {
			// illiquid name with no trade on the last candle date
			continue
		}
		for _, def := range patternDefs {
			if def.detect(cs) {
				byDef[def.name] = append(byDef[def.name], patternStock{
					Symbol: st.Symbol, Name: st.Name, IconURL: st.IconURL,
					LTP: st.LTP, Change: st.Change, ChangePercent: st.ChangePercent,
					High: last.High, Low: last.Low,
				})
			}
		}
	}
	found := false
	for _, def := range patternDefs {
		list := byDef[def.name]
		if len(list) == 0 {
			continue
		}
		found = true
		if len(list) > 60 {
			list = list[:60]
		}
		groups = append(groups, patternGroup{
			Type: def.typ, Pattern: def.name, Summary: def.summary, Image: "",
			Count: len(byDef[def.name]), Stocks: list,
		})
	}
	if !found {
		return nil, false
	}
	date := ""
	if len(stocks) > 0 {
		if cs, err := s.db.candles(stocks[0].Symbol, false); err == nil && len(cs) > 0 {
			last := cs[len(cs)-1]
			date = timeUnixDate(last.Time)
		}
	}
	_ = date
	return groups, true
}

func timeUnixDate(ts int64) string {
	return time.Unix(ts, 0).In(nepalLocation()).Format("2006-01-02")
}
