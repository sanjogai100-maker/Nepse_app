# Anepse — native Android clone

A native Kotlin + Jetpack Compose copy of the Share Hub Nepal app
(`com.softshalanepal.sharehub`, 10.2.8), renamed to **Anepse**
(`com.anepse.app`). The UI follows the original screens, fonts, palette and
assets, but the account, advertising and paid-plan surfaces are intentionally
removed.

- **No splash screen** — the app opens straight onto Home.
- **No login or account flow.**
- **No ads, subscription or purchase UI.**
- **Premium Zone and Traders Zone are always unlocked.**
- **Every screen and every tool works offline** from bundled data — no dead taps.

## Requirements

- JDK 17 or newer (set `JAVA_HOME` to a JDK with `javac`; the repo no longer hardcodes a JDK path)
- Android SDK with API 36 (`compileSdk 36`, `minSdk 26`)
- Android device or emulator

## Build and install

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open this folder (`anepse/`) directly in Android Studio. The Gradle wrapper
pins Gradle 8.13. If the Android SDK is not auto-detected, create
`local.properties` with:

```properties
sdk.dir=/path/to/Android/Sdk
```

## What is included

| Area | Screens |
|---|---|
| Home | NEPSE index card and chart, market summary, gainers/losers, news, featured stocks, index sparklines |
| Search | Symbol/company/sector search with live filtering |
| Stock detail | Information, Market Depth and Floorsheet tabs, interactive price chart, key statistics, dividend and 52-week data |
| Services | All tools, Premium Zone and Traders Zone grids with an in-place zone pill |
| NEPSE tools | Live Nepse, Stock Price, Top Gainers/Losers, Top Traders, Market Indices, Index Contribution, Sectorwise Summary, Datewise Indices/Market Cap, Top Turnover/Transactions, Technical Analysis, Chart Patterns, Sector Performance, Market Summary, Broker Rankings, Advanced Screener, Market Depth, Floorsheet, Advanced Charts |
| Premium Zone | Accumulation/Distribution, Broker Analysis, Promoter Shares Unlock, Breakout/Fresh Indicator/Support–Resistance screens, Advanced Charts, Fundamentals Pro (max-4 compare), Backtesting, Seasonality and other research tools |
| Traders Zone | Candlestick Patterns, Consolidating/Breakout/Breakdown Stocks, Technical Indicators, Trend/Divergence Signals, Volume Shockers/Scan, Unusual Trades, Bulk Transactions, Circuit Setup, Seasonality, Relative Strength, Player Choices, the 8 Technical Screener scan presets (RSI Scanner, Strong Trends, Stage 2 Leaders, Buy the Dip, Momentum Confirmation, Turnarounds & Warnings, Steady Compounders), Backtesting |
| Compare Stocks | Standalone 2-stock V/S table (Services → Market Tools) identical to the stock-detail Compare tab: Today's Data / Performance / Ownership / General Information with same-sector suggestion chips |
| Calculator | Buy / Sell (WACC, CGT, SEBON + slab broker commission + DP fee) / Adjustment (Bonus/Right/Cash) / SIP / Graham / Averaging, matching the original's fields and summaries |
| Heat Map | All/Sectorwise squarified treemap with Volume/Turnover/Transactions/Market-Cap metrics and %-change legend buckets |
| News & Investment | News (vendor-filtered), Proposed Dividends, Dividend Analysis, Upcoming/Current Issues, Auction, Events, Prospectus, IPO Pipeline, Broker List |
| Market Tools | Calculator, Compare Stocks, Meroshare import (My Shares & WACC CSV, Transaction History CSV + TMS .xlsx → Portfolio) |
| Other Information | Inflation, NRB Indicators, Merger & Acquisition, Gold/Silver, Forex, Global Markets, Fuel Prices, Vegetable Price |
| Community | Discussion Forum (local posts/reactions/comments) and Group Chat (official Telegram/Facebook groups) |
| Fundamentals | YoY Growth Lens (same-quarter prior-year growth from bundled fundamentals) |
| Learn | Course categories and functional filters, course detail |
| Portfolio | Add/remove holdings, live valuation from the bundled market snapshot |
| Watchlist | Add/remove stocks, persisted locally |
| Notes & alerts | Persistent local notes and price alerts |
| Profile / Settings | All Access treatment, language/theme/about dialogs, local reset, contact links |

Local state (watchlist, portfolios, notes, alerts, preferences) is stored in
`SharedPreferences` under `anepse_local`; it starts empty on a fresh install.
Market data comes from bundled JSON snapshots and original PNG assets under
`app/src/main/assets/`.

## Charts and derived data

`ChartKit.kt` provides the shared interactive line/candlestick chart used across
stock detail and the analysis tools: range switching (`1D`–`All`), a line/candle
toggle, volume bars, crosshair scrubbing and tooltips. Time labels use
`Asia/Kathmandu`.

Aggregates such as market depth, consolidation rankings, circuit candidates,
divergence signals, seasonality and backtests are derived from the bundled
candles, floorsheet contracts and screener fields. Where a public source is not
available they are labelled as estimates or derived values rather than
fabricated. The bundled snapshot is dated **2026-12-11**.

## Self-hosted backend

`backend/` is an account-free Go service backed by **SQLite**
(`anepse.db`). On first run it imports the bundled 2026-12-11 snapshot from
`seed/`. Live refreshes pull **directly from NEPSE** (market status, indices,
daily stats, company list, full floorsheet via the Salter-token handshake —
see `backend/nepse.go`, adapted from our internal trading portal's fetcher),
store trades in SQLite, and recompute daily/minute candles plus per-symbol
aggregates locally, so the app can run independently off our own backend:

```bash
cd backend
go run .          # listens on :8787, REFRESH_MINUTES=5 by default
go test ./...
curl "http://localhost:8787/api/v1/admin/refresh?date=20261211"
```

It serves `/api/v1/health`, home, stocks, chart, indices, news, floorsheet,
depth, dividends, brokers, technicals, search, compare, economy and tool/scan
endpoints from SQLite, marks derived or snapshot-backed responses, and never
needs the aggregator for home/floorsheet/candles. See
[`backend/README.md`](backend/README.md) and
[`docs/backend-contract.md`](docs/backend-contract.md).

The Android app is **standalone by default**: it scrapes NEPSE directly
(Salter-token snapshot + incremental floorsheet, `NepseClient.kt`), stores
everything in an on-device SQLite database (`LocalDb.kt`, imported from the
bundled snapshot on first run), and computes every tool on-device
(`Engines.kt`/`Engines2.kt` — technicals, patterns, breakouts, screener,
signals, contribution, backtests...). Polling during market hours keeps
quotes live; without connectivity it serves the imported snapshot. The Go
backend remains in-tree as an optional alternative host for the same engines
and data model.

## Repository layout

```
app/                    Android app (Kotlin, Compose)
  src/main/java/        screens and chart/tool logic (com.anepse.app)
  src/main/assets/      bundled JSON fixtures, candles and images
backend/                self-hosted Go API server and seed snapshot
docs/                   API contract
tools/generate_logo.py  regenerates the green launcher/logo artwork
scripts/install.sh      build + adb install helper
```

The launcher/logo is a green grid tile in the style of the ATV app icon
(bright-green background, white glyph, long shadow); regenerate it with
`python3 tools/generate_logo.py`.

## Disclaimer

This is an independent, non-commercial UI/behavior clone for study and personal
use. Anepse and its trademarks, content and artwork belong to their
respective owners.
