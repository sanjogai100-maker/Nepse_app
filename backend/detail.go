package main

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/url"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	changeSummaryURL = "https://sharehubnepal.com/data/api/v1/price-history/change-summary/%s"
	dividendURL      = "https://sharehubnepal.com/data/api/v1/dividend?page=%d&size=%d"
	dividendSymURL   = "https://sharehubnepal.com/data/api/v1/dividend?symbol=%s&page=1&size=%d"
	brokerMiniURL    = "https://sharehubnepal.com/data/api/v1/broker/mini-analysis"
	floorsheetURL    = "https://sharehubnepal.com/live/api/v1/floorsheet?symbol=%s&page=%d&size=%d"
	technicalURL     = "https://sharehubnepal.com/data/api/ps/technical-ratings?symbol=%s"
	newsVendorURL    = "https://api.nepsesharehub.com/news/%s"
	newsCompanyURL   = "https://api.nepsesharehub.com/news/nepali-paisa/company-wise/?stockSymbol=%s"
)

type trade struct {
	ContractID     int64  `json:"contractId"`
	BuyerMemberID  string `json:"buyerMemberId"`
	SellerMemberID string `json:"sellerMemberId"`
	// buyerBrokerId/sellerBrokerId aliases: the Android clone's floorsheet
	// parser reads these spellings, so both are emitted with equal values.
	BuyerBrokerID  string  `json:"buyerBrokerId"`
	SellerBrokerID string  `json:"sellerBrokerId"`
	Quantity       int64   `json:"quantity"`
	Rate           float64 `json:"rate"`
	Amount         float64 `json:"amount"`
	BuyerBroker    string  `json:"buyerBrokerName"`
	SellerBroker   string  `json:"sellerBrokerName"`
	Time           string  `json:"time"`
}

func tradeFromStored(t storedTrade) trade {
	buyer := strconv.Itoa(t.BuyerID)
	if t.BuyerID == 0 {
		buyer = ""
	}
	seller := strconv.Itoa(t.SellerID)
	if t.SellerID == 0 {
		seller = ""
	}
	return trade{
		ContractID: t.ContractID, BuyerMemberID: buyer, SellerMemberID: seller,
		BuyerBrokerID: buyer, SellerBrokerID: seller, Quantity: t.Qty,
		Rate: t.Rate, Amount: t.Amount, BuyerBroker: t.BuyerName,
		SellerBroker: t.SellerName, Time: t.Time,
	}
}

type floorsheetResponse struct {
	Symbol      string  `json:"symbol"`
	TotalAmount float64 `json:"totalAmount"`
	TotalQty    int64   `json:"totalQty"`
	TotalTrades int     `json:"totalTrades,omitempty"`
	Page        int     `json:"page"`
	Pages       int     `json:"pages"`
	Trades      []trade `json:"trades"`
}

func (s *server) fetchFloorsheet(ctx context.Context, symbol string, page, size int) (floorsheetResponse, error) {
	return s.fetchFloorsheetOfDate(ctx, symbol, page, size, "")
}

