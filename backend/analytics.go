package main

// Floorsheet analytics, fundamentals helpers, index history and backtesting
// — all computed from SQLite (trades / candles / stored sections).
// Definitions are documented in docs/calculations.md.

import (
	"encoding/json"
	"math"
	"net/http"
	"sort"
	"strconv"
	"strings"
	"time"
)

// ---------- broker analytics (from stored trades) ----------

type brokerAgg struct {
	BrokerID   int     `json:"brokerId"`
	BrokerCode string  `json:"brokerCode"`
	Name       string  `json:"name"`
	BuyQty     int64   `json:"buyQty"`
	SellQty    int64   `json:"sellQty"`
	BuyAmount  float64 `json:"buyAmount"`
	SellAmount float64 `json:"sellAmount"`
	NetAmount  float64 `json:"netAmount"`
	NetQty     int64   `json:"netQty"`
	Trades     int     `json:"trades"`
	Symbols    int     `json:"symbols"`
}

func (s *server) brokerAggregates(date string) ([]brokerAgg, string, error) {
	if s.db == nil {
		return nil, "", errNoDB
	}
	if date == "" {
		date = s.db.latestTradeDate()
	}
	trades, err := s.db.tradesForDate(date)
	if err != nil {
		return nil, date, err
	}
	byBroker := map[int]*brokerAgg{}
	symbolSet := map[int]map[string]bool{}
	name := func(id int, stored string) string {
		if stored != "" {
			return stored
		}
		return "Broker " + strconv.Itoa(id)
	}
	for _, t := range trades {
		for _, side := range []struct {
			id  int
			nm  string
			buy bool
			qty int64
			amt float64
		}{
			{t.BuyerID, t.BuyerName, true, t.Qty, t.Amount},
			{t.SellerID, t.SellerName, false, t.Qty, t.Amount},
		} {
			a := byBroker[side.id]
			if a == nil {
				a = &brokerAgg{BrokerID: side.id, BrokerCode: strconv.Itoa(side.id), Name: name(side.id, side.nm)}
				byBroker[side.id] = a
				symbolSet[side.id] = map[string]bool{}
			}
			if a.Name == "Broker "+strconv.Itoa(side.id) && side.nm != "" {
				a.Name = side.nm
			}
			if side.buy {
				a.BuyQty += side.qty
				a.BuyAmount += side.amt
			} else {
				a.SellQty += side.qty
				a.SellAmount += side.amt
			}
			a.Trades++
			symbolSet[side.id][t.Symbol] = true
		}
	}
	out := make([]brokerAgg, 0, len(byBroker))
	for id, a := range byBroker {
		a.NetAmount = a.BuyAmount - a.SellAmount
		a.NetQty = a.BuyQty - a.SellQty
		a.Symbols = len(symbolSet[id])
		out = append(out, *a)
	}
	return out, date, nil
}

var errNoDB = &simpleError{"sqlite store unavailable"}

type simpleError struct{ s string }

func (e *simpleError) Error() string { return e.s }

// handleFloorsheetAnalytics serves broker-summary / accumulation /
// distribution / aggressive-holdings / favourites computed from trades.
func (s *server) handleFloorsheetAnalytics(w http.ResponseWriter, r *http.Request) {
	kind := normalizeToolName(r.PathValue("kind"))
	aggs, date, err := s.brokerAggregates(strings.TrimSpace(r.URL.Query().Get("date")))
	if err != nil {
		writeError(w, http.StatusBadGateway, "trades unavailable")
		return
	}
	if len(aggs) == 0 {
		writeJSON(w, http.StatusOK, map[string]any{"kind": kind, "date": date, "derived": true, "brokers": []brokerAgg{}, "count": 0})
		return
	}
	switch kind {
	case "broker-summary", "summary":
		sort.Slice(aggs, func(i, j int) bool {
			return aggs[i].BuyAmount+aggs[i].SellAmount > aggs[j].BuyAmount+aggs[j].SellAmount
		})
	case "accumulation":
		sort.Slice(aggs, func(i, j int) bool { return aggs[i].NetAmount > aggs[j].NetAmount })
		filtered := aggs[:0]
		for _, a := range aggs {
			if a.NetAmount > 0 {
				filtered = append(filtered, a)
			}
		}
		aggs = filtered
	case "distribution":
		sort.Slice(aggs, func(i, j int) bool { return aggs[i].NetAmount < aggs[j].NetAmount })
		filtered := aggs[:0]
		for _, a := range aggs {
			if a.NetAmount < 0 {
				filtered = append(filtered, a)
			}
		}
		aggs = filtered
	case "aggressive-holdings":
		sort.Slice(aggs, func(i, j int) bool {
			ai := math.Abs(float64(aggs[i].NetQty))
			aj := math.Abs(float64(aggs[j].NetQty))
			return ai > aj
		})
	case "broker-favourites", "favourites":
		sort.Slice(aggs, func(i, j int) bool { return aggs[i].Symbols > aggs[j].Symbols })
	default:
		writeError(w, http.StatusNotFound, "unknown analytics kind: "+kind)
		return
	}
	if len(aggs) > 100 {
		aggs = aggs[:100]
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"kind": kind, "date": date, "derived": true,
		"note":    "Computed from stored floorsheet trades for the date (buy/sell broker aggregates).",
		"count":   len(aggs),
		"brokers": aggs,
	})
}

