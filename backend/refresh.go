package main

// Refresh orchestration + compare/economy endpoints.
//
// Refresh pulls a live snapshot and the floorsheet straight from NEPSE
// (nepse.go), stores them in SQLite, and recomputes daily candles and
// per-symbol aggregates from the trades. After a refresh the whole API is
// served from our own database — no aggregator dependency.

import (
	"context"
	"encoding/json"
	"fmt"
	"log"
	"net/http"
	"net/url"
	"sort"
	"strings"
	"sync"
	"time"
)

type refreshResult struct {
	OK             bool   `json:"ok"`
	Note           string `json:"note,omitempty"`
	Date           string `json:"date"`
	MarketStatus   string `json:"marketStatus,omitempty"`
	Snapshot       bool   `json:"snapshot"`
	Indices        int    `json:"indices"`
	Securities     int    `json:"securities"`
	DailyStats     int    `json:"dailyStats"`
	TradesFetched  int    `json:"tradesFetched"`
	TradesInserted int    `json:"tradesInserted"`
	SymbolsUpdated int    `json:"symbolsUpdated"`
	Error          string `json:"error,omitempty"`
}

func (s *server) refresh(ctx context.Context, date string) refreshResult {
	res := refreshResult{Date: date}
	loc := nepalLocation()
	if date == "" {
		date = time.Now().In(loc).Format("20060102")
		res.Date = date
	}
	f := newNepseFetcher()

	// 1. Live snapshot: market status, indices, daily stats, securities.
	if ids, ierr := f.FetchSecurityIDs(ctx); ierr == nil && s.db != nil {
		_ = s.db.setSecurityIDs(ids)
	}
	if snap, err := f.FetchLiveSnapshot(ctx, true); err == nil && snap != nil {
		res.Snapshot = true
		res.MarketStatus = snap.MarketStatus
		res.DailyStats = len(snap.DailyStats)
		res.Securities = len(snap.Securities)
		s.applyLiveSnapshot(snap)
		if snap.NepseIndex != nil {
			res.Indices++
		}
		res.Indices += len(snap.Sectors)
	} else {
		if err != nil {
			res.Error = err.Error()
		}
		// Fallback to public aggregator home feed when direct NEPSE blocks cloud IPs.
		h := s.fetchHome(ctx)
		if len(h.LiveCompanyData) > 0 || len(h.Indices) > 0 {
			res.Snapshot = true
			if st, ok := h.MarketStatus["status"].(string); ok && st != "" {
				res.MarketStatus = st
			}
			s.applyHomeFallback(h)
			res.Securities = len(h.LiveCompanyData)
			res.Indices = len(h.Indices) + len(h.SubIndices)
			res.Note = "direct NEPSE unreachable; updated quotes from sharehub fallback"
			res.Error = ""
		}
	}

	// 2. Floorsheet for the business date (incremental past our watermark).
	if s.db != nil {
		watermark := s.db.maxContractID(date)
		rows, err := f.FetchFloorsheetIncremental(ctx, date, watermark)
		if err != nil {
			// The exchange only serves the latest session; asking for an
			// older date answers with that day's contracts, which row
			// validation rejects. That means "no session served for this
			// date", not a failure — the snapshot above still refreshed.
			if strings.Contains(err.Error(), "not for date") {
				res.Note = "exchange serves only the latest session; no floorsheet for " + date
			} else if res.Error == "" {
				res.Error = err.Error()
			}
		} else {
			res.TradesFetched = len(rows)
			if len(rows) > 0 {
				// Broker display names are not part of the exchange row;
				// keep any names already stored for those broker ids.
				enrichTradeBrokerNames(s.db, rows)
				inserted, ierr := s.db.insertTrades(rows)
				if ierr != nil {
					if res.Error == "" {
						res.Error = ierr.Error()
					}
				} else {
					res.TradesInserted = inserted
					if n, rerr := s.db.recomputeDay(date); rerr == nil {
						res.SymbolsUpdated = n
					} else if res.Error == "" {
						res.Error = rerr.Error()
					}
				}
			}
		}
	}
	res.OK = res.Error == ""
	if s.db != nil {
		if b, merr := json.Marshal(map[string]any{
			"time":           time.Now().UTC().Format(time.RFC3339),
			"ok":             res.OK,
			"marketStatus":   res.MarketStatus,
			"tradesInserted": res.TradesInserted,
			"note":           res.Note,
			"error":          res.Error,
		}); merr == nil {
			_ = s.db.metaSet("last_refresh", string(b))
		}
	}
	if res.Snapshot || res.TradesInserted > 0 {
		payload, _ := json.Marshal(map[string]any{
			"type": "quotes", "time": time.Now().UTC().Format(time.RFC3339),
			"marketStatus": res.MarketStatus, "date": res.Date,
			"indices": res.Indices, "tradesInserted": res.TradesInserted,
		})
		broadcastQuoteUpdate(string(payload))
	}
	return res
}