// fetchFloorsheetOfDate serves one symbol's floorsheet from SQLite trades
// when available (latest stored date, or the requested YYYYMMDD), falling
// back to the aggregator feed and then the bundled snapshot file.
func (s *server) fetchFloorsheetOfDate(ctx context.Context, symbol string, page, size int, date string) (floorsheetResponse, error) {
	if page < 1 {
		page = 1
	}
	if size < 1 || size > 500 {
		size = 100
	}
	if s.db != nil {
		if date == "" {
			date = s.db.latestTradeDate()
		}
		if date != "" {
			rows, err := s.db.tradesForSymbol(symbol, date)
			if err == nil && len(rows) > 0 {
				// Newest contracts first, like the live feed.
				sort.Slice(rows, func(i, j int) bool { return rows[i].ContractID > rows[j].ContractID })
				totalQty := int64(0)
				totalAmount := 0.0
				trades := make([]trade, 0, len(rows))
				for _, r := range rows {
					totalQty += r.Qty
					totalAmount += r.Amount
					trades = append(trades, tradeFromStored(r))
				}
				pages := (len(trades) + size - 1) / size
				if pages < 1 {
					pages = 1
				}
				start := (page - 1) * size
				if start > len(trades) {
					start = len(trades)
				}
				end := start + size
				if end > len(trades) {
					end = len(trades)
				}
				return floorsheetResponse{
					Symbol: symbol, TotalAmount: totalAmount, TotalQty: totalQty,
					TotalTrades: len(trades), Page: page, Pages: pages,
					Trades: trades[start:end],
				}, nil
			}
		}
	}
	key := fmt.Sprintf("floorsheet-%s-%d-%d", symbol, page, size)
	u := fmt.Sprintf(floorsheetURL, url.QueryEscape(symbol), page, size)
	var raw struct {
		TotalAmount float64 `json:"totalAmount"`
		TotalQty    int64   `json:"totalQty"`
		Floorsheets struct {
			Content []struct {
				ContractID     int64   `json:"contractId"`
				BuyerMemberID  string  `json:"buyerMemberId"`
				SellerMemberID string  `json:"sellerMemberId"`
				Quantity       int64   `json:"contractQuantity"`
				Rate           float64 `json:"contractRate"`
				Amount         float64 `json:"contractAmount"`
				BuyerBroker    string  `json:"buyerBrokerName"`
				SellerBroker   string  `json:"sellerBrokerName"`
				Time           string  `json:"tradeTime"`
			} `json:"content"`
			TotalPages int `json:"totalPages"`
		} `json:"floorsheets"`
	}
	if err := s.f.getJSON(ctx, key, u, 30*time.Second, &raw); err != nil {
		if bundled, berr := s.bundledFloorsheet(symbol); berr == nil {
			return bundled, nil
		}
		return floorsheetResponse{}, err
	}
	out := floorsheetResponse{
		Symbol:      symbol,
		TotalAmount: raw.TotalAmount,
		TotalQty:    raw.TotalQty,
		Page:        page,
		Pages:       raw.Floorsheets.TotalPages,
	}
	for _, t := range raw.Floorsheets.Content {
		out.Trades = append(out.Trades, trade{
			ContractID:     t.ContractID,
			BuyerMemberID:  t.BuyerMemberID,
			SellerMemberID: t.SellerMemberID,
			BuyerBrokerID:  t.BuyerMemberID,
			SellerBrokerID: t.SellerMemberID,
			Quantity:       t.Quantity,
			Rate:           t.Rate,
			Amount:         t.Amount,
			BuyerBroker:    t.BuyerBroker,
			SellerBroker:   t.SellerBroker,
			Time:           t.Time,
		})
	}
	return out, nil
}

func (s *server) handleFloorsheet(w http.ResponseWriter, r *http.Request) {
	symbol := strings.ToUpper(strings.TrimSpace(r.PathValue("symbol")))
	if symbol == "" {
		writeError(w, http.StatusBadRequest, "symbol is required")
		return
	}
	page := queryInt(r, "page", 1)
	size := queryInt(r, "size", 100)
	date := strings.TrimSpace(r.URL.Query().Get("date"))
	fs, err := s.fetchFloorsheetOfDate(r.Context(), symbol, page, size, date)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, fs)
}

type depthLevel struct {
	Broker string  `json:"broker"`
	Name   string  `json:"name"`
	Qty    int64   `json:"qty"`
	Amount float64 `json:"amount"`
}

