package main

// Direct NEPSE exchange fetcher.
//
// Adapted from our internal trading portal's fetcher (internal/fetcher):
// the exchange exposes a stable public JSON API behind a "Salter" token
// handshake — GET /api/authenticate/prove returns an access token plus
// salts, the token is cut up with salterToken, and floorsheet POSTs carry
// an obfuscated id derived from the market-open id and the day of month.
//
// This is what makes the backend independent: home/index/daily-stat data
// and the full floorsheet come straight from nepalstock.com.np (with the
// .com mirror as fallback), are validated, and land in SQLite. Candles and
// per-symbol aggregates are then recomputed locally from stored trades.
//
// Sources used:
//   GET  /api/authenticate/prove
//   GET  /api/nots/nepse-data/market-open
//   GET  /api/nots/nepse-index            (main indices)
//   GET  /api/nots                         (sector sub-indices)
//   GET  /api/nots/securityDailyTradeStat/58
//   GET  /api/nots/company/list            (official names/sectors)
//   POST /api/nots/nepse-data/floorsheet   (paged, 500/page)

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"sort"
	"strconv"
	"strings"
	"time"
)

type nepseFetcher struct {
	baseURL string
	client  *http.Client
}

func newNepseFetcher() *nepseFetcher {
	base := os.Getenv("NEPSE_BASE_URL")
	if base == "" {
		base = "https://www.nepalstock.com.np"
	}
	tr := &http.Transport{
		DialContext:     (&net.Dialer{Timeout: 10 * time.Second}).DialContext,
		MaxIdleConns:    4,
		IdleConnTimeout: 60 * time.Second,
		// The exchange drops aged keep-alives mid-pagination; a fresh
		// connection per request matches browser behaviour.
		DisableKeepAlives: true,
	}
	return &nepseFetcher{
		baseURL: strings.TrimRight(base, "/"),
		client: &http.Client{
			Transport: tr,
			Timeout:   30 * time.Second,
			CheckRedirect: func(req *http.Request, via []*http.Request) error {
				if len(via) > 0 && !strings.EqualFold(req.URL.Host, via[0].URL.Host) {
					return fmt.Errorf("nepse: cross-host redirect blocked (%s)", req.URL.Host)
				}
				if len(via) >= 5 {
					return fmt.Errorf("nepse: stopped after 5 redirects")
				}
				return nil
			},
		},
	}
}

var errNepseNoData = errors.New("nepse: no data returned")

// candidateBaseURLs returns the configured origin plus its known mirror.
// Only HTTPS origins are trusted (loopback exception for tests).
func (f *nepseFetcher) candidateBaseURLs() []string {
	urls := []string{f.baseURL}
	if mirror := deriveNepseMirror(urls[0]); mirror != "" && mirror != urls[0] {
		urls = append(urls, mirror)
	}
	filtered := urls[:0]
	for _, u := range urls {
		if nepseURLAllowed(u) {
			filtered = append(filtered, u)
		}
	}
	return filtered
}

func nepseURLAllowed(raw string) bool {
	u, err := url.Parse(raw)
	if err != nil || u.Host == "" {
		return false
	}
	if strings.EqualFold(u.Scheme, "https") {
		return true
	}
	host := u.Hostname()
	if strings.EqualFold(host, "localhost") {
		return true
	}
	ip := net.ParseIP(host)
	return ip != nil && ip.IsLoopback()
}

func deriveNepseMirror(raw string) string {
	u, err := url.Parse(raw)
	if err != nil {
		return ""
	}
	switch strings.ToLower(u.Hostname()) {
	case "www.nepalstock.com.np", "nepalstock.com.np":
		u.Host = "www.nepalstock.com"
	case "www.nepalstock.com", "nepalstock.com":
		u.Host = "www.nepalstock.com.np"
	default:
		return ""
	}
	u.Path, u.RawQuery, u.Fragment = "", "", ""
	return u.String()
}

// --- Salter handshake (exchange protocol, ported from internal/fetcher) ---

