package main

import (
	"encoding/json"
	"math"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"
)

// toolFixtureFiles maps public tool names to the normalized snapshots bundled
// with the Android app. These snapshots share the app's schema, so an offline
// backend and the bundled app return the same shapes.
var toolFixtureFiles = map[string]string{
	"dividends":               "dividends.json",
	"ipo":                     "ipo.json",
	"mergers":                 "mergers.json",
	"mutual-fund":             "mutual_funds.json",
	"mutual-funds":            "mutual_funds.json",
	"mutual-fund-unlock":      "mutual_funds.json",
	"hot-stocks":              "hot.json",
	"hot":                     "hot.json",
	"breakout":                "breakout.json",
	"breakouts":               "breakout.json",
	"breakdown":               "breakout.json",
	"breakdowns":              "breakout.json",
	"candlestick":             "candlestick.json",
	"candlestick-patterns":    "candlestick.json",
	"chart-patterns":          "candlestick.json",
	"volume-shockers":         "volume_shockers.json",
	"technical-screener":      "screener.json",
	"advanced-screener":       "screener.json",
	"screener":                "screener.json",
	"support-resistance":      "support_resistance.json",
	"unusual-trades":          "unusual_trades.json",
	"bulk-transactions":       "bulk_transactions.json",
	"consolidating":           "consolidating.json",
	"fresh-signals":           "fresh_signals.json",
	"fresh-indicator-signals": "fresh_signals.json",
	"trend-signals":           "trend_signals.json",
	"divergence":              "divergence.json",
	"divergence-signals":      "divergence.json",
	"current-issues":          "current_issues.json",
	"auction":                 "auction.json",
	"upcoming-issues":         "public_offerings.json",
	"public-offerings":        "public_offerings.json",
	"competition":             "competition.json",
	"live-training":           "live_training.json",
	"indices":                 "indices.json",
	"index-contribution":      "contribution.json",
	"contribution":            "contribution.json",
	"broker-directory":        "brokers.json",
}

