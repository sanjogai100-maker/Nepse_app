# Calculation spec — backend-computed vs snapshot-backed data

The calculation engines live in **both** places with identical definitions:
the Go backend (`backend/*.go`, SQLite-backed, optional) and the Android app
itself (`Engines.kt`/`Engines2.kt`/`NepseSync.kt`, on-device SQLite). The app
is the primary runtime: it scrapes NEPSE directly, stores trades/candles in
its own database, and computes every dataset on-device; the backend remains
available as an alternative host for the same engines. Offline, both fall
back to the bundled snapshot per-dataset. This document records how each
value is computed, and which parts are *verified* against the original app
vs *speculated* (the original service's internals are not recoverable from
its binary; where a formula could be probed on-device it was, and is marked
verified).

## Live data path

1. **Refresh loop** (`REFRESH_MINUTES`, default 5): `FetchLiveSnapshot`
   (direct NEPSE: market-open, main+sector indices, daily stats, company
   list) → upsert into SQLite; then floorsheet for the business date
   incrementally past the stored contract watermark → trades table →
   `recomputeDay`: per-symbol aggregates (LTP/OHLC/volume/turnover/trades,
   change vs previous close) and daily + 1-minute candles rebuilt from
   trades. The exchange only serves the latest session; older dates answer
   with that day's contracts and row validation rejects them (`note` in the
   refresh result, still `ok:true` when the snapshot landed).
2. **Push (backend mode)**: successful refreshes broadcast a `quotes` event
   on `GET /api/v1/stream` (SSE). In standalone app mode there is no server:
   the in-app poll loop (below) is the live path.
3. **Polling fallback**: app polls `/home` every 15s during NEPSE hours
   (Sun–Thu 10:55–15:05 NPT) and 60s otherwise; also refreshes the open
   stock's candles/floorsheet/technicals on each tick.
4. **On-demand**: stock detail open → `/chart/{sym}?range=ALL|1D`,
   `/floorsheet/{sym}?size=500`, `/technical/{sym}`.
   Settings → SYNC NOW (all datasets) / REFRESH MARKET DATA
   (`/admin/refresh` + resync).

## Verified against the original

- **Broker commission slabs** (probed on-device at Rs 50k/60k/100k/500k/1M/2.5M
  trade values): ≤50k 0.36%, ≤500k 0.33%, ≤2M 0.31%, ≤5M 0.27% (top slab
  >5M assumed 0.25%). SEBON levy 0.015%, DP fee Rs 25. Buy/Sell calculator
  summaries match the original digit-for-digit (incl. WACC incl. buy-side
  fees, CGT on net-of-fees gain).
- **Indicator values**: SMA/EMA/WMA/HMA/RSI/MACD/ADX/CCI… computed from
  candles reproduce the original's seeded technical file exactly
  (ACLBSL: RSI 35.05, ADX 47.29, oscillators match). Action *labels* use
  conventional thresholds (documented below) — band edges are speculated.
- **Breakouts/breakdowns**: 20-day high/low close on ≥1.5× 20-day volume
  within the last 8 sessions reproduces the original fixture counts
  exactly on the same snapshot (51 breakouts / 64 breakdowns, NFS strength
  74 top). Strength score is approximated: `40 + min(35, surge%/8) +
  min(20, extension%×4)`, clamped 100.
- **Compare Stocks** rows/formats verified field-by-field on-device
  (incl. empty-state quirks). Suggestion-chip *rule* is server-side in the
  original and not recoverable; clone/backend use same-sector-by-turnover.

## Computed engines (backend)

