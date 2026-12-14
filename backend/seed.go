package main

import (
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"strings"
)

type kv struct {
	Name  string  `json:"name"`
	Value float64 `json:"value"`
}

type rawMover struct {
	Symbol             string  `json:"symbol"`
	Name               string  `json:"name"`
	Icon               string  `json:"icon"`
	IconURL            string  `json:"iconUrl"`
	Logo               string  `json:"logo"`
	LastTradedPrice    float64 `json:"lastTradedPrice"`
	LTP                float64 `json:"ltp"`
	Close              float64 `json:"close"`
	Change             float64 `json:"change"`
	ChangePercent      float64 `json:"changePercent"`
	PercentageChange   float64 `json:"percentageChange"`
	OpenPrice          float64 `json:"openPrice"`
	HighPrice          float64 `json:"highPrice"`
	LowPrice           float64 `json:"lowPrice"`
	PreviousClose      float64 `json:"previousClose"`
	TotalTradeQuantity int64   `json:"totalTradeQuantity"`
	TotalTradeValue    float64 `json:"totalTradeValue"`
	TotalTransactions  int64   `json:"totalTransactions"`
	LastUpdated        string  `json:"lastUpdatedDateTime"`
}

func (m rawMover) normalized() Mover {
	price := m.LastTradedPrice
	if price == 0 {
		price = m.LTP
	}
	if price == 0 {
		price = m.Close
	}
	pct := m.ChangePercent
	if pct == 0 {
		pct = m.PercentageChange
	}
	icon := m.Icon
	if icon == "" {
		icon = m.IconURL
	}
	if icon == "" {
		icon = m.Logo
	}
	return Mover{
		Symbol:        m.Symbol,
		Name:          m.Name,
		Icon:          icon,
		IconURL:       cdn(icon),
		LTP:           price,
		Change:        m.Change,
		ChangePercent: pct,
	}
}

type rawHome struct {
	MarketStatus  map[string]any `json:"marketStatus"`
	MarketSummary []kv           `json:"marketSummary"`
	StockSummary  struct {
		Advanced        int `json:"advanced"`
		Declined        int `json:"declined"`
		Unchanged       int `json:"unchanged"`
		PositiveCircuit int `json:"positiveCircuit"`
		NegativeCircuit int `json:"negativeCircuit"`
	} `json:"stockSummary"`
	Indices         []IndexItem `json:"indices"`
	SubIndices      []IndexItem `json:"subIndices"`
	TopGainers      []rawMover  `json:"topGainers"`
	TopLosers       []rawMover  `json:"topLosers"`
	TopTurnover     []rawMover  `json:"topTurnover"`
	TopTradedShares []rawMover  `json:"topTradedShares"`
	TopTransactions []rawMover  `json:"topTransactions"`
	LiveCompanyData []rawMover  `json:"liveCompanyData"`
}

type rawBroker struct {
	ID                  int     `json:"id"`
	Code                string  `json:"code"`
	Name                string  `json:"name"`
	ImageURL            string  `json:"imageUrl"`
	AverageRating       float64 `json:"averageRating"`
	TotalRatings        int     `json:"totalRatings"`
	ThirtyDaysTurnover  float64 `json:"thirtyDaysTurnover"`
	LatestTurnover      float64 `json:"latestTurnover"`
	TotalBranches       int     `json:"totalBranches"`
	AverageTransferDays float64 `json:"averageShareTransferDays"`
	AverageDepositDays  float64 `json:"averageCashDepositDays"`
}

type point struct {
	Time  int64
	Value float64
}

type Seed struct {
	Stocks  []Stock
	Home    rawHome
	News    []NewsItem
	Brokers []rawBroker
	Graph   []point

	bySymbol map[string]Stock
}

func loadSeed(dir string) (*Seed, error) {
	s := &Seed{}
	if err := readJSON(filepath.Join(dir, "stocks.json"), &s.Stocks); err != nil {
		return nil, fmt.Errorf("seed stocks: %w", err)
	}
	if err := readJSON(filepath.Join(dir, "homepage.json"), &s.Home); err != nil {
		return nil, fmt.Errorf("seed home: %w", err)
	}
	if err := readJSON(filepath.Join(dir, "news.json"), &s.News); err != nil {
		return nil, fmt.Errorf("seed news: %w", err)
	}
	if err := readJSON(filepath.Join(dir, "brokers.json"), &s.Brokers); err != nil {
		return nil, fmt.Errorf("seed brokers: %w", err)
	}
	var graph struct {
		Points [][2]json.Number `json:"points"`
	}
	if err := readJSON(filepath.Join(dir, "nepseGraph.json"), &graph); err == nil {
		for _, p := range graph.Points {
			t, _ := p[0].Int64()
			v, _ := p[1].Float64()
			s.Graph = append(s.Graph, point{Time: t, Value: v})
		}
	}
	s.bySymbol = make(map[string]Stock, len(s.Stocks))
	for i := range s.Stocks {
		s.Stocks[i].IconURL = cdn(s.Stocks[i].IconURL)
		s.bySymbol[s.Stocks[i].Symbol] = s.Stocks[i]
	}
	// Seed news uses the app's local schema; fill the contract fields.
	for i := range s.News {
		if s.News[i].ID == "" {
			s.News[i].ID = NewsID(fmt.Sprintf("%d", i+1))
		}
		if s.News[i].Vendor == "" {
			s.News[i].Vendor = "Share Hub"
		}
	}
	return s, nil
}

