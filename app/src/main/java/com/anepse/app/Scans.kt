package com.anepse.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.abs

// ---------------------------------------------------------------------------
// Traders Zone computed scans — Player Choices, Relative Strength and the
// eight Technical Screener presets. Definitions mirror the Go backend's
// computed scans (backend/scans.go) so offline and server results agree:
// indicators come from bundled daily candles, Player Choices from bundled
// floorsheet trades. All are derived values and labelled as such.
// ---------------------------------------------------------------------------

internal data class ScanStats(
    val close: Double = 0.0,
    val ret5: Double = 0.0,
    val ret20: Double = 0.0,
    val rsi14: Double = 0.0,
    val sma50: Double = 0.0,
    val sma150: Double = 0.0,
    val sma200: Double = 0.0,
    val pos52w: Double = 0.0,
)

internal fun scanSma(closes: List<Double>, n: Int): Double =
    if (closes.size >= n && n > 0) closes.takeLast(n).average() else 0.0

internal fun scanRsi14(closes: List<Double>): Double {
    if (closes.size < 15) return 0.0
    var gain = 0.0
    var loss = 0.0
    for (i in 1..14) {
        val d = closes[i] - closes[i - 1]
        if (d > 0) gain += d else loss -= d
    }
    gain /= 14
    loss /= 14
    for (i in 15 until closes.size) {
        val d = closes[i] - closes[i - 1]
        gain = (gain * 13 + maxOf(d, 0.0)) / 14
        loss = (loss * 13 + maxOf(-d, 0.0)) / 14
    }
    if (loss == 0.0) return 100.0
    val rs = gain / loss
    return 100 - 100 / (1 + rs)
}

internal fun scanStats(app: AppData, stock: Stock): ScanStats? {
    val candles = app.tools.candles(stock.symbol)
    if (candles.size < 21) return null
    val closes = candles.map { it.close }
    val last = closes.last()
    val window = closes.takeLast(252)
    val hi = window.max()
    val lo = window.min()
    return ScanStats(
        close = last,
        ret5 = if (closes.size >= 6) (last - closes[closes.size - 6]) / closes[closes.size - 6] * 100 else 0.0,
        ret20 = (last - closes[closes.size - 21]) / closes[closes.size - 21] * 100,
        rsi14 = scanRsi14(closes),
        sma50 = scanSma(closes, 50),
        sma150 = scanSma(closes, 150),
        sma200 = scanSma(closes, 200),
        pos52w = if (hi > lo) (last - lo) / (hi - lo) else 0.0,
    )
}

internal data class ScanRow(val stock: Stock, val stats: ScanStats) {
    fun ranked(): RankedStock = RankedStock(
        stock.symbol, stock.name, stock.iconUrl, stock.ltp, stock.change, stock.changePercent, stock.sector,
        extras = listOf(
            "RSI" to plainNum(stats.rsi14, 1),
            "20D" to "${plainNum(stats.ret20)}%",
            "52W pos" to plainNum(stats.pos52w * 100, 0) + "%",
        ),
    )
}

@Composable
fun ScanPresetScreen(app: AppData, preset: String, back: () -> Unit, open: (Route) -> Unit) {
    val title = when (preset) {
        "buy-the-dip" -> "Buy the Dip"
        "momentum-confirmation" -> "Momentum Confirmation"
        "rsi-scanner" -> "RSI Scanner"
        "stage-2-leaders" -> "Stage 2 Leaders"
        "steady-compounders" -> "Steady Compounders"
        "strong-trends" -> "Strong Trends"
        "turnarounds-warnings" -> "Turnarounds & Warnings"
        else -> "Technical Screener"
    }
    val rows = remember(app.stocks, preset) {
        val all = app.stocks.mapNotNull { st -> scanStats(app, st)?.let { ScanRow(st, it) } }
        val filtered = when (preset) {
            "buy-the-dip" -> all.filter {
                it.stats.rsi14 in 0.0..40.0 && it.stats.rsi14 > 0 &&
                    (it.stats.sma200 == 0.0 || it.stats.close > it.stats.sma200 * 0.85)
            }.sortedBy { it.stats.rsi14 }
            "momentum-confirmation" -> all.filter {
                it.stats.sma50 > 0 && it.stats.close > it.stats.sma50 && it.stats.ret20 > 0
            }.sortedByDescending { it.stats.ret20 }
            "rsi-scanner" -> all.filter { it.stats.rsi14 > 0 && (it.stats.rsi14 <= 30 || it.stats.rsi14 >= 70) }
                .sortedBy { it.stats.rsi14 }
            "stage-2-leaders" -> all.filter {
                it.stats.sma150 > 0 && it.stats.sma200 > 0 &&
                    it.stats.close > it.stats.sma150 && it.stats.close > it.stats.sma200 && it.stats.pos52w >= 0.75
            }.sortedByDescending { it.stats.pos52w }
            "steady-compounders" -> all.filter { it.stock.oneYearYield >= 4 }
                .sortedByDescending { it.stock.oneYearYield }
            "strong-trends" -> all.filter {
                it.stats.sma50 > 0 && it.stats.sma200 > 0 &&
                    it.stats.close > it.stats.sma50 && it.stats.sma50 > it.stats.sma200 && it.stats.ret20 > 5
            }.sortedByDescending { it.stats.ret20 }
            "turnarounds-warnings" -> all.filter {
                it.stats.rsi14 > 0 && it.stats.rsi14 < 45 && it.stats.ret5 > 0
            }.sortedByDescending { it.stats.ret5 }
            else -> all
        }
        filtered.take(100)
    }
    val subtitle = when (preset) {
        "buy-the-dip" -> "Oversold (RSI < 40) but above major trend support · derived from bundled candles"
        "momentum-confirmation" -> "Above 50-day average with positive 20-day momentum · derived"
        "rsi-scanner" -> "RSI extremes (≤30 oversold, ≥70 overbought) · derived"
        "stage-2-leaders" -> "Above 150/200-day averages in the top quartile of the 52W range · derived"
        "steady-compounders" -> "1-year dividend yield ≥ 4% · derived"
        "strong-trends" -> "Price > 50DMA > 200DMA with 20-day return > 5% · derived"
        "turnarounds-warnings" -> "RSI < 45 with a positive 5-day turn · derived"
        else -> "Computed scan · derived from bundled candles"
    }
    val remote = app.tools.computedOverrides[preset]
    androidx.compose.runtime.LaunchedEffect(preset) {
        if (remote == null) NepseSync.fetchComputedTool(app, preset, "/api/v1/tools/$preset")
    }
    RankedListScreen(title, subtitle, remote ?: rows.map { it.ranked() }, back, open)
}