type nepseProve struct {
	AccessToken string  `json:"accessToken"`
	Salt1       float64 `json:"salt1"`
	Salt2       float64 `json:"salt2"`
	Salt3       float64 `json:"salt3"`
	Salt4       float64 `json:"salt4"`
	Salt5       float64 `json:"salt5"`
}

type nepseMarketOpen struct {
	ID     float64 `json:"id"`
	IsOpen string  `json:"isOpen"`
	AsOf   string  `json:"asOf"`
}

func salterToken(p nepseProve) string {
	tok := p.AccessToken
	digits := func(v float64) (int, int, int) {
		n := int(v)
		return (n / 100) % 10, (n / 10) % 10, n % 10
	}
	h, t, u := digits(p.Salt2)
	table := []int{5, 8, 4, 7, 9, 4, 6, 9, 5, 5, 6, 5, 3, 5, 4, 4, 9, 6, 6, 8, 8, 6, 8, 6, 5, 8, 4, 7, 3, 4, 7, 3}
	load := func(i int) int {
		if i >= 0 && i < len(table) {
			return table[i]
		}
		if i == len(table) {
			return 9
		}
		return 0
	}
	idx := []int{load(t+u+h) + 22, h + t + load(h+t+u) + 32, h + t + load(h+t+u) + 60, t + load(t+u+h) + 88, h + load(h+t+u) + 110}
	cuts := []int{idx[0], idx[1], idx[2], idx[3], idx[4]}
	for i := range cuts {
		if cuts[i] < 0 {
			cuts[i] = 0
		}
		if cuts[i] > len(tok) {
			cuts[i] = len(tok)
		}
	}
	if !(cuts[0] < cuts[1] && cuts[1] < cuts[2] && cuts[2] < cuts[3] && cuts[3] < cuts[4] && cuts[4] < len(tok)) {
		return tok
	}
	out := tok
	for i := len(cuts) - 1; i >= 0; i-- {
		out = out[:cuts[i]] + out[cuts[i]+1:]
	}
	return out
}

func obfuscatedID(market, day int, p nepseProve) int {
	table := []int{147, 117, 239, 143, 157, 312, 161, 612, 512, 804, 411, 527, 170, 511, 421, 667, 764, 621, 301, 106, 133, 793, 411, 511, 312, 423, 344, 346, 653, 758, 342, 222, 236, 811, 711, 611, 122, 447, 128, 199, 183, 135, 489, 703, 800, 745, 152, 863, 134, 211, 142, 564, 375, 793, 212, 153, 138, 153, 648, 611, 151, 649, 318, 143, 117, 756, 119, 141, 717, 113, 112, 146, 162, 660, 693, 261, 362, 354, 251, 641, 157, 178, 631, 192, 734, 445, 192, 591, 731, 852, 384, 565, 596, 451, 772, 624, 691}
	dummy := 0
	if market >= 0 && market < len(table) {
		dummy = table[market]
	}
	e := dummy + market + 2*day
	idx := 3
	if e%10 < 4 {
		idx = 1
	}
	salts := []int{int(p.Salt1), int(p.Salt2), int(p.Salt3), int(p.Salt4), int(p.Salt5)}
	return e + salts[idx]*day - salts[idx-1]
}

// --- HTTP plumbing ---

func (f *nepseFetcher) headers(req *http.Request, referer, auth string) {
	req.Header.Set("Referer", referer)
	req.Header.Set("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36")
	if auth != "" {
		req.Header.Set("Authorization", "Salter "+auth)
	}
}

type nepseStatusError struct{ code int }

func (e *nepseStatusError) Error() string { return fmt.Sprintf("nepse status %d", e.code) }

func isRetryableNepseErr(err error) bool {
	var hs *nepseStatusError
	if errors.As(err, &hs) {
		return hs.code == http.StatusTooManyRequests || hs.code >= 500
	}
	return true
}

