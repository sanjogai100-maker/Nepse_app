# Anepse Clone Backend Contract (v1)

Goal: a local Go server that gives the Android clone everything it needs with **no login**.
Storage is **SQLite** (`anepse.db`): the bundled snapshot is imported on first run, and
live refreshes pull directly from **NEPSE** (`nepalstock.com.np` Salter-token API — market
status, indices, daily stats, company list, full floorsheet) and recompute candles/aggregates
from stored trades. Aggregator endpoints (sharehubnepal.com) remain only as chart/news/
dividend/technical/economy fill-ins behind a SQLite TTL cache.

Status of the Android app: it currently ships offline fixtures byte-identical to the seed
snapshot and does **not** call this server yet (see native wiring notes in the parity audit).
The intended base URL on the emulator is `http://10.0.2.2:8787`; response shapes below are
the target contract, with known field-level deltas tracked in the audit (e.g. floorsheet now
emits both `buyerMemberId` and `buyerBrokerId`; news keeps `engagements`).

All responses are JSON. Errors use `{"error":"message"}` with a matching HTTP status.

Additional endpoints: `GET /api/v1/compare?symbols=A,B[,C,D]` (2–4 symbols),
`GET /api/v1/economy/{item}`, `GET /api/v1/admin/refresh?date=YYYYMMDD`.

## Upstreams (verified public, no auth)

| Purpose | Upstream |
|---|---|
| Home feed, live quotes, indices, movers | `https://sharehubnepal.com/live/api/v2/nepselive/home-page-data` |
| Market status | `https://sharehubnepal.com/live/api/v1/nepselive/market-status` |
| Intraday index points | `https://sharehubnepal.com/live/api/v1/daily-graph/index/{symbol}` |
| Intraday stock candles | `https://live.nepsesharehub.com/v1/daily-graph/candle-chart/history?symbol={symbol}&resolution=1` |
| Daily stock candles | `https://sharehubnepal.com/data/api/v1/candle-chart/history?symbol={symbol}&resolution=1D` |
| Symbol list | `https://sharehubnepal.com/data/api/v1/candle-chart/list` |
| Company floorsheet + total amount/qty | `https://sharehubnepal.com/live/api/v1/floorsheet?symbol={symbol}` |
| Floorsheet rate breakdown | `https://sharehubnepal.com/live/api/v1/floorsheet/rate-trade-breakdown?symbol={symbol}` |
| Unusual trades | `https://sharehubnepal.com/live/api/v1/floorsheet/unusual-trades` |
| Bulk transactions | `https://sharehubnepal.com/live/api/v1/floorsheet/bulk-transactions?symbol={symbol}` |
| Broker mini analysis | `https://sharehubnepal.com/data/api/v1/broker/mini-analysis` |
| Index list | `https://sharehubnepal.com/data/api/v1/index` |
| Dividends | `https://sharehubnepal.com/data/api/v1/dividend?PageIndex=1&PageSize=...` |
| Company merger | `https://sharehubnepal.com/data/api/v1/company/merger` |
| Price change summary | `https://sharehubnepal.com/data/api/v1/price-history/change-summary/{symbol}` |
| Technical rating (per symbol) | `https://sharehubnepal.com/data/api/ps/technical-ratings?symbol={symbol}` |
| Support/resistance | `https://sharehubnepal.com/data/api/ps/support-resistance?symbol={symbol}` |
| Breakout/breakdown stocks | `https://sharehubnepal.com/data/api/ps/breakout-stocks` |
| Candlestick patterns | `https://sharehubnepal.com/data/api/ps/candlestick-patterns` |
| Volume shockers | `https://sharehubnepal.com/data/api/ps/volume-shockers-new?date=` |
| Technical screener | `https://sharehubnepal.com/data/api/ps/technical-screener` |
| Hot stocks | `https://sharehubnepal.com/data/api/v1/security/hot-stocks` |
| IPO / public offering pipeline | `https://sharehubnepal.com/data/api/v1/public-offering/pipeline` |
| Featured items | `https://sharehubnepal.com/data/api/v1/featured-item` |
| News vendors | `https://api.nepsesharehub.com/news` |
| News by vendor | `https://api.nepsesharehub.com/news/{vendor}` |
| News by company | `https://api.nepsesharehub.com/news/nepali-paisa/company-wise/?stockSymbol={symbol}` |

Responses from `data/api/v1/*` are wrapped as
`{"success":true,"code":"SUCCESS","message":"...","data": ...}`.
`data/api/ps/*` use `{"code":"SUCCESS","data": ...}`.
Live endpoints return either raw arrays or `{"success":true,"data": ...}`.