func enrichTradeBrokerNames(db *Store, rows []storedTrade) {
	if db == nil || len(rows) == 0 {
		return
	}
	names := map[int]string{}
	r, err := db.db.Query(`SELECT buyer_id, buyer_name FROM trades WHERE buyer_name != '' GROUP BY buyer_id`)
	if err == nil {
		defer r.Close()
		for r.Next() {
			var id int
			var name string
			if r.Scan(&id, &name) == nil {
				names[id] = name
			}
		}
	}
	r2, err := db.db.Query(`SELECT seller_id, seller_name FROM trades WHERE seller_name != '' GROUP BY seller_id`)
	if err == nil {
		defer r2.Close()
		for r2.Next() {
			var id int
			var name string
			if r2.Scan(&id, &name) == nil {
				names[id] = name
			}
		}
	}
	for i := range rows {
		if rows[i].BuyerName == "" {
			rows[i].BuyerName = names[rows[i].BuyerID]
		}
		if rows[i].SellerName == "" {
			rows[i].SellerName = names[rows[i].SellerID]
		}
	}
}

func (s *server) applyLiveSnapshot(snap *liveSnapshot) {
	if s.db == nil {
		return
	}
	// Market status blob in the same shape the seed homepage used.
	status := map[string]any{
		"status": snap.MarketStatus,
		"time":   snap.AsOf,
	}
	if status["time"] == "" {
		status["time"] = snap.FetchedAt.UTC().Format(time.RFC3339)
	}
	if b, err := json.Marshal(status); err == nil {
		_ = s.db.metaSet("market_status", string(b))
	}

	// Indices: main quote + sector sub-indices. Preserve seeded symbol/sector
	// labels by matching on name where possible.
	existing := map[string]IndexItem{}
	if mains, subs, err := s.db.indices(); err == nil {
		for _, it := range append(append([]IndexItem{}, mains...), subs...) {
			existing[strings.ToLower(it.Name)] = it
		}
	}
	mkItem := func(q liveIndexQuote, sub bool) IndexItem {
		it := IndexItem{Name: q.Name, CurrentValue: q.Value, Change: q.Change, ChangePercent: q.ChangePct, Sub: sub}
		if old, ok := existing[strings.ToLower(q.Name)]; ok {
			it.Symbol = old.Symbol
			it.Sector = old.Sector
		} else {
			it.Symbol = strings.ToUpper(strings.NewReplacer(" ", "", "&", "", "/", "").Replace(q.Name))
		}
		return it
	}
	var items []IndexItem
	// The exchange calls the benchmark "NEPSE Index"; the app and the seed
	// call it "NEPSE". Normalise so we do not store two mains. Sector
	// sub-indices arrive duplicated ("Banking" and "Banking SubIndex");
	// collapse to the base sector name.
	normalizeIndexName := func(name string) string {
		n := strings.TrimSpace(name)
		for _, suffix := range []string{" SubIndex", " Index"} {
			if strings.HasSuffix(n, suffix) {
				n = strings.TrimSpace(strings.TrimSuffix(n, suffix))
			}
		}
		if strings.EqualFold(n, "NEPSE") {
			return "NEPSE"
		}
		return n
	}
	mains := snap.Mains
	if len(mains) == 0 && snap.NepseIndex != nil {
		mains = []liveIndexQuote{*snap.NepseIndex}
	}
	seenMain := map[string]bool{}
	for _, q := range mains {
		q.Name = normalizeIndexName(q.Name)
		if q.Name == "" || seenMain[strings.ToLower(q.Name)] {
			continue
		}
		seenMain[strings.ToLower(q.Name)] = true
		it := mkItem(q, false)
		it.Name = q.Name
		if strings.EqualFold(q.Name, "NEPSE") {
			it.Symbol = "NEPSE"
			if old, ok := existing["nepse"]; ok && old.Symbol != "" {
				it.Symbol = old.Symbol
			}
		}
		if it.Symbol == "" {
			it.Symbol = strings.ToUpper(strings.NewReplacer(" ", "", "&", "", "/", "").Replace(q.Name))
		}
		items = append(items, it)
	}
	seenSub := map[string]bool{}
	for _, q := range snap.Sectors {
		q.Name = normalizeIndexName(q.Name)
		if q.Name == "" || strings.EqualFold(q.Name, "NEPSE") || seenSub[strings.ToLower(q.Name)] {
			continue
		}
		seenSub[strings.ToLower(q.Name)] = true
		items = append(items, mkItem(q, true))
	}
	// Drop pre-normalisation duplicates ("NEPSE Index", "Banking SubIndex", …).
	_, _ = s.db.db.Exec(`DELETE FROM indices WHERE lower(name) LIKE '% subindex' OR (lower(name) LIKE '% index' AND lower(name) != 'nepse')`)
	_ = s.db.upsertIndices(items)

	// Securities: official name/sector/instrument type per symbol.
	now := time.Now().UTC().Format(time.RFC3339)
	for _, sec := range snap.Securities {
		_, _ = s.db.db.Exec(`INSERT INTO stocks(symbol,name,sector,instrument_type,source,updated_at)
			VALUES(?,?,?,?, 'nepse-securities', ?)
			ON CONFLICT(symbol) DO UPDATE SET
			  name=CASE WHEN excluded.name != '' THEN excluded.name ELSE stocks.name END,
			  sector=CASE WHEN excluded.sector != '' THEN excluded.sector ELSE stocks.sector END,
			  instrument_type=CASE WHEN excluded.instrument_type != '' THEN excluded.instrument_type ELSE stocks.instrument_type END,
			  source='nepse-securities', updated_at=excluded.updated_at`,
			sec.Symbol, sec.Name, sec.Sector, sec.InstrumentType, now)
	}

	// Daily stats: quote fields. Volume from the stat is today's traded qty.
	for _, st := range snap.DailyStats {
		change := st.LastTradedPrice - st.PreviousClose
		_, _ = s.db.db.Exec(`INSERT INTO stocks(symbol,ltp,previous_close,change,change_pct,volume,source,updated_at)
			VALUES(?,?,?,?,?,?, 'nepse-daily-stat', ?)
			ON CONFLICT(symbol) DO UPDATE SET ltp=excluded.ltp, previous_close=excluded.previous_close,
			  change=excluded.change, change_pct=excluded.change_pct, volume=excluded.volume,
			  source='nepse-daily-stat', updated_at=excluded.updated_at`,
			st.Symbol, st.LastTradedPrice, st.PreviousClose, change, st.PercentageChange, st.TotalTradeQty, now)
	}
}

