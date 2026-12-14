package com.anepse.app

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Second wave of on-device engines (Kotlin ports of backend/engines2.go):
 * consolidating bases, fresh/trend/divergence signals, hot stocks, volume
 * shockers, unusual/bulk trades and index contribution — all computed from
 * LocalDb candles/stocks/trades.
 */
object Engines2 {

    private fun round2(v: Double): Double = Engines.round2(v)
    private fun lastOf(s: List<Double>): Double = Engines.lastOf(s)

    // ---------- consolidating ----------

    fun consolidating(app: AppData): List<ConsolidatingRow> {
        val rows = ArrayList<ConsolidatingRow>()
        for (st in app.stocks) {
            val cs = app.tools.candles(st.symbol).sortedBy { it.time }
            if (cs.size < 60) continue
            val closes = Engines.closesOf(cs)
            var bestLen = 0
            var bestPivot = 0.0
            var bestFloor = 0.0
            var bestDepth = 0.0
            for (w in listOf(150, 120, 90, 60, 40)) {
                if (cs.size < w) continue
                val window = cs.takeLast(w)
                var hi = window[0].high
                var lo = window[0].low
                for (c in window) {
                    hi = max(hi, c.high)
                    lo = min(lo, c.low)
                }
                if (lo <= 0) continue
                val depth = (hi - lo) / hi * 100
                if (depth <= 30) {
                    bestLen = w; bestPivot = hi; bestFloor = lo; bestDepth = depth
                    break
                }
            }
            if (bestLen == 0) continue
            val price = if (st.ltp > 0) st.ltp else closes.last()
            val dist = if (price > 0) (bestPivot - price) / price * 100 else 0.0
            var score = 100 - bestDepth * 1.0 - abs(dist) * 0.83
            if (score < 0) score = 0.0
            if (score > 100) score = 100.0
            val windowCloses = closes.takeLast(bestLen)
            val slope = linSlope(windowCloses)
            val avgPrice = windowCloses.average()
            val slopePct = if (avgPrice > 0) slope / avgPrice * 100 else 0.0
            val type = when {
                slopePct < -0.05 -> "falling_wedge"
                slopePct > 0.05 -> "rising_wedge"
                else -> "vcp"
            }
            val readiness = if (dist >= 0 && dist < 3) "coiling" else "forming"
            val stage = when {
                bestLen >= 120 -> 4
                bestLen >= 90 -> 3
                bestLen >= 60 -> 2
                else -> 1
            }
            val trendBias = if (closes.size >= 50) {
                val s20 = lastOf(Engines.smaSeries(closes, 20))
                val s50 = lastOf(Engines.smaSeries(closes, 50))
                when {
                    s20 > s50 && price > s50 -> "bullish"
                    s20 < s50 && price < s50 -> "bearish"
                    else -> "neutral"
                }
            } else "neutral"
            var volTrend = "unknown"
            if (cs.size >= 30) {
                fun avgVol(list: List<Candle>): Double = list.sumOf { it.volume.toDouble() } / list.size
                val ratio = if (avgVol(cs.subList(cs.size - 30, cs.size - 10)) > 0) {
                    avgVol(cs.takeLast(10)) / avgVol(cs.subList(cs.size - 30, cs.size - 10))
                } else 0.0
                volTrend = when {
                    ratio in 0.0..0.8 -> "drying_up"
                    ratio > 1.2 -> "expanding"
                    else -> "stable"
                }
                if (avgVol(cs.subList(cs.size - 30, cs.size - 10)) == 0.0) volTrend = "unknown"
            }
            rows.add(
                ConsolidatingRow(
                    symbol = st.symbol, name = st.name, iconUrl = st.iconUrl, sector = st.sector,
                    ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                    score = round2(score), type = type, readiness = readiness,
                    baseDepthPct = round2(bestDepth), baseLengthBars = bestLen,
                    pivotPoint = round2(bestPivot), pivotFloor = round2(bestFloor),
                    distFromPivotPct = round2(dist), trendBias = trendBias,
                    volumeTrend = volTrend, stage = stage,
                ),
            )
        }
        return rows.sortedByDescending { it.score }.take(150)
    }