func (f *nepseFetcher) getJSON(ctx context.Context, endpoint, auth, referer string, out any) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
	if err != nil {
		return err
	}
	f.headers(req, referer, auth)
	resp, err := f.client.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return &nepseStatusError{code: resp.StatusCode}
	}
	return json.NewDecoder(io.LimitReader(resp.Body, 16<<20)).Decode(out)
}

func (f *nepseFetcher) postJSON(ctx context.Context, endpoint, auth, referer string, id int, out any) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, endpoint, bytes.NewBufferString(fmt.Sprintf(`{"id":%d}`, id)))
	if err != nil {
		return err
	}
	f.headers(req, referer, auth)
	req.Header.Set("Content-Type", "application/json")
	resp, err := f.client.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return &nepseStatusError{code: resp.StatusCode}
	}
	return json.NewDecoder(io.LimitReader(resp.Body, 16<<20)).Decode(out)
}

func (f *nepseFetcher) prove(ctx context.Context, base string) (nepseProve, string, int, nepseMarketOpen, error) {
	var p nepseProve
	if err := f.getJSON(ctx, base+"/api/authenticate/prove", "", base, &p); err != nil {
		return p, "", 0, nepseMarketOpen{}, err
	}
	auth := salterToken(p)
	var mo nepseMarketOpen
	if err := f.getJSON(ctx, base+"/api/nots/nepse-data/market-open", auth, base, &mo); err != nil {
		return p, auth, 0, mo, err
	}
	id := obfuscatedID(int(mo.ID), time.Now().In(nepalLocation()).Day(), p)
	return p, auth, id, mo, nil
}

// --- Live snapshot ---

type liveIndexQuote struct {
	ID        int     `json:"id"`
	Name      string  `json:"name"`
	Value     float64 `json:"value"`
	Change    float64 `json:"change"`
	ChangePct float64 `json:"change_pct"`
	High      float64 `json:"high"`
	Low       float64 `json:"low"`
	PrevClose float64 `json:"prev_close"`
}

type liveSecurity struct {
	Symbol         string `json:"symbol"`
	Name           string `json:"name"`
	Sector         string `json:"sector"`
	InstrumentType string `json:"instrument_type"`
	ActiveStatus   string `json:"active_status"`
}

type liveDailyStat struct {
	Symbol           string  `json:"symbol"`
	LastTradedPrice  float64 `json:"lastTradedPrice"`
	PreviousClose    float64 `json:"previousClose"`
	PercentageChange float64 `json:"percentageChange"`
	TotalTradeQty    int64   `json:"totalTradeQuantity"`
}

type liveSnapshot struct {
	FetchedAt    time.Time
	MarketOpen   bool
	MarketStatus string
	AsOf         string
	NepseIndex   *liveIndexQuote
	Mains        []liveIndexQuote
	Sectors      []liveIndexQuote
	Securities   []liveSecurity
	DailyStats   []liveDailyStat
}

type nepseIndexDTO struct {
	ID            int     `json:"id"`
	Index         string  `json:"index"`
	Close         float64 `json:"close"`
	High          float64 `json:"high"`
	Low           float64 `json:"low"`
	PreviousClose float64 `json:"previousClose"`
	Change        float64 `json:"change"`
	PerChange     float64 `json:"perChange"`
	CurrentValue  float64 `json:"currentValue"`
}

func (d nepseIndexDTO) toQuote() liveIndexQuote {
	v := d.CurrentValue
	if v <= 0 {
		v = d.Close
	}
	return liveIndexQuote{ID: d.ID, Name: strings.TrimSpace(d.Index), Value: v,
		Change: d.Change, ChangePct: d.PerChange, High: d.High, Low: d.Low, PrevClose: d.PreviousClose}
}

func pickMainIndex(list []nepseIndexDTO) *liveIndexQuote {
	for _, it := range list {
		if strings.EqualFold(strings.TrimSpace(it.Index), "NEPSE Index") || it.ID == 58 {
			q := it.toQuote()
			if q.Value > 0 {
				return &q
			}
		}
	}
	for _, it := range list {
		q := it.toQuote()
		if q.Value > 0 {
			return &q
		}
	}
	return nil
}