// ---------- fundamentals helpers ----------

var fundamentalKeyLabels = map[string]string{
	"eps": "EPS", "eps_a": "EPS (Annualised)", "dps": "DPS", "net_worth": "Net Worth",
	"dps_pe": "DPS/PE", "roe": "ROE %", "roa": "ROA %", "net_profit": "Net Profit",
	"operating_profit": "Operating Profit", "distributable_profit": "Distributable Profit",
	"net_dps_profit": "Net DPS Profit", "paidup_capital": "Paid-up Capital",
	"reserve": "Reserve", "reserve_surplus": "Reserve & Surplus", "retained_earning": "Retained Earning",
	"total_equity": "Total Equity", "total_assets": "Total Assets", "total_liabilities": "Total Liabilities",
	"deposit": "Deposit", "loan": "Loan", "loan_and_advance_bfi": "Loan & Advance (BFI)",
	"npl": "NPL %", "capital_fund_to_rwa": "Capital Fund / RWA %", "cd_ratio": "C-D Ratio %",
	"base_rate": "Base Rate %", "cost_of_fund": "Cost of Fund %", "interest_spread": "Interest Spread %",
	"net_interest_income": "Net Interest Income", "net_fee_commission_income": "Net Fee & Commission Income",
	"cash": "Cash",
}

type fundamentalQuarter struct {
	FiscalYear string             `json:"fiscalYear"`
	Quarter    string             `json:"quarter"`
	Values     map[string]float64 `json:"values"`
}

func (s *server) fundamentalsFor(symbol string) []fundamentalQuarter {
	if s.db == nil {
		return nil
	}
	raw, ok := s.db.section(symbol, "fundamentals")
	if !ok {
		return nil
	}
	var quarters []fundamentalQuarter
	if json.Unmarshal(raw, &quarters) != nil {
		return nil
	}
	return quarters
}

func (s *server) handleFundamentals(w http.ResponseWriter, r *http.Request) {
	symbol := strings.ToUpper(strings.TrimSpace(r.PathValue("symbol")))
	quarters := s.fundamentalsFor(symbol)
	if quarters == nil {
		writeError(w, http.StatusNotFound, "no fundamentals for symbol")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"symbol": symbol, "quarters": quarters})
}

func (s *server) handleFundamentalKeys(w http.ResponseWriter, r *http.Request) {
	keys := make([]map[string]string, 0, len(fundamentalKeyLabels))
	seen := map[string]bool{}
	for k, label := range fundamentalKeyLabels {
		keys = append(keys, map[string]string{"key": k, "label": label})
		seen[k] = true
	}
	// Include any extra keys present in stored fundamentals so the client
	// table can show every series the data carries.
	if s.db != nil {
		if stocks, err := s.db.allStocks(); err == nil {
			for _, st := range stocks {
				for _, q := range s.fundamentalsFor(st.Symbol) {
					for k := range q.Values {
						if !seen[k] {
							seen[k] = true
							keys = append(keys, map[string]string{"key": k, "label": k})
						}
					}
				}
				if len(keys) > 300 {
					break
				}
			}
		}
	}
	sort.Slice(keys, func(i, j int) bool { return keys[i]["key"] < keys[j]["key"] })
	writeJSON(w, http.StatusOK, map[string]any{"keys": keys})
}