// parseOfficialDepth normalizes the official marketdepth payloads into
// price-level buy/sell ladders. Accepted shapes (defensive — the live
// payload could only be probed empty while the market is closed):
//
//	{"buy":[{"price":..,"qty":..},...],"sell":[...]}   (price|rate, qty|quantity|volume)
//	[{"price":..,"buyQty":..,"sellQty":..}, ...]        (combined levels)
//
// Returns nil when neither shape matches (caller falls back to derived).
func parseOfficialDepth(raw json.RawMessage) (buy, sell []map[string]any) {
	levelOf := func(o map[string]any) (price, qty float64, ok bool) {
		for _, pk := range []string{"price", "rate"} {
			if v, exists := o[pk]; exists {
				price = toFloat(v)
				ok = true
				break
			}
		}
		for _, qk := range []string{"qty", "quantity", "volume", "buyQty", "sellQty"} {
			if v, exists := o[qk]; exists {
				qty = toFloat(v)
				break
			}
		}
		return price, qty, ok && price > 0
	}
	var obj struct {
		Buy  []map[string]any `json:"buy"`
		Sell []map[string]any `json:"sell"`
	}
	if json.Unmarshal(raw, &obj) == nil && (len(obj.Buy) > 0 || len(obj.Sell) > 0) {
		for _, o := range obj.Buy {
			if price, qty, ok := levelOf(o); ok {
				buy = append(buy, map[string]any{"price": price, "qty": int64(qty)})
			}
		}
		for _, o := range obj.Sell {
			if price, qty, ok := levelOf(o); ok {
				sell = append(sell, map[string]any{"price": price, "qty": int64(qty)})
			}
		}
		sort.Slice(buy, func(i, j int) bool { return toFloat(buy[i]["price"]) > toFloat(buy[j]["price"]) })
		sort.Slice(sell, func(i, j int) bool { return toFloat(sell[i]["price"]) < toFloat(sell[j]["price"]) })
		return buy, sell
	}
	var arr []map[string]any
	if json.Unmarshal(raw, &arr) == nil && len(arr) > 0 {
		for _, o := range arr {
			price, _, ok := levelOf(o)
			if !ok {
				continue
			}
			bq := toFloat(o["buyQty"])
			sq := toFloat(o["sellQty"])
			if bq > 0 {
				buy = append(buy, map[string]any{"price": price, "qty": int64(bq)})
			}
			if sq > 0 {
				sell = append(sell, map[string]any{"price": price, "qty": int64(sq)})
			}
		}
		sort.Slice(buy, func(i, j int) bool { return toFloat(buy[i]["price"]) > toFloat(buy[j]["price"]) })
		sort.Slice(sell, func(i, j int) bool { return toFloat(sell[i]["price"]) < toFloat(sell[j]["price"]) })
		if len(buy) > 0 || len(sell) > 0 {
			return buy, sell
		}
	}
	return nil, nil
}