func liveScore(s *liveSnapshot, includeSecurities bool) int {
	if s == nil {
		return -1
	}
	score := 0
	if s.MarketStatus != "" {
		score++
	}
	if s.NepseIndex != nil {
		score++
	}
	if len(s.Sectors) > 0 {
		score++
	}
	if len(s.DailyStats) > 0 {
		score++
	}
	if includeSecurities && len(s.Securities) > 0 {
		score++
	}
	return score
}

// FetchLiveSnapshot returns the most complete snapshot across origins.
func (f *nepseFetcher) FetchLiveSnapshot(ctx context.Context, includeSecurities bool) (*liveSnapshot, error) {
	origins := f.candidateBaseURLs()
	if len(origins) == 0 {
		return nil, fmt.Errorf("no NEPSE origin configured")
	}
	maxScore := 4
	if includeSecurities {
		maxScore = 5
	}
	var best *liveSnapshot
	bestScore := -1
	var errs []error
	for i, base := range origins {
		if ctx.Err() != nil {
			break
		}
		originCtx := ctx
		var cancel context.CancelFunc
		if deadline, ok := ctx.Deadline(); ok {
			remaining := time.Until(deadline)
			if left := len(origins) - i; left > 1 && remaining > 0 {
				originCtx, cancel = context.WithTimeout(ctx, remaining/time.Duration(left))
			}
		}
		snap, err := f.fetchLiveFromOrigin(originCtx, base, includeSecurities)
		if cancel != nil {
			cancel()
		}
		if err != nil {
			errs = append(errs, fmt.Errorf("%s: %w", base, err))
			continue
		}
		if score := liveScore(snap, includeSecurities); score > bestScore {
			best, bestScore = snap, score
		}
		if bestScore >= maxScore {
			break
		}
	}
	if best != nil {
		return best, nil
	}
	if len(errs) == 0 {
		return nil, errNepseNoData
	}
	return nil, errors.Join(errs...)
}

func (f *nepseFetcher) fetchLiveFromOrigin(ctx context.Context, base string, includeSecurities bool) (*liveSnapshot, error) {
	_, auth, _, mo, err := f.prove(ctx, base)
	if err != nil {
		return nil, err
	}
	snap := &liveSnapshot{FetchedAt: time.Now()}
	gotAny := false
	status := strings.ToUpper(strings.TrimSpace(mo.IsOpen))
	snap.MarketStatus = status
	snap.MarketOpen = status == "OPEN"
	snap.AsOf = strings.TrimSpace(mo.AsOf)
	if status != "" {
		gotAny = true
	}

	var mainIndices []nepseIndexDTO
	if err := f.getJSON(ctx, base+"/api/nots/nepse-index", auth, base, &mainIndices); err == nil && len(mainIndices) > 0 {
		if q := pickMainIndex(mainIndices); q != nil {
			snap.NepseIndex = q
			gotAny = true
		}
		for _, dto := range mainIndices {
			q := dto.toQuote()
			if q.Name != "" && q.Value > 0 {
				snap.Mains = append(snap.Mains, q)
			}
		}
	}

	var subs []nepseIndexDTO
	if err := f.getJSON(ctx, base+"/api/nots", auth, base, &subs); err != nil || !hasNumericIndices(subs) {
		var alt []nepseIndexDTO
		if altErr := f.getJSON(ctx, base+"/api/nots/index", auth, base, &alt); altErr == nil && hasNumericIndices(alt) {
			subs = alt
		}
	}
	for _, it := range subs {
		q := it.toQuote()
		if q.Name == "" || q.Value <= 0 {
			continue
		}
		if snap.NepseIndex == nil && strings.EqualFold(q.Name, "NEPSE Index") {
			c := q
			snap.NepseIndex = &c
		}
		snap.Sectors = append(snap.Sectors, q)
	}
	if len(snap.Sectors) > 0 {
		gotAny = true
	}

	var stats []liveDailyStat
	if err := f.getJSON(ctx, base+"/api/nots/securityDailyTradeStat/58", auth, base, &stats); err == nil && len(stats) > 0 {
		clean := stats[:0]
		for _, st := range stats {
			st.Symbol = strings.ToUpper(strings.TrimSpace(st.Symbol))
			if st.Symbol != "" {
				clean = append(clean, st)
			}
		}
		snap.DailyStats = clean
		if len(clean) > 0 {
			gotAny = true
		}
	}

	if includeSecurities {
		var rawSecs json.RawMessage
		if err := f.getJSON(ctx, base+"/api/nots/company/list", auth, base, &rawSecs); err != nil {
			_ = f.getJSON(ctx, base+"/api/nots/security?nonDelisted=true", auth, base, &rawSecs)
		}
		if len(rawSecs) > 0 {
			snap.Securities = parseLiveSecurities(rawSecs)
			if len(snap.Securities) > 0 {
				gotAny = true
			}
		}
	}
	if !gotAny {
		return nil, errNepseNoData
	}
	return snap, nil
}