func (s *server) handleTool(w http.ResponseWriter, r *http.Request) {
	tool := normalizeToolName(r.PathValue("tool"))
	if tool == "" {
		writeError(w, http.StatusBadRequest, "tool is required")
		return
	}
	if tool == "candlestick-patterns" || tool == "candlestick" || tool == "chart-patterns" {
		s.writeComputedCandlestick(w)
		return
	}
	if tool == "breakout" || tool == "breakouts" || tool == "breakdown" || tool == "breakdowns" {
		s.writeComputedBreakouts(w)
		return
	}
	if tool == "support-resistance" {
		s.writeComputedSupportResistance(w)
		return
	}
	if tool == "screener-live" || tool == "technical-screener-live" {
		s.writeComputedScreener(w)
		return
	}
	if tool == "technical-ratings" {
		s.writeTechnicalRatingsList(w)
		return
	}
	if tool == "consolidating" {
		s.writeComputedConsolidating(w)
		return
	}
	if tool == "fresh-signals" || tool == "fresh-indicator-signals" {
		s.writeComputedFresh(w)
		return
	}
	if tool == "trend-signals" {
		s.writeComputedTrend(w)
		return
	}
	if tool == "divergence" || tool == "divergence-signals" {
		s.writeComputedDivergence(w)
		return
	}
	if tool == "hot" || tool == "hot-stocks" {
		s.writeComputedHot(w)
		return
	}
	if tool == "volume-shockers" {
		s.writeComputedShockers(w)
		return
	}
	if tool == "unusual-trades" {
		s.writeComputedUnusual(w)
		return
	}
	if tool == "bulk-transactions" || tool == "bulk-mkt-transactions" {
		s.writeComputedBulk(w)
		return
	}
	if tool == "contribution" || tool == "index-contribution" {
		s.writeComputedContribution(w)
		return
	}
	if tool == "technical-screener" || tool == "advanced-screener" || tool == "screener" {
		s.writeComputedScreener(w)
		return
	}
	switch tool {
	case "gainers", "top-gainers":
		s.writeStockTool(w, "Top Gainers", func(a, b Stock) bool { return a.ChangePercent > b.ChangePercent }, func(st Stock) map[string]any {
			return map[string]any{"change": st.Change, "changePercent": st.ChangePercent}
		})
	case "losers", "top-losers":
		s.writeStockTool(w, "Top Losers", func(a, b Stock) bool { return a.ChangePercent < b.ChangePercent }, func(st Stock) map[string]any {
			return map[string]any{"change": st.Change, "changePercent": st.ChangePercent}
		})
	case "turnover", "top-turnover":
		s.writeStockTool(w, "Top Turnover", func(a, b Stock) bool { return a.Turnover > b.Turnover }, func(st Stock) map[string]any {
			return map[string]any{"turnover": st.Turnover}
		})
	case "transactions", "top-transactions":
		s.writeStockTool(w, "Top Transactions", func(a, b Stock) bool { return a.Transactions > b.Transactions }, func(st Stock) map[string]any {
			return map[string]any{"transactions": st.Transactions}
		})
	case "traded", "top-traded":
		s.writeStockTool(w, "Top Traded", func(a, b Stock) bool { return a.Volume > b.Volume }, func(st Stock) map[string]any {
			return map[string]any{"volume": st.Volume}
		})
	case "market-cap", "stocks-by-market-cap":
		s.writeStockTool(w, "Stocks By Market Cap", func(a, b Stock) bool { return a.MarketCap > b.MarketCap }, func(st Stock) map[string]any {
			return map[string]any{"marketCap": st.MarketCap}
		})
	case "relative-strength":
		s.writeRelativeStrength(w)
	case "player-choices", "player-favourites", "player-favorites":
		s.writePlayerChoices(w)
	case "scan-buy-the-dip", "buy-the-dip":
		s.writeScan(w, "Buy the Dip", scanBuyTheDip)
	case "scan-momentum-confirmation", "momentum-confirmation":
		s.writeScan(w, "Momentum Confirmation", scanMomentum)
	case "scan-rsi", "rsi-scanner":
		s.writeScan(w, "RSI Scanner", scanRSI)
	case "scan-stage-2-leaders", "stage-2-leaders":
		s.writeScan(w, "Stage 2 Leaders", scanStage2)
	case "scan-steady-compounders", "steady-compounders":
		s.writeScan(w, "Steady Compounders", scanSteady)
	case "scan-strong-trends", "strong-trends":
		s.writeScan(w, "Strong Trends", scanStrongTrends)
	case "scan-turnarounds-warnings", "turnarounds-warnings":
		s.writeScan(w, "Turnarounds & Warnings", scanTurnarounds)
	case "dividend-kings":
		allStocks, _ := s.allStocks()
		stocks := make([]Stock, 0, len(allStocks))
		for _, st := range allStocks {
			if st.OneYearYield > 0 {
				stocks = append(stocks, st)
			}
		}
		sort.SliceStable(stocks, func(i, j int) bool {
			if stocks[i].OneYearYield == stocks[j].OneYearYield {
				return stocks[i].Symbol < stocks[j].Symbol
			}
			return stocks[i].OneYearYield > stocks[j].OneYearYield
		})
		writeJSON(w, http.StatusOK, newToolList("Dividend Kings", stocks, func(st Stock) map[string]any {
			return map[string]any{"oneYearYield": st.OneYearYield}
		}))
	case "promoter-shares":
		allStocks, _ := s.allStocks()
		stocks := make([]Stock, 0, len(allStocks))
		for _, st := range allStocks {
			if st.PromoterShares > 0 {
				stocks = append(stocks, st)
			}
		}
		sort.SliceStable(stocks, func(i, j int) bool {
			if stocks[i].PromoterShares == stocks[j].PromoterShares {
				return stocks[i].Symbol < stocks[j].Symbol
			}
			return stocks[i].PromoterShares > stocks[j].PromoterShares
		})
		writeJSON(w, http.StatusOK, newToolList("Promoter Shares Unlock", stocks, func(st Stock) map[string]any {
			return map[string]any{
				"promoterShares": st.PromoterShares,
				"listedShares":   st.ListedShares,
				"promoterPct":    pct(st.PromoterShares, st.ListedShares),
			}
		}))
	case "sector-summary", "sectorwise-summary":
		writeJSON(w, http.StatusOK, map[string]any{"sectors": s.sectorSummary()})
	case "aggressive-holdings":
		s.writeStockTool(w, "Aggressive Holdings", func(a, b Stock) bool {
			av := stockIntensity(a)
			bv := stockIntensity(b)
			if av == bv {
				return a.Turnover > b.Turnover
			}
			return av > bv
		}, func(st Stock) map[string]any {
			return map[string]any{"turnover": st.Turnover, "volume": st.Volume}
		})
	default:
		file, ok := toolFixtureFiles[tool]
		if !ok {
			writeError(w, http.StatusNotFound, "unknown tool: "+tool)
			return
		}
		s.serveToolFixture(w, file)
	}
}