// handleRefresh triggers a snapshot + floorsheet pull. GET is used so a
// plain curl/browser can drive self-hosted maintenance; ?date=YYYYMMDD
// backfills a specific trading day.
func (s *server) handleRefresh(w http.ResponseWriter, r *http.Request) {
	date := strings.TrimSpace(r.URL.Query().Get("date"))
	ctx, cancel := context.WithTimeout(r.Context(), 4*time.Minute)
	defer cancel()
	res := s.refresh(ctx, date)
	status := http.StatusOK
	if !res.OK && !res.Snapshot && res.TradesInserted == 0 {
		status = http.StatusBadGateway
	}
	writeJSON(w, status, res)
}

// startRefreshLoop runs refreshes on a ticker when REFRESH_MINUTES > 0.
func isNepseLiveWindow() bool {
	now := time.Now().In(nepalLocation())
	wd := now.Weekday()
	if wd == time.Friday || wd == time.Saturday {
		return false
	}
	hm := now.Hour()*100 + now.Minute()
	return hm >= 1055 && hm <= 1510
}

func (s *server) applyHomeFallback(h rawHome) {
	if s.db == nil {
		return
	}
	if b, err := json.Marshal(h.MarketStatus); err == nil {
		_ = s.db.metaSet("market_status", string(b))
	}
	var idxs []IndexItem
	for _, it := range h.Indices {
		it.Sub = false
		idxs = append(idxs, it)
	}
	for _, it := range h.SubIndices {
		it.Sub = true
		idxs = append(idxs, it)
	}
	if len(idxs) > 0 {
		_ = s.db.upsertIndices(idxs)
	}
	now := time.Now().UTC().Format(time.RFC3339)
	for _, st := range s.mergedStocks(h) {
		_, _ = s.db.db.Exec(`INSERT INTO stocks(symbol,name,sector,ltp,previous_close,change,change_pct,open,high,low,volume,turnover,transactions,source,updated_at)
			VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?, 'sharehub-live', ?)
			ON CONFLICT(symbol) DO UPDATE SET
			  ltp=excluded.ltp, previous_close=excluded.previous_close, change=excluded.change,
			  change_pct=excluded.change_pct, open=excluded.open, high=excluded.high, low=excluded.low,
			  volume=excluded.volume, turnover=excluded.turnover, transactions=excluded.transactions,
			  source='sharehub-live', updated_at=excluded.updated_at`,
			st.Symbol, st.Name, st.Sector, st.LTP, st.PreviousClose, st.Change, st.ChangePercent,
			st.Open, st.High, st.Low, st.Volume, st.Turnover, st.Transactions, now)
	}
}