func hasNumericIndices(list []nepseIndexDTO) bool {
	for _, it := range list {
		if strings.TrimSpace(it.Index) != "" && (it.CurrentValue > 0 || it.Close > 0) {
			return true
		}
	}
	return false
}

type publicCompanyDTO struct {
	Symbol         string `json:"symbol"`
	CompanyName    string `json:"companyName"`
	SecurityName   string `json:"securityName"`
	SectorName     string `json:"sectorName"`
	InstrumentType any    `json:"instrumentType"`
	Status         string `json:"status"`
	ActiveStatus   string `json:"activeStatus"`
}

func parseLiveSecurities(raw json.RawMessage) []liveSecurity {
	var list []publicCompanyDTO
	target := raw
	if json.Unmarshal(raw, &list) != nil {
		var wrapped struct {
			Content []publicCompanyDTO `json:"content"`
		}
		if json.Unmarshal(raw, &wrapped) != nil {
			return nil
		}
		list = wrapped.Content
		target = nil
	}
	_ = target
	out := make([]liveSecurity, 0, len(list))
	for _, it := range list {
		sym := strings.ToUpper(strings.TrimSpace(it.Symbol))
		if sym == "" {
			continue
		}
		name := strings.TrimSpace(it.SecurityName)
		if name == "" {
			name = strings.TrimSpace(it.CompanyName)
		}
		active := strings.TrimSpace(it.ActiveStatus)
		if active == "" {
			active = strings.TrimSpace(it.Status)
		}
		inst := ""
		switch v := it.InstrumentType.(type) {
		case string:
			inst = strings.TrimSpace(v)
		case map[string]any:
			if code, ok := v["code"].(string); ok {
				inst = strings.TrimSpace(code)
			} else if desc, ok := v["description"].(string); ok {
				inst = strings.TrimSpace(desc)
			}
		}
		out = append(out, liveSecurity{Symbol: sym, Name: name, Sector: strings.TrimSpace(it.SectorName), InstrumentType: inst, ActiveStatus: active})
	}
	return out
}

// --- Floorsheet ---

type nepseTradeRow struct {
	BusinessDate string   `json:"businessDate"`
	ContractID   flexInt  `json:"contractId"`
	Symbol       string   `json:"stockSymbol"`
	Buyer        flexInt  `json:"buyerMemberId"`
	Seller       flexInt  `json:"sellerMemberId"`
	Quantity     float64  `json:"contractQuantity"`
	Rate         float64  `json:"contractRate"`
	Amount       *float64 `json:"contractAmount"`
	TradeTime    string   `json:"tradeTime"`
}

// flexInt accepts numeric or string JSON numbers.
type flexInt int64