func (s *server) handleIndustryAverage(w http.ResponseWriter, r *http.Request) {
	symbol := strings.ToUpper(strings.TrimSpace(r.URL.Query().Get("symbol")))
	if symbol == "" {
		symbol = strings.ToUpper(strings.TrimSpace(r.PathValue("symbol")))
	}
	st, ok := s.stockBySymbol(symbol)
	if !ok {
		writeError(w, http.StatusNotFound, "unknown symbol")
		return
	}
	fy := strings.TrimSpace(r.URL.Query().Get("fiscalYear"))
	qtr := strings.TrimSpace(r.URL.Query().Get("quarter"))
	own := s.fundamentalsFor(symbol)
	if len(own) == 0 {
		writeError(w, http.StatusNotFound, "no fundamentals for symbol")
		return
	}
	latest := own[0]
	if fy == "" {
		fy = latest.FiscalYear
	}
	if qtr == "" {
		qtr = latest.Quarter
	}
	peers, _ := s.db.allStocks()
	type acc struct {
		sum, min, max float64
		count         int
	}
	stats := map[string]*acc{}
	total := 0
	for _, peer := range peers {
		if peer.Sector != st.Sector {
			continue
		}
		total++
		var pq *fundamentalQuarter
		quarters := s.fundamentalsFor(peer.Symbol)
		for i := range quarters {
			if quarters[i].FiscalYear == fy && quarters[i].Quarter == qtr {
				pq = &quarters[i]
				break
			}
		}
		if pq == nil {
			continue
		}
		for k, v := range pq.Values {
			a := stats[k]
			if a == nil {
				a = &acc{min: v, max: v}
				stats[k] = a
			}
			a.sum += v
			a.count++
			a.min = math.Min(a.min, v)
			a.max = math.Max(a.max, v)
		}
	}
	metrics := map[string]any{}
	for k, a := range stats {
		if a.count == 0 {
			continue
		}
		metrics[k] = map[string]any{
			"industryAverageValue": a.sum / float64(a.count),
			"industryMin":          a.min,
			"industryMax":          a.max,
			"count":                a.count,
		}
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"symbol": symbol, "sector": st.Sector, "fiscalYear": fy, "quarter": qtr,
		"totalStocksInIndustry": total,
		"metrics":               metrics,
	})
}

// ---------- index history (market-cap-weighted daily proxy) ----------

