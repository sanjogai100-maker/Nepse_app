package main

import (
	"context"
	"encoding/json"
	"net/http"
	"sort"
	"strings"
	"time"
)

const (
	homeURL      = "https://sharehubnepal.com/live/api/v2/nepselive/home-page-data"
	marketStatus = "https://sharehubnepal.com/live/api/v1/nepselive/market-status"
)

type stockSummary struct {
	Advanced        int `json:"advanced"`
	Declined        int `json:"declined"`
	Unchanged       int `json:"unchanged"`
	PositiveCircuit int `json:"positiveCircuit"`
	NegativeCircuit int `json:"negativeCircuit"`
}

type homeResponse struct {
	MarketStatus  map[string]any `json:"marketStatus"`
	MarketSummary []kv           `json:"marketSummary"`
	StockSummary  stockSummary   `json:"stockSummary"`
	Indices       []IndexItem    `json:"indices"`
	SubIndices    []IndexItem    `json:"subIndices"`
	Gainers       []Mover        `json:"gainers"`
	Losers        []Mover        `json:"losers"`
	Turnover      []Mover        `json:"turnover"`
	Traded        []Mover        `json:"traded"`
	Transactions  []Mover        `json:"transactions"`
	Stocks        []Stock        `json:"stocks"`
	Updated       string         `json:"updated"`
}

func (s *server) fetchHome(ctx context.Context) rawHome {
	var h rawHome
	if err := s.f.getJSON(ctx, "home", homeURL, 15*time.Second, &h); err != nil {
		return s.seed.fallbackHome()
	}
	return h
}

// mergedStocks overlays the live quote block onto the richer fundamentals
// snapshot. Live-only symbols are appended so nothing disappears.
func (s *server) mergedStocks(h rawHome) []Stock {
	bySymbol := make(map[string]int, len(s.seed.Stocks))
	out := make([]Stock, len(s.seed.Stocks))
	copy(out, s.seed.Stocks)
	for i := range out {
		bySymbol[out[i].Symbol] = i
	}
	for _, m := range h.LiveCompanyData {
		if m.Symbol == "" {
			continue
		}
		price := m.LastTradedPrice
		if price == 0 {
			price = m.LTP
		}
		pct := m.ChangePercent
		if pct == 0 {
			pct = m.PercentageChange
		}
		if i, ok := bySymbol[m.Symbol]; ok {
			st := &out[i]
			st.LTP = price
			st.Change = m.Change
			st.ChangePercent = pct
			st.Open = m.OpenPrice
			st.High = m.HighPrice
			st.Low = m.LowPrice
			st.PreviousClose = m.PreviousClose
			st.Turnover = m.TotalTradeValue
			st.Volume = m.TotalTradeQuantity
			st.Transactions = m.TotalTransactions
			if m.LastUpdated != "" {
				st.LastUpdatedTime = m.LastUpdated
			}
			if st.IconURL == "" {
				st.IconURL = cdn(m.IconURL)
			}
			continue
		}
		out = append(out, Stock{
			Symbol:          m.Symbol,
			Name:            m.Name,
			LTP:             price,
			Change:          m.Change,
			ChangePercent:   pct,
			IconURL:         cdn(firstNonEmpty(m.IconURL, m.Icon, m.Logo)),
			Open:            m.OpenPrice,
			High:            m.HighPrice,
			Low:             m.LowPrice,
			PreviousClose:   m.PreviousClose,
			Turnover:        m.TotalTradeValue,
			Volume:          m.TotalTradeQuantity,
			Transactions:    m.TotalTransactions,
			LastUpdatedTime: m.LastUpdated,
		})
		bySymbol[m.Symbol] = len(out) - 1
	}
	return out
}

func firstNonEmpty(values ...string) string {
	for _, v := range values {
		if v != "" {
			return v
		}
	}
	return ""
}

