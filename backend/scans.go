package main

// Computed Traders Zone scans and player/relative-strength rankings.
//
// The original app serves these from its `data/api/ps/...` scan endpoints.
// Here they are computed from our own SQLite data — daily candles for the
// technical scans, floorsheet trades for Player Choices — so the backend
// stays independent of the aggregator. Every computed response is labelled
// derived:true with a note describing the rule.

import (
	"math"
	"net/http"
	"sort"
)

// candleStats bundles the indicators one scan row needs.
type candleStats struct {
	Close   float64
	Ret5    float64 // %
	Ret20   float64 // %
	RSI14   float64
	SMA50   float64
	SMA150  float64
	SMA200  float64
	High52w float64
	Low52w  float64
	Pos52w  float64 // 0..1 position inside52w range
	OK      bool
}

func sma(closes []float64, n int) float64 {
	if len(closes) < n || n <= 0 {
		return 0
	}
	sum := 0.0
	for _, c := range closes[len(closes)-n:] {
		sum += c
	}
	return sum / float64(n)
}

// rsi14 is Wilder's RSI over the full close series (14 periods).
func rsi14(closes []float64) float64 {
	if len(closes) < 15 {
		return 0
	}
	gain, loss := 0.0, 0.0
	for i := 1; i <= 14; i++ {
		d := closes[i] - closes[i-1]
		if d > 0 {
			gain += d
		} else {
			loss -= d
		}
	}
	gain /= 14
	loss /= 14
	for i := 15; i < len(closes); i++ {
		d := closes[i] - closes[i-1]
		up, down := 0.0, 0.0
		if d > 0 {
			up = d
		} else {
			down = -d
		}
		gain = (gain*13 + up) / 14
		loss = (loss*13 + down) / 14
	}
	if loss == 0 {
		return 100
	}
	rs := gain / loss
	return 100 - 100/(1+rs)
}

func pctChange(from, to float64) float64 {
	if from <= 0 {
		return 0
	}
	return (to - from) / from * 100
}

func (s *server) candleStatsFor(symbol string) candleStats {
	if s.db == nil {
		return candleStats{}
	}
	cs, err := s.db.candles(symbol, false)
	if err != nil || len(cs) < 21 {
		return candleStats{}
	}
	closes := make([]float64, len(cs))
	for i, c := range cs {
		closes[i] = c.Close
	}
	last := closes[len(closes)-1]
	st := candleStats{
		Close:  last,
		Ret5:   pctChange(closes[len(closes)-6], last),
		Ret20:  pctChange(closes[len(closes)-21], last),
		RSI14:  rsi14(closes),
		SMA50:  sma(closes, 50),
		SMA150: sma(closes, 150),
		SMA200: sma(closes, 200),
		OK:     true,
	}
	window := closes
	if len(window) > 252 {
		window = window[len(window)-252:]
	}
	st.High52w, st.Low52w = window[0], window[0]
	for _, c := range window {
		if c > st.High52w {
			st.High52w = c
		}
		if c < st.Low52w {
			st.Low52w = c
		}
	}
	if st.High52w > st.Low52w {
		st.Pos52w = (last - st.Low52w) / (st.High52w - st.Low52w)
	}
	return st
}

type scanRow struct {
	stock Stock
	stats candleStats
}

// scanDef filters and sorts candidate rows.
type scanDef func(rows []scanRow, stocks []Stock) []scanRow

