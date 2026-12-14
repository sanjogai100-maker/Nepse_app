package main

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"
)

const (
	dailyChartURL    = "https://sharehubnepal.com/data/api/v1/candle-chart/history?symbol=%s&resolution=1D"
	intradayChartURL = "https://live.nepsesharehub.com/v1/daily-graph/candle-chart/history?symbol=%s&resolution=1"
	indexGraphURL    = "https://sharehubnepal.com/live/api/v1/daily-graph/index/%s"
)

type upstreamCandle struct {
	Time   int64   `json:"time"`
	Open   float64 `json:"open"`
	Close  float64 `json:"close"`
	High   float64 `json:"high"`
	Low    float64 `json:"low"`
	Volume float64 `json:"volume"`
}

type candleEnvelope struct {
	Success bool             `json:"success"`
	Data    []upstreamCandle `json:"data"`
}

var indexSymbols = map[string]bool{
	"NEPSE": true, "FLOAT": true, "SENSITIVE": true, "SENFLOAT": true,
	"BANKING": true, "DEVBANK": true, "HYDRO": true, "LIFE": true,
	"MICRO": true, "FINANCE": true, "HOTEL": true, "MANUFACTURE": true,
	"OTHERS": true, "TRADING": true, "MUTUAL": true, "NEPSEINDEX": true,
}

func isIndexSymbol(symbol string) bool {
	return indexSymbols[strings.ToUpper(symbol)]
}

func (s *server) handleChart(w http.ResponseWriter, r *http.Request) {
	symbol := strings.ToUpper(strings.TrimSpace(r.PathValue("symbol")))
	if symbol == "" {
		writeError(w, http.StatusBadRequest, "symbol is required")
		return
	}
	rng := strings.ToUpper(strings.TrimSpace(r.URL.Query().Get("range")))
	if rng == "" {
		rng = "1D"
	}
	candles, err := s.chart(r.Context(), symbol, rng)
	if err != nil {
		writeError(w, http.StatusBadGateway, err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"symbol":  symbol,
		"range":   rng,
		"candles": candles,
	})
}

func (s *server) chart(ctx context.Context, symbol, rng string) ([]Candle, error) {
	if rng == "1D" {
		c, err := s.intradayCandles(ctx, symbol)
		if err == nil && len(c) > 0 {
			return c, nil
		}
		// Fall back to the last two daily candles so the chart is never empty.
		// (An earlier version duplicated the last candle with a synthetic
		// +60s timestamp; removed — stored data must stay honest.)
		if daily, derr := s.dailyCandles(ctx, symbol); derr == nil && len(daily) > 0 {
			if len(daily) > 1 {
				return daily[len(daily)-2:], nil
			}
			return daily[len(daily)-1:], nil
		}
		if err != nil {
			return nil, err
		}
		return nil, fmt.Errorf("no intraday data for %s", symbol)
	}

	daily, err := s.dailyCandles(ctx, symbol)
	if err != nil {
		return nil, err
	}
	days := map[string]int{"1W": 7, "1M": 30, "3M": 90, "6M": 180, "1Y": 365}
	cutoff := int64(0)
	if d, ok := days[rng]; ok {
		cutoff = time.Now().AddDate(0, 0, -d).Unix()
	}
	out := make([]Candle, 0, len(daily))
	for _, c := range daily {
		if cutoff == 0 || c.Time >= cutoff {
			out = append(out, c)
		}
	}
	// Some symbols trade rarely; keep the most recent two candles.
	if len(out) < 2 && len(daily) >= 2 {
		out = daily[len(daily)-2:]
	}
	return out, nil
}

func (s *server) dailyCandles(ctx context.Context, symbol string) ([]Candle, error) {
	if s.db != nil {
		if cs, err := s.db.candles(symbol, false); err == nil && len(cs) > 0 {
			return cs, nil
		}
	}
	key := "candles-daily-" + symbol
	u := fmt.Sprintf(dailyChartURL, url.QueryEscape(symbol))
	var env candleEnvelope
	if err := s.f.getJSON(ctx, key, u, 10*time.Minute, &env); err != nil {
		if bundled, berr := s.bundledCandles("candles", symbol); berr == nil {
			return bundled, nil
		}
		return nil, err
	}
	out := make([]Candle, 0, len(env.Data))
	for _, c := range env.Data {
		out = append(out, Candle{
			Time:   c.Time / 1000,
			Open:   c.Open,
			High:   c.High,
			Low:    c.Low,
			Close:  c.Close,
			Volume: c.Volume,
		})
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Time < out[j].Time })
	if s.db != nil && len(out) > 0 {
		_ = s.db.insertCandles(out, symbol, false)
	}
	return out, nil
}

