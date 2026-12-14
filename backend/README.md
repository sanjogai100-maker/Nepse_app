# Anepse clone backend

Account-free Go service that exposes the normalized data used by the Android
clone. Storage is a single **SQLite** database (`anepse.db`, modernc
driver, WAL). On first run the bundled `seed/` snapshot (2026-12-11) is
imported into SQLite; after that every endpoint is served from the database.

Live data comes **directly from NEPSE** (`nepalstock.com.np`, with the `.com`
mirror as fallback) using the exchange's Salter-token handshake — market
status, indices, daily stats, company list and the full floorsheet
(`nepse.go`, adapted from our internal trading portal's fetcher). Floorsheet
trades are stored and daily/minute candles plus per-symbol aggregates are
recomputed locally (`store.go: recomputeDay`). Aggregator endpoints
(sharehubnepal.com) are only used for chart history fill-in, news vendors,
dividends, technical ratings and economy series, behind a SQLite-backed TTL
cache with stale fallback.

There is **no authentication, no user account and no payment code** anywhere
in the server.

## Run

```bash
cd backend
go run .
# listening on :8787  (first run imports the seed into ./anepse.db, ~2s)
curl http://localhost:8787/api/v1/health
curl "http://localhost:8787/api/v1/admin/refresh?date=20261211"
```

Environment:

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | `8787` | HTTP port |
| `SEED_DIR` | `seed` | Bundled snapshot directory (first-run import only) |
| `DB_PATH` | `anepse.db` | SQLite database file |
| `REFRESH_MINUTES` | `5` | Background NEPSE refresh interval; `0` disables |
| `NEPSE_BASE_URL` | `https://www.nepalstock.com.np` | Exchange origin (mirror auto-derived) |

The Android emulator reaches a host-run server at `http://10.0.2.2:8787`.

## Test

```bash
cd backend
go test ./...
go vet ./...
```

Tests cover seed import into a temp SQLite DB, trade→candle/aggregate
recomputation, the Salter/obfuscated-id handshake math, DB-paginated
floorsheets, the compare endpoint, computed scans, tool aliases, sector
aggregation and the bundled fallbacks. They never touch the network.

## Endpoints

See [`../docs/backend-contract.md`](../docs/backend-contract.md) for response
shapes. Summary:

- `GET /api/v1/health` — includes sqlite counts + latest trade date
- `GET /api/v1/home` — computed from stored quotes/indices
- `GET /api/v1/stocks`, `/api/v1/stocks/{symbol}` — detail includes stored
  sections (`fundamentals`, `price_history`, `signals`, `company_news`,
  `announcements`, `financial_reports`) when present
- `GET /api/v1/chart/{symbol}?range=1D|1W|1M|3M|6M|1Y|ALL`
- `GET /api/v1/indices`
- `GET /api/v1/news?limit=&vendor=&symbol=` — engagements preserved
- `GET /api/v1/floorsheet/{symbol}?page=&size=&date=YYYYMMDD`
- `GET /api/v1/depth/{symbol}` — derived from stored trades, `derived:true`
- `GET /api/v1/dividends`, `/api/v1/brokers`
- `GET /api/v1/technical/{symbol}`
- `GET /api/v1/search?q=` — symbol prefix, then name/sector contains
- `GET /api/v1/compare?symbols=A,B` — 2–4 symbols, general-info fields,
  latest fundamentals quarter, PBV/float%/suggestions
- `GET /api/v1/economy/{item}` — forex, gold-silver, fuel, inflation,
  global-markets, nepse-vs-gdp, nrb-*, events
- `GET /api/v1/tools/{tool}` — computed lists + scans (`strong-trends`,
  `buy-the-dip`, `rsi-scanner`, `stage-2-leaders`, `steady-compounders`,
  `momentum-confirmation`, `turnarounds-warnings`, `relative-strength`,
  `player-choices`), computed engines (`candlestick-patterns`, `breakout`,
  `support-resistance`, `screener-live`, `technical-ratings`) and stored
  fixture snapshots (`X-Data-Source: sqlite-snapshot`)
- `GET /api/v1/technical/{symbol}` — computed from stored candles for any
  symbol (falls back to the stored blob, then upstream)
- `GET /api/v1/floorsheet-analytics/{kind}` — broker summary /
  accumulation / distribution / aggressive holdings / favourites from trades
- `GET /api/v1/fundamentals/{symbol}`, `/fundamentals/keys`,
  `/fundamentals/industry-average`
- `GET /api/v1/indices/history` — derived market-cap-weighted daily proxy
- `GET /api/v1/backtest?symbol=&strategy=sma_cross|rsi_revert|breakout&fast=&slow=&feeBps=`
- `GET /api/v1/stream` — SSE `quotes` events broadcast after each refresh
- `GET /api/v1/admin/refresh?date=YYYYMMDD` — pull live snapshot +
  floorsheet from NEPSE into SQLite and recompute candles/aggregates

## Refresh semantics

- The background loop (and the admin endpoint) fetch the live snapshot
  (market-open, main + sector indices, daily stats, company list) and the
  floorsheet incrementally past the stored contract watermark, then
  recompute that day's candles and stock quotes from trades.
- The exchange only serves the **latest** session's floorsheet. Asking for
  an older date returns `note: "exchange serves only the latest session…"`
  with `ok:true` when the snapshot succeeded; row validation rejects
  wrong-date contracts instead of storing them.
- With `REFRESH_MINUTES=0` the server is fully offline-capable: it serves
  the imported snapshot forever.

## Data honesty

- Market depth has no public order-book feed. The server aggregates executed
  floorsheet contracts by buyer and seller broker and labels the result
  `derived:true`. It never invents unexecuted bids/asks.
- Computed scans are labelled `derived:true` with the rule in `note`.
- `/stocks`, `/indices`, `/brokers` and `/home` report the stored
  market-status time as `updated`, never a fresh clock over stale rows.
- Tool fixture snapshots are real bundled observations (2026-12-11); they
  are not regenerated with random numbers.