func readJSON(path string, v any) error {
	b, err := os.ReadFile(path)
	if err != nil {
		return err
	}
	return json.Unmarshal(b, v)
}

// fallbackHome reconstructs a home payload from the bundled snapshot.
func (s *Seed) fallbackHome() rawHome {
	h := s.Home
	if len(h.Indices) == 0 {
		h.Indices = []IndexItem{{Name: "NEPSE", Symbol: "NEPSE"}}
	}
	all := make([]rawMover, 0, len(s.Stocks))
	for _, st := range s.Stocks {
		all = append(all, rawMover{
			Symbol:             st.Symbol,
			Name:               st.Name,
			IconURL:            st.IconURL,
			LastTradedPrice:    st.LTP,
			Change:             st.Change,
			ChangePercent:      st.ChangePercent,
			OpenPrice:          st.Open,
			HighPrice:          st.High,
			LowPrice:           st.Low,
			PreviousClose:      st.PreviousClose,
			TotalTradeQuantity: st.Volume,
			TotalTradeValue:    st.Turnover,
			TotalTransactions:  st.Transactions,
			LastUpdated:        st.LastUpdatedTime,
		})
	}
	h.LiveCompanyData = all
	if len(h.TopGainers) == 0 {
		h.TopGainers = topBy(s.Stocks, 10, func(a, b Stock) bool { return a.ChangePercent > b.ChangePercent })
	}
	if len(h.TopLosers) == 0 {
		h.TopLosers = topBy(s.Stocks, 10, func(a, b Stock) bool { return a.ChangePercent < b.ChangePercent })
	}
	if len(h.TopTurnover) == 0 {
		h.TopTurnover = topBy(s.Stocks, 10, func(a, b Stock) bool { return a.Turnover > b.Turnover })
	}
	if len(h.TopTradedShares) == 0 {
		h.TopTradedShares = topBy(s.Stocks, 10, func(a, b Stock) bool { return a.Volume > b.Volume })
	}
	if len(h.TopTransactions) == 0 {
		h.TopTransactions = topBy(s.Stocks, 10, func(a, b Stock) bool { return a.Transactions > b.Transactions })
	}
	return h
}

// topBy returns up to n copies of stocks ordered by less. It does not mutate
// the seed slice.
func topBy(stocks []Stock, n int, less func(a, b Stock) bool) []rawMover {
	cp := append([]Stock(nil), stocks...)
	for i := 0; i < len(cp); i++ {
		for j := i + 1; j < len(cp); j++ {
			if less(cp[j], cp[i]) {
				cp[i], cp[j] = cp[j], cp[i]
			}
		}
	}
	if n > len(cp) {
		n = len(cp)
	}
	out := make([]rawMover, 0, n)
	for _, st := range cp[:n] {
		out = append(out, rawMover{
			Symbol:             st.Symbol,
			Name:               st.Name,
			IconURL:            st.IconURL,
			LastTradedPrice:    st.LTP,
			Change:             st.Change,
			ChangePercent:      st.ChangePercent,
			OpenPrice:          st.Open,
			HighPrice:          st.High,
			LowPrice:           st.Low,
			PreviousClose:      st.PreviousClose,
			TotalTradeQuantity: st.Volume,
			TotalTradeValue:    st.Turnover,
			TotalTransactions:  st.Transactions,
			LastUpdated:        st.LastUpdatedTime,
		})
	}
	return out
}

// cdn turns the app's relative asset paths into absolute CDN URLs.
func cdn(path string) string {
	path = strings.TrimSpace(path)
	if path == "" || strings.HasPrefix(path, "http://") || strings.HasPrefix(path, "https://") {
		return path
	}
	return "https://cdn.arthakendra.com/" + strings.TrimPrefix(path, "/")
}