    private fun linSlope(values: List<Double>): Double {
        val n = values.size.toDouble()
        if (values.size < 2) return 0.0
        val mx = (n - 1) / 2
        val my = values.average()
        var num = 0.0
        var den = 0.0
        values.forEachIndexed { i, v ->
            val dx = i - mx
            num += dx * (v - my)
            den += dx * dx
        }
        return if (den == 0.0) 0.0 else num / den
    }

    // ---------- fresh signals ----------

    private data class FreshDef(val key: String, val name: String, val type: String)

    private val freshDefs = listOf(
        FreshDef("macd_buy", "MACD Buy", "bullish"),
        FreshDef("macd_sell", "MACD Sell", "bearish"),
        FreshDef("zlmacd_buy", "Zero Lag MACD Buy", "bullish"),
        FreshDef("zlmacd_sell", "Zero Lag MACD Sell", "bearish"),
        FreshDef("rsi_above_70", "RSI Above 70", "bearish"),
        FreshDef("rsi_below_30", "RSI Below 30", "bullish"),
        FreshDef("close_above_upper_bb", "Close Above Upper BB", "bearish"),
        FreshDef("close_below_lower_bb", "Close Below Lower BB", "bullish"),
        FreshDef("super_trend_buy", "Super Trend Buy", "bullish"),
        FreshDef("super_trend_sell", "Super Trend Sell", "bearish"),
        FreshDef("bb_squeeze", "Bollinger Band Squeeze", "neutral"),
        FreshDef("sma_5_20_golden_cross", "SMA 5 20 Golden Cross", "bullish"),
        FreshDef("sma_5_20_death_cross", "SMA 5 20 Death Cross", "bearish"),
        FreshDef("sma_20_bullish", "SMA 20 Bullish", "bullish"),
        FreshDef("sma_20_bearish", "SMA 20 Bearish", "bearish"),
        FreshDef("sma_50_bullish", "SMA 50 Bullish", "bullish"),
        FreshDef("sma_50_bearish", "SMA 50 Bearish", "bearish"),
    )

    fun freshSignals(app: AppData): List<FreshSignalGroup> {
        val byKey = HashMap<String, MutableList<RankedStock>>()
        fun rankedOf(st: Stock) = RankedStock(
            st.symbol, st.name, st.iconUrl, st.ltp, st.change, st.changePercent, st.sector,
        )
        for (st in app.stocks) {
            val cs = app.tools.candles(st.symbol).sortedBy { it.time }
            if (cs.size < 60) continue
            val closes = Engines.closesOf(cs)
            val price = closes.last()
            fun add(key: String) {
                byKey.getOrPut(key) { ArrayList() }.add(rankedOf(st))
            }
            val ema12 = Engines.emaSeries(closes, 12)
            val ema26 = Engines.emaSeries(closes, 26)
            val macdLine = closes.indices.map { ema12[it] - ema26[it] }
            val signalLine = Engines.emaSeries(macdLine, 9)
            when (Engines.crossState(macdLine, signalLine, 1)) {
                "bullish" -> add("macd_buy")
                "bearish" -> add("macd_sell")
            }
            val zlBase = Engines.emaSeries(macdLine, 9)
            val zl = closes.indices.map { 2 * macdLine[it] - zlBase[it] }
            val zlSignal = Engines.emaSeries(zl, 9)
            when (Engines.crossState(zl, zlSignal, 1)) {
                "bullish" -> add("zlmacd_buy")
                "bearish" -> add("zlmacd_sell")
            }
            val rsi = lastOf(Engines.rsiSeries(closes, 14))
            if (rsi > 70) add("rsi_above_70")
            if (rsi < 30) add("rsi_below_30")
            if (closes.size >= 125) {
                val sma20 = lastOf(Engines.smaSeries(closes, 20))
                var variance = 0.0
                for (c in closes.takeLast(20)) variance += (c - sma20) * (c - sma20)
                val sd = sqrt(variance / 20)
                if (price > sma20 + 2 * sd) add("close_above_upper_bb")
                if (price < sma20 - 2 * sd) add("close_below_lower_bb")
                val smaAll = Engines.smaSeries(closes, 20)
                val bandwidths = ArrayList<Double>()
                for (i in 119 until closes.size) {
                    var v = 0.0
                    for (c in closes.subList(i - 19, i + 1)) v += (c - smaAll[i]) * (c - smaAll[i])
                    val s = sqrt(v / 20)
                    if (smaAll[i] > 0) bandwidths.add(4 * s / smaAll[i] * 100)
                }
                if (bandwidths.size >= 60) {
                    val sortedBw = bandwidths.sorted()
                    val q20 = sortedBw[(sortedBw.size * 0.2).toInt()]
                    if (bandwidths.last() <= q20) add("bb_squeeze")
                }
            }
            if (cs.size >= 30) {
                val prevDir = Engines.supertrendDir(cs.dropLast(1), 10, 3.0)
                val curDir = Engines.supertrendDir(cs, 10, 3.0)
                if (prevDir == "down" && curDir == "up") add("super_trend_buy")
                else if (prevDir == "up" && curDir == "down") add("super_trend_sell")
            }
            val sma5 = Engines.smaSeries(closes, 5)
            val sma20s = Engines.smaSeries(closes, 20)
            when (Engines.crossState(sma5, sma20s, 1)) {
                "bullish" -> add("sma_5_20_golden_cross")
                "bearish" -> add("sma_5_20_death_cross")
            }
            fun crossUp(series: List<Double>): Boolean {
                val i = closes.size - 1
                return i >= 1 && closes[i - 1] <= series[i - 1] && closes[i] > series[i]
            }
            fun crossDown(series: List<Double>): Boolean {
                val i = closes.size - 1
                return i >= 1 && closes[i - 1] >= series[i - 1] && closes[i] < series[i]
            }
            if (crossUp(sma20s)) add("sma_20_bullish")
            if (crossDown(sma20s)) add("sma_20_bearish")
            if (closes.size >= 50) {
                val sma50s = Engines.smaSeries(closes, 50)
                if (crossUp(sma50s)) add("sma_50_bullish")
                if (crossDown(sma50s)) add("sma_50_bearish")
            }
        }
        return freshDefs.map { def ->
            FreshSignalGroup(def.key, def.name, byKey[def.key] ?: emptyList())
        }
    }