func (s *server) handleDepth(w http.ResponseWriter, r *http.Request) {
	symbol := strings.ToUpper(strings.TrimSpace(r.PathValue("symbol")))
	if symbol == "" {
		writeError(w, http.StatusBadRequest, "symbol is required")
		return
	}
	// Official live order-book depth first (market hours only). Falls back
	// to derived executed-flow depth below when the market is closed or the
	// payload shape is unrecognized.
	if s.db != nil {
		secID, known := s.db.securityID(symbol)
		if !known {
			if ids, ierr := newNepseFetcher().FetchSecurityIDs(r.Context()); ierr == nil {
				_ = s.db.setSecurityIDs(ids)
				secID, known = ids[symbol]
			}
		}
		if known && secID > 0 {
			if raw, found, ferr := newNepseFetcher().FetchMarketDepth(r.Context(), secID); ferr == nil && found {
				if buy, sell := parseOfficialDepth(raw); buy != nil || sell != nil {
					var buyQty, sellQty int64
					for _, l := range buy {
						buyQty += l["qty"].(int64)
					}
					for _, l := range sell {
						sellQty += l["qty"].(int64)
					}
					writeJSON(w, http.StatusOK, map[string]any{
						"symbol": symbol, "derived": false, "source": "nepse-official-marketdepth",
						"buy": buy, "sell": sell,
						"buyTotalQty": buyQty, "sellTotalQty": sellQty,
					})
					return
				}
				writeJSON(w, http.StatusOK, map[string]any{
					"symbol": symbol, "derived": false, "source": "nepse-official-marketdepth",
					"raw": raw,
				})
				return
			}
		}
	}
	// Prefer the full stored floorsheet for the symbol (the paged feed
	// caps at 500 rows, which truncates busy symbols).
	var fs floorsheetResponse
	if s.db != nil {
		date := s.db.latestTradeDate()
		if rows, err := s.db.tradesForSymbol(symbol, date); err == nil && len(rows) > 0 {
			fs.Symbol = symbol
			for _, row := range rows {
				fs.Trades = append(fs.Trades, tradeFromStored(row))
			}
		}
	}
	if len(fs.Trades) == 0 {
		var err error
		fs, err = s.fetchFloorsheet(r.Context(), symbol, 1, 500)
		if err != nil {
			writeError(w, http.StatusBadGateway, err.Error())
			return
		}
	}
	buy := map[string]*depthLevel{}
	sell := map[string]*depthLevel{}
	var buyQty, sellQty int64
	for _, t := range fs.Trades {
		b := buy[t.BuyerMemberID]
		if b == nil {
			b = &depthLevel{Broker: t.BuyerMemberID, Name: t.BuyerBroker}
			buy[t.BuyerMemberID] = b
		}
		b.Qty += t.Quantity
		b.Amount += t.Amount
		buyQty += t.Quantity

		sl := sell[t.SellerMemberID]
		if sl == nil {
			sl = &depthLevel{Broker: t.SellerMemberID, Name: t.SellerBroker}
			sell[t.SellerMemberID] = sl
		}
		sl.Qty += t.Quantity
		sl.Amount += t.Amount
		sellQty += t.Quantity
	}
	buyList := topLevels(buy, 15)
	sellList := topLevels(sell, 15)
	writeJSON(w, http.StatusOK, map[string]any{
		"symbol":       symbol,
		"derived":      true,
		"note":         "Derived from the latest public floorsheet (buy-side and sell-side broker aggregates).",
		"buy":          buyList,
		"sell":         sellList,
		"buyTotalQty":  buyQty,
		"sellTotalQty": sellQty,
		"trades":       len(fs.Trades),
	})
}

func topLevels(m map[string]*depthLevel, n int) []depthLevel {
	out := make([]depthLevel, 0, len(m))
	for _, v := range m {
		out = append(out, *v)
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Amount > out[j].Amount })
	if len(out) > n {
		out = out[:n]
	}
	return out
}