| Endpoint | Method |
|---|---|
| `/technical/{symbol}`, `/tools/technical-ratings` | SMA10/20/30/50/100/200, EMA20/30/50/100/200, WMA20, HMA9 (actions: ±0.7% neutral band, ±5% strong); RSI14 Wilder (>70 SELL, <30 BUY…), MACD(12,26,9) by histogram, ADX/DMI Wilder, CCI20 (±100), StochRSI(14,3,3), Ultimate Oscillator (65/35), Williams %R14 (−20/−80), ROC10 (±1%), Awesome Oscillator by sign/magnitude. Summaries fold STRONG into buy/sell. |
| `/tools/candlestick-patterns` | 26 detectors on the latest candle(s) with 10-bar trend context (engulfing, harami, piercing, dark cloud, morning/evening star, soldiers/crows, hammer/hanging man/shooting star/inverted hammer, doji family, marubozu, spinning top, tweezers, gaps). |
| `/tools/breakout(s),breakdown(s)` | As verified above; `reversalPattern=FAILED_*` when post-signal move reverses >3%. |
| `/tools/support-resistance` | Fractal swing pivots (window 5, last 180 bars), clustered within 1.5%; nearest cluster below/above price; reward/risk % and ratio from those levels. |
| `/tools/screener-live` | RSI14, ADX, ATR%, trend3M (63d), MA stack, Supertrend(10,3), MACD/Stoch/EMA crosses (5 bars), volume spike vs 20d avg, annualised volatility, Bollinger bandwidth, returns 1w/1m/3m/1y, avg volume/turnover 20d, 52w level/distances, beta & relative strength vs stored NEPSE candles, Sharpe (rf=0), golden/death cross (20 bars), price-vs-SMA flags, breakout (20d), new-52w, streak. |
| `/tools/{strong-trends,buy-the-dip,rsi-scanner,stage-2-leaders,steady-compounders,momentum-confirmation,turnarounds-warnings}` | SMA50/150/200 + RSI + returns + 52w position rules (see `backend/scans.go`). |
| `/tools/relative-strength` | 20d return minus market median 20d return. |
| `/tools/player-choices` | Per-symbol share of turnover executed with the day's top-10 brokers (either side counts once). |
| `/floorsheet-analytics/{broker-summary,accumulation,distribution,aggressive-holdings,broker-favourites}` | Buyer/seller broker aggregates over stored trades for a date: net amount/qty, symbols touched, concentration. |
| `/depth/{symbol}`, stock-detail Market Depth | Official live order book first: `GET /api/nots/nepse-data/marketdepth/{securityId}` (probed live 2026-12-13; empty outside market hours, `-ol` variant second). When it returns levels they are served as `derived:false, source:"nepse-official-marketdepth"` price ladders (defensive shape parsing + raw passthrough). Otherwise executed-flow depth from stored trades, labelled derived. |
| `/chart/{symbol}` | Stored candles first (seed import + recomputed from trades); aggregator history fills gaps. 1D = stored intraday (seed files + 1-min buckets recomputed from trades). |
| `/indices/history` | Derived proxy: Σ(close × listed shares) per date over stored candles, normalised first point = 100. Not the official index. |
| `/backtest` | Long-only, fully invested, signal-bar close execution minus `feeBps` (default 36 = top slab). Strategies: `sma_cross`, `rsi_revert` (RSI<30 buy, >70 sell), `breakout` (20d high/low). Returns trades, equity curve, final value, return %, max drawdown, win rate. |
| `/fundamentals/{symbol}`, `/fundamentals/keys`, `/fundamentals/industry-average` | Stored fundamentals quarters; key→label map; per-sector min/avg/max/total per key with optional fiscalYear/quarter. |

## Computed in the second engine pass (verified counts in parentheses)

- `/tools/consolidating` — base windows up to 150 bars with depth ≤30%;
  wedge/VCP by close slope, score `100 − depth − 0.83·distFromPivot`,
  stage by base length. (150 rows here vs 121 in the snapshot.)
- `/tools/fresh-signals` — the original's 17 groups: MACD/ZL-MACD crosses,
  RSI extremes, BB extremes + squeeze (bandwidth ≤20th percentile),
  Supertrend flips, SMA5/20 and price-vs-SMA20/50 crosses — all same-day
  (1-bar) windows, tuned against fixture counts.
- `/tools/trend-signals` — the original's exact 12 positive / 12 negative
  template strings from SMA/EMA/DI positions vs close.
- `/tools/divergence` — RSI divergence between the last two swing pivots
  (window 5, second pivot within 33 bars, |ΔRSI|>2).
- `/tools/hot-stocks` — top 20 by volume; `volumePercent` = share of total.
- `/tools/volume-shockers` — volume vs prior-20 average (Climax ≥300%
  surge; Accumulation/Distribution by direction).
- `/tools/unusual-trades` — inter-trade jumps ≥3% within a symbol
  (first trade vs previous close). Threshold verified from fixture
  (min jump 3.0%).
- `/tools/bulk-transactions` — single contracts ≥3,000 units.
- `/tools/contribution` — points = change% × float-cap weight × index/100
  per stock (sectors sum their stocks; `contributionPercent` = share of
  |index change|). Verified against fixture arithmetic.