func (s *server) startRefreshLoop(minutes int) {
	if minutes <= 0 || s.db == nil {
		return
	}
	go func() {
		run := func() string {
			ctx, cancel := context.WithTimeout(context.Background(), 4*time.Minute)
			res := s.refresh(ctx, "")
			cancel()
			if res.Error != "" {
				log.Printf("refresh: %s", res.Error)
			} else {
				log.Printf("refresh ok: status=%s date=%s trades=+%d symbols=%d", res.MarketStatus, res.Date, res.TradesInserted, res.SymbolsUpdated)
			}
			return strings.ToUpper(res.MarketStatus)
		}
		status := run()
		for {
			wait := time.Duration(minutes) * time.Minute
			if status == "OPEN" || isNepseLiveWindow() {
				wait = 20 * time.Second
			}
			time.Sleep(wait)
			status = run()
		}
	}()
}

// ---------- compare ----------

type comparePayload struct {
	Symbol      string         `json:"symbol"`
	Stock       Stock          `json:"stock"`
	General     map[string]any `json:"general,omitempty"`
	LatestFund  map[string]any `json:"latestFundamentals,omitempty"`
	FiscalYear  string         `json:"fundamentalsFiscalYear,omitempty"`
	Quarter     string         `json:"fundamentalsQuarter,omitempty"`
	PBV         float64        `json:"pbv,omitempty"`
	FloatPct    float64        `json:"floatPct,omitempty"`
	LocalShares int64          `json:"localShares,omitempty"`
	Suggested   []string       `json:"suggested,omitempty"`
}