func (s *server) handleStockDetail(w http.ResponseWriter, r *http.Request) {
	symbol := strings.ToUpper(strings.TrimSpace(r.PathValue("symbol")))
	stock, ok := s.stockBySymbol(symbol)
	if !ok {
		writeError(w, http.StatusNotFound, "unknown symbol")
		return
	}
	ctx := r.Context()
	if s.db == nil || s.db.stockCount() == 0 {
		h := s.fetchHome(ctx)
		for _, live := range s.mergedStocks(h) {
			if live.Symbol == symbol {
				stock = live
				break
			}
		}
	}

	var (
		wg     sync.WaitGroup
		mu     sync.Mutex
		change []map[string]any
		div    map[string]any
		tech   map[string]any
		sheet  *floorsheetResponse
	)
	wg.Add(4)
	go func() {
		defer wg.Done()
		var raw struct {
			Data []map[string]any `json:"data"`
		}
		u := fmt.Sprintf(changeSummaryURL, url.PathEscape(symbol))
		if err := s.f.getJSON(ctx, "change-summary-"+symbol, u, 5*time.Minute, &raw); err == nil {
			mu.Lock()
			change = raw.Data
			mu.Unlock()
		}
	}()
	go func() {
		defer wg.Done()
		var raw struct {
			Data struct {
				Content []map[string]any `json:"content"`
			} `json:"data"`
		}
		u := fmt.Sprintf(dividendSymURL, url.QueryEscape(symbol), 5)
		if err := s.f.getJSON(ctx, "dividend-"+symbol, u, 10*time.Minute, &raw); err == nil && len(raw.Data.Content) > 0 {
			mu.Lock()
			div = raw.Data.Content[0]
			mu.Unlock()
		}
	}()
	go func() {
		defer wg.Done()
		var raw struct {
			Data struct {
				Content map[string]any `json:"content"`
			} `json:"data"`
		}
		u := fmt.Sprintf(technicalURL, url.QueryEscape(symbol))
		if err := s.f.getJSON(ctx, "technical-"+symbol, u, 10*time.Minute, &raw); err == nil {
			mu.Lock()
			tech = raw.Data.Content
			mu.Unlock()
		}
	}()
	go func() {
		defer wg.Done()
		if fs, err := s.fetchFloorsheet(ctx, symbol, 1, 50); err == nil {
			mu.Lock()
			sheet = &fs
			mu.Unlock()
		}
	}()
	wg.Wait()

	general := map[string]any{
		"marketCap":        stock.MarketCap,
		"floatCap":         stock.FloatCap,
		"paidUpCapital":    stock.PaidUpCapital,
		"faceValue":        stock.FaceValue,
		"listedShares":     stock.ListedShares,
		"publicShares":     stock.PublicShares,
		"promoterShares":   stock.PromoterShares,
		"fiftyTwoWeekHigh": stock.FiftyTwoWeekHigh,
		"fiftyTwoWeekLow":  stock.FiftyTwoWeekLow,
		"eps":              stock.EPS,
		"peRatio":          stock.PERatio,
		"bookValue":        stock.BookValue,
		"oneYearYield":     stock.OneYearYield,
		"fiscalYear":       stock.FiscalYear,
		"instrumentType":   stock.InstrumentType,
	}
	if s.db != nil {
		if rawBlob, ok := s.db.section(symbol, "general_info"); ok {
			var bundled map[string]any
			if json.Unmarshal(rawBlob, &bundled) == nil {
				for k, v := range bundled {
					general[k] = v
				}
			}
		}
	}
	if bundled, ok := s.bundledGeneralInfo(symbol); ok {
		for k, v := range bundled {
			general[k] = v
		}
	}
	payload := map[string]any{
		"stock":         stock,
		"general":       general,
		"changeSummary": change,
		"dividend":      div,
		"technical":     tech,
		"floorsheet":    sheet,
	}
	// Stored per-symbol sections (fundamentals quarters, price history,
	// signals, company news, announcements, financial reports). These are
	// additive fields; older clients ignore them.
	if s.db != nil {
		for _, kind := range []string{"fundamentals", "price_history", "signals", "company_news", "announcements", "financial_reports"} {
			if rawBlob, ok := s.db.section(symbol, kind); ok {
				var v any
				if json.Unmarshal(rawBlob, &v) == nil {
					payload[kind] = v
				}
			}
		}
	}
	writeJSON(w, http.StatusOK, payload)
}

func (s *server) handleTechnical(w http.ResponseWriter, r *http.Request) {
	symbol := strings.ToUpper(strings.TrimSpace(r.PathValue("symbol")))
	// Computed from stored candles first (any symbol with history), with
	// both the contract keys and the app's flat keys exposed.
	if computed, ok := s.technicalRating(symbol); ok {
		out := map[string]any{"symbol": symbol, "content": computed, "derived": true}
		if v, ok := computed["averageSummary"]; ok {
			out["summary"] = v
			out["averageSummary"] = v
		}
		if v, ok := computed["averages"]; ok {
			out["movingAverages"] = v
			out["averages"] = v
		}
		if v, ok := computed["oscillators"]; ok {
			out["oscillators"] = v
		}
		if v, ok := computed["oscillatorSummary"]; ok {
			out["oscillatorSummary"] = v
		}
		if v, ok := computed["name"]; ok {
			out["name"] = v
		}
		if v, ok := computed["date"]; ok {
			out["date"] = v
		}
		writeJSON(w, http.StatusOK, out)
		return
	}
	// Stored technical blob next (seed import), with both the contract keys
	// (summary/movingAverages/oscillators) and the app's flat keys exposed.
	if s.db != nil {
		if rawBlob, ok := s.db.section(symbol, "technical"); ok {
			var content map[string]any
			if json.Unmarshal(rawBlob, &content) == nil {
				out := map[string]any{"symbol": symbol, "content": content, "stale": true}
				for _, k := range []string{"averageSummary", "oscillatorSummary", "averages", "oscillators", "name", "date"} {
					if v, ok := content[k]; ok {
						out[k] = v
					}
				}
				if v, ok := content["averageSummary"]; ok {
					out["summary"] = v
				}
				if v, ok := content["averages"]; ok {
					out["movingAverages"] = v
				}
				writeJSON(w, http.StatusOK, out)
				return
			}
		}
	}
	var raw struct {
		Data struct {
			Content map[string]any `json:"content"`
		} `json:"data"`
	}
	u := fmt.Sprintf(technicalURL, url.QueryEscape(symbol))
	if err := s.f.getJSON(r.Context(), "technical-"+symbol, u, 10*time.Minute, &raw); err != nil {
		if bundled, ok := s.bundledTechnical(symbol); ok {
			writeJSON(w, http.StatusOK, bundled)
			return
		}
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"symbol": symbol, "content": raw.Data.Content})
}