    // ---------- trend signals ----------

    fun trendSignals(app: AppData): List<TrendSignalRow> {
        val rows = ArrayList<TrendSignalRow>()
        for (st in app.stocks) {
            val cs = app.tools.candles(st.symbol).sortedBy { it.time }
            if (cs.size < 60) continue
            val closes = Engines.closesOf(cs)
            val price = closes.last()
            val sma5 = lastOf(Engines.smaSeries(closes, 5))
            val sma20 = lastOf(Engines.smaSeries(closes, 20))
            val sma50 = lastOf(Engines.smaSeries(closes, 50))
            val ema9 = lastOf(Engines.emaSeries(closes, 9))
            val ema21 = lastOf(Engines.emaSeries(closes, 21))
            val ema55 = lastOf(Engines.emaSeries(closes, 55))
            val (_, plusDI, minusDI) = Engines.adxSeries(cs, 14)
            val pos = ArrayList<String>()
            val neg = ArrayList<String>()
            if (sma50 > ema9) pos.add("SMA50 is above EMA9") else neg.add("SMA50 is below EMA9")
            if (lastOf(plusDI) > lastOf(minusDI)) pos.add("Di+ is above Di-") else neg.add("Di+ is below Di-")
            if (price > sma5) pos.add("Close is above SMA5") else neg.add("Close is below SMA5")
            if (sma20 > sma50) pos.add("SMA20 is above SMA50") else neg.add("SMA20 is below SMA50")
            if (price > sma50) pos.add("close is above SMA50") else neg.add("Close is below SMA50")
            if (ema21 > ema55) pos.add("EMA21 is above EMA55") else neg.add("EMA21 is below EMA55")
            if (price > ema55) pos.add("Close is above EMA55") else neg.add("Close is below EMA55")
            if (ema9 > ema21) pos.add("EMA9 is above EMA21") else neg.add("EMA9 is below EMA21")
            if (price > ema9) pos.add("Close is above EMA9") else neg.add("Close is below EMA9")
            if (price > ema21) pos.add("Close is above EMA21") else neg.add("Close is below EMA21")
            if (sma5 > sma20) pos.add("SMA5 is above SMA20") else neg.add("SMA5 is below SMA20")
            if (price > sma20) pos.add("Close is above SMA20") else neg.add("Close is below SMA20")
            rows.add(
                TrendSignalRow(
                    symbol = st.symbol, name = st.name, iconUrl = st.iconUrl,
                    ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                    positive = pos, negative = neg,
                ),
            )
        }
        return rows
    }