func (s *server) intradayCandles(ctx context.Context, symbol string) ([]Candle, error) {
	if isIndexSymbol(symbol) {
		return s.indexIntraday(ctx, symbol)
	}
	if s.db != nil {
		if cs, err := s.db.candles(symbol, true); err == nil && len(cs) > 0 {
			// Most recent NPT trading day only (seeded intraday files and
			// recomputed trade minutes share this convention).
			loc := nepalLocation()
			lastDay := time.Unix(cs[len(cs)-1].Time, 0).In(loc).Format("2006-01-02")
			out := make([]Candle, 0, len(cs))
			for _, c := range cs {
				if time.Unix(c.Time, 0).In(loc).Format("2006-01-02") == lastDay {
					out = append(out, c)
				}
			}
			if len(out) > 0 {
				return out, nil
			}
		}
	}
	key := "candles-intraday-" + symbol
	u := fmt.Sprintf(intradayChartURL, url.QueryEscape(symbol))
	var env candleEnvelope
	if err := s.f.getJSON(ctx, key, u, 5*time.Minute, &env); err != nil {
		if bundled, berr := s.bundledCandles("intraday", symbol); berr == nil && len(bundled) > 0 {
			return bundled, nil
		}
		return nil, err
	}
	if len(env.Data) == 0 {
		return nil, fmt.Errorf("no intraday data for %s", symbol)
	}
	// Keep only the most recent trading day in Nepal time.
	loc := nepalLocation()
	last := time.UnixMilli(env.Data[len(env.Data)-1].Time).In(loc)
	day := last.Format("2006-01-02")
	out := make([]Candle, 0, 512)
	for _, c := range env.Data {
		t := time.UnixMilli(c.Time).In(loc)
		if t.Format("2006-01-02") != day {
			continue
		}
		out = append(out, Candle{
			Time:   c.Time / 1000,
			Open:   c.Open,
			High:   c.High,
			Low:    c.Low,
			Close:  c.Close,
			Volume: c.Volume,
		})
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Time < out[j].Time })
	return out, nil
}

func (s *server) indexIntraday(ctx context.Context, symbol string) ([]Candle, error) {
	key := "index-intraday-" + symbol
	u := fmt.Sprintf(indexGraphURL, url.PathEscape(symbol))
	body, err := s.f.get(ctx, key, u, 5*time.Minute)
	if err != nil {
		if symbol == "NEPSE" {
			points := s.seed.Graph
			if s.db != nil {
				if gp := s.db.graphPoints(); len(gp) > len(points) {
					points = gp
				}
			}
			if len(points) > 1 {
				out := make([]Candle, 0, len(points))
				for _, p := range points {
					out = append(out, Candle{Time: p.Time, Open: p.Value, High: p.Value, Low: p.Value, Close: p.Value})
				}
				return out, nil
			}
		}
		return nil, err
	}
	var pairs [][2]float64
	if err := json.Unmarshal(body, &pairs); err != nil {
		return nil, err
	}
	out := make([]Candle, 0, len(pairs))
	for _, p := range pairs {
		t := int64(p[0])
		v := p[1]
		out = append(out, Candle{Time: t, Open: v, High: v, Low: v, Close: v})
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Time < out[j].Time })
	return out, nil
}

func nepalLocation() *time.Location {
	if loc, err := time.LoadLocation("Asia/Kathmandu"); err == nil {
		return loc
	}
	return time.FixedZone("NPT", 5*3600+45*60)
}

// bundledCandles serves the price history shipped with the Android app when
// the upstream feed is unavailable. Rows use [unix-seconds, o, h, l, c, v].
func (s *server) bundledCandles(dir, symbol string) ([]Candle, error) {
	path := filepath.Join(s.seedDir, dir, strings.ToUpper(symbol)+".json")
	body, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	var rows [][]float64
	if err := json.Unmarshal(body, &rows); err != nil {
		return nil, err
	}
	out := make([]Candle, 0, len(rows))
	for _, r := range rows {
		if len(r) < 6 {
			continue
		}
		out = append(out, Candle{
			Time: int64(r[0]), Open: r[1], High: r[2], Low: r[3], Close: r[4], Volume: r[5],
		})
	}
	if len(out) == 0 {
		return nil, fmt.Errorf("empty bundled %s history for %s", dir, symbol)
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Time < out[j].Time })
	return out, nil
}
