package main

// SQLite storage layer.
//
// The backend used to keep everything in the seed directory (JSON files read
// per request) plus a .cache directory of upstream responses. All of that now
// lives in a single SQLite database (modernc driver, WAL):
//
//   - stocks / indices / brokers / news  — normalized market data, updated by
//     the direct-NEPSE refresh (see nepse.go / refresh.go) and seeded from
//     the bundled snapshot on first run.
//   - candles                            — daily + intraday candles; refreshed
//     days are recomputed from floorsheet trades.
//   - trades                             — floorsheet contracts. Broker and
//     symbol analytics are computed from these rows, mirroring the approach
//     of the internal trading portal this fetcher was inspired by.
//   - stock_sections / tool_fixtures     — per-symbol JSON blobs and tool
//     snapshots imported from the seed files.
//   - upstream_cache                     — replaces the old .cache directory.
//   - meta                               — seed marker + market status blob.
//
// DB_PATH env overrides the database location (default ./anepse.db).
// SEED_DIR is still read once, on first run, to populate an empty database.

import (
	"database/sql"
	"encoding/json"
	"fmt"
	"log"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"

	_ "modernc.org/sqlite"
)

type Store struct {
	db *sql.DB
}

func openStore(path string) (*Store, error) {
	if path == "" {
		path = "anepse.db"
	}
	dsn := "file:" + path + "?cache=private&_pragma=busy_timeout(5000)"
	db, err := sql.Open("sqlite", dsn)
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(1)
	for _, pragma := range []string{
		`PRAGMA journal_mode=WAL`,
		`PRAGMA busy_timeout=5000`,
		`PRAGMA foreign_keys=ON`,
		`PRAGMA synchronous=NORMAL`,
	} {
		if _, err := db.Exec(pragma); err != nil {
			log.Printf("pragma %q: %v", pragma, err)
		}
	}
	s := &Store{db: db}
	if err := s.migrate(); err != nil {
		db.Close()
		return nil, err
	}
	return s, nil
}

func (s *Store) Close() error { return s.db.Close() }

const schemaSQL = `
CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS stocks (
  symbol TEXT PRIMARY KEY, name TEXT, sector TEXT, instrument_type TEXT, fiscal_year TEXT,
  ltp REAL, change REAL, change_pct REAL, open REAL, high REAL, low REAL, previous_close REAL,
  turnover REAL, volume INTEGER, transactions INTEGER, market_cap REAL, float_cap REAL,
  eps REAL, pe_ratio REAL, book_value REAL, high52 REAL, low52 REAL, one_year_yield REAL,
  listed_shares INTEGER, public_shares INTEGER, promoter_shares INTEGER,
  paid_up_capital REAL, face_value REAL, icon_url TEXT, last_updated_time TEXT,
  source TEXT, updated_at TEXT
);
CREATE INDEX IF NOT EXISTS idx_stocks_sector ON stocks(sector);
CREATE TABLE IF NOT EXISTS indices (
  name TEXT PRIMARY KEY, symbol TEXT, current_value REAL, change REAL, change_pct REAL,
  sector TEXT, is_sub INTEGER DEFAULT 0, updated_at TEXT
);
CREATE TABLE IF NOT EXISTS brokers (
  id INTEGER PRIMARY KEY, code TEXT, name TEXT, image_url TEXT, rating REAL, ratings INTEGER,
  turnover30 REAL, latest_turnover REAL, branches INTEGER, transfer_days REAL, deposit_days REAL
);
CREATE TABLE IF NOT EXISTS news (
  id TEXT PRIMARY KEY, title TEXT, description TEXT, image_url TEXT, created_date TEXT,
  launch_url TEXT, vendor TEXT, reactions INTEGER DEFAULT 0, comments INTEGER DEFAULT 0, shares INTEGER DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_news_created ON news(created_date DESC);
CREATE TABLE IF NOT EXISTS candles (
  symbol TEXT NOT NULL, ts INTEGER NOT NULL, intraday INTEGER NOT NULL DEFAULT 0,
  o REAL, h REAL, l REAL, c REAL, v REAL,
  PRIMARY KEY (symbol, ts, intraday)
);
CREATE TABLE IF NOT EXISTS trades (
  contract_id INTEGER PRIMARY KEY, business_date TEXT NOT NULL, symbol TEXT NOT NULL,
  buyer_id INTEGER, seller_id INTEGER, buyer_name TEXT, seller_name TEXT,
  qty INTEGER, rate REAL, amount REAL, trade_time TEXT
);
CREATE INDEX IF NOT EXISTS idx_trades_symbol_date ON trades(symbol, business_date);
CREATE INDEX IF NOT EXISTS idx_trades_date ON trades(business_date);
CREATE INDEX IF NOT EXISTS idx_trades_buyer ON trades(buyer_id, business_date);
CREATE INDEX IF NOT EXISTS idx_trades_seller ON trades(seller_id, business_date);
CREATE TABLE IF NOT EXISTS stock_sections (
  symbol TEXT NOT NULL, kind TEXT NOT NULL, json TEXT NOT NULL,
  PRIMARY KEY (symbol, kind)
);
CREATE TABLE IF NOT EXISTS tool_fixtures (name TEXT PRIMARY KEY, json TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS upstream_cache (
  key TEXT PRIMARY KEY, body BLOB NOT NULL, fetched_at TEXT, expires_at TEXT
);
CREATE TABLE IF NOT EXISTS nepse_graph (ts INTEGER PRIMARY KEY, value REAL);
`