    // ---------- RSI divergence ----------

    fun divergence(app: AppData): List<DivergenceRow> {
        val rows = ArrayList<DivergenceRow>()
        for (st in app.stocks) {
            val cs = app.tools.candles(st.symbol).sortedBy { it.time }
            if (cs.size < 60) continue
            val closes = Engines.closesOf(cs)
            val rsi = Engines.rsiSeries(closes, 14)
            val (highIdx, lowIdx) = swingPoints(cs, 5)
            val lastIdx = cs.size - 1
            var added = false
            if (highIdx.size >= 2) {
                val h1 = highIdx[highIdx.size - 2]
                val h2 = highIdx[highIdx.size - 1]
                if (h2 > h1 && h1 >= maxOf(0, lastIdx - 60) && lastIdx - h2 <= 33 &&
                    cs[h2].high > cs[h1].high && rsi[h2] < rsi[h1] - 2
                ) {
                    rows.add(
                        DivergenceRow(
                            symbol = st.symbol, name = st.name, iconUrl = st.iconUrl,
                            ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                            sector = st.sector, type = "bearish",
                            signalDate = Engines.dateOf(cs[h2].time), barsAgo = lastIdx - h2,
                            priceChangePct = round2((cs[h2].high - cs[h1].high) / cs[h1].high * 100),
                            rsiNow = round2(rsi[h2]), rsiAtSignal = round2(rsi[h1]),
                            rsiDelta = round2(rsi[h2] - rsi[h1]),
                        ),
                    )
                    added = true
                }
            }
            if (!added && lowIdx.size >= 2) {
                val l1 = lowIdx[lowIdx.size - 2]
                val l2 = lowIdx[lowIdx.size - 1]
                if (l2 > l1 && l1 >= maxOf(0, lastIdx - 60) && lastIdx - l2 <= 33 &&
                    cs[l2].low < cs[l1].low && rsi[l2] > rsi[l1] + 2
                ) {
                    rows.add(
                        DivergenceRow(
                            symbol = st.symbol, name = st.name, iconUrl = st.iconUrl,
                            ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                            sector = st.sector, type = "bullish",
                            signalDate = Engines.dateOf(cs[l2].time), barsAgo = lastIdx - l2,
                            priceChangePct = round2((cs[l2].low - cs[l1].low) / cs[l1].low * 100),
                            rsiNow = round2(rsi[l2]), rsiAtSignal = round2(rsi[l1]),
                            rsiDelta = round2(rsi[l2] - rsi[l1]),
                        ),
                    )
                }
            }
        }
        return rows.sortedBy { it.barsAgo }
    }

    private fun swingPoints(cs: List<Candle>, window: Int): Pair<List<Int>, List<Int>> {
        val highs = ArrayList<Int>()
        val lows = ArrayList<Int>()
        for (i in window until cs.size - window) {
            var isHigh = true
            var isLow = true
            for (j in i - window..i + window) {
                if (cs[j].high > cs[i].high) isHigh = false
                if (cs[j].low < cs[i].low) isLow = false
            }
            if (isHigh) highs.add(i)
            if (isLow) lows.add(i)
        }
        return highs to lows
    }

    // ---------- hot stocks ----------

    fun hot(app: AppData): List<HotStock> {
        val totalVol = app.stocks.sumOf { it.volume.toDouble() }
        if (totalVol <= 0) return emptyList()
        return app.stocks.sortedByDescending { it.volume }.take(20).map { st ->
            val vp = round2(st.volume.toDouble() / totalVol * 100)
            HotStock(
                RankedStock(
                    st.symbol, st.name, st.iconUrl, st.ltp, st.change, st.changePercent, st.sector,
                    extras = listOf("Volume share" to plainNum(vp) + "%"),
                ),
                vp,
            )
        }
    }

    // ---------- volume shockers ----------