func (n *flexInt) UnmarshalJSON(b []byte) error {
	s := strings.Trim(strings.TrimSpace(string(b)), `"`)
	if s == "null" || s == "" {
		*n = 0
		return nil
	}
	if i, err := strconv.ParseInt(strings.ReplaceAll(s, ",", ""), 10, 64); err == nil {
		*n = flexInt(i)
		return nil
	}
	fv, err := strconv.ParseFloat(strings.ReplaceAll(s, ",", ""), 64)
	if err != nil {
		return err
	}
	*n = flexInt(int64(fv))
	return nil
}

type nepseFloorsheetPage struct {
	Content          []nepseTradeRow `json:"content"`
	TotalPages       int             `json:"totalPages"`
	TotalElements    *int64          `json:"totalElements"`
	Number           *int            `json:"number"`
	NumberOfElements *int            `json:"numberOfElements"`
	Last             *bool           `json:"last"`
}

type nepseFloorsheetResponse struct {
	Floorsheets nepseFloorsheetPage `json:"floorsheets"`
}

func validateNepseRow(item nepseTradeRow, businessDate string, seen map[int64]struct{}, allowMissingBrokers bool) (storedTrade, error) {
	cid := int64(item.ContractID)
	cidStr := strconv.FormatInt(cid, 10)
	if len(cidStr) < 9 {
		return storedTrade{}, fmt.Errorf("invalid contract %q", cidStr)
	}
	if cidStr[:8] != businessDate {
		return storedTrade{}, fmt.Errorf("contract %q not for date %s", cidStr, businessDate)
	}
	if _, dup := seen[cid]; dup {
		return storedTrade{}, fmt.Errorf("duplicate contract %q", cidStr)
	}
	seen[cid] = struct{}{}
	buyer, seller := int(item.Buyer), int(item.Seller)
	if allowMissingBrokers {
		// Intraday pages may not publish broker ids yet; keep 0.
	} else if buyer == 0 || seller == 0 {
		nowNPT := time.Now().In(nepalLocation())
		isTodayIntraday := businessDate == nowNPT.Format("20060102") && nowNPT.Hour() < 15
		if !isTodayIntraday {
			return storedTrade{}, fmt.Errorf("contract %q missing broker ids", cidStr)
		}
	}
	sym := strings.ToUpper(strings.TrimSpace(item.Symbol))
	if sym == "" {
		return storedTrade{}, fmt.Errorf("contract %q empty symbol", cidStr)
	}
	qty := item.Quantity
	if qty <= 0 || qty != float64(int64(qty)) || item.Rate <= 0 {
		return storedTrade{}, fmt.Errorf("contract %q invalid qty/rate", cidStr)
	}
	amount := qty * item.Rate
	if item.Amount != nil {
		amt := *item.Amount
		if amt <= 0 {
			return storedTrade{}, fmt.Errorf("contract %q invalid amount", cidStr)
		}
		diff := amt - amount
		if diff < 0 {
			diff = -diff
		}
		if diff > amount*0.001 && diff > 1 {
			return storedTrade{}, fmt.Errorf("contract %q amount mismatch", cidStr)
		}
		amount = amt
	}
	hms := tradeClockHMS(item.TradeTime)
	if strings.TrimSpace(item.TradeTime) != "" && hms == "" {
		return storedTrade{}, fmt.Errorf("contract %q unparseable tradeTime", cidStr)
	}
	return storedTrade{
		ContractID: cid, BusinessDate: businessDate, Symbol: sym,
		BuyerID: buyer, SellerID: seller, Qty: int64(qty), Rate: item.Rate,
		Amount: amount, Time: hms,
	}, nil
}

// FetchFloorsheetDay fetches a full trading day ascending (final floorsheet).
func (f *nepseFetcher) FetchFloorsheetDay(ctx context.Context, businessDate string) ([]storedTrade, error) {
	return f.fetchFloorsheet(ctx, businessDate, 0, false)
}