// normalizeToolName accepts the naming variants used by the app, docs and ad
// hoc curl calls: camelCase, snake_case, spaces and extra hyphens all collapse
// to the same kebab-case slug.
func normalizeToolName(raw string) string {
	raw = strings.TrimSpace(strings.ToLower(raw))
	var b strings.Builder
	prevDash := false
	for _, r := range raw {
		switch {
		case r >= 'a' && r <= 'z', r >= '0' && r <= '9':
			b.WriteRune(r)
			prevDash = false
		case r == ' ' || r == '_' || r == '-':
			if !prevDash {
				b.WriteByte('-')
				prevDash = true
			}
		}
	}
	return strings.Trim(b.String(), "-")
}

func (s *server) writeStockTool(w http.ResponseWriter, title string, less func(a, b Stock) bool, extra func(Stock) map[string]any) {
	allStocks, _ := s.allStocks()
	stocks := append([]Stock(nil), allStocks...)
	sort.SliceStable(stocks, func(i, j int) bool {
		if less(stocks[i], stocks[j]) {
			return true
		}
		if less(stocks[j], stocks[i]) {
			return false
		}
		return stocks[i].Symbol < stocks[j].Symbol
	})
	if len(stocks) > 100 {
		stocks = stocks[:100]
	}
	writeJSON(w, http.StatusOK, newToolList(title, stocks, extra))
}

func newToolList(title string, stocks []Stock, extra func(Stock) map[string]any) map[string]any {
	rows := make([]ToolStock, 0, len(stocks))
	for _, st := range stocks {
		var e map[string]any
		if extra != nil {
			e = extra(st)
		}
		rows = append(rows, ToolStock{
			Symbol:        st.Symbol,
			Name:          st.Name,
			IconURL:       st.IconURL,
			LTP:           st.LTP,
			Change:        st.Change,
			ChangePercent: st.ChangePercent,
			Sector:        st.Sector,
			Extra:         e,
		})
	}
	return map[string]any{"title": title, "count": len(rows), "stocks": rows}
}

type sectorRow struct {
	Sector           string  `json:"sector"`
	Stocks           int     `json:"stocks"`
	Turnover         float64 `json:"turnover"`
	AvgChangePercent float64 `json:"avgChangePercent"`
	MarketCap        float64 `json:"marketCap"`
}

func (s *server) sectorSummary() []sectorRow {
	allStocks, _ := s.allStocks()
	bySector := map[string]*sectorRow{}
	for _, st := range allStocks {
		sector := strings.TrimSpace(st.Sector)
		if sector == "" {
			sector = "Other"
		}
		row := bySector[sector]
		if row == nil {
			row = &sectorRow{Sector: sector}
			bySector[sector] = row
		}
		row.Stocks++
		row.Turnover += st.Turnover
		row.AvgChangePercent += st.ChangePercent
		row.MarketCap += st.MarketCap
	}
	out := make([]sectorRow, 0, len(bySector))
	for _, row := range bySector {
		if row.Stocks > 0 {
			row.AvgChangePercent /= float64(row.Stocks)
		}
		out = append(out, *row)
	}
	sort.Slice(out, func(i, j int) bool {
		if out[i].Turnover == out[j].Turnover {
			return out[i].Sector < out[j].Sector
		}
		return out[i].Turnover > out[j].Turnover
	})
	return out
}