    fun volumeShockers(app: AppData): List<VolumeShockerRow> {
        val rows = ArrayList<VolumeShockerRow>()
        for (st in app.stocks) {
            val cs = app.tools.candles(st.symbol).sortedBy { it.time }
            if (cs.size < 25) continue
            val last = cs.last()
            val prior = cs.subList(cs.size - 21, cs.size - 1)
            val avg = prior.sumOf { it.volume.toDouble() } / prior.size
            if (avg <= 0) continue
            val diff = (last.volume.toDouble() / avg - 1) * 100
            if (diff < 100) continue
            val signal = when {
                diff >= 300 -> "Climax"
                st.change > 0 -> "Accumulation"
                else -> "Distribution"
            }
            var cons = 0
            for (i in cs.size - 2 downTo maxOf(0, cs.size - 21)) {
                if (cs[i].volume.toDouble() >= 1.5 * avg) cons++ else break
            }
            rows.add(
                VolumeShockerRow(
                    symbol = st.symbol, name = st.name, iconUrl = st.iconUrl, sector = st.sector,
                    ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                    volume = last.volume, averageVolume = avg.toLong(),
                    volDiffPercent = round2(diff), signal = signal, consecutiveDays = cons,
                ),
            )
        }
        return rows.sortedByDescending { it.volDiffPercent }.take(100)
    }

    // ---------- unusual / bulk trades (from LocalDb trades) ----------

    fun unusualTrades(app: AppData): List<UnusualTradeRow> {
        val db = LocalDb.get()
        val date = db.latestTradeDate()
        if (date.isBlank()) return emptyList()
        val trades = db.tradesForDate(date)
        if (trades.isEmpty()) return emptyList()
        val bySymbol = app.stocks.associateBy { it.symbol }
        val rows = ArrayList<UnusualTradeRow>()
        val prevRate = HashMap<String, Double>()
        for (t in trades) {
            var from = prevRate[t.symbol]
            if (from == null) {
                val st = bySymbol[t.symbol]
                if (st != null && st.previousClose > 0) from = st.previousClose
            }
            if (from != null && from > 0) {
                val jump = abs(t.rate - from) / from * 100
                if (jump >= 3) {
                    val st = bySymbol[t.symbol]
                    rows.add(
                        UnusualTradeRow(
                            symbol = t.symbol, iconUrl = st?.iconUrl,
                            ltp = st?.ltp ?: 0.0, change = st?.change ?: 0.0,
                            changePercent = st?.changePercent ?: 0.0,
                            buyerBrokerId = t.buyerId.toString(), buyerBrokerName = t.buyerName,
                            sellerBrokerId = t.sellerId.toString(), sellerBrokerName = t.sellerName,
                            priceFrom = from, priceTo = t.rate, volume = t.qty,
                            turnover = t.amount, time = t.time,
                        ),
                    )
                }
            }
            prevRate[t.symbol] = t.rate
        }
        return rows.sortedByDescending { it.turnover }.take(200)
    }

    fun bulkTrades(app: AppData): List<BulkTradeRow> {
        val db = LocalDb.get()
        val date = db.latestTradeDate()
        if (date.isBlank()) return emptyList()
        val bySymbol = app.stocks.associateBy { it.symbol }
        return db.tradesForDate(date)
            .filter { it.qty >= 3000 }
            .sortedByDescending { it.amount }
            .take(200)
            .map { t ->
                val st = bySymbol[t.symbol]
                BulkTradeRow(
                    symbol = t.symbol, name = st?.name ?: t.symbol, iconUrl = st?.iconUrl,
                    quantity = t.qty, rate = t.rate, amount = t.amount,
                    buyerBrokerId = t.buyerId.toString(), buyerBrokerName = t.buyerName,
                    sellerBrokerId = t.sellerId.toString(), sellerBrokerName = t.sellerName,
                    time = t.time,
                )
            }
    }

    // ---------- index contribution ----------