// handleIndexHistory returns a daily market-cap-weighted proxy index built
// from stored candles (close × listed shares summed per date, normalised
// so the first point equals the seeded NEPSE close when available).
// Labelled derived — the exchange publishes index series we mirror for the
// latest session only.
func (s *server) handleIndexHistory(w http.ResponseWriter, r *http.Request) {
	if s.db == nil {
		writeError(w, http.StatusBadGateway, "sqlite store unavailable")
		return
	}
	days := queryInt(r, "days", 365)
	if days < 1 || days > 3650 {
		days = 365
	}
	stocks, err := s.db.allStocks()
	if err != nil || len(stocks) == 0 {
		writeError(w, http.StatusBadGateway, "stocks unavailable")
		return
	}
	byDate := map[int64]float64{}
	seenDates := map[int64]bool{}
	for _, st := range stocks {
		if st.ListedShares <= 0 {
			continue
		}
		cs, err := s.db.candles(st.Symbol, false)
		if err != nil {
			continue
		}
		for _, c := range cs {
			byDate[c.Time] += c.Close * float64(st.ListedShares)
			seenDates[c.Time] = true
		}
	}
	if len(byDate) == 0 {
		writeError(w, http.StatusBadGateway, "no candle data")
		return
	}
	times := make([]int64, 0, len(byDate))
	for t := range byDate {
		times = append(times, t)
	}
	sort.Slice(times, func(i, j int) bool { return times[i] < times[j] })
	if len(times) > days {
		times = times[len(times)-days:]
	}
	base := byDate[times[0]]
	points := make([]map[string]any, 0, len(times))
	for _, t := range times {
		v := byDate[t] / base * 100
		points = append(points, map[string]any{
			"date":  strings.Split(time.Unix(t, 0).In(nepalLocation()).Format(time.RFC3339), "T")[0],
			"time":  t,
			"value": math.Round(v*100) / 100,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"derived": true,
		"note":    "Market-cap-weighted proxy index (close × listed shares, first point = 100) computed from stored candles; not the official NEPSE index.",
		"points":  points,
	})
}

// ---------- backtest ----------

type btTrade struct {
	Date  string  `json:"date"`
	Side  string  `json:"side"`
	Price float64 `json:"price"`
	Qty   float64 `json:"qty"`
}

func (s *server) handleBacktest(w http.ResponseWriter, r *http.Request) {
	symbol := strings.ToUpper(strings.TrimSpace(r.URL.Query().Get("symbol")))
	if symbol == "" {
		symbol = strings.ToUpper(strings.TrimSpace(r.PathValue("symbol")))
	}
	if symbol == "" {
		writeError(w, http.StatusBadRequest, "symbol is required")
		return
	}
	strategy := strings.TrimSpace(r.URL.Query().Get("strategy"))
	if strategy == "" {
		strategy = "sma_cross"
	}
	fast := queryInt(r, "fast", 20)
	slow := queryInt(r, "slow", 50)
	if fast < 2 || fast > 100 || slow < 3 || slow > 400 || slow <= fast {
		writeError(w, http.StatusBadRequest, "invalid fast/slow periods")
		return
	}
	feeBps := queryFloat(r, "feeBps", 36) // default broker slab top rate
	if feeBps < 0 || feeBps > 500 {
		writeError(w, http.StatusBadRequest, "invalid feeBps")
		return
	}
	capital := queryFloat(r, "capital", 100000)
	if capital <= 0 {
		capital = 100000
	}
	if s.db == nil {
		writeError(w, http.StatusBadGateway, "sqlite store unavailable")
		return
	}
	cs, err := s.db.candles(symbol, false)
	if err != nil || len(cs) < slow+2 {
		writeError(w, http.StatusNotFound, "insufficient candle history for symbol")
		return
	}
	sort.Slice(cs, func(i, j int) bool { return cs[i].Time < cs[j].Time })
	from := strings.TrimSpace(r.URL.Query().Get("from"))
	to := strings.TrimSpace(r.URL.Query().Get("to"))
	startIdx := 0
	endIdx := len(cs) - 1
	for i, c := range cs {
		d := timeUnixDate(c.Time)
		if from != "" && d < from {
			startIdx = i + 1
		}
		if to != "" && d > to {
			endIdx = i - 1
			break
		}
	}
	if endIdx < startIdx {
		writeError(w, http.StatusBadRequest, "empty date range")
		return
	}
	closes := closesOf(cs)
	smaFast := smaSeries(closes, fast)
	smaSlow := smaSeries(closes, slow)
	rsi := rsiSeries(closes, 14)
	equity := capital
	shares := 0.0
	feeRate := feeBps / 10000.0
	var trades []btTrade
	var curve []map[string]any
	peak := equity
	maxDD := 0.0
	wins, closedTrades := 0, 0
	entryCost := 0.0
	buyNext := func(i int) bool {
		switch strategy {
		case "rsi_revert":
			return rsi[i] < 30
		case "breakout":
			if i < 20 {
				return false
			}
			hi := cs[i-1].High
			for j := i - 20; j < i; j++ {
				hi = math.Max(hi, cs[j].High)
				_ = j
			}
			// recompute properly below (window max)
			hi = 0
			for j := max(0, i-20); j < i; j++ {
				hi = math.Max(hi, cs[j].High)
			}
			return cs[i].Close > hi
		default: // sma_cross
			return i > 0 && smaFast[i-1] <= smaSlow[i-1] && smaFast[i] > smaSlow[i]
		}
	}
	sellNext := func(i int) bool {
		switch strategy {
		case "rsi_revert":
			return rsi[i] > 70
		case "breakout":
			if i < 20 {
				return false
			}
			lo := cs[i-1].Low
			for j := max(0, i-20); j < i; j++ {
				lo = math.Min(lo, cs[j].Low)
			}
			return cs[i].Close < lo
		default:
			return i > 0 && smaFast[i-1] >= smaSlow[i-1] && smaFast[i] < smaSlow[i]
		}
	}
	if strategy != "sma_cross" && strategy != "rsi_revert" && strategy != "breakout" {
		writeError(w, http.StatusBadRequest, "unknown strategy")
		return
	}
	for i := startIdx; i <= endIdx; i++ {
		price := cs[i].Close
		d := timeUnixDate(cs[i].Time)
		if shares == 0 && buyNext(i) {
			qty := math.Floor(equity / (price * (1 + feeRate)))
			if qty > 0 {
				cost := qty * price * (1 + feeRate)
				equity -= cost
				shares = qty
				entryCost = cost
				trades = append(trades, btTrade{Date: d, Side: "BUY", Price: price, Qty: qty})
			}
		} else if shares > 0 && sellNext(i) {
			proceeds := shares * price * (1 - feeRate)
			equity += proceeds
			if proceeds > entryCost {
				wins++
			}
			closedTrades++
			trades = append(trades, btTrade{Date: d, Side: "SELL", Price: price, Qty: shares})
			shares = 0
		}
		value := equity + shares*price
		if value > peak {
			peak = value
		}
		if peak > 0 {
			dd := (peak - value) / peak * 100
			maxDD = math.Max(maxDD, dd)
		}
		curve = append(curve, map[string]any{"date": d, "value": math.Round(value*100) / 100})
	}
	finalValue := equity + shares*cs[endIdx].Close
	winRate := 0.0
	if closedTrades > 0 {
		winRate = float64(wins) / float64(closedTrades) * 100
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"symbol": symbol, "strategy": strategy,
		"params":       map[string]any{"fast": fast, "slow": slow, "feeBps": feeBps, "capital": capital},
		"derived":      true,
		"note":         "Long-only backtest on stored daily candles, fully invested, executed at signal-bar close minus feeBps.",
		"trades":       trades,
		"equityCurve":  curve,
		"finalValue":   math.Round(finalValue*100) / 100,
		"returnPct":    math.Round(((finalValue-capital)/capital*100)*100) / 100,
		"maxDrawdown":  math.Round(maxDD*100) / 100,
		"winRate":      math.Round(winRate*100) / 100,
		"closedTrades": closedTrades,
	})
}