func (s *server) handleHome(w http.ResponseWriter, r *http.Request) {
	// DB-first: once SQLite holds the snapshot (seed import or a NEPSE
	// refresh), the home payload is computed from our own stored quotes.
	if s.db != nil && s.db.stockCount() > 0 {
		s.handleHomeFromDB(w, r)
		return
	}
	ctx := r.Context()
	h := s.fetchHome(ctx)
	stocks := s.mergedStocks(h)

	summary := h.MarketSummary
	if len(summary) == 0 {
		var turnover float64
		var volume, txns int64
		var mcap, fcap float64
		for _, st := range stocks {
			turnover += st.Turnover
			volume += st.Volume
			txns += st.Transactions
			mcap += st.MarketCap
			fcap += st.FloatCap
		}
		summary = []kv{
			{Name: "Total Turnover Rs:", Value: turnover},
			{Name: "Total Traded Shares", Value: float64(volume)},
			{Name: "Total Transactions", Value: float64(txns)},
			{Name: "Total Scrips Traded", Value: float64(len(stocks))},
			{Name: "Total Market Capitalization Rs:", Value: mcap},
			{Name: "Total Float Market Capitalization Rs:", Value: fcap},
		}
	}

	ss := stockSummary{
		Advanced:        h.StockSummary.Advanced,
		Declined:        h.StockSummary.Declined,
		Unchanged:       h.StockSummary.Unchanged,
		PositiveCircuit: h.StockSummary.PositiveCircuit,
		NegativeCircuit: h.StockSummary.NegativeCircuit,
	}
	if ss.Advanced+ss.Declined+ss.Unchanged == 0 {
		for _, st := range stocks {
			if st.Volume <= 0 && st.Transactions <= 0 {
				continue
			}
			switch {
			case st.ChangePercent > 0:
				ss.Advanced++
			case st.ChangePercent < 0:
				ss.Declined++
			default:
				ss.Unchanged++
			}
			if st.ChangePercent >= 9.5 {
				ss.PositiveCircuit++
			}
			if st.ChangePercent <= -9.5 {
				ss.NegativeCircuit++
			}
		}
	}

	gainers := normalizeMovers(h.TopGainers)
	losers := normalizeMovers(h.TopLosers)
	turnover := normalizeMovers(h.TopTurnover)
	traded := normalizeMovers(h.TopTradedShares)
	transactions := normalizeMovers(h.TopTransactions)
	if len(gainers) == 0 {
		gainers = derivedMovers(stocks, func(a, b Stock) bool { return a.ChangePercent > b.ChangePercent })
	}
	if len(losers) == 0 {
		losers = derivedMovers(stocks, func(a, b Stock) bool { return a.ChangePercent < b.ChangePercent })
	}
	if len(turnover) == 0 {
		turnover = derivedMovers(stocks, func(a, b Stock) bool { return a.Turnover > b.Turnover })
	}
	if len(traded) == 0 {
		traded = derivedMovers(stocks, func(a, b Stock) bool { return a.Volume > b.Volume })
	}
	if len(transactions) == 0 {
		transactions = derivedMovers(stocks, func(a, b Stock) bool { return a.Transactions > b.Transactions })
	}

	updated := time.Now().UTC().Format(time.RFC3339)
	if t, ok := h.MarketStatus["time"].(string); ok && t != "" {
		updated = t
	}
	writeJSON(w, http.StatusOK, homeResponse{
		MarketStatus:  h.MarketStatus,
		MarketSummary: summary,
		StockSummary:  ss,
		Indices:       h.Indices,
		SubIndices:    h.SubIndices,
		Gainers:       gainers,
		Losers:        losers,
		Turnover:      turnover,
		Traded:        traded,
		Transactions:  transactions,
		Stocks:        stocks,
		Updated:       updated,
	})
}

func normalizeMovers(in []rawMover) []Mover {
	out := make([]Mover, 0, len(in))
	for _, m := range in {
		out = append(out, m.normalized())
	}
	return out
}

func derivedMovers(stocks []Stock, less func(a, b Stock) bool) []Mover {
	cp := append([]Stock(nil), stocks...)
	sort.SliceStable(cp, func(i, j int) bool { return less(cp[i], cp[j]) })
	if len(cp) > 10 {
		cp = cp[:10]
	}
	out := make([]Mover, 0, len(cp))
	for _, st := range cp {
		out = append(out, Mover{
			Symbol:        st.Symbol,
			Name:          st.Name,
			Icon:          st.IconURL,
			IconURL:       st.IconURL,
			LTP:           st.LTP,
			Change:        st.Change,
			ChangePercent: st.ChangePercent,
		})
	}
	return out
}

func (s *server) handleStocks(w http.ResponseWriter, r *http.Request) {
	stocks, err := s.allStocks()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "stocks unavailable")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"updated": s.storedDataTime(),
		"stocks":  stocks,
	})
}

// storedDataTime is the timestamp of the data actually being served (the
// stored market-status time), never a fresh "now" over stale rows.
func (s *server) storedDataTime() string {
	if s.db != nil {
		if mains, subs, err := s.db.indices(); err == nil && (len(mains) > 0 || len(subs) > 0) {
			if v, ok := s.db.metaGet("market_status"); ok {
				var status map[string]any
				if json.Unmarshal([]byte(v), &status) == nil {
					if t, ok := status["time"].(string); ok && t != "" {
						return t
					}
				}
			}
		}
	}
	if s.seed != nil {
		if t, ok := s.seed.Home.MarketStatus["time"].(string); ok && t != "" {
			return t
		}
	}
	return time.Now().UTC().Format(time.RFC3339)
}

