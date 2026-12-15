package main

import (
	"encoding/json"
	"log"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"
)

type server struct {
	seed    *Seed
	f       *fetcher
	seedDir string
	db      *Store
}

// allStocks returns the stock universe from SQLite when available, falling
// back to the in-memory seed snapshot (tests, DB-less runs). This is the
// single seam every handler reads stocks through.
func (s *server) allStocks() ([]Stock, error) {
	if s.db != nil {
		if stocks, err := s.db.allStocks(); err == nil && len(stocks) > 0 {
			return stocks, nil
		}
	}
	if s.seed != nil {
		return s.seed.Stocks, nil
	}
	return nil, nil
}

func (s *server) stockBySymbol(symbol string) (Stock, bool) {
	if s.db != nil {
		if st, ok := s.db.stockBySymbol(symbol); ok {
			return st, true
		}
	}
	if s.seed != nil {
		st, ok := s.seed.bySymbol[symbol]
		return st, ok
	}
	return Stock{}, false
}

func resolveDir(envName string, candidates ...string) string {
	if v := strings.TrimSpace(os.Getenv(envName)); v != "" {
		return v
	}
	for _, c := range candidates {
		if info, err := os.Stat(c); err == nil && info.IsDir() {
			return c
		}
	}
	return candidates[0]
}

func main() {
	port := os.Getenv("PORT")
	if port == "" {
		port = "8787"
	}
	seedDir := resolveDir("SEED_DIR", "seed", "backend/seed")
	webDir := resolveDir("WEB_DIR", "web", "../web")
	dbPath := os.Getenv("DB_PATH")
	if dbPath == "" {
		dbPath = "anepse.db"
	}

	seed, err := loadSeed(seedDir)
	if err != nil {
		log.Fatalf("load seed: %v", err)
	}
	store, err := openStore(dbPath)
	if err != nil {
		log.Fatalf("open sqlite store (%s): %v", dbPath, err)
	}
	defer store.Close()
	if err := store.importSeedIfEmpty(seedDir, seed); err != nil {
		log.Fatalf("import seed into sqlite: %v", err)
	}
	s := &server{seed: seed, f: newFetcher("", store), seedDir: seedDir, db: store}

	// Optional background refresh straight from NEPSE. Default 5 minutes;
	// REFRESH_MINUTES=0 disables it (serve the stored snapshot only).
	refreshMinutes := 5
	if v := os.Getenv("REFRESH_MINUTES"); v != "" {
		if n, err := strconv.Atoi(v); err == nil {
			refreshMinutes = n
		}
	}
	s.startRefreshLoop(refreshMinutes)

	mux := http.NewServeMux()
	mux.HandleFunc("GET /api/v1/health", s.handleHealth)
	mux.HandleFunc("GET /api/v1/home", s.handleHome)
	mux.HandleFunc("GET /api/v1/stocks", s.handleStocks)
	mux.HandleFunc("GET /api/v1/stocks/{symbol}", s.handleStockDetail)
	mux.HandleFunc("GET /api/v1/chart/{symbol}", s.handleChart)
	mux.HandleFunc("GET /api/v1/indices", s.handleIndices)
	mux.HandleFunc("GET /api/v1/news", s.handleNews)
	mux.HandleFunc("GET /api/v1/floorsheet/{symbol}", s.handleFloorsheet)
	mux.HandleFunc("GET /api/v1/depth/{symbol}", s.handleDepth)
	mux.HandleFunc("GET /api/v1/dividends", s.handleDividends)
	mux.HandleFunc("GET /api/v1/brokers", s.handleBrokers)
	mux.HandleFunc("GET /api/v1/tools/{tool}", s.handleTool)
	mux.HandleFunc("GET /api/v1/technical/{symbol}", s.handleTechnical)
	mux.HandleFunc("GET /api/v1/search", s.handleSearch)
	mux.HandleFunc("GET /api/v1/floorsheet-analytics/{kind}", s.handleFloorsheetAnalytics)
	mux.HandleFunc("GET /api/v1/fundamentals/keys", s.handleFundamentalKeys)
	mux.HandleFunc("GET /api/v1/fundamentals/industry-average", s.handleIndustryAverage)
	mux.HandleFunc("GET /api/v1/fundamentals/{symbol}", s.handleFundamentals)
	mux.HandleFunc("GET /api/v1/indices/history", s.handleIndexHistory)
	mux.HandleFunc("GET /api/v1/backtest", s.handleBacktest)
	mux.HandleFunc("GET /api/v1/stream", s.handleStream)
	mux.HandleFunc("GET /api/v1/compare", s.handleCompare)
	mux.HandleFunc("GET /api/v1/economy/{item}", s.handleEconomy)
	mux.HandleFunc("GET /api/v1/admin/refresh", s.handleRefresh)

	if info, err := os.Stat(webDir); err == nil && info.IsDir() {
		mux.Handle("/", spaHandler(webDir))
		log.Printf("Serving web UI from %s", webDir)
	}

	addr := ":" + port
	log.Printf("Anepse backend listening on %s (sqlite %s: %d stocks, %d brokers, %d trades)", addr, dbPath, store.stockCount(), store.brokerCount(), store.tradeCount())
	srv := &http.Server{
		Addr:              addr,
		Handler:           withCORS(withRecovery(withLogging(mux))),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      60 * time.Second,
	}
	log.Fatal(srv.ListenAndServe())
}