func (s *server) handleDividends(w http.ResponseWriter, r *http.Request) {
	page := queryInt(r, "page", 1)
	if page < 1 {
		page = 1
	}
	size := queryInt(r, "size", 50)
	if size < 1 || size > 500 {
		size = 50
	}
	symbol := strings.ToUpper(strings.TrimSpace(r.URL.Query().Get("symbol")))
	u := fmt.Sprintf(dividendURL, page, size)
	key := fmt.Sprintf("dividends-%d-%d", page, size)
	if symbol != "" {
		u = fmt.Sprintf(dividendSymURL, url.QueryEscape(symbol), size)
		key = "dividends-" + symbol
	}
	var raw struct {
		Data struct {
			PageIndex  int              `json:"pageIndex"`
			TotalPages int              `json:"totalPages"`
			TotalItems int              `json:"totalItems"`
			Content    []map[string]any `json:"content"`
		} `json:"data"`
	}
	if err := s.f.getJSON(r.Context(), key, u, 5*time.Minute, &raw); err != nil {
		if items, total, ok := s.bundledDividends(symbol); ok {
			start := (page - 1) * size
			if start > len(items) {
				start = len(items)
			}
			end := start + size
			if end > len(items) {
				end = len(items)
			}
			pages := 1
			if size > 0 {
				pages = (len(items) + size - 1) / size
			}
			writeJSON(w, http.StatusOK, map[string]any{
				"page": page, "pages": pages, "total": total,
				"items": items[start:end], "stale": true,
			})
			return
		}
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	for _, item := range raw.Data.Content {
		if icon, ok := item["iconUrl"].(string); ok {
			item["iconUrl"] = cdn(icon)
		}
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"page":  raw.Data.PageIndex,
		"pages": raw.Data.TotalPages,
		"total": raw.Data.TotalItems,
		"items": raw.Data.Content,
	})
}