// FetchFloorsheetIncremental fetches trades newer than afterContractID in
// descending order, stopping at the watermark (intraday refresh).
func (f *nepseFetcher) FetchFloorsheetIncremental(ctx context.Context, businessDate string, afterContractID int64) ([]storedTrade, error) {
	return f.fetchFloorsheet(ctx, businessDate, afterContractID, true)
}

func (f *nepseFetcher) fetchFloorsheet(ctx context.Context, businessDate string, afterContractID int64, incremental bool) ([]storedTrade, error) {
	if _, err := time.Parse("20060102", businessDate); err != nil {
		return nil, fmt.Errorf("invalid business date %q: %w", businessDate, err)
	}
	origins := f.candidateBaseURLs()
	if len(origins) == 0 {
		return nil, fmt.Errorf("no NEPSE origin configured")
	}
	var lastErr error
	var semanticErr error
	for _, base := range origins {
		rows, err := f.fetchFloorsheetFrom(ctx, base, businessDate, afterContractID, incremental)
		if err == nil {
			return rows, nil
		}
		wrapped := fmt.Errorf("%s: %w", base, err)
		// A definitive "wrong date / no session" answer from one origin
		// must not be erased by a transport error (or a different wrong
		// date) from the mirror — the exchange only serves the latest
		// session, so older dates legitimately answer with that day.
		if errors.Is(err, errNepseNoData) || strings.Contains(err.Error(), "not for date") {
			if semanticErr == nil {
				semanticErr = wrapped
			}
		} else if semanticErr == nil {
			lastErr = wrapped
		}
	}
	if semanticErr != nil {
		return nil, semanticErr
	}
	return nil, lastErr
}

func (f *nepseFetcher) fetchFloorsheetFrom(ctx context.Context, base, businessDate string, afterContractID int64, incremental bool) ([]storedTrade, error) {
	_, auth, id, _, err := f.prove(ctx, base)
	if err != nil {
		return nil, err
	}
	sortDir := "asc"
	if incremental {
		sortDir = "desc"
	}
	seen := map[int64]struct{}{}
	var out []storedTrade
	const maxPages = 1000
	expectedPages := 0
	totalRows := 0
	for page := 0; page < maxPages; page++ {
		endpoint := fmt.Sprintf("%s/api/nots/nepse-data/floorsheet?page=%d&size=500&businessDate=%s&sort=contractId,%s", base, page, url.QueryEscape(businessDate), sortDir)
		var resp nepseFloorsheetResponse
		var pageErr error
		for attempt := 0; attempt < 3; attempt++ {
			if attempt > 0 {
				select {
				case <-ctx.Done():
					return nil, ctx.Err()
				case <-time.After(time.Duration(attempt) * 300 * time.Millisecond):
				}
			}
			pageErr = f.postJSON(ctx, endpoint, auth, base, id, &resp)
			if pageErr == nil {
				break
			}
			if !isRetryableNepseErr(pageErr) {
				break
			}
		}
		if pageErr != nil {
			return nil, pageErr
		}
		fp := resp.Floorsheets
		if fp.Number != nil && *fp.Number != page {
			return nil, fmt.Errorf("page %d identified as %d", page, *fp.Number)
		}
		if fp.TotalPages > 0 {
			if expectedPages == 0 {
				expectedPages = fp.TotalPages
			} else if incremental {
				if fp.TotalPages < expectedPages {
					return nil, fmt.Errorf("total pages shrank")
				}
				expectedPages = fp.TotalPages
			} else if fp.TotalPages != expectedPages {
				return nil, fmt.Errorf("total pages changed")
			}
		}
		hitWatermark := false
		pageRows := make([]storedTrade, 0, len(fp.Content))
		for _, item := range fp.Content {
			tr, verr := validateNepseRow(item, businessDate, seen, incremental)
			if verr != nil {
				// Intraday pagination can repeat boundary contracts.
				if incremental && strings.Contains(verr.Error(), "duplicate") {
					continue
				}
				return nil, verr
			}
			if incremental && afterContractID > 0 && tr.ContractID <= afterContractID {
				hitWatermark = true
				break
			}
			pageRows = append(pageRows, tr)
		}
		out = append(out, pageRows...)
		totalRows += len(fp.Content)
		if hitWatermark {
			break
		}
		count := len(fp.Content)
		if fp.TotalPages > 0 {
			if count == 0 {
				return nil, fmt.Errorf("empty page %d before final page", page)
			}
			if page+1 >= fp.TotalPages {
				if !incremental && fp.TotalElements != nil && int64(totalRows) != *fp.TotalElements {
					return nil, fmt.Errorf("declared %d rows, got %d", *fp.TotalElements, totalRows)
				}
				break
			}
		} else if count < 500 {
			break
		}
	}
	if len(out) == 0 && !incremental {
		return nil, fmt.Errorf("%w for %s", errNepseNoData, businessDate)
	}
	sort.Slice(out, func(i, j int) bool { return out[i].ContractID < out[j].ContractID })
	return out, nil
}