func (s *server) serveToolFixture(w http.ResponseWriter, file string) {
	if s.db != nil {
		if body, ok := s.db.fixture(file); ok {
			w.Header().Set("Content-Type", "application/json; charset=utf-8")
			w.Header().Set("X-Data-Source", "sqlite-snapshot")
			w.WriteHeader(http.StatusOK)
			_, _ = w.Write(body)
			return
		}
	}
	path := filepath.Join(s.seedDir, "tools", file)
	body, err := os.ReadFile(path)
	if err != nil {
		writeError(w, http.StatusServiceUnavailable, "tool snapshot unavailable: "+file)
		return
	}
	if !json.Valid(body) {
		writeError(w, http.StatusInternalServerError, "tool snapshot is not valid JSON: "+file)
		return
	}
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("X-Data-Source", "bundled-snapshot")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(body)
}

func stockIntensity(st Stock) float64 {
	if st.Volume <= 0 {
		return 0
	}
	return st.Turnover / float64(st.Volume)
}

func pct(part, total int64) float64 {
	if total <= 0 {
		return 0
	}
	return float64(part) / float64(total) * 100
}

// ---------- computed-first tool payloads (backend calculations) ----------

type compCacheEntry struct {
	at   time.Time
	data map[string]any
}

var compMu sync.Mutex
var compCache = map[string]compCacheEntry{}

func cachedComputed(key string, ttl time.Duration, build func() map[string]any) map[string]any {
	compMu.Lock()
	if e, ok := compCache[key]; ok && time.Since(e.at) < ttl {
		compMu.Unlock()
		return e.data
	}
	compMu.Unlock()
	data := build()
	if data != nil {
		compMu.Lock()
		compCache[key] = compCacheEntry{at: time.Now(), data: data}
		compMu.Unlock()
	}
	return data
}