    fun contribution(app: AppData): ContributionData? {
        val (mains, subs) = LocalDb.get().indices()
        val nepse = mains.firstOrNull { it.symbol == "NEPSE" } ?: return null
        if (nepse.value <= 0 || nepse.change == 0.0) return null
        fun floatOf(st: Stock): Double =
            if (st.listedShares > 0) st.marketCap * st.publicShares.toDouble() / st.listedShares else 0.0
        val totalFloat = app.stocks.sumOf { floatOf(it) }
        if (totalFloat <= 0) return null
        fun rankedOf(o: JSONObject, sectorName: String): RankedStock {
            val extras = ArrayList<Pair<String, String>>()
            o.keys().forEach { k ->
                if (k in setOf("symbol", "name", "iconUrl", "ltp", "close", "change", "changePercent", "sector")) return@forEach
                extras.add(k.replace(Regex("([a-z])([A-Z])"), "$1 $2").replaceFirstChar { it.uppercase() } to o.opt(k).toString())
            }
            return RankedStock(
                symbol = o.optString("symbol"), name = o.optString("name").ifBlank { sectorName },
                iconUrl = o.optString("iconUrl").takeIf { it.isNotBlank() },
                ltp = if (o.has("ltp")) o.optDouble("ltp") else o.optDouble("close"),
                change = o.optDouble("change"), changePercent = o.optDouble("changePercent"),
                sector = o.optString("sector"),
                extras = extras,
            )
        }
        val sectorContrib = HashMap<String, Double>()
        val sectorTurnover = HashMap<String, Double>()
        data class StockC(val row: RankedStock, val contrib: Double)
        val pos = ArrayList<StockC>()
        val neg = ArrayList<StockC>()
        for (st in app.stocks) {
            sectorTurnover[st.sector] = (sectorTurnover[st.sector] ?: 0.0) + st.turnover
            val f = floatOf(st)
            if (f <= 0 || st.changePercent == 0.0) continue
            val contrib = st.changePercent * (f / totalFloat) * nepse.value / 100
            val pct = contrib / abs(nepse.change) * 100
            val obj = JSONObject()
                .put("symbol", st.symbol).put("name", st.name).put("iconUrl", st.iconUrl ?: "")
                .put("close", st.ltp).put("change", st.change).put("changePercent", st.changePercent)
                .put("contribution", round4(contrib)).put("contributionPercent", round2(pct))
                .put("turnover", st.turnover)
            val row = rankedOf(obj, "")
            sectorContrib[st.sector] = (sectorContrib[st.sector] ?: 0.0) + contrib
            if (contrib > 0) pos.add(StockC(row, contrib)) else if (contrib < 0) neg.add(StockC(row, contrib))
        }
        pos.sortByDescending { it.contrib }
        neg.sortBy { it.contrib }
        val sectorIndexByLabel = subs.filter { !it.sector.isNullOrBlank() }.associateBy { it.sector!! }
        val posSectors = ArrayList<RankedStock>()
        val negSectors = ArrayList<RankedStock>()
        for ((sector, contrib) in sectorContrib) {
            val idx = sectorIndexByLabel[sector]
            val obj = JSONObject()
                .put("name", idx?.name ?: sector)
                .put("contribution", round4(contrib))
                .put("contributionPercent", round2(contrib / abs(nepse.change) * 100))
                .put("change", idx?.change ?: 0.0)
                .put("changePercent", idx?.changePercent ?: 0.0)
                .put("turnover", sectorTurnover[sector] ?: 0.0)
            val row = rankedOf(obj, idx?.name ?: sector)
            if (contrib > 0) posSectors.add(row) else if (contrib < 0) negSectors.add(row)
        }
        val statusDate = LocalDb.get().metaGet("market_status")?.let { raw ->
            runCatching { JSONObject(raw).optString("time").take(10) }.getOrDefault("")
        } ?: ""
        return ContributionData(
            date = statusDate, symbol = "NEPSE", name = "NEPSE Index",
            currentValue = nepse.value, change = nepse.change, changePercent = nepse.changePercent,
            positiveSectors = posSectors.sortedByDescending { it.extras.firstOrNull { e -> e.first == "Contribution" }?.second?.toDoubleOrNull() ?: 0.0 },
            negativeSectors = negSectors.sortedBy { it.extras.firstOrNull { e -> e.first == "Contribution" }?.second?.toDoubleOrNull() ?: 0.0 },
            positiveStocks = pos.take(30).map { it.row },
            negativeStocks = neg.take(30).map { it.row },
        )
    }

    private fun round4(v: Double): Double = kotlin.math.round(v * 10000) / 10000.0
}