Notes:
- `security/general-info/all` intermittently returns 401 (Cloudflare); do not depend on it.
  Use the bundled `seed/fundamentals.json` (copy of the app's 945-stock snapshot) and overlay
  live quotes from `home.liveCompanyData`.
- Intraday candle history for stocks ignores `from`/`to`; it returns multi-year 1-minute data
  (2-3 MB). Cache it ~5 min server side, then filter to the latest trading date for `1D`.
- Daily candle history also ignores ranges; it returns the full daily OHLC history (~150 KB).
  Slice it for the requested range.
- `candle-chart/history` has no auth requirement but may be Cloudflare-protected; send a normal
  browser-like `User-Agent`, `Accept: application/json` and `Referer: https://charts.nepsesharehub.com/`.
- Market depth has no verified public source. `GET /api/v1/depth/{symbol}` may return a **derived**
  depth built from the latest floorsheet (buy-side vs sell-side broker aggregate), clearly marked
  `"derived": true`. Never fabricate random values.
- Prefer stale cache over errors: every endpoint must keep working if upstream fails or the
  machine is offline (bundled seed for home/stocks, last good cache for the rest).

## HTTP API exposed to the app

### `GET /api/v1/home`
Fetch upstream home feed, normalize and return:
```json
{
  "marketStatus": {"status":"CLOSE","time":"2026-12-11T15:00:00Z"},
  "marketSummary": [{"name":"Total Turnover Rs:","value":3401705448.91}],
  "stockSummary": {"advanced":123,"declined":217,"unchanged":20,"positiveCircuit":0,"negativeCircuit":0},
  "indices": [{"name":"NEPSE","symbol":"NEPSE","currentValue":2591.5,"change":-9.84,"changePercent":-0.37,"sector":null}],
  "subIndices": [ ... same shape ... ],
  "gainers": [{"symbol":"MABEL","name":"Mabilung Energy Limited","icon":"...","ltp":474.9,"change":30.8,"changePercent":6.94}],
  "losers": [ ... ], "turnover": [ ... ], "traded": [ ... ], "transactions": [ ... ],
  "stocks": [ <Stock> ... ]
}
```
`stocks` = seed fundamentals merged with live quotes (ltp/change/changePercent/open/high/low/
previousClose/volume/turnover/transactions/lastUpdatedTime) for every live symbol, plus any
seed-only symbols.

`<Stock>` fields (keep these names; the Android model is already built around them):
`symbol,name,ltp,change,changePercent,iconUrl,sector,open,high,low,previousClose,turnover,volume,
transactions,marketCap,eps,peRatio,bookValue,fiftyTwoWeekHigh,fiftyTwoWeekLow,oneYearYield,
listedShares,paidUpCapital,faceValue,instrumentType,fiscalYear,lastUpdatedTime`.

### `GET /api/v1/stocks`
`{"updated":"...","stocks":[<Stock>...]}` — same list as home.

### `GET /api/v1/stocks/{symbol}`
```json
{
  "stock": <Stock>,
  "general": { ...selected fields from stockGeneralInfo when cached/available: marketCap,floatCap,
              paidUpCapital,faceValue,listedShares,publicShares,promoterShares,fiftyTwoWeekHigh,
              fiftyTwoWeekLow,average120Days,average180Days,allTimeHigh,allTimeLow,listingDate,eps,
              peRatio,bookValue,oneYearYield ...},
  "changeSummary": [{"name":"3 Days","change":-6,"changePercent":-0.82,"date":"2026-12-08"}],
  "dividend": {"cash":0,"bonus":21,"total":21,"fiscalYear":"2077/2078","bookClosureDate":"..."},
  "technical": { ...technical-ratings content for the symbol... },
  "floorsheet": {"totalAmount":123,"totalQty":456,"trades":[{"contractId":...,"buyerMemberId":"16",
                  "sellerMemberId":"62","quantity":12,"rate":724,"amount":8688,"buyerBrokerName":"...",
                  "sellerBrokerName":"..."}]}
}
```
Missing sections are `null` (never dummy values). All sections must be attempted in parallel.

### `GET /api/v1/chart/{symbol}?range=1D|1W|1M|3M|6M|1Y|ALL`
```json
{"symbol":"ACLBSL","range":"1M","candles":[{"t":1796965980,"o":724.0,"h":739.7,"l":714.0,"c":724.0,"v":1533}]}
```
- `t` = Unix seconds.
- NEPSE index symbols (NEPSE, FLOAT, BANKING, ...) use the index intraday upstream for `1D`
  and daily candle history for longer ranges.
- `1D`: filter intraday candles to the latest date in the response (Asia/Kathmandu). If the
  upstream intraday call fails, fall back to the last daily candle as a 2-point flat series.
- `1W..ALL`: slice daily history by calendar range (`1W`=7d, `1M`=30d, `3M`=90d, `6M`=180d,
  `1Y`=365d, `ALL`=everything). Include at least 2 candles.

### `GET /api/v1/indices`
`{"indices":[{"name":"NEPSE","symbol":"NEPSE","currentValue":2591.5,"change":-9.84,"changePercent":-0.37,"sector":null,"sub":false}], "updated":"..."}`

### `GET /api/v1/news?limit=20&vendor=&symbol=`
`{"news":[{"id":1,"title":"...","description":"...","imageUrl":"https://...","createdDate":"...","launchUrl":"https://...","vendor":"Artha Sansar"}]}`
Use the company-wise news endpoint when `symbol` is present. Fall back to the bundled news seed.

### `GET /api/v1/floorsheet/{symbol}?page=1&size=100`
`{"symbol":"ACLBSL","totalAmount":1097744.3,"totalQty":1533,"page":1,"pages":1,"trades":[...]}`
Trade fields: `contractId,buyerMemberId,sellerMemberId,quantity,rate,amount,buyerBrokerName,sellerBrokerName,time`.

### `GET /api/v1/depth/{symbol}`
```json
{"symbol":"ACLBSL","derived":true,"buy":[{"broker":"16","name":"...","qty":100,"amount":72400}],
 "sell":[{"broker":"62","name":"...","qty":80,"amount":57920}],"buyTotalQty":100,"sellTotalQty":80}
```
Build by aggregating the latest floorsheet by buyer/seller broker. Mark `derived:true`.

### `GET /api/v1/dividends?symbol=&page=1&size=50`
`{"page":1,"pages":165,"total":1647,"items":[{"symbol":"BNT","name":"...","bonus":0,"cash":21,"total":21,"fiscalYear":"...","bookClosureDate":"..."}]}`

### `GET /api/v1/brokers`
`{"brokers":[{"id":50,"code":"58","name":"Naasa Securities Co. Ltd","imageUrl":"...","rating":3.79,"ratings":151,"turnover30":23700338295.28,"branches":4}]}`

### `GET /api/v1/tools/{tool}`
Normalized payloads for tool screens. `tool` is one of:
`gainers,losers,turnover,transactions,traded,market-cap,dividend-kings,promoter-shares,
mutual-fund,hot-stocks,breakout,breakdown,candlestick,volume-shockers,technical-screener,
support-resistance,ipo,mergers,unusual-trades,bulk-transactions,sector-summary`.
Additional aliases: `consolidating,fresh-signals,trend-signals,divergence,competition,
live-training,indices,index-contribution,broker-directory`. `_`, spaces and repeated
hyphens are normalized, so `support_resistance` and `Support Resistance` resolve to the
same tool.

- Stock-list tools (`gainers`, `losers`, `turnover`, `transactions`, `traded`,
  `market-cap`, `dividend-kings`, `promoter-shares`, `aggressive-holdings`) are computed
  from the bundled stock snapshot and return
  `{"title":"...","count":n,"stocks":[{"symbol","name","iconUrl","ltp","change","changePercent","extra":{...}}]}`.
- `sector-summary` returns `{"sectors":[{"sector":"Commercial Banks","stocks":20,"turnover":...,"avgChangePercent":...,"marketCap":...}]}`
  computed from the bundled stocks.
- Fixture-backed tools return the same normalized snapshot the offline Android app
  consumes (for example `technical-screener` is the screener document with a `rows`
  array, `support-resistance` carries the upstream support/resistance fields, and `ipo`,
  `mergers`, `unusual-trades` and `bulk-transactions` are JSON arrays). Responses carry
  `X-Data-Source: bundled-snapshot`; this is deliberate so a self-hosted backend does
  not change the screen schemas when the app switches from assets to HTTP.


### `GET /api/v1/technical/{symbol}`
Return the raw technical-ratings content normalized:
`{"symbol":"...","summary":{"buy":0,"sell":0,"neutral":0},"movingAverages":[...],"oscillators":[...]}`

### `GET /api/v1/search?q=`
`{"stocks":[<Stock>...]}` filtered by symbol/name contains (case-insensitive), max 30.

## Server requirements
- Go 1.22+, **stdlib only** (net/http, encoding/json, sync, time, os, path/filepath).
- Listen on `:8787` (override `PORT`). Enable CORS `*`.
- TTL cache per route: home/stocks 15s, charts 60s, floorsheet 30s, everything else 5m.
- Persist last-good JSON to `backend/.cache/` and serve it when upstream fails.
- Seed copied from `app/src/main/assets/data/`:
  `stocks.json`, `homepage.json`, `news.json`, `brokers.json`, `nepseGraph.json`.
- Concurrency: no unbounded goroutines; use `sync.Mutex`/`singleflight`-style dedupe.
- Log one line per request (method, path, status, duration).
- Add `backend/README.md` with run/test commands, and `backend/.gitignore` for `.cache/`.
- Provide `go test ./...` tests for the normalizers (no network), using small fixtures.
- No auth. Do not embed any user tokens or personal data.