@Composable
fun RelativeStrengthScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = remember(app.stocks) {
        val withStats = app.stocks.mapNotNull { st -> scanStats(app, st)?.let { st to it } }
        if (withStats.isEmpty()) {
            emptyList()
        } else {
            val sortedRets = withStats.map { it.second.ret20 }.sorted()
            val median = sortedRets[sortedRets.size / 2]
            withStats.sortedByDescending { it.second.ret20 }.take(100).map { (st, stats) ->
                RankedStock(
                    st.symbol, st.name, st.iconUrl, st.ltp, st.change, st.changePercent, st.sector,
                    extras = listOf(
                        "20D return" to "${plainNum(stats.ret20)}%",
                        "RS vs market" to "${plainNum(stats.ret20 - median)}%",
                    ),
                )
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.computedOverrides["relative-strength"] == null) {
            NepseSync.fetchComputedTool(app, "relative-strength", "/api/v1/tools/relative-strength")
        }
    }
    RankedListScreen(
        "Relative Strength",
        "20-day return vs market median · derived from bundled candles",
        app.tools.computedOverrides["relative-strength"] ?: rows,
        back,
        open,
    )
}

@Composable
fun PlayerChoicesScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = remember(app.tools) {
        val sheets = app.tools.allFloorsheets()
        if (sheets.isEmpty()) {
            emptyList()
        } else {
            val brokerAmount = HashMap<String, Double>()
            sheets.forEach { (_, sheet) ->
                sheet.trades.forEach { t ->
                    brokerAmount[t.buyerBrokerId] = (brokerAmount[t.buyerBrokerId] ?: 0.0) + t.amount
                    brokerAmount[t.sellerBrokerId] = (brokerAmount[t.sellerBrokerId] ?: 0.0) + t.amount
                }
            }
            val players = brokerAmount.entries.sortedByDescending { it.value }.take(10).map { it.key }.toSet()
            val bySymbol = HashMap<String, Pair<Double, Double>>() // symbol -> (playerAmt, totalAmt)
            sheets.forEach { (symbol, sheet) ->
                var playerAmt = 0.0
                var totalAmt = 0.0
                sheet.trades.forEach { t ->
                    totalAmt += t.amount
                    if (t.buyerBrokerId in players || t.sellerBrokerId in players) playerAmt += t.amount
                }
                bySymbol[symbol] = playerAmt to totalAmt
            }
            bySymbol.entries
                .mapNotNull { (symbol, amounts) ->
                    val st = app.stock(symbol) ?: return@mapNotNull null
                    if (amounts.second <= 0) return@mapNotNull null
                    st to amounts
                }
                .sortedByDescending { (it.second.first / it.second.second) }
                .take(100)
                .map { (st, amounts) ->
                    RankedStock(
                        st.symbol, st.name, st.iconUrl, st.ltp, st.change, st.changePercent, st.sector,
                        extras = listOf(
                            "Player turnover" to Fmt.compactMoney(amounts.first),
                            "Player share" to "${plainNum(amounts.first / amounts.second * 100)}%",
                        ),
                    )
                }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.computedOverrides["player-choices"] == null) {
            NepseSync.fetchComputedTool(app, "player-choices", "/api/v1/tools/player-choices")
        }
    }
    RankedListScreen(
        "Player Choices",
        "Turnover concentration with the top-10 brokers · derived from bundled floorsheet",
        app.tools.computedOverrides["player-choices"] ?: rows,
        back,
        open,
    )
}

/** Absolute-value helper kept local to avoid import churn in this file. */
private fun absD(v: Double): Double = abs(v)