func (s *server) writeScan(w http.ResponseWriter, title string, def scanDef) {
	allStocks, err := s.allStocks()
	if err != nil || len(allStocks) == 0 {
		writeJSON(w, http.StatusOK, map[string]any{"title": title, "count": 0, "stocks": []ToolStock{}, "derived": true, "note": "No stored candles available."})
		return
	}
	rows := make([]scanRow, 0, len(allStocks))
	for _, st := range allStocks {
		cs := s.candleStatsFor(st.Symbol)
		if !cs.OK {
			cs.Close = st.LTP
			// Quote-only fallback keeps steady-compounder style scans
			// working for symbols without stored candles.
			cs.OK = st.LTP > 0
		}
		if cs.OK {
			rows = append(rows, scanRow{stock: st, stats: cs})
		}
	}
	matched := def(rows, allStocks)
	if matched == nil {
		matched = []scanRow{}
	}
	out := make([]ToolStock, 0, len(matched))
	for _, r := range matched {
		out = append(out, ToolStock{
			Symbol: r.stock.Symbol, Name: r.stock.Name, IconURL: r.stock.IconURL,
			LTP: r.stock.LTP, Change: r.stock.Change, ChangePercent: r.stock.ChangePercent,
			Sector: r.stock.Sector,
			Extra: map[string]any{
				"rsi":          math.Round(r.stats.RSI14*100) / 100,
				"ret5pct":      math.Round(r.stats.Ret5*100) / 100,
				"ret20pct":     math.Round(r.stats.Ret20*100) / 100,
				"sma50":        math.Round(r.stats.SMA50*100) / 100,
				"sma200":       math.Round(r.stats.SMA200*100) / 100,
				"pos52w":       math.Round(r.stats.Pos52w*1000) / 1000,
				"oneYearYield": r.stock.OneYearYield,
			},
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"title": title, "count": len(out), "stocks": out,
		"derived": true,
		"note":    "Computed from stored daily candles (indicators: RSI14, SMA50/150/200, 20-day return, 52-week position).",
	})
}

func sortScans(rows []scanRow, less func(a, b scanRow) bool) []scanRow {
	sort.SliceStable(rows, func(i, j int) bool { return less(rows[i], rows[j]) })
	return rows
}

func scanBuyTheDip(rows []scanRow, _ []Stock) []scanRow {
	var out []scanRow
	for _, r := range rows {
		if r.stats.RSI14 > 0 && r.stats.RSI14 < 40 && (r.stats.SMA200 == 0 || r.stats.Close > r.stats.SMA200*0.85) {
			out = append(out, r)
		}
	}
	return sortScans(out, func(a, b scanRow) bool { return a.stats.RSI14 < b.stats.RSI14 })
}

func scanMomentum(rows []scanRow, _ []Stock) []scanRow {
	var out []scanRow
	for _, r := range rows {
		if r.stats.SMA50 > 0 && r.stats.Close > r.stats.SMA50 && r.stats.Ret20 > 0 {
			out = append(out, r)
		}
	}
	return sortScans(out, func(a, b scanRow) bool { return a.stats.Ret20 > b.stats.Ret20 })
}

func scanRSI(rows []scanRow, _ []Stock) []scanRow {
	var out []scanRow
	for _, r := range rows {
		if r.stats.RSI14 > 0 && (r.stats.RSI14 <= 30 || r.stats.RSI14 >= 70) {
			out = append(out, r)
		}
	}
	return sortScans(out, func(a, b scanRow) bool { return a.stats.RSI14 < b.stats.RSI14 })
}

func scanStage2(rows []scanRow, _ []Stock) []scanRow {
	var out []scanRow
	for _, r := range rows {
		if r.stats.SMA150 > 0 && r.stats.SMA200 > 0 && r.stats.Close > r.stats.SMA150 && r.stats.Close > r.stats.SMA200 && r.stats.Pos52w >= 0.75 {
			out = append(out, r)
		}
	}
	return sortScans(out, func(a, b scanRow) bool { return a.stats.Pos52w > b.stats.Pos52w })
}

func scanSteady(rows []scanRow, _ []Stock) []scanRow {
	out := append([]scanRow{}, rows...)
	filtered := out[:0]
	for _, r := range out {
		if r.stock.OneYearYield >= 4 {
			filtered = append(filtered, r)
		}
	}
	return sortScans(filtered, func(a, b scanRow) bool { return a.stock.OneYearYield > b.stock.OneYearYield })
}

func scanStrongTrends(rows []scanRow, _ []Stock) []scanRow {
	var out []scanRow
	for _, r := range rows {
		if r.stats.SMA50 > 0 && r.stats.SMA200 > 0 && r.stats.Close > r.stats.SMA50 && r.stats.SMA50 > r.stats.SMA200 && r.stats.Ret20 > 5 {
			out = append(out, r)
		}
	}
	return sortScans(out, func(a, b scanRow) bool { return a.stats.Ret20 > b.stats.Ret20 })
}

func scanTurnarounds(rows []scanRow, _ []Stock) []scanRow {
	var out []scanRow
	for _, r := range rows {
		if r.stats.RSI14 > 0 && r.stats.RSI14 < 45 && r.stats.Ret5 > 0 {
			out = append(out, r)
		}
	}
	return sortScans(out, func(a, b scanRow) bool { return a.stats.Ret5 > b.stats.Ret5 })
}

// writeRelativeStrength ranks 20-day returns against the market median.
func (s *server) writeRelativeStrength(w http.ResponseWriter) {
	allStocks, _ := s.allStocks()
	type rsRow struct {
		stock Stock
		ret20 float64
	}
	var rows []rsRow
	var rets []float64
	for _, st := range allStocks {
		cs := s.candleStatsFor(st.Symbol)
		if cs.OK {
			rows = append(rows, rsRow{st, cs.Ret20})
			rets = append(rets, cs.Ret20)
		}
	}
	if len(rets) == 0 {
		writeJSON(w, http.StatusOK, map[string]any{"title": "Relative Strength", "count": 0, "stocks": []ToolStock{}, "derived": true, "note": "No stored candles available."})
		return
	}
	sort.Float64s(rets)
	median := rets[len(rets)/2]
	sort.Slice(rows, func(i, j int) bool { return rows[i].ret20 > rows[j].ret20 })
	if len(rows) > 100 {
		rows = rows[:100]
	}
	out := make([]ToolStock, 0, len(rows))
	for _, r := range rows {
		out = append(out, ToolStock{
			Symbol: r.stock.Symbol, Name: r.stock.Name, IconURL: r.stock.IconURL,
			LTP: r.stock.LTP, Change: r.stock.Change, ChangePercent: r.stock.ChangePercent,
			Sector: r.stock.Sector,
			Extra: map[string]any{
				"ret20pct":       math.Round(r.ret20*100) / 100,
				"rsVsMarketPct":  math.Round((r.ret20-median)*100) / 100,
				"marketMedian20": math.Round(median*100) / 100,
			},
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"title": "Relative Strength", "count": len(out), "stocks": out,
		"derived": true,
		"note":    "20-day return minus the market median 20-day return, computed from stored daily candles.",
	})
}

// writePlayerChoices ranks symbols by turnover concentrated with the
// day's biggest brokers (the "players"), from stored floorsheet trades.
func (s *server) writePlayerChoices(w http.ResponseWriter) {
	empty := func(note string) {
		writeJSON(w, http.StatusOK, map[string]any{"title": "Player Choices", "count": 0, "stocks": []ToolStock{}, "derived": true, "note": note})
	}
	if s.db == nil {
		empty("No stored floorsheet trades available.")
		return
	}
	date := s.db.latestTradeDate()
	trades, err := s.db.tradesForDate(date)
	if err != nil || len(trades) == 0 {
		empty("No stored floorsheet trades available.")
		return
	}
	// Top-10 brokers by total traded amount that day.
	brokerAmount := map[int]float64{}
	for _, t := range trades {
		brokerAmount[t.BuyerID] += t.Amount
		brokerAmount[t.SellerID] += t.Amount
	}
	type kvAmt struct {
		id  int
		amt float64
	}
	var brokers []kvAmt
	for id, amt := range brokerAmount {
		brokers = append(brokers, kvAmt{id, amt})
	}
	sort.Slice(brokers, func(i, j int) bool { return brokers[i].amt > brokers[j].amt })
	players := map[int]bool{}
	for i := 0; i < len(brokers) && i < 10; i++ {
		players[brokers[i].id] = true
	}
	// Per-symbol player turnover and share.
	type agg struct {
		playerAmt float64
		totalAmt  float64
	}
	bySymbol := map[string]*agg{}
	for _, t := range trades {
		a := bySymbol[t.Symbol]
		if a == nil {
			a = &agg{}
			bySymbol[t.Symbol] = a
		}
		a.totalAmt += t.Amount
		// Count each contract once even when both sides are players,
		// otherwise the concentration share can exceed 100%.
		if players[t.BuyerID] || players[t.SellerID] {
			a.playerAmt += t.Amount
		}
	}
	stocksBySymbol := map[string]Stock{}
	allStocks, _ := s.allStocks()
	for _, st := range allStocks {
		stocksBySymbol[st.Symbol] = st
	}
	type row struct {
		stock Stock
		share float64
		amt   float64
	}
	var rows []row
	for sym, a := range bySymbol {
		st, ok := stocksBySymbol[sym]
		if !ok || a.totalAmt <= 0 {
			continue
		}
		rows = append(rows, row{st, a.playerAmt / a.totalAmt * 100, a.playerAmt})
	}
	sort.Slice(rows, func(i, j int) bool {
		if rows[i].share == rows[j].share {
			return rows[i].amt > rows[j].amt
		}
		return rows[i].share > rows[j].share
	})
	if len(rows) > 100 {
		rows = rows[:100]
	}
	out := make([]ToolStock, 0, len(rows))
	for _, r := range rows {
		out = append(out, ToolStock{
			Symbol: r.stock.Symbol, Name: r.stock.Name, IconURL: r.stock.IconURL,
			LTP: r.stock.LTP, Change: r.stock.Change, ChangePercent: r.stock.ChangePercent,
			Sector: r.stock.Sector,
			Extra: map[string]any{
				"playerTurnover": math.Round(r.amt),
				"playerSharePct": math.Round(r.share*100) / 100,
				"tradeDate":      date,
			},
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"title": "Player Choices", "count": len(out), "stocks": out,
		"derived": true,
		"note":    "Turnover concentration with the day's top-10 brokers, computed from stored floorsheet trades.",
	})
}