func (s *server) handleBrokers(w http.ResponseWriter, r *http.Request) {
	if s.db != nil {
		if brokers, err := s.db.brokers(); err == nil && len(brokers) > 0 {
			writeJSON(w, http.StatusOK, map[string]any{"brokers": brokers, "updated": s.storedDataTime()})
			return
		}
	}
	var raw []rawBroker
	if err := s.f.getJSON(r.Context(), "brokers", brokerMiniURL, 5*time.Minute, &raw); err != nil {
		raw = s.seed.Brokers
	}
	out := make([]Broker, 0, len(raw))
	for _, b := range raw {
		out = append(out, Broker{
			ID:             b.ID,
			Code:           b.Code,
			Name:           b.Name,
			ImageURL:       cdn(b.ImageURL),
			Rating:         b.AverageRating,
			Ratings:        b.TotalRatings,
			Turnover30:     b.ThirtyDaysTurnover,
			LatestTurnover: b.LatestTurnover,
			Branches:       b.TotalBranches,
			TransferDays:   b.AverageTransferDays,
			DepositDays:    b.AverageDepositDays,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{"brokers": out, "updated": time.Now().UTC().Format(time.RFC3339)})
}

type rawNews struct {
	Title     string `json:"title"`
	NewsURL   string `json:"newsUrl"`
	Thumbnail string `json:"thumbnailUrl"`
	Overview  string `json:"newsOverView"`
	Published string `json:"publishedDate"`
}

func (s *server) handleNews(w http.ResponseWriter, r *http.Request) {
	limit := queryInt(r, "limit", 20)
	if limit < 1 || limit > 100 {
		limit = 20
	}
	symbol := strings.ToUpper(strings.TrimSpace(r.URL.Query().Get("symbol")))
	vendor := strings.TrimSpace(r.URL.Query().Get("vendor"))
	if vendor == "" {
		vendor = "artha-sansar"
	}
	var (
		raw []rawNews
		err error
	)
	if symbol != "" {
		u := fmt.Sprintf(newsCompanyURL, url.QueryEscape(symbol))
		err = s.f.getJSON(r.Context(), "news-company-"+symbol, u, 5*time.Minute, &raw)
	} else {
		u := fmt.Sprintf(newsVendorURL, url.PathEscape(vendor))
		err = s.f.getJSON(r.Context(), "news-vendor-"+vendor, u, 5*time.Minute, &raw)
	}
	if err != nil {
		// Stored news (with engagements) is the fallback; company news
		// comes from the per-symbol section when a symbol was requested.
		if symbol != "" && s.db != nil {
			if items, ok := s.companyNews(symbol, limit); ok {
				writeJSON(w, http.StatusOK, map[string]any{"news": items, "stale": true})
				return
			}
		}
		if s.db != nil {
			v := vendor
			if symbol != "" {
				v = ""
			}
			if items, derr := s.db.newsList(v, limit); derr == nil && len(items) > 0 {
				writeJSON(w, http.StatusOK, map[string]any{"news": items, "stale": true})
				return
			}
		}
		writeJSON(w, http.StatusOK, map[string]any{"news": s.seed.News, "stale": true})
		return
	}
	if len(raw) > limit {
		raw = raw[:limit]
	}
	out := make([]NewsItem, 0, len(raw))
	for i, n := range raw {
		out = append(out, NewsItem{
			ID:          NewsID(fmt.Sprintf("%d-%d", i+1, len(n.Title))),
			Title:       n.Title,
			Description: stripHTML(n.Overview),
			ImageURL:    n.Thumbnail,
			CreatedDate: n.Published,
			LaunchURL:   n.NewsURL,
			Vendor:      vendor,
		})
	}
	writeJSON(w, http.StatusOK, map[string]any{"news": out})
}

func stripHTML(s string) string {
	var b strings.Builder
	inTag := false
	for _, r := range s {
		switch {
		case r == '<':
			inTag = true
		case r == '>':
			inTag = false
		case !inTag:
			b.WriteRune(r)
		}
	}
	out := strings.TrimSpace(b.String())
	// Truncate by runes, not bytes: Nepali text is multi-byte and a byte
	// cut can split a character.
	if runes := []rune(out); len(runes) > 300 {
		out = string(runes[:300]) + "…"
	}
	return out
}

// companyNews maps the stored per-symbol company-news section
// ([{title,url,thumbnailUrl,overview,...}]) into NewsItems.
func (s *server) companyNews(symbol string, limit int) ([]NewsItem, bool) {
	rawBlob, ok := s.db.section(symbol, "company_news")
	if !ok {
		return nil, false
	}
	var rows []struct {
		Title       string `json:"title"`
		URL         string `json:"url"`
		Thumbnail   string `json:"thumbnailUrl"`
		Overview    string `json:"overview"`
		PublishedAt string `json:"publishedAt"`
		CreatedAt   string `json:"createdAt"`
	}
	if json.Unmarshal(rawBlob, &rows) != nil || len(rows) == 0 {
		return nil, false
	}
	if len(rows) > limit {
		rows = rows[:limit]
	}
	out := make([]NewsItem, 0, len(rows))
	for i, row := range rows {
		created := row.PublishedAt
		if created == "" {
			created = row.CreatedAt
		}
		out = append(out, NewsItem{
			ID:          NewsID(fmt.Sprintf("%s-%d", symbol, i+1)),
			Title:       row.Title,
			Description: stripHTML(row.Overview),
			ImageURL:    row.Thumbnail,
			CreatedDate: created,
			LaunchURL:   row.URL,
			Vendor:      "company-news",
		})
	}
	return out, true
}

var _ = json.Marshal

// bundledGeneralInfo returns the bundled general-info record for a symbol
// (52-week highs/lows, averages, all-time high/low, caps). It overlays the
// stocks.json snapshot, whose 52-week fields can be stale.
func (s *server) bundledGeneralInfo(symbol string) (map[string]any, bool) {
	var all map[string]map[string]any
	if err := readJSON(filepath.Join(s.seedDir, "stock_details", "general_info.json"), &all); err != nil {
		return nil, false
	}
	info, ok := all[symbol]
	return info, ok
}

// bundledFloorsheet converts the app's latest-day floorsheet snapshot into the
// public API shape. It keeps the backend useful with no upstream connectivity.
func (s *server) bundledFloorsheet(symbol string) (floorsheetResponse, error) {
	var raw struct {
		TotalAmount float64 `json:"totalAmount"`
		TotalQty    int64   `json:"totalQty"`
		TotalTrades int     `json:"totalTrades"`
		Trades      []struct {
			ContractID     int64   `json:"contractId"`
			BuyerBrokerID  string  `json:"buyerBrokerId"`
			SellerBrokerID string  `json:"sellerBrokerId"`
			Quantity       int64   `json:"quantity"`
			Rate           float64 `json:"rate"`
			Amount         float64 `json:"amount"`
			BuyerBroker    string  `json:"buyerBrokerName"`
			SellerBroker   string  `json:"sellerBrokerName"`
			Time           string  `json:"time"`
		} `json:"trades"`
	}
	if err := readJSON(filepath.Join(s.seedDir, "floorsheets", symbol+".json"), &raw); err != nil {
		return floorsheetResponse{}, err
	}
	out := floorsheetResponse{
		Symbol: symbol, TotalAmount: raw.TotalAmount, TotalQty: raw.TotalQty,
		TotalTrades: raw.TotalTrades, Page: 1, Pages: 1,
	}
	for _, t := range raw.Trades {
		out.Trades = append(out.Trades, trade{
			ContractID: t.ContractID, BuyerMemberID: t.BuyerBrokerID,
			SellerMemberID: t.SellerBrokerID, BuyerBrokerID: t.BuyerBrokerID,
			SellerBrokerID: t.SellerBrokerID, Quantity: t.Quantity, Rate: t.Rate,
			Amount: t.Amount, BuyerBroker: t.BuyerBroker, SellerBroker: t.SellerBroker,
			Time: t.Time,
		})
	}
	return out, nil
}

func (s *server) bundledTechnical(symbol string) (map[string]any, bool) {
	var raw map[string]any
	if err := readJSON(filepath.Join(s.seedDir, "technicals", symbol+".json"), &raw); err != nil {
		return nil, false
	}
	out := map[string]any{
		"symbol":  symbol,
		"content": raw,
		"stale":   true,
	}
	if summary, ok := raw["averageSummary"]; ok {
		out["summary"] = summary
	}
	if averages, ok := raw["averages"]; ok {
		out["movingAverages"] = averages
	}
	if oscillators, ok := raw["oscillators"]; ok {
		out["oscillators"] = oscillators
	}
	return out, true
}

func (s *server) bundledDividends(symbol string) ([]map[string]any, int, bool) {
	var items []map[string]any
	if err := readJSON(filepath.Join(s.seedDir, "tools", "dividends.json"), &items); err != nil {
		return nil, 0, false
	}
	if symbol == "" {
		return items, len(items), true
	}
	filtered := make([]map[string]any, 0, len(items))
	for _, item := range items {
		if strings.EqualFold(strings.TrimSpace(toString(item["symbol"])), symbol) {
			filtered = append(filtered, item)
		}
	}
	return filtered, len(filtered), true
}

func toString(v any) string {
	if v == nil {
		return ""
	}
	if s, ok := v.(string); ok {
		return s
	}
	return ""
}