func (s *server) handleCompare(w http.ResponseWriter, r *http.Request) {
	raw := strings.TrimSpace(r.URL.Query().Get("symbols"))
	if raw == "" {
		raw = strings.TrimSpace(r.URL.Query().Get("symbol"))
	}
	var symbols []string
	for _, part := range strings.Split(raw, ",") {
		sym := strings.ToUpper(strings.TrimSpace(part))
		if sym != "" {
			symbols = append(symbols, sym)
		}
	}
	if len(symbols) < 2 {
		writeError(w, http.StatusBadRequest, "symbols must list at least 2 symbols (max 4)")
		return
	}
	if len(symbols) > 4 {
		writeError(w, http.StatusBadRequest, "symbols must list at most 4 symbols")
		return
	}
	stocks, err := s.allStocks()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "stocks unavailable")
		return
	}
	bySymbol := map[string]Stock{}
	for _, st := range stocks {
		bySymbol[st.Symbol] = st
	}
	out := make([]comparePayload, 0, len(symbols))
	for _, sym := range symbols {
		st, ok := bySymbol[sym]
		if !ok {
			writeError(w, http.StatusNotFound, "unknown symbol: "+sym)
			return
		}
		p := comparePayload{Symbol: sym, Stock: st}
		if s.db != nil {
			if rawBlob, ok := s.db.section(sym, "general_info"); ok {
				var gen map[string]any
				if json.Unmarshal(rawBlob, &gen) == nil {
					p.General = gen
				}
			}
			if rawBlob, ok := s.db.section(sym, "fundamentals"); ok {
				var quarters []map[string]any
				if json.Unmarshal(rawBlob, &quarters) == nil && len(quarters) > 0 {
					latest := quarters[0]
					p.FiscalYear = toString(latest["fiscalYear"])
					p.Quarter = toString(latest["quarter"])
					if vals, ok := latest["values"].(map[string]any); ok {
						p.LatestFund = vals
						if epsQuarter := toFloat(vals["eps"]); epsQuarter != 0 {
							// Prefer quarter EPS label data; stock.EPS stays
							// the snapshot value for PBV-free consumers.
							_ = epsQuarter
						}
					}
				}
			}
		}
		if st.BookValue > 0 {
			p.PBV = st.LTP / st.BookValue
		}
		if st.ListedShares > 0 {
			p.FloatPct = float64(st.PublicShares) / float64(st.ListedShares) * 100
			p.LocalShares = st.ListedShares - st.PublicShares - st.PromoterShares
			if p.LocalShares < 0 {
				p.LocalShares = 0
			}
		}
		// Same-sector suggestions ranked by turnover. The original app's
		// suggestion rule is server-side and not recoverable from the
		// binary, so this is a documented approximation of its chip row.
		var peers []Stock
		for _, other := range stocks {
			if other.Symbol != sym && other.Sector == st.Sector && st.Sector != "" {
				peers = append(peers, other)
			}
		}
		sort.Slice(peers, func(i, j int) bool { return peers[i].Turnover > peers[j].Turnover })
		for i := 0; i < len(peers) && i < 5; i++ {
			p.Suggested = append(p.Suggested, peers[i].Symbol)
		}
		out = append(out, p)
	}
	writeJSON(w, http.StatusOK, map[string]any{"count": len(out), "compare": out})
}

// ---------- economy ----------

var economyURLs = map[string]string{
	"forex":                    "https://sharehubnepal.com/data/api/v1/economy/forex-rate",
	"forex-graph":              "https://sharehubnepal.com/data/api/v1/economy/forex-rate/graph",
	"fuel":                     "https://sharehubnepal.com/data/api/v1/economy/fuel-rate",
	"global-markets":           "https://sharehubnepal.com/data/api/v1/economy/global-indices",
	"gold-silver":              "https://sharehubnepal.com/data/api/v1/economy/gold-silver",
	"inflation":                "https://sharehubnepal.com/data/api/v1/economy/inflation-rate/monthly",
	"nepse-vs-gdp":             "https://sharehubnepal.com/data/api/v1/economy/nepse-vs-gdp-data",
	"nrb-annual-reports":       "https://sharehubnepal.com/data/api/v1/economy/nrb/annual-reports",
	"nrb-board-members":        "https://sharehubnepal.com/data/api/v1/economy/nrb/board-members",
	"nrb-circulars":            "https://sharehubnepal.com/data/api/v1/economy/nrb/circulars",
	"nrb-financial-indicators": "https://sharehubnepal.com/data/api/v1/economy/nrb/financial-indicators",
	"nrb-media-releases":       "https://sharehubnepal.com/data/api/v1/economy/nrb/media-releases",
	"nrb-monetary-policy":      "https://sharehubnepal.com/data/api/v1/economy/nrb/monetary-policy",
	"nrb-monthly-statistics":   "https://sharehubnepal.com/data/api/v1/economy/nrb/monthly-statistics",
	"nrb-notices":              "https://sharehubnepal.com/data/api/v1/economy/nrb/notices",
	"events":                   "https://sharehubnepal.com/data/api/v1/other/event",
}