// handleHomeFromDB builds the home payload entirely from SQLite rows.
func (s *server) handleHomeFromDB(w http.ResponseWriter, r *http.Request) {
	stocks, err := s.allStocks()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "stocks unavailable")
		return
	}
	var marketStatus map[string]any
	if s.db != nil {
		if v, ok := s.db.metaGet("market_status"); ok {
			_ = json.Unmarshal([]byte(v), &marketStatus)
		}
	}
	if marketStatus == nil && s.seed != nil {
		marketStatus = s.seed.Home.MarketStatus
	}
	indices, subIndices, _ := s.db.indices()
	if len(indices) == 0 && s.seed != nil {
		indices = s.seed.Home.Indices
	}
	if len(subIndices) == 0 && s.seed != nil {
		subIndices = s.seed.Home.SubIndices
	}

	// Summary + counts derived from stored quotes (same derivations the
	// aggregator path used when its summary block was missing).
	var turnover float64
	var volume, txns int64
	var mcap, fcap float64
	ss := stockSummary{}
	for _, st := range stocks {
		turnover += st.Turnover
		volume += st.Volume
		txns += st.Transactions
		mcap += st.MarketCap
		fcap += st.FloatCap
		// Only traded scrips count toward advance/decline/unchanged —
		// the other ~600 listed-but-untraded rows would swamp the numbers
		// (the original shows 123 / 217 / 20 for 360 traded scrips).
		if st.Volume > 0 || st.Transactions > 0 {
			switch {
			case st.ChangePercent > 0:
				ss.Advanced++
			case st.ChangePercent < 0:
				ss.Declined++
			default:
				ss.Unchanged++
			}
			if st.ChangePercent >= 9.5 {
				ss.PositiveCircuit++
			}
			if st.ChangePercent <= -9.5 {
				ss.NegativeCircuit++
			}
		}
	}
	summary := []kv{
		{Name: "Total Turnover Rs:", Value: turnover},
		{Name: "Total Traded Shares", Value: float64(volume)},
		{Name: "Total Transactions", Value: float64(txns)},
		{Name: "Total Scrips Traded", Value: float64(len(stocks))},
		{Name: "Total Market Capitalization Rs:", Value: mcap},
		{Name: "Total Float Market Capitalization Rs:", Value: fcap},
	}
	// Prefer the stored upstream summary when its totals match the stored
	// snapshot's scrip count (seed import); derived values above always win
	// after a refresh because turnover/volume move.
	writeJSON(w, http.StatusOK, homeResponse{
		MarketStatus:  marketStatus,
		MarketSummary: summary,
		StockSummary:  ss,
		Indices:       indices,
		SubIndices:    subIndices,
		Gainers:       derivedMovers(stocks, func(a, b Stock) bool { return a.ChangePercent > b.ChangePercent }),
		Losers:        derivedMovers(stocks, func(a, b Stock) bool { return a.ChangePercent < b.ChangePercent }),
		Turnover:      derivedMovers(stocks, func(a, b Stock) bool { return a.Turnover > b.Turnover }),
		Traded:        derivedMovers(stocks, func(a, b Stock) bool { return a.Volume > b.Volume }),
		Transactions:  derivedMovers(stocks, func(a, b Stock) bool { return a.Transactions > b.Transactions }),
		Stocks:        stocks,
		Updated:       s.storedDataTime(),
	})
}

func (s *server) handleIndices(w http.ResponseWriter, r *http.Request) {
	if s.db != nil && s.db.stockCount() > 0 {
		mains, subs, err := s.db.indices()
		if err == nil && (len(mains) > 0 || len(subs) > 0) {
			items := make([]IndexItem, 0, len(mains)+len(subs))
			for _, i := range mains {
				i.Sub = false
				items = append(items, i)
			}
			for _, i := range subs {
				i.Sub = true
				items = append(items, i)
			}
			writeJSON(w, http.StatusOK, map[string]any{"indices": items, "updated": s.storedDataTime()})
			return
		}
	}
	h := s.fetchHome(r.Context())
	items := make([]IndexItem, 0, len(h.Indices)+len(h.SubIndices))
	for _, i := range h.Indices {
		i.Sub = false
		items = append(items, i)
	}
	for _, i := range h.SubIndices {
		i.Sub = true
		items = append(items, i)
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"indices": items,
		"updated": time.Now().UTC().Format(time.RFC3339),
	})
}

func (s *server) handleSearch(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		writeJSON(w, http.StatusOK, map[string]any{"stocks": []Stock{}})
		return
	}
	stocks, err := s.allStocks()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "stocks unavailable")
		return
	}
	needle := strings.ToLower(q)
	prefix := []Stock{}
	contains := []Stock{}
	for _, st := range stocks {
		sym := strings.ToLower(st.Symbol)
		name := strings.ToLower(st.Name)
		sector := strings.ToLower(st.Sector)
		switch {
		case strings.HasPrefix(sym, needle):
			prefix = append(prefix, st)
		case strings.Contains(sym, needle) || strings.Contains(name, needle) || strings.Contains(sector, needle):
			contains = append(contains, st)
		}
	}
	sort.SliceStable(prefix, func(i, j int) bool { return prefix[i].Symbol < prefix[j].Symbol })
	sort.SliceStable(contains, func(i, j int) bool { return contains[i].Symbol < contains[j].Symbol })
	out := append(prefix, contains...)
	if len(out) > 30 {
		out = out[:30]
	}
	if out == nil {
		out = []Stock{}
	}
	writeJSON(w, http.StatusOK, map[string]any{"stocks": out, "query": q})
}

// market-status is used by the app when it only needs the session state.
func (s *server) marketStatus(ctx context.Context) map[string]any {
	var m map[string]any
	if err := s.f.getJSON(ctx, "market-status", marketStatus, 15*time.Second, &m); err != nil {
		h := s.seed.fallbackHome()
		return h.MarketStatus
	}
	return m
}