func (s *Store) migrate() error {
	if _, err := s.db.Exec(schemaSQL); err != nil {
		return err
	}
	// stocks.security_id: official NEPSE numeric id (from /api/nots/security),
	// required for the official marketdepth endpoints. Added for DBs created
	// before this column existed.
	rows, err := s.db.Query(`PRAGMA table_info(stocks)`)
	if err != nil {
		return err
	}
	defer rows.Close()
	has := false
	for rows.Next() {
		var cid int
		var name, typ string
		var notNull, pk int
		var dflt sql.NullString
		if err := rows.Scan(&cid, &name, &typ, &notNull, &dflt, &pk); err == nil && name == "security_id" {
			has = true
		}
	}
	if !has {
		if _, err := s.db.Exec(`ALTER TABLE stocks ADD COLUMN security_id INTEGER`); err != nil {
			return err
		}
	}
	return nil
}

func (s *Store) securityID(symbol string) (int, bool) {
	var id sql.NullInt64
	err := s.db.QueryRow(`SELECT security_id FROM stocks WHERE symbol=?`, symbol).Scan(&id)
	if err != nil || !id.Valid || id.Int64 == 0 {
		return 0, false
	}
	return int(id.Int64), true
}

func (s *Store) setSecurityIDs(ids map[string]int) error {
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	st, err := tx.Prepare(`UPDATE stocks SET security_id=? WHERE symbol=?`)
	if err != nil {
		return err
	}
	defer st.Close()
	for sym, id := range ids {
		if _, err := st.Exec(id, sym); err != nil {
			return err
		}
	}
	return tx.Commit()
}

// ---------- meta ----------

func (s *Store) metaGet(key string) (string, bool) {
	var v string
	err := s.db.QueryRow(`SELECT value FROM meta WHERE key=?`, key).Scan(&v)
	return v, err == nil
}

func (s *Store) metaSet(key, value string) error {
	_, err := s.db.Exec(`INSERT INTO meta(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value`, key, value)
	return err
}

const seedVersion = "3"

func (s *Store) seeded() bool {
	v, ok := s.metaGet("seed_version")
	return ok && v == seedVersion
}

// ---------- stocks ----------

const stockCols = `symbol,name,sector,instrument_type,fiscal_year,ltp,change,change_pct,open,high,low,previous_close,turnover,volume,transactions,market_cap,float_cap,eps,pe_ratio,book_value,high52,low52,one_year_yield,listed_shares,public_shares,promoter_shares,paid_up_capital,face_value,icon_url,last_updated_time`

func scanStock(row interface{ Scan(...any) error }) (Stock, error) {
	// Live-refresh inserts may leave numeric/text columns NULL (securities
	// upserts only set a few fields); scan through Null wrappers so one
	// partial row cannot break every all-stocks read.
	var st Stock
	var symbol, name, sector, inst, fy sql.NullString
	var ltp, change, pct, open, high, low, prevClose, turnover, mcap, fcap, eps, pe, bv, h52, l52, yld, paidUp, face sql.NullFloat64
	var volume, txns, listed, pub, prom sql.NullInt64
	var icon, updated sql.NullString
	err := row.Scan(&symbol, &name, &sector, &inst, &fy,
		&ltp, &change, &pct, &open, &high, &low, &prevClose,
		&turnover, &volume, &txns, &mcap, &fcap, &eps,
		&pe, &bv, &h52, &l52, &yld,
		&listed, &pub, &prom, &paidUp, &face,
		&icon, &updated)
	if err != nil {
		return st, err
	}
	st.Symbol, st.Name, st.Sector, st.InstrumentType, st.FiscalYear = symbol.String, name.String, sector.String, inst.String, fy.String
	st.LTP, st.Change, st.ChangePercent = ltp.Float64, change.Float64, pct.Float64
	st.Open, st.High, st.Low, st.PreviousClose = open.Float64, high.Float64, low.Float64, prevClose.Float64
	st.Turnover, st.Volume, st.Transactions = turnover.Float64, volume.Int64, txns.Int64
	st.MarketCap, st.FloatCap, st.EPS = mcap.Float64, fcap.Float64, eps.Float64
	st.PERatio, st.BookValue = pe.Float64, bv.Float64
	st.FiftyTwoWeekHigh, st.FiftyTwoWeekLow, st.OneYearYield = h52.Float64, l52.Float64, yld.Float64
	st.ListedShares, st.PublicShares, st.PromoterShares = listed.Int64, pub.Int64, prom.Int64
	st.PaidUpCapital, st.FaceValue = paidUp.Float64, face.Float64
	st.IconURL, st.LastUpdatedTime = icon.String, updated.String
	return st, nil
}