// handleEconomy proxies the public economy endpoints the original app uses
// (forex, gold/silver, fuel, inflation, global indices, NRB publications),
// cached in SQLite like every other upstream response.
func (s *server) handleEconomy(w http.ResponseWriter, r *http.Request) {
	item := normalizeToolName(r.PathValue("item"))
	u, ok := economyURLs[item]
	if !ok {
		writeError(w, http.StatusNotFound, "unknown economy item: "+item)
		return
	}
	if qs := r.URL.RawQuery; qs != "" {
		parsed, err := url.Parse(u)
		if err == nil {
			q := parsed.Query()
			extra, _ := url.ParseQuery(qs)
			for k, vs := range extra {
				for _, v := range vs {
					q.Set(k, v)
				}
			}
			parsed.RawQuery = q.Encode()
			u = parsed.String()
		}
	}
	body, err := s.f.get(r.Context(), "economy-"+item, u, 10*time.Minute)
	if err != nil {
		writeError(w, http.StatusBadGateway, "upstream unavailable")
		return
	}
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(body)
}

func toFloat(v any) float64 {
	switch n := v.(type) {
	case float64:
		return n
	case int:
		return float64(n)
	case int64:
		return float64(n)
	case json.Number:
		f, _ := n.Float64()
		return f
	}
	return 0
}

// ---------- SSE live-quote push ----------

var sseHub = struct {
	mu   sync.Mutex
	subs map[chan string]struct{}
}{subs: map[chan string]struct{}{}}

func broadcastQuoteUpdate(payload string) {
	sseHub.mu.Lock()
	defer sseHub.mu.Unlock()
	for ch := range sseHub.subs {
		select {
		case ch <- payload:
		default: // slow consumer: drop this event, keep the subscription
		}
	}
}

// handleStream streams quote-update events whenever a refresh lands new
// data. Clients (the Android app) re-sync /home on each event; polling at
// 15s during market hours is the fallback if a stream drops.
func (s *server) handleStream(w http.ResponseWriter, r *http.Request) {
	flusher, ok := w.(http.Flusher)
	if !ok {
		writeError(w, http.StatusInternalServerError, "streaming unsupported")
		return
	}
	w.Header().Set("Content-Type", "text/event-stream")
	w.Header().Set("Cache-Control", "no-cache")
	w.Header().Set("Connection", "keep-alive")
	w.WriteHeader(http.StatusOK)

	ch := make(chan string, 16)
	sseHub.mu.Lock()
	sseHub.subs[ch] = struct{}{}
	sseHub.mu.Unlock()
	defer func() {
		sseHub.mu.Lock()
		delete(sseHub.subs, ch)
		sseHub.mu.Unlock()
	}()

	hello, _ := json.Marshal(map[string]any{"type": "hello", "time": time.Now().UTC().Format(time.RFC3339)})
	fmt.Fprintf(w, "data: %s\n\n", hello)
	flusher.Flush()

	ticker := time.NewTicker(20 * time.Second)
	defer ticker.Stop()
	for {
		select {
		case <-r.Context().Done():
			return
		case msg := <-ch:
			fmt.Fprintf(w, "data: %s\n\n", msg)
			flusher.Flush()
		case <-ticker.C:
			fmt.Fprint(w, ": ping\n\n")
			flusher.Flush()
		}
	}
}