// FetchSecurityIDs resolves official numeric security ids by symbol from
// /api/nots/security (942 entries; the ids the marketdepth endpoints key on).
func (f *nepseFetcher) FetchSecurityIDs(ctx context.Context) (map[string]int, error) {
	var lastErr error
	for _, base := range f.candidateBaseURLs() {
		_, auth, _, _, err := f.prove(ctx, base)
		if err != nil {
			lastErr = err
			continue
		}
		var list []struct {
			ID     int    `json:"id"`
			Symbol string `json:"symbol"`
		}
		if err := f.getJSON(ctx, base+"/api/nots/security", auth, base, &list); err != nil {
			lastErr = err
			continue
		}
		out := make(map[string]int, len(list))
		for _, e := range list {
			if e.Symbol != "" && e.ID > 0 {
				out[strings.ToUpper(e.Symbol)] = e.ID
			}
		}
		if len(out) > 0 {
			return out, nil
		}
	}
	if lastErr != nil {
		return nil, lastErr
	}
	return nil, errNepseNoData
}

// FetchMarketDepth returns the official live order-book depth payload for a
// security id. The endpoint only answers during market hours (empty body
// otherwise); marketdepth-ol is the online variant tried second.
func (f *nepseFetcher) FetchMarketDepth(ctx context.Context, securityID int) (json.RawMessage, bool, error) {
	paths := []string{
		fmt.Sprintf("/api/nots/nepse-data/marketdepth/%d", securityID),
		fmt.Sprintf("/api/nots/nepse-data/marketdepth-ol/%d", securityID),
	}
	var lastErr error
	for _, base := range f.candidateBaseURLs() {
		_, auth, _, _, err := f.prove(ctx, base)
		if err != nil {
			lastErr = err
			continue
		}
		for _, path := range paths {
			req, rerr := http.NewRequestWithContext(ctx, http.MethodGet, base+path, nil)
			if rerr != nil {
				return nil, false, rerr
			}
			f.headers(req, base, auth)
			resp, derr := f.client.Do(req)
			if derr != nil {
				lastErr = derr
				continue
			}
			body, _ := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
			resp.Body.Close()
			if resp.StatusCode != 200 {
				lastErr = &nepseStatusError{code: resp.StatusCode}
				continue
			}
			body = bytesTrimSpace(body)
			if len(body) == 0 || string(body) == "null" {
				continue
			}
			return json.RawMessage(body), true, nil
		}
	}
	if lastErr != nil {
		return nil, false, lastErr
	}
	return nil, false, nil
}

func bytesTrimSpace(b []byte) []byte {
	for len(b) > 0 && (b[0] == ' ' || b[0] == '\n' || b[0] == '\r' || b[0] == '\t') {
		b = b[1:]
	}
	for len(b) > 0 {
		c := b[len(b)-1]
		if c == ' ' || c == '\n' || c == '\r' || c == '\t' {
			b = b[:len(b)-1]
		} else {
			break
		}
	}
	return b
}