func (s *Store) allStocks() ([]Stock, error) {
	rows, err := s.db.Query(`SELECT ` + stockCols + ` FROM stocks ORDER BY symbol`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []Stock
	for rows.Next() {
		st, err := scanStock(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, st)
	}
	return out, rows.Err()
}

func (s *Store) stockBySymbol(symbol string) (Stock, bool) {
	st, err := scanStock(s.db.QueryRow(`SELECT `+stockCols+` FROM stocks WHERE symbol=?`, symbol))
	return st, err == nil
}

func (s *Store) stockCount() int {
	var n int
	_ = s.db.QueryRow(`SELECT COUNT(*) FROM stocks`).Scan(&n)
	return n
}

func stockInsertStmt(tx *sql.Tx) (*sql.Stmt, error) {
	return tx.Prepare(`INSERT INTO stocks(` + stockCols + `,source,updated_at) VALUES(` +
		strings.Repeat("?,", 31) + `?) ON CONFLICT(symbol) DO UPDATE SET
		name=excluded.name, sector=excluded.sector, instrument_type=excluded.instrument_type,
		fiscal_year=excluded.fiscal_year, ltp=excluded.ltp, change=excluded.change,
		change_pct=excluded.change_pct, open=excluded.open, high=excluded.high, low=excluded.low,
		previous_close=excluded.previous_close, turnover=excluded.turnover, volume=excluded.volume,
		transactions=excluded.transactions, market_cap=excluded.market_cap, float_cap=excluded.float_cap,
		eps=excluded.eps, pe_ratio=excluded.pe_ratio, book_value=excluded.book_value,
		high52=excluded.high52, low52=excluded.low52, one_year_yield=excluded.one_year_yield,
		listed_shares=excluded.listed_shares, public_shares=excluded.public_shares,
		promoter_shares=excluded.promoter_shares, paid_up_capital=excluded.paid_up_capital,
		face_value=excluded.face_value, icon_url=excluded.icon_url,
		last_updated_time=excluded.last_updated_time, source=excluded.source, updated_at=excluded.updated_at`)
}

func execStock(st *sql.Stmt, s Stock, source string) error {
	_, err := st.Exec(s.Symbol, s.Name, s.Sector, s.InstrumentType, s.FiscalYear, s.LTP, s.Change,
		s.ChangePercent, s.Open, s.High, s.Low, s.PreviousClose, s.Turnover, s.Volume, s.Transactions,
		s.MarketCap, s.FloatCap, s.EPS, s.PERatio, s.BookValue, s.FiftyTwoWeekHigh, s.FiftyTwoWeekLow,
		s.OneYearYield, s.ListedShares, s.PublicShares, s.PromoterShares, s.PaidUpCapital, s.FaceValue,
		s.IconURL, s.LastUpdatedTime, source, time.Now().UTC().Format(time.RFC3339))
	return err
}

// ---------- indices / brokers / news ----------

func (s *Store) indices() ([]IndexItem, []IndexItem, error) {
	rows, err := s.db.Query(`SELECT name,symbol,current_value,change,change_pct,sector,is_sub FROM indices ORDER BY is_sub, (symbol='NEPSE') DESC, name`)
	if err != nil {
		return nil, nil, err
	}
	defer rows.Close()
	var main, sub []IndexItem
	for rows.Next() {
		var it IndexItem
		var sector sql.NullString
		var isSub int
		if err := rows.Scan(&it.Name, &it.Symbol, &it.CurrentValue, &it.Change, &it.ChangePercent, &sector, &isSub); err != nil {
			return nil, nil, err
		}
		it.Sub = isSub != 0
		if sector.Valid && sector.String != "" {
			sec := sector.String
			it.Sector = &sec
		}
		if it.Sub {
			sub = append(sub, it)
		} else {
			main = append(main, it)
		}
	}
	return main, sub, rows.Err()
}

func (s *Store) upsertIndices(items []IndexItem) error {
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	st, err := tx.Prepare(`INSERT INTO indices(name,symbol,current_value,change,change_pct,sector,is_sub,updated_at)
		VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(name) DO UPDATE SET symbol=excluded.symbol,
		current_value=excluded.current_value, change=excluded.change, change_pct=excluded.change_pct,
		sector=excluded.sector, is_sub=excluded.is_sub, updated_at=excluded.updated_at`)
	if err != nil {
		return err
	}
	defer st.Close()
	now := time.Now().UTC().Format(time.RFC3339)
	for _, it := range items {
		var sector any
		if it.Sector != nil {
			sector = *it.Sector
		}
		sub := 0
		if it.Sub {
			sub = 1
		}
		sym := it.Symbol
		if sym == "" {
			sym = it.Name
		}
		if _, err := st.Exec(it.Name, sym, it.CurrentValue, it.Change, it.ChangePercent, sector, sub, now); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func (s *Store) brokers() ([]Broker, error) {
	rows, err := s.db.Query(`SELECT id,code,name,image_url,rating,ratings,turnover30,latest_turnover,branches,transfer_days,deposit_days FROM brokers ORDER BY code`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []Broker
	for rows.Next() {
		var b Broker
		if err := rows.Scan(&b.ID, &b.Code, &b.Name, &b.ImageURL, &b.Rating, &b.Ratings, &b.Turnover30, &b.LatestTurnover, &b.Branches, &b.TransferDays, &b.DepositDays); err != nil {
			return nil, err
		}
		out = append(out, b)
	}
	return out, rows.Err()
}

func (s *Store) brokerCount() int {
	var n int
	_ = s.db.QueryRow(`SELECT COUNT(*) FROM brokers`).Scan(&n)
	return n
}

func (s *Store) newsList(vendor string, limit int) ([]NewsItem, error) {
	q := `SELECT id,title,description,image_url,created_date,launch_url,vendor,reactions,comments,shares FROM news`
	args := []any{}
	if vendor != "" {
		q += ` WHERE vendor=?`
		args = append(args, vendor)
	}
	q += ` ORDER BY created_date DESC, id DESC LIMIT ?`
	args = append(args, limit)
	rows, err := s.db.Query(q, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []NewsItem
	for rows.Next() {
		var n NewsItem
		if err := rows.Scan(&n.ID, &n.Title, &n.Description, &n.ImageURL, &n.CreatedDate, &n.LaunchURL, &n.Vendor, &n.Engagements.ReactionCount, &n.Engagements.CommentCount, &n.Engagements.ShareCount); err != nil {
			return nil, err
		}
		out = append(out, n)
	}
	return out, rows.Err()
}

func (s *Store) newsCount() int {
	var n int
	_ = s.db.QueryRow(`SELECT COUNT(*) FROM news`).Scan(&n)
	return n
}

// ---------- candles / trades ----------

func (s *Store) candles(symbol string, intraday bool) ([]Candle, error) {
	flag := 0
	if intraday {
		flag = 1
	}
	rows, err := s.db.Query(`SELECT ts,o,h,l,c,v FROM candles WHERE symbol=? AND intraday=? ORDER BY ts`, symbol, flag)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []Candle
	for rows.Next() {
		var c Candle
		if err := rows.Scan(&c.Time, &c.Open, &c.High, &c.Low, &c.Close, &c.Volume); err != nil {
			return nil, err
		}
		out = append(out, c)
	}
	return out, rows.Err()
}

func (s *Store) insertCandles(cs []Candle, symbol string, intraday bool) error {
	if len(cs) == 0 {
		return nil
	}
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	flag := 0
	if intraday {
		flag = 1
	}
	st, err := tx.Prepare(`INSERT INTO candles(symbol,ts,intraday,o,h,l,c,v) VALUES(?,?,?,?,?,?,?,?)
		ON CONFLICT(symbol,ts,intraday) DO UPDATE SET o=excluded.o,h=excluded.h,l=excluded.l,c=excluded.c,v=excluded.v`)
	if err != nil {
		return err
	}
	defer st.Close()
	for _, c := range cs {
		if _, err := st.Exec(symbol, c.Time, flag, c.Open, c.High, c.Low, c.Close, c.Volume); err != nil {
			return err
		}
	}
	return tx.Commit()
}

// storedTrade is one floorsheet contract row.
type storedTrade struct {
	ContractID   int64
	BusinessDate string // YYYYMMDD
	Symbol       string
	BuyerID      int
	SellerID     int
	BuyerName    string
	SellerName   string
	Qty          int64
	Rate         float64
	Amount       float64
	Time         string // HH:MM:SS (NPT wall clock) when known
}

func (s *Store) insertTrades(rows []storedTrade) (int, error) {
	if len(rows) == 0 {
		return 0, nil
	}
	tx, err := s.db.Begin()
	if err != nil {
		return 0, err
	}
	defer tx.Rollback()
	st, err := tx.Prepare(`INSERT INTO trades(contract_id,business_date,symbol,buyer_id,seller_id,buyer_name,seller_name,qty,rate,amount,trade_time)
		VALUES(?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(contract_id) DO NOTHING`)
	if err != nil {
		return 0, err
	}
	defer st.Close()
	n := 0
	for _, r := range rows {
		res, err := st.Exec(r.ContractID, r.BusinessDate, r.Symbol, r.BuyerID, r.SellerID, r.BuyerName, r.SellerName, r.Qty, r.Rate, r.Amount, r.Time)
		if err != nil {
			return 0, err
		}
		if c, _ := res.RowsAffected(); c > 0 {
			n++
		}
	}
	return n, tx.Commit()
}

func (s *Store) maxContractID(date string) int64 {
	var v sql.NullInt64
	_ = s.db.QueryRow(`SELECT MAX(contract_id) FROM trades WHERE business_date=?`, date).Scan(&v)
	if v.Valid {
		return v.Int64
	}
	return 0
}

func (s *Store) latestTradeDate() string {
	var d string
	_ = s.db.QueryRow(`SELECT MAX(business_date) FROM trades`).Scan(&d)
	return d
}

const tradeCols = `contract_id,business_date,symbol,buyer_id,seller_id,buyer_name,seller_name,qty,rate,amount,trade_time`

func scanTrade(row interface{ Scan(...any) error }) (storedTrade, error) {
	var t storedTrade
	err := row.Scan(&t.ContractID, &t.BusinessDate, &t.Symbol, &t.BuyerID, &t.SellerID, &t.BuyerName, &t.SellerName, &t.Qty, &t.Rate, &t.Amount, &t.Time)
	return t, err
}

func (s *Store) tradesForSymbol(symbol, date string) ([]storedTrade, error) {
	q := `SELECT ` + tradeCols + ` FROM trades WHERE symbol=?`
	args := []any{symbol}
	if date != "" {
		q += ` AND business_date=?`
		args = append(args, date)
	}
	q += ` ORDER BY contract_id`
	rows, err := s.db.Query(q, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []storedTrade
	for rows.Next() {
		t, err := scanTrade(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

func (s *Store) tradesForDate(date string) ([]storedTrade, error) {
	rows, err := s.db.Query(`SELECT `+tradeCols+` FROM trades WHERE business_date=? ORDER BY contract_id`, date)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []storedTrade
	for rows.Next() {
		t, err := scanTrade(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

func (s *Store) tradeCount() int {
	var n int
	_ = s.db.QueryRow(`SELECT COUNT(*) FROM trades`).Scan(&n)
	return n
}

// recomputeDay rebuilds per-symbol aggregates (LTP/OHLC/volume/turnover/
// transactions) and daily + 1-minute candles for one business date from the
// trades table. This is the calculation core that lets the app run off our
// own stored floorsheets instead of an aggregator's snapshot.
func (s *Store) recomputeDay(date string) (symbols int, err error) {
	trades, err := s.tradesForDate(date)
	if err != nil {
		return 0, err
	}
	if len(trades) == 0 {
		return 0, nil
	}
	loc := nepalLocation()
	dayStart, _ := time.ParseInLocation("20060102", date, loc)
	bySymbol := map[string][]storedTrade{}
	for _, t := range trades {
		bySymbol[t.Symbol] = append(bySymbol[t.Symbol], t)
	}
	for symbol, rows := range bySymbol {
		sort.Slice(rows, func(i, j int) bool { return rows[i].ContractID < rows[j].ContractID })
		first, last := rows[0], rows[len(rows)-1]
		high, low, qtySum, amtSum := first.Rate, first.Rate, int64(0), 0.0
		for _, r := range rows {
			if r.Rate > high {
				high = r.Rate
			}
			if r.Rate < low {
				low = r.Rate
			}
			qtySum += r.Qty
			amtSum += r.Amount
		}
		candleTS := dayStart.Unix()
		if err := s.insertCandles([]Candle{{Time: candleTS, Open: first.Rate, High: high, Low: low, Close: last.Rate, Volume: float64(qtySum)}}, symbol, false); err != nil {
			return symbols, err
		}
		// 1-minute intraday candles from trade times (NPT wall clock).
		minutes := map[int64]*Candle{}
		var minutesOrder []int64
		for _, r := range rows {
			if r.Time == "" {
				continue
			}
			tm, perr := time.ParseInLocation("15:04:05", r.Time, loc)
			if perr != nil {
				continue
			}
			ts := time.Date(dayStart.Year(), dayStart.Month(), dayStart.Day(), tm.Hour(), tm.Minute(), 0, 0, loc).Unix()
			c := minutes[ts]
			if c == nil {
				c = &Candle{Time: ts, Open: r.Rate, High: r.Rate, Low: r.Rate, Close: r.Rate}
				minutes[ts] = c
				minutesOrder = append(minutesOrder, ts)
			}
			c.Close = r.Rate
			if r.Rate > c.High {
				c.High = r.Rate
			}
			if r.Rate < c.Low {
				c.Low = r.Rate
			}
			c.Volume += float64(r.Qty)
		}
		sort.Slice(minutesOrder, func(i, j int) bool { return minutesOrder[i] < minutesOrder[j] })
		mc := make([]Candle, 0, len(minutesOrder))
		for _, ts := range minutesOrder {
			mc = append(mc, *minutes[ts])
		}
		if err := s.insertCandles(mc, symbol, true); err != nil {
			return symbols, err
		}
		// Update the quote row without destroying fundamentals we don't have
		// from NEPSE (market cap, EPS, ... stay as previously stored).
		var prevClose float64
		_ = s.db.QueryRow(`SELECT previous_close FROM stocks WHERE symbol=?`, symbol).Scan(&prevClose)
		change := last.Rate - prevClose
		pct := 0.0
		if prevClose > 0 {
			pct = change / prevClose * 100
		}
		if _, err := s.db.Exec(`UPDATE stocks SET open=?, high=?, low=?, ltp=?, turnover=?, volume=?, transactions=?,
			change=?, change_pct=?, source='nepse-floorsheet', updated_at=? WHERE symbol=?`,
			first.Rate, high, low, last.Rate, amtSum, qtySum, len(rows), change, pct,
			time.Now().UTC().Format(time.RFC3339), symbol); err != nil {
			return symbols, err
		}
		symbols++
	}
	return symbols, nil
}

// ---------- sections / fixtures / cache / graph ----------

func (s *Store) section(symbol, kind string) (json.RawMessage, bool) {
	var j string
	err := s.db.QueryRow(`SELECT json FROM stock_sections WHERE symbol=? AND kind=?`, symbol, kind).Scan(&j)
	if err != nil {
		return nil, false
	}
	return json.RawMessage(j), true
}

func (s *Store) fixture(name string) ([]byte, bool) {
	var j string
	err := s.db.QueryRow(`SELECT json FROM tool_fixtures WHERE name=?`, name).Scan(&j)
	if err != nil {
		return nil, false
	}
	return []byte(j), true
}

func (s *Store) cacheGet(key string) ([]byte, time.Time, bool) {
	var body []byte
	var exp string
	err := s.db.QueryRow(`SELECT body, expires_at FROM upstream_cache WHERE key=?`, key).Scan(&body, &exp)
	if err != nil {
		return nil, time.Time{}, false
	}
	t, _ := time.Parse(time.RFC3339, exp)
	return body, t, true
}

func (s *Store) cachePut(key string, body []byte, expires time.Time) {
	now := time.Now().UTC().Format(time.RFC3339)
	_, _ = s.db.Exec(`INSERT INTO upstream_cache(key,body,fetched_at,expires_at) VALUES(?,?,?,?)
		ON CONFLICT(key) DO UPDATE SET body=excluded.body, fetched_at=excluded.fetched_at, expires_at=excluded.expires_at`,
		key, body, now, expires.UTC().Format(time.RFC3339))
}

func (s *Store) graphPoints() []point {
	rows, err := s.db.Query(`SELECT ts,value FROM nepse_graph ORDER BY ts`)
	if err != nil {
		return nil
	}
	defer rows.Close()
	var out []point
	for rows.Next() {
		var p point
		if err := rows.Scan(&p.Time, &p.Value); err == nil {
			out = append(out, p)
		}
	}
	return out
}

// ---------- seed import (first run) ----------

func (s *Store) importSeedIfEmpty(seedDir string, seed *Seed) error {
	if s.seeded() {
		return nil
	}
	log.Printf("sqlite: importing seed snapshot from %s ...", seedDir)
	start := time.Now()

	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()

	// stocks
	st, err := stockInsertStmt(tx)
	if err != nil {
		return err
	}
	for _, stock := range seed.Stocks {
		if err := execStock(st, stock, "seed-snapshot"); err != nil {
			st.Close()
			return fmt.Errorf("import stock %s: %w", stock.Symbol, err)
		}
	}
	st.Close()

	// indices + market status/summary blobs
	ist, err := tx.Prepare(`INSERT INTO indices(name,symbol,current_value,change,change_pct,sector,is_sub,updated_at) VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(name) DO NOTHING`)
	if err != nil {
		return err
	}
	seedTime := ""
	if t, ok := seed.Home.MarketStatus["time"].(string); ok {
		seedTime = t
	}
	// Re-import replaces the indices table wholesale so the sub-index
	// flags stay correct across seed versions.
	if _, err := tx.Exec(`DELETE FROM indices`); err != nil {
		ist.Close()
		return err
	}
	allIndices := make([]IndexItem, 0, len(seed.Home.Indices)+len(seed.Home.SubIndices))
	for _, it := range seed.Home.Indices {
		it.Sub = false
		allIndices = append(allIndices, it)
	}
	for _, it := range seed.Home.SubIndices {
		it.Sub = true
		allIndices = append(allIndices, it)
	}
	for _, it := range allIndices {
		var sector any
		if it.Sector != nil {
			sector = *it.Sector
		}
		sym := it.Symbol
		if sym == "" {
			sym = it.Name
		}
		sub := 0
		if it.Sub {
			sub = 1
		}
		if _, err := ist.Exec(it.Name, sym, it.CurrentValue, it.Change, it.ChangePercent, sector, sub, seedTime); err != nil {
			ist.Close()
			return err
		}
	}
	ist.Close()
	if b, err := json.Marshal(seed.Home.MarketStatus); err == nil {
		_, _ = tx.Exec(`INSERT INTO meta(key,value) VALUES('market_status',?) ON CONFLICT(key) DO UPDATE SET value=excluded.value`, string(b))
	}
	if b, err := json.Marshal(seed.Home.MarketSummary); err == nil {
		_, _ = tx.Exec(`INSERT INTO meta(key,value) VALUES('market_summary',?) ON CONFLICT(key) DO UPDATE SET value=excluded.value`, string(b))
	}

	// brokers (normalized)
	brst, err := tx.Prepare(`INSERT INTO brokers(id,code,name,image_url,rating,ratings,turnover30,latest_turnover,branches,transfer_days,deposit_days) VALUES(?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING`)
	if err != nil {
		return err
	}
	for _, b := range seed.Brokers {
		if _, err := brst.Exec(b.ID, b.Code, b.Name, cdn(b.ImageURL), b.AverageRating, b.TotalRatings, b.ThirtyDaysTurnover, b.LatestTurnover, b.TotalBranches, b.AverageTransferDays, b.AverageDepositDays); err != nil {
			brst.Close()
			return err
		}
	}
	brst.Close()

	// news
	nst, err := tx.Prepare(`INSERT INTO news(id,title,description,image_url,created_date,launch_url,vendor,reactions,comments,shares) VALUES(?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING`)
	if err != nil {
		return err
	}
	for _, n := range seed.News {
		if _, err := nst.Exec(string(n.ID), n.Title, n.Description, n.ImageURL, n.CreatedDate, n.LaunchURL, n.Vendor, n.Engagements.ReactionCount, n.Engagements.CommentCount, n.Engagements.ShareCount); err != nil {
			nst.Close()
			return err
		}
	}
	nst.Close()

	// nepse graph
	gst, err := tx.Prepare(`INSERT INTO nepse_graph(ts,value) VALUES(?,?) ON CONFLICT(ts) DO NOTHING`)
	if err != nil {
		return err
	}
	for _, p := range seed.Graph {
		_, _ = gst.Exec(p.Time, p.Value)
	}
	gst.Close()
	if err := tx.Commit(); err != nil {
		return err
	}

	// Blob sections, candles, trades, fixtures are bulk imports in their own
	// transactions so one bad file cannot roll back the core tables.
	s.importSections(seedDir)
	s.importCandlesDir(seedDir, "candles", false)
	s.importCandlesDir(seedDir, "intraday", true)
	s.importFloorsheets(seedDir)
	s.importToolFixtures(seedDir)

	_ = s.metaSet("seed_version", seedVersion)
	_ = s.metaSet("seeded_at", time.Now().UTC().Format(time.RFC3339))
	log.Printf("sqlite: seed import done in %s (stocks=%d brokers=%d news=%d trades=%d)",
		time.Since(start).Round(time.Second), s.stockCount(), s.brokerCount(), s.newsCount(), s.tradeCount())
	return nil
}

func (s *Store) importSections(seedDir string) {
	kinds := []string{"general_info", "fundamentals", "price_history", "signals", "company_news", "announcements", "financial_reports"}
	for _, kind := range kinds {
		path := filepath.Join(seedDir, "stock_details", kind+".json")
		var all map[string]json.RawMessage
		if err := readJSON(path, &all); err != nil {
			log.Printf("sqlite import sections %s: %v (skipped)", kind, err)
			continue
		}
		tx, err := s.db.Begin()
		if err != nil {
			continue
		}
		st, err := tx.Prepare(`INSERT INTO stock_sections(symbol,kind,json) VALUES(?,?,?) ON CONFLICT(symbol,kind) DO UPDATE SET json=excluded.json`)
		if err != nil {
			tx.Rollback()
			continue
		}
		n := 0
		for sym, raw := range all {
			if _, err := st.Exec(sym, kind, string(raw)); err == nil {
				n++
			}
		}
		st.Close()
		if err := tx.Commit(); err != nil {
			log.Printf("sqlite import sections %s commit: %v", kind, err)
			continue
		}
		log.Printf("sqlite: sections %s imported %d symbols", kind, n)
	}
	// Per-symbol technicals.
	techFiles, _ := filepath.Glob(filepath.Join(seedDir, "technicals", "*.json"))
	if len(techFiles) > 0 {
		tx, _ := s.db.Begin()
		st, _ := tx.Prepare(`INSERT INTO stock_sections(symbol,kind,json) VALUES(?,?,?) ON CONFLICT(symbol,kind) DO UPDATE SET json=excluded.json`)
		n := 0
		for _, f := range techFiles {
			sym := strings.TrimSuffix(filepath.Base(f), ".json")
			body, err := os.ReadFile(f)
			if err != nil || st == nil {
				continue
			}
			if _, err := st.Exec(sym, "technical", string(body)); err == nil {
				n++
			}
		}
		if st != nil {
			st.Close()
		}
		if tx != nil {
			_ = tx.Commit()
		}
		log.Printf("sqlite: sections technical imported %d symbols", n)
	}
}

func (s *Store) importCandlesDir(seedDir, dir string, intraday bool) {
	files, _ := filepath.Glob(filepath.Join(seedDir, dir, "*.json"))
	if len(files) == 0 {
		return
	}
	total := 0
	for _, f := range files {
		sym := strings.TrimSuffix(filepath.Base(f), ".json")
		body, err := os.ReadFile(f)
		if err != nil {
			continue
		}
		var rows [][]float64
		if err := json.Unmarshal(body, &rows); err != nil {
			continue
		}
		cs := make([]Candle, 0, len(rows))
		for _, r := range rows {
			if len(r) < 6 {
				continue
			}
			cs = append(cs, Candle{Time: int64(r[0]), Open: r[1], High: r[2], Low: r[3], Close: r[4], Volume: r[5]})
		}
		if err := s.insertCandles(cs, sym, intraday); err == nil {
			total += len(cs)
		}
	}
	log.Printf("sqlite: candles %s imported %d rows from %d files", dir, total, len(files))
}

func (s *Store) importFloorsheets(seedDir string) {
	files, _ := filepath.Glob(filepath.Join(seedDir, "floorsheets", "*.json"))
	symbols := 0
	total := 0
	for _, f := range files {
		sym := strings.TrimSuffix(filepath.Base(f), ".json")
		var raw struct {
			Trades []struct {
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
		body, err := os.ReadFile(f)
		if err != nil || json.Unmarshal(body, &raw) != nil {
			continue
		}
		rows := make([]storedTrade, 0, len(raw.Trades))
		for _, t := range raw.Trades {
			cid := strconv.FormatInt(t.ContractID, 10)
			date := ""
			if len(cid) >= 8 {
				date = cid[:8]
			}
			rows = append(rows, storedTrade{
				ContractID: t.ContractID, BusinessDate: date, Symbol: sym,
				BuyerID: atoiLoose(t.BuyerBrokerID), SellerID: atoiLoose(t.SellerBrokerID),
				BuyerName: t.BuyerBroker, SellerName: t.SellerBroker,
				Qty: t.Quantity, Rate: t.Rate, Amount: t.Amount,
				Time: tradeClockHMS(t.Time),
			})
		}
		if n, err := s.insertTrades(rows); err == nil {
			total += n
			symbols++
		}
	}
	log.Printf("sqlite: floorsheets imported %d trades from %d symbols", total, symbols)
}

func (s *Store) importToolFixtures(seedDir string) {
	files, _ := filepath.Glob(filepath.Join(seedDir, "tools", "*.json"))
	if len(files) == 0 {
		return
	}
	tx, err := s.db.Begin()
	if err != nil {
		return
	}
	defer tx.Rollback()
	st, err := tx.Prepare(`INSERT INTO tool_fixtures(name,json) VALUES(?,?) ON CONFLICT(name) DO UPDATE SET json=excluded.json`)
	if err != nil {
		return
	}
	defer st.Close()
	n := 0
	for _, f := range files {
		body, err := os.ReadFile(f)
		if err != nil || !json.Valid(body) {
			continue
		}
		if _, err := st.Exec(filepath.Base(f), string(body)); err == nil {
			n++
		}
	}
	if err := tx.Commit(); err == nil {
		log.Printf("sqlite: tool fixtures imported %d files", n)
	}
}

func atoiLoose(s string) int {
	n, _ := strconv.Atoi(strings.TrimSpace(s))
	return n
}

// tradeClockHMS extracts HH:MM:SS from floorsheet timestamps. Seed rows carry
// a trailing Z that is really NPT wall-clock time, so this deliberately
// ignores the zone suffix (same convention as the Android clone).
func tradeClockHMS(raw string) string {
	if idx := strings.IndexByte(raw, 'T'); idx >= 0 && len(raw) >= idx+9 {
		return raw[idx+1 : idx+9]
	}
	if len(raw) >= 8 {
		return raw[:8]
	}
	return ""
}