func (s *server) writeComputedCandlestick(w http.ResponseWriter) {
	payload := cachedComputed("candlestick-patterns", 10*time.Minute, func() map[string]any {
		groups, ok := s.computedCandlestickPatterns()
		if !ok {
			return nil
		}
		date := ""
		if s.db != nil {
			if cs, err := s.db.candles("NABIL", false); err == nil && len(cs) > 0 {
				date = timeUnixDate(cs[len(cs)-1].Time) + "T00:00:00"
			}
		}
		return map[string]any{"date": date, "groups": groups, "derived": true, "note": "Detected from stored daily candles (latest session)."}
	})
	if payload == nil {
		s.serveToolFixture(w, "candlestick.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedBreakouts(w http.ResponseWriter) {
	payload := cachedComputed("breakouts", 10*time.Minute, func() map[string]any {
		breakouts, breakdowns, date, ok := s.computedBreakouts()
		if !ok {
			return nil
		}
		byDate := map[string]map[string]any{}
		avgStrength := 0.0
		failedBO, failedBD := 0, 0
		sectorBO := map[string]int{}
		sectorBD := map[string]int{}
		count := 0
		for _, list := range [][]breakoutRow{breakouts, breakdowns} {
			for _, r := range list {
				avgStrength += float64(r.Strength)
				count++
				e := byDate[r.SignalDate]
				if e == nil {
					e = map[string]any{"date": r.SignalDate, "breakouts": 0, "breakdowns": 0}
					byDate[r.SignalDate] = e
				}
				if r.Type == "BREAKOUT" {
					e["breakouts"] = e["breakouts"].(int) + 1
					sectorBO[r.Sector]++
					if r.ReversalPattern != nil && *r.ReversalPattern == "FAILED_BREAKOUT" {
						failedBO++
					}
				} else {
					e["breakdowns"] = e["breakdowns"].(int) + 1
					sectorBD[r.Sector]++
					if r.ReversalPattern != nil && *r.ReversalPattern == "FAILED_BREAKDOWN" {
						failedBD++
					}
				}
			}
		}
		if count > 0 {
			avgStrength /= float64(count)
		}
		var dates []string
		for d := range byDate {
			dates = append(dates, d)
		}
		sort.Sort(sort.Reverse(sort.StringSlice(dates)))
		byDateList := make([]map[string]any, 0, len(dates))
		for _, d := range dates {
			byDateList = append(byDateList, byDate[d])
		}
		topSectors := func(m map[string]int) []map[string]any {
			type kv struct {
				sector string
				count  int
			}
			var arr []kv
			for k, v := range m {
				arr = append(arr, kv{k, v})
			}
			sort.Slice(arr, func(i, j int) bool { return arr[i].count > arr[j].count })
			out := []map[string]any{}
			for i, e := range arr {
				if i >= 5 {
					break
				}
				out = append(out, map[string]any{"sector": e.sector, "count": e.count})
			}
			return out
		}
		return map[string]any{
			"date":       date,
			"breakouts":  breakouts,
			"breakdowns": breakdowns,
			"derived":    true,
			"note":       "20-day high/low closes on ≥1.5× volume within the last 8 sessions, computed from stored candles.",
			"summary": map[string]any{
				"avgStrength":           math.Round(avgStrength*10) / 10,
				"byDate":                byDateList,
				"failedBreakouts":       failedBO,
				"failedBreakdowns":      failedBD,
				"compressingBreakouts":  0,
				"compressingBreakdowns": 0,
				"topBreakoutSectors":    topSectors(sectorBO),
				"topBreakdownSectors":   topSectors(sectorBD),
				"totalBreakouts":        len(breakouts),
				"totalBreakdowns":       len(breakdowns),
			},
		}
	})
	if payload == nil {
		s.serveToolFixture(w, "breakout.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedSupportResistance(w http.ResponseWriter) {
	payload := cachedComputed("support-resistance", 10*time.Minute, func() map[string]any {
		rows, date, ok := s.computedSupportResistance()
		if !ok {
			return nil
		}
		summary := map[string]any{"aboveResistance": 0, "atResistance": 0, "atSupport": 0, "belowSupport": 0, "betweenLevels": 0, "total": len(rows)}
		for _, r := range rows {
			switch r.Position {
			case "Above Resistance":
				summary["aboveResistance"] = summary["aboveResistance"].(int) + 1
			case "Below Support":
				summary["belowSupport"] = summary["belowSupport"].(int) + 1
			default:
				summary["betweenLevels"] = summary["betweenLevels"].(int) + 1
			}
		}
		return map[string]any{"date": date + "T00:00:00", "summary": summary, "stocks": rows, "derived": true, "note": "Swing-pivot clusters from stored candles."}
	})
	if payload == nil {
		s.serveToolFixture(w, "support_resistance.json")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeComputedScreener(w http.ResponseWriter) {
	payload := cachedComputed("screener-live", 10*time.Minute, func() map[string]any {
		rows, date, ok := s.computedScreener()
		if !ok {
			return nil
		}
		return map[string]any{"date": date, "timeframe": "1D", "rows": rows, "derived": true, "note": "Computed from stored daily candles for every liquid symbol."}
	})
	if payload == nil {
		writeError(w, http.StatusServiceUnavailable, "screener unavailable")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) writeTechnicalRatingsList(w http.ResponseWriter) {
	payload := cachedComputed("technical-ratings-list", 10*time.Minute, func() map[string]any {
		if s.db == nil {
			return nil
		}
		stocks, err := s.db.allStocks()
		if err != nil {
			return nil
		}
		type row struct {
			Symbol  string `json:"symbol"`
			Name    string `json:"name"`
			Date    string `json:"date"`
			Buy     int    `json:"buy"`
			Sell    int    `json:"sell"`
			Neutral int    `json:"neutral"`
			Score   int    `json:"score"`
		}
		rows := []row{}
		for _, st := range stocks {
			rating, ok := s.technicalRating(st.Symbol)
			if !ok {
				continue
			}
			avgSum, _ := rating["averageSummary"].(indSummary)
			oscSum, _ := rating["oscillatorSummary"].(indSummary)
			buy := avgSum.Buy + oscSum.Buy
			sell := avgSum.Sell + oscSum.Sell
			neutral := avgSum.Neutral + oscSum.Neutral
			rows = append(rows, row{
				Symbol: st.Symbol, Name: st.Name,
				Date: strings.Split(toString(rating["date"]), "T")[0],
				Buy:  buy, Sell: sell, Neutral: neutral, Score: buy - sell,
			})
		}
		if len(rows) == 0 {
			return nil
		}
		sort.Slice(rows, func(i, j int) bool { return rows[i].Score > rows[j].Score })
		return map[string]any{"derived": true, "count": len(rows), "ratings": rows}
	})
	if payload == nil {
		writeError(w, http.StatusServiceUnavailable, "technical ratings unavailable")
		return
	}
	writeJSON(w, http.StatusOK, payload)
}