- `/tools/technical-screener` (+`advanced-screener`,`screener`) now serve
  the computed screener (fixture remains the fallback).

## What the official NEPSE website/API can and cannot provide

Probed live against `www.nepalstock.com.np` (Salter-token API, 2026-12-13):

**Officially available (used directly by the backend):**
market status (`market-open`), main indices (`nepse-index`), sector
sub-indices (`/api/nots`), daily trade statistics for every scrip
(`securityDailyTradeStat/58`: LTP, previous close, % change, quantity),
company list (name/sector/instrument/active status), security-id registry
(`/api/nots/security`, 942 entries), the **full floorsheet** (every contract),
and **live order-book depth** (`marketdepth/{securityId}`, market hours only).

**Not on the official API (computed here or taken from the aggregator's
public fixtures):** fundamentals (EPS/PE/book/dividends/growth — company
filings data the aggregator republishes; per-symbol
`security/general-info/{sym}` + `fundamental/values/{sym}` fetched lazily
(freshness-guarded: general 1d, fundamentals 7d — they change quarterly),
bulk-refreshed by one `security/general-info/all` call (~401 symbols,
merged over richer per-symbol sections), with a Merolagani company-page
scrape (EPS/P-E/Book Value table) as fallback when the aggregator is down,
historical daily candles (official daily-graph is intraday-only via the
aggregator proxy; we seed history and extend it by recomputing candles from
floorsheet trades), technical indicators/patterns/scans/signals/
contribution analytics (computed in `indicators.go`/`patterns.go`/
`signals.go`/`engines2.go`), news, IPO pipeline/current issues/auctions,
economy series (forex, gold/silver, fuel, inflation, NRB, global markets —
proxied from the same public endpoints the original app uses), and
Vegetable Price (absent from the original binary entirely).

## Snapshot-backed (served from SQLite fixtures, dated 2026-12-11)

Content/event data that cannot be computed from market data, refreshed by
re-importing a newer seed: competition, live training, IPO pipeline,
mergers, mutual funds, current issues / auction / public offerings
snapshots (fetched live 2026-12-13), indices tool fixture.

- Economy series (`/economy/*`) are proxied live from the same public
  endpoints the original uses, cached in SQLite; the app bundles point-in-
  time copies for offline use (2026-12-13 fetch).

## Honest labels

Every computed response carries `derived:true` plus a `note` describing the
rule where it matters (depth, scans, index proxy, S/R, backtest). Home,
stocks, indices and brokers report the stored market-status timestamp as
`updated` — never a fresh clock over stale rows.

## News sources (app-direct, no server)

The app fetches news itself from public feeds (cached 1h in LocalDb fixtures,
bundled snapshot as offline fallback):

- Vendor APIs (original app's own sources): Artha Sansar, Artha Kendra,
  Corporate Khabar via `api.nepsesharehub.com/news/{vendor}`.
- Google News RSS search (`NEPSE share market`, plus per-symbol queries in
  the stock-detail Company News tab).
- Merolagani homepage scrape (headline links + `media-label` dates +
  lazy thumbnails; markup-dependent, degrades to stale cache on failure).
- Online Khabar main RSS, Ratopati RSS, Karobar Daily RSS, Setopati RSS and
  Baahrakhari RSS, all keyword-filtered to market terms, merged into Latest.
- **Official NEPSE feeds** (Salter-authenticated, discovered in the exchange
  site's JS bundle): `nots/news/media/company-news` (per-company disclosures
  with direct symbol fields) and `nots/news/media/news-and-alerts` +
  `nots/news/companies/disclosure` (exchange messages) — surfaced on the
  NEPSE tab and scanned for watchlist alerts like every other source.
- ShareSansar probed and skipped: its news list is JS-driven with no
  discoverable feed/API (WP REST disabled) — documented dead end.
  Kathmandu Post / Himalayan Times / MyRepublica / Nepalipaisa likewise
  expose no usable feed (SPA shells / 404s).

**Watchlist news alerts**: on every news refresh and market-hours poll,
items are scanned for watchlist symbols (word-boundary symbol match, full
company name, or distinctive first-two-words) and stored as notifications
(LocalDb `notifications`, deduped by title hash). Price alerts fire once
per side-change across the alert price (state persisted in meta). The bell
shows an unread badge; tapping a notification opens the article and marks
it read.