func spaHandler(webDir string) http.Handler {
	fs := http.FileServer(http.Dir(webDir))
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if strings.HasPrefix(r.URL.Path, "/api/") {
			writeError(w, http.StatusNotFound, "not found")
			return
		}
		clean := filepath.Clean(strings.TrimPrefix(r.URL.Path, "/"))
		target := filepath.Join(webDir, clean)
		if clean != "." && clean != "" {
			if info, err := os.Stat(target); err == nil && !info.IsDir() {
				fs.ServeHTTP(w, r)
				return
			}
		}
		http.ServeFile(w, r, filepath.Join(webDir, "index.html"))
	})
}

func (s *server) handleHealth(w http.ResponseWriter, r *http.Request) {
	resp := map[string]any{
		"status":  "ok",
		"time":    time.Now().UTC().Format(time.RFC3339),
		"stocks":  len(s.seed.Stocks),
		"brokers": len(s.seed.Brokers),
	}
	if s.db != nil {
		resp["db"] = "sqlite"
		resp["dbStocks"] = s.db.stockCount()
		resp["dbBrokers"] = s.db.brokerCount()
		resp["dbNews"] = s.db.newsCount()
		resp["dbTrades"] = s.db.tradeCount()
		resp["latestTradeDate"] = s.db.latestTradeDate()
		if v, ok := s.db.metaGet("market_status"); ok {
			resp["marketStatus"] = json.RawMessage(v)
		}
		if v, ok := s.db.metaGet("last_refresh"); ok {
			resp["lastRefresh"] = json.RawMessage(v)
		}
	}
	writeJSON(w, http.StatusOK, resp)
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	enc := json.NewEncoder(w)
	enc.SetEscapeHTML(false)
	if err := enc.Encode(v); err != nil {
		log.Printf("encode response: %v", err)
	}
}

func writeError(w http.ResponseWriter, status int, msg string) {
	writeJSON(w, status, map[string]string{"error": msg})
}

func withCORS(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Access-Control-Allow-Origin", "*")
		w.Header().Set("Access-Control-Allow-Methods", "GET, OPTIONS")
		w.Header().Set("Access-Control-Allow-Headers", "Content-Type, Authorization")
		w.Header().Set("Access-Control-Max-Age", "86400")
		if r.Method == http.MethodOptions {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		next.ServeHTTP(w, r)
	})
}

type statusWriter struct {
	http.ResponseWriter
	status int
}

func (w *statusWriter) WriteHeader(status int) {
	w.status = status
	w.ResponseWriter.WriteHeader(status)
}

// Flush forwards to the underlying writer so SSE handlers (which type-
// assert http.Flusher on the wrapped ResponseWriter) keep working.
func (w *statusWriter) Flush() {
	if f, ok := w.ResponseWriter.(http.Flusher); ok {
		f.Flush()
	}
}

func withRecovery(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		defer func() {
			if rec := recover(); rec != nil {
				log.Printf("panic serving %s %s: %v", r.Method, r.URL.RequestURI(), rec)
				writeError(w, http.StatusInternalServerError, "internal error")
			}
		}()
		next.ServeHTTP(w, r)
	})
}

func withLogging(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		sw := &statusWriter{ResponseWriter: w, status: http.StatusOK}
		next.ServeHTTP(sw, r)
		log.Printf("%s %s %d %s", r.Method, r.URL.RequestURI(), sw.status, time.Since(start).Round(time.Millisecond))
	})
}

func queryFloat(r *http.Request, name string, def float64) float64 {
	v := r.URL.Query().Get(name)
	if v == "" {
		return def
	}
	f, err := strconv.ParseFloat(v, 64)
	if err != nil {
		return def
	}
	return f
}

func queryInt(r *http.Request, name string, def int) int {
	v := r.URL.Query().Get(name)
	if v == "" {
		return def
	}
	i, err := strconv.Atoi(v)
	if err != nil {
		return def
	}
	return i
}
