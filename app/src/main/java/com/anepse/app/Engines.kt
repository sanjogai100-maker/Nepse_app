package com.anepse.app

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * On-device calculation engines (Kotlin ports of the Go backend engines in
 * backend/indicators.go, patterns.go, signals.go). All inputs come from
 * LocalDb-backed candles/stocks/trades via ToolData accessors, so results
 * improve automatically as live sync extends the stored history.
 */
object Engines {

    val nepalZone: ZoneId = ZoneId.of("Asia/Kathmandu")
    private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    fun dateOf(tsSeconds: Long): String =
        runCatching { Instant.ofEpochSecond(tsSeconds).atZone(nepalZone).format(dateFmt) }.getOrDefault("")

    fun round2(v: Double): Double = kotlin.math.round(v * 100) / 100.0

    // ---------- series helpers ----------

    fun closesOf(cs: List<Candle>): List<Double> = cs.map { it.close }

    fun smaSeries(values: List<Double>, n: Int): List<Double> {
        val out = MutableList(values.size) { 0.0 }
        var sum = 0.0
        for (i in values.indices) {
            sum += values[i]
            if (i >= n) sum -= values[i - n]
            if (i >= n - 1) out[i] = sum / n
        }
        return out
    }

    fun emaSeries(values: List<Double>, n: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val out = MutableList(values.size) { 0.0 }
        val k = 2.0 / (n + 1)
        val seed = smaSeries(values, n)
        for (i in values.indices) {
            out[i] = when {
                i < n - 1 -> values[i]
                i == n - 1 -> seed[i]
                else -> values[i] * k + out[i - 1] * (1 - k)
            }
        }
        return out
    }

    fun wmaSeries(values: List<Double>, n: Int): List<Double> {
        val out = MutableList(values.size) { 0.0 }
        val denom = n * (n + 1) / 2.0
        for (i in values.indices) {
            if (i < n - 1) {
                out[i] = values[i]
                continue
            }
            var sum = 0.0
            for (j in 0 until n) sum += values[i - n + 1 + j] * (j + 1)
            out[i] = sum / denom
        }
        return out
    }

    fun hmaSeries(values: List<Double>, n: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val half = max(1, n / 2)
        val slow = wmaSeries(values, n)
        val fast = wmaSeries(values, half)
        val diff = values.indices.map { 2 * fast[it] - slow[it] }
        val root = max(1, sqrt(n.toDouble()).toInt())
        return wmaSeries(diff, root)
    }

    fun lastOf(series: List<Double>): Double = series.lastOrNull() ?: 0.0

    fun wilderSmooth(values: List<Double>, n: Int): List<Double> {
        val out = MutableList(values.size) { 0.0 }
        if (values.size < n + 1) {
            for (i in values.indices) out[i] = values[i]
            return out
        }
        var sum = 0.0
        for (i in 1..n) sum += values[i]
        out[n] = sum / n
        for (i in n + 1 until values.size) {
            out[i] = (out[i - 1] * (n - 1) + values[i]) / n
        }
        for (i in 0 until n) out[i] = out[n]
        return out
    }

    fun rsiSeries(closes: List<Double>, period: Int = 14): List<Double> {
        val out = MutableList(closes.size) { 0.0 }
        if (closes.size < period + 1) return out
        val gains = MutableList(closes.size) { 0.0 }
        val losses = MutableList(closes.size) { 0.0 }
        for (i in 1 until closes.size) {
            val d = closes[i] - closes[i - 1]
            if (d > 0) gains[i] = d else losses[i] = -d
        }
        val avgGain = wilderSmooth(gains, period)
        val avgLoss = wilderSmooth(losses, period)
        for (i in closes.indices) {
            out[i] = if (avgLoss[i] == 0.0) 100.0 else {
                val rs = avgGain[i] / avgLoss[i]
                100 - 100 / (1 + rs)
            }
        }
        return out
    }

    fun trueRanges(cs: List<Candle>): List<Double> = cs.mapIndexed { i, c ->
        if (i == 0) c.high - c.low else {
            val prev = cs[i - 1].close
            max(c.high - c.low, max(abs(c.high - prev), abs(c.low - prev)))
        }
    }

    fun atrSeries(cs: List<Candle>, period: Int): List<Double> = wilderSmooth(trueRanges(cs), period)

    fun adxSeries(cs: List<Candle>, period: Int = 14): Triple<List<Double>, List<Double>, List<Double>> {
        val n = cs.size
        val plusDI = MutableList(n) { 0.0 }
        val minusDI = MutableList(n) { 0.0 }
        if (n < period + 2) return Triple(List(n) { 0.0 }, plusDI, minusDI)
        val plusDM = MutableList(n) { 0.0 }
        val minusDM = MutableList(n) { 0.0 }
        for (i in 1 until n) {
            val up = cs[i].high - cs[i - 1].high
            val down = cs[i - 1].low - cs[i].low
            if (up > down && up > 0) plusDM[i] = up
            if (down > up && down > 0) minusDM[i] = down
        }
        val atr = atrSeries(cs, period)
        val sPlus = wilderSmooth(plusDM, period)
        val sMinus = wilderSmooth(minusDM, period)
        val dx = MutableList(n) { 0.0 }
        for (i in 0 until n) {
            if (atr[i] > 0) {
                plusDI[i] = 100 * sPlus[i] / atr[i]
                minusDI[i] = 100 * sMinus[i] / atr[i]
            }
            val sum = plusDI[i] + minusDI[i]
            if (sum > 0) dx[i] = 100 * abs(plusDI[i] - minusDI[i]) / sum
        }
        return Triple(wilderSmooth(dx, period), plusDI, minusDI)
    }

    fun cciLast(cs: List<Candle>, period: Int = 20): Double {
        if (cs.size < period) return 0.0
        val window = cs.takeLast(period)
        val tps = window.map { (it.high + it.low + it.close) / 3 }
        val mean = tps.average()
        val md = tps.sumOf { abs(it - mean) } / period
        if (md == 0.0) return 0.0
        return (tps.last() - mean) / (0.015 * md)
    }

    fun stochRSILast(closes: List<Double>, rsiPeriod: Int = 14, kPeriod: Int = 14): Double {
        val rsi = rsiSeries(closes, rsiPeriod)
        if (rsi.size < kPeriod + 1) return 50.0
        fun stochAt(end: Int): Double {
            val w = rsi.subList(max(0, end - kPeriod + 1), end + 1)
            val lo = w.min()
            val hi = w.max()
            return if (hi > lo) (w.last() - lo) / (hi - lo) * 100 else 50.0
        }
        val ks = (0..2).map { stochAt(rsi.size - 1 - it) }
        return ks.average()
    }

    fun williamsLast(cs: List<Candle>, period: Int = 14): Double {
        if (cs.size < period) return -50.0
        val window = cs.takeLast(period)
        val hi = window.maxOf { it.high }
        val lo = window.minOf { it.low }
        if (hi == lo) return -50.0
        return -100 * (hi - window.last().close) / (hi - lo)
    }

    fun ultimateOscillator(cs: List<Candle>): Double {
        if (cs.size < 29) return 50.0
        fun avg(period: Int): Double {
            var bp = 0.0
            var tr = 0.0
            for (i in cs.size - period until cs.size) {
                val low = min(cs[i].low, cs[i - 1].close)
                bp += cs[i].close - low
                tr += max(cs[i].high, cs[i - 1].close) - low
            }
            return if (tr == 0.0) 0.5 else bp / tr
        }
        return 100 * (4 * avg(7) + 2 * avg(14) + avg(28)) / 7
    }

    fun awesomeOscillator(cs: List<Candle>): Double {
        if (cs.size < 35) return 0.0
        val medians = cs.map { (it.high + it.low) / 2 }
        return lastOf(smaSeries(medians, 5)) - lastOf(smaSeries(medians, 34))
    }

    fun supertrendDir(cs: List<Candle>, period: Int, mult: Double): String {
        if (cs.size < period + 2) return "none"
        val atr = atrSeries(cs, period)
        val hl2 = cs.map { (it.high + it.low) / 2 }
        val upper = MutableList(cs.size) { 0.0 }
        val lower = MutableList(cs.size) { 0.0 }
        val trend = MutableList(cs.size) { 1 }
        for (i in cs.indices) {
            val basicUpper = hl2[i] + mult * atr[i]
            val basicLower = hl2[i] - mult * atr[i]
            if (i == 0) {
                upper[i] = basicUpper; lower[i] = basicLower; trend[i] = 1
                continue
            }
            trend[i] = when {
                cs[i].close > upper[i - 1] -> 1
                cs[i].close < lower[i - 1] -> -1
                else -> trend[i - 1]
            }
            if (trend[i] == 1) {
                lower[i] = max(basicLower, lower[i - 1]); upper[i] = basicUpper
            } else {
                upper[i] = min(basicUpper, upper[i - 1]); lower[i] = basicLower
            }
        }
        return if (trend.last() > 0) "up" else "down"
    }

    fun crossState(a: List<Double>, b: List<Double>, lookback: Int): String {
        val n = min(a.size, b.size)
        if (n < 2) return "none"
        for (back in 0 until lookback) {
            val i = n - 1 - back
            if (i < 1) break
            val prevDiff = a[i - 1] - b[i - 1]
            val curDiff = a[i] - b[i]
            if (prevDiff <= 0 && curDiff > 0) return "bullish"
            if (prevDiff >= 0 && curDiff < 0) return "bearish"
        }
        return "none"
    }

    fun pctRet(closes: List<Double>, bars: Int): Double {
        if (closes.size <= bars) return 0.0
        val from = closes[closes.size - 1 - bars]
        if (from == 0.0) return 0.0
        return (closes.last() - from) / from * 100
    }

    // ---------- technical rating ----------

    fun avgAction(price: Double, value: Double): String {
        if (value == 0.0) return "NEUTRAL"
        val pct = (price - value) / value * 100
        return when {
            pct >= 5 -> "STRONG BUY"
            pct >= 0.7 -> "BUY"
            pct <= -5 -> "STRONG SELL"
            pct <= -0.7 -> "SELL"
            else -> "NEUTRAL"
        }
    }

    private fun bucket(action: String): String = when (action) {
        "STRONG BUY", "BUY" -> "buy"
        "STRONG SELL", "SELL" -> "sell"
        else -> "neutral"
    }

    private fun summarize(rows: List<Triple<String, String, Double>>): Map<String, Int> {
        var buy = 0; var sell = 0; var neutral = 0
        rows.forEach { r ->
            when (bucket(r.second)) {
                "buy" -> buy++
                "sell" -> sell++
                else -> neutral++
            }
        }
        return mapOf("buy" to buy, "neutral" to neutral, "sell" to sell, "total" to rows.size)
    }

    fun technicalRating(app: AppData, symbol: String): TechnicalInfo? {
        val cs = app.tools.candles(symbol).sortedBy { it.time }
        if (cs.size < 30) return null
        val closes = closesOf(cs)
        val price = closes.last()
        val stock = app.stock(symbol)
        val averages = ArrayList<Triple<String, String, Double>>()
        fun addAvg(name: String, series: List<Double>) {
            val v = lastOf(series)
            if (v > 0) averages.add(Triple(name, avgAction(price, v), round2(v)))
        }
        addAvg("SMA 10", smaSeries(closes, 10))
        addAvg("SMA 20", smaSeries(closes, 20))
        addAvg("SMA 30", smaSeries(closes, 30))
        addAvg("SMA 50", smaSeries(closes, 50))
        if (closes.size >= 100) addAvg("SMA 100", smaSeries(closes, 100))
        if (closes.size >= 200) addAvg("SMA 200", smaSeries(closes, 200))
        addAvg("EMA 20", emaSeries(closes, 20))
        addAvg("EMA 30", emaSeries(closes, 30))
        addAvg("EMA 50", emaSeries(closes, 50))
        if (closes.size >= 100) addAvg("EMA 100", emaSeries(closes, 100))
        if (closes.size >= 200) addAvg("EMA 200", emaSeries(closes, 200))
        addAvg("WMA 20", wmaSeries(closes, 20))
        addAvg("HMA 9", hmaSeries(closes, 9))

        val oscillators = ArrayList<Triple<String, String, Double>>()
        val (adx, plusDI, minusDI) = adxSeries(cs, 14)
        val adxVal = lastOf(adx)
        val adxAction = when {
            adxVal >= 25 -> if (lastOf(plusDI) >= lastOf(minusDI)) "STRONG BUY" else "STRONG SELL"
            adxVal >= 20 -> if (lastOf(plusDI) >= lastOf(minusDI)) "BUY" else "SELL"
            else -> "NEUTRAL"
        }
        oscillators.add(Triple("ADX (14)", adxAction, round2(adxVal)))
        val cci = cciLast(cs, 20)
        oscillators.add(Triple("CCI (20)", if (cci > 100) "BUY" else if (cci < -100) "SELL" else "NEUTRAL", round2(cci)))
        val ema12 = emaSeries(closes, 12)
        val ema26 = emaSeries(closes, 26)
        val macdLine = closes.indices.map { ema12[it] - ema26[it] }
        val signal = emaSeries(macdLine, 9)
        val macdVal = lastOf(macdLine)
        val hist = macdVal - lastOf(signal)
        val macdAction = when {
            hist > 0 && price > 0 && hist / price * 100 > 0.5 -> "STRONG BUY"
            hist > 0 -> "BUY"
            hist < 0 && price > 0 && -hist / price * 100 > 0.5 -> "STRONG SELL"
            hist < 0 -> "SELL"
            else -> "NEUTRAL"
        }
        oscillators.add(Triple("MACD (12,26,9)", macdAction, round2(macdVal)))
        val rsi = lastOf(rsiSeries(closes, 14))
        val rsiAction = when {
            rsi < 30 -> "STRONG BUY"
            rsi < 45 -> "BUY"
            rsi > 70 -> "STRONG SELL"
            rsi > 55 -> "SELL"
            else -> "NEUTRAL"
        }
        oscillators.add(Triple("RSI (14)", rsiAction, round2(rsi)))
        val srsi = stochRSILast(closes)
        val srsiAction = when {
            srsi < 20 -> "STRONG BUY"
            srsi < 40 -> "BUY"
            srsi > 80 -> "STRONG SELL"
            srsi > 60 -> "SELL"
            else -> "NEUTRAL"
        }
        oscillators.add(Triple("STOCH RSI (14,3,3)", srsiAction, round2(srsi)))
        val uo = ultimateOscillator(cs)
        oscillators.add(Triple("ULT OSC (7, 14, 28)", if (uo > 65) "BUY" else if (uo < 35) "SELL" else "NEUTRAL", round2(uo)))
        val wr = williamsLast(cs, 14)
        oscillators.add(Triple("WILL % (14)", if (wr < -80) "BUY" else if (wr > -20) "SELL" else "NEUTRAL", round2(wr)))
        val dmiVal = lastOf(minusDI) - lastOf(plusDI)
        val dmiAction = when {
            dmiVal > 5 -> "SELL"
            dmiVal < -5 -> "BUY"
            else -> "NEUTRAL"
        }
        oscillators.add(Triple("DMI (14)", dmiAction, round2(dmiVal)))
        val roc = if (closes.size > 10 && closes[closes.size - 11] != 0.0) {
            (price - closes[closes.size - 11]) / closes[closes.size - 11] * 100
        } else 0.0
        oscillators.add(Triple("ROC (10)", if (roc > 1) "BUY" else if (roc < -1) "SELL" else "NEUTRAL", round2(roc)))
        val ao = awesomeOscillator(cs)
        val aoAction = when {
            ao > 0 && price > 0 && ao / price * 100 > 0.5 -> "STRONG BUY"
            ao > 0 -> "BUY"
            ao < 0 && price > 0 && -ao / price * 100 > 0.5 -> "STRONG SELL"
            ao < 0 -> "SELL"
            else -> "NEUTRAL"
        }
        oscillators.add(Triple("AO", aoAction, round2(ao)))
        val hma9 = lastOf(hmaSeries(closes, 9))
        oscillators.add(Triple("HMA (9)", avgAction(price, hma9), round2(hma9)))

        return TechnicalInfo(
            symbol = symbol,
            name = stock?.name ?: symbol,
            date = dateOf(cs.last().time) + "T00:00:00",
            averages = averages,
            averageSummary = summarize(averages),
            oscillators = oscillators,
            oscillatorSummary = summarize(oscillators),
        )
    }

    fun technicalSummaries(app: AppData): List<TechnicalSummaryRow> {
        val out = ArrayList<TechnicalSummaryRow>()
        for (st in app.stocks) {
            val rating = technicalRating(app, st.symbol) ?: continue
            val buy = (rating.averageSummary["buy"] ?: 0) + (rating.oscillatorSummary["buy"] ?: 0)
            val sell = (rating.averageSummary["sell"] ?: 0) + (rating.oscillatorSummary["sell"] ?: 0)
            val neutral = (rating.averageSummary["neutral"] ?: 0) + (rating.oscillatorSummary["neutral"] ?: 0)
            out.add(
                TechnicalSummaryRow(
                    symbol = st.symbol, name = st.name,
                    date = rating.date.take(10),
                    buy = buy, sell = sell, neutral = neutral, score = buy - sell,
                ),
            )
        }
        return out.sortedByDescending { it.score }
    }
    // ---------- candlestick patterns ----------

    private fun body(c: Candle) = abs(c.close - c.open)
    private fun range(c: Candle) = c.high - c.low
    private fun bull(c: Candle) = c.close >= c.open
    private fun bear(c: Candle) = c.close < c.open
    private fun upShadow(c: Candle) = c.high - max(c.open, c.close)
    private fun loShadow(c: Candle) = min(c.open, c.close) - c.low

    private fun trendBefore(cs: List<Candle>, idx: Int): Int {
        if (idx < 6) return 0
        val a = cs[idx - 1].close
        val b = cs[idx - 6].close
        if (b == 0.0) return 0
        val chg = (a - b) / b * 100
        return when {
            chg > 1 -> 1
            chg < -1 -> -1
            else -> 0
        }
    }

    private data class PatternDef(
        val name: String,
        val type: String,
        val summary: String,
        val detect: (List<Candle>) -> Boolean,
    )

    private val patternDefs: List<PatternDef> = listOf(
        PatternDef("Bullish Engulfing", "bullish", "A two-candle pattern where a small bearish candle is completely covered by a larger bullish candle, indicating a strong shift from selling to buying pressure and a potential trend reversal.") { cs ->
            val n = cs.size; n >= 2 && bear(cs[n - 2]) && bull(cs[n - 1]) &&
                cs[n - 1].open <= cs[n - 2].close && cs[n - 1].close >= cs[n - 2].open &&
                body(cs[n - 1]) > body(cs[n - 2])
        },
        PatternDef("Bearish Engulfing", "bearish", "A two-candle pattern where a small bullish candle is completely covered by a larger bearish candle, signalling selling pressure overwhelming buyers.") { cs ->
            val n = cs.size; n >= 2 && bull(cs[n - 2]) && bear(cs[n - 1]) &&
                cs[n - 1].open >= cs[n - 2].close && cs[n - 1].close <= cs[n - 2].open &&
                body(cs[n - 1]) > body(cs[n - 2])
        },
        PatternDef("Bullish Harami", "bullish", "A small bullish candle inside the body of a preceding large bearish candle, suggesting selling momentum may be stalling.") { cs ->
            val n = cs.size; n >= 2 && bear(cs[n - 2]) && bull(cs[n - 1]) &&
                cs[n - 1].open >= cs[n - 2].close && cs[n - 1].close <= cs[n - 2].open &&
                body(cs[n - 1]) < body(cs[n - 2])
        },
        PatternDef("Bearish Harami", "bearish", "A small bearish candle inside the body of a preceding large bullish candle, suggesting buying momentum may be stalling.") { cs ->
            val n = cs.size; n >= 2 && bull(cs[n - 2]) && bear(cs[n - 1]) &&
                cs[n - 1].open <= cs[n - 2].close && cs[n - 1].close >= cs[n - 2].open &&
                body(cs[n - 1]) < body(cs[n - 2])
        },
        PatternDef("Piercing Pattern", "bullish", "A bullish candle opens below the previous low and closes above the midpoint of the prior bearish body, hinting at a reversal.") { cs ->
            val n = cs.size
            if (n < 2) false else {
                val p = cs[n - 2]; val c = cs[n - 1]
                val mid = (p.open + p.close) / 2
                bear(p) && bull(c) && c.open < p.low && c.close > mid && c.close < p.open
            }
        },
        PatternDef("Dark Cloud Cover", "bearish", "A bearish candle opens above the previous high and closes below the midpoint of the prior bullish body, hinting at a reversal.") { cs ->
            val n = cs.size
            if (n < 2) false else {
                val p = cs[n - 2]; val c = cs[n - 1]
                val mid = (p.open + p.close) / 2
                bull(p) && bear(c) && c.open > p.high && c.close < mid && c.close > p.open
            }
        },
        PatternDef("Morning Star", "bullish", "A three-candle reversal: a long bearish candle, a small-bodied middle candle, then a bullish candle closing back into the first body.") { cs ->
            val n = cs.size
            if (n < 3) false else {
                val a = cs[n - 3]; val b = cs[n - 2]; val c = cs[n - 1]
                val mid = (a.open + a.close) / 2
                bear(a) && body(a) > 0 && body(b) < body(a) * 0.6 && bull(c) && c.close > mid
            }
        },
        PatternDef("Evening Star", "bearish", "A three-candle reversal: a long bullish candle, a small-bodied middle candle, then a bearish candle closing back into the first body.") { cs ->
            val n = cs.size
            if (n < 3) false else {
                val a = cs[n - 3]; val b = cs[n - 2]; val c = cs[n - 1]
                val mid = (a.open + a.close) / 2
                bull(a) && body(a) > 0 && body(b) < body(a) * 0.6 && bear(c) && c.close < mid
            }
        },
        PatternDef("Three White Soldiers", "bullish", "Three consecutive long bullish candles each closing higher than the last, showing sustained buying pressure.") { cs ->
            val n = cs.size
            n >= 3 && bull(cs[n - 3]) && bull(cs[n - 2]) && bull(cs[n - 1]) &&
                cs[n - 2].close > cs[n - 3].close && cs[n - 1].close > cs[n - 2].close &&
                cs[n - 2].open >= cs[n - 3].open && cs[n - 1].open >= cs[n - 2].open
        },
        PatternDef("Three Black Crows", "bearish", "Three consecutive long bearish candles each closing lower than the last, showing sustained selling pressure.") { cs ->
            val n = cs.size
            n >= 3 && bear(cs[n - 3]) && bear(cs[n - 2]) && bear(cs[n - 1]) &&
                cs[n - 2].close < cs[n - 3].close && cs[n - 1].close < cs[n - 2].close &&
                cs[n - 2].open <= cs[n - 3].open && cs[n - 1].open <= cs[n - 2].open
        },
        PatternDef("Hammer", "bullish", "A candle with a long lower shadow and small upper shadow after a decline, suggesting sellers are losing control.") { cs ->
            val n = cs.size
            if (n < 2) false else {
                val c = cs[n - 1]; val r = range(c)
                r > 0 && loShadow(c) >= 2 * body(c) && upShadow(c) <= 0.1 * r && trendBefore(cs, n - 1) <= 0
            }
        },
        PatternDef("Hanging Man", "bearish", "A hammer-shaped candle after an advance — the long lower shadow shows sellers probing, a possible top warning.") { cs ->
            val n = cs.size
            if (n < 2) false else {
                val c = cs[n - 1]; val r = range(c)
                r > 0 && loShadow(c) >= 2 * body(c) && upShadow(c) <= 0.1 * r && trendBefore(cs, n - 1) > 0
            }
        },
        PatternDef("Shooting Star", "bearish", "A candle with a long upper shadow and small lower shadow after an advance, suggesting buyers failed to hold gains.") { cs ->
            val n = cs.size
            if (n < 2) false else {
                val c = cs[n - 1]; val r = range(c)
                r > 0 && upShadow(c) >= 2 * body(c) && loShadow(c) <= 0.1 * r && trendBefore(cs, n - 1) >= 0
            }
        },
        PatternDef("Inverted Hammer", "bullish", "A candle with a long upper shadow after a decline; buyers probed higher and may be attempting a bottom.") { cs ->
            val n = cs.size
            if (n < 2) false else {
                val c = cs[n - 1]; val r = range(c)
                r > 0 && upShadow(c) >= 2 * body(c) && loShadow(c) <= 0.1 * r && trendBefore(cs, n - 1) < 0
            }
        },
        PatternDef("Doji", "indecision", "Open and close are nearly equal — indecision between buyers and sellers at this level.") { cs ->
            val n = cs.size
            n >= 1 && range(cs[n - 1]) > 0 && body(cs[n - 1]) <= 0.1 * range(cs[n - 1])
        },
        PatternDef("Dragonfly Doji", "bullish", "A doji with a long lower shadow: sellers pushed price down but buyers recovered it to the open by the close.") { cs ->
            val n = cs.size
            n >= 1 && range(cs[n - 1]) > 0 && body(cs[n - 1]) <= 0.1 * range(cs[n - 1]) && loShadow(cs[n - 1]) >= 0.6 * range(cs[n - 1])
        },
        PatternDef("Gravestone Doji", "bearish", "A doji with a long upper shadow: buyers pushed price up but sellers forced it back to the open by the close.") { cs ->
            val n = cs.size
            n >= 1 && range(cs[n - 1]) > 0 && body(cs[n - 1]) <= 0.1 * range(cs[n - 1]) && upShadow(cs[n - 1]) >= 0.6 * range(cs[n - 1])
        },
        PatternDef("Long Legged Doji", "indecision", "A doji with long shadows on both sides — strong two-way indecision.") { cs ->
            val n = cs.size
            n >= 1 && range(cs[n - 1]) > 0 && body(cs[n - 1]) <= 0.1 * range(cs[n - 1]) &&
                upShadow(cs[n - 1]) >= 0.3 * range(cs[n - 1]) && loShadow(cs[n - 1]) >= 0.3 * range(cs[n - 1])
        },
        PatternDef("Spinning Top", "indecision", "A small body with shadows on both sides, showing hesitation after the prior move.") { cs ->
            val n = cs.size
            n >= 1 && range(cs[n - 1]) > 0 && body(cs[n - 1]) <= 0.3 * range(cs[n - 1]) && body(cs[n - 1]) > 0.1 * range(cs[n - 1])
        },
        PatternDef("Bullish Marubozu", "bullish", "A full-bodied bullish candle with little/no shadows — buyers controlled the session start to finish.") { cs ->
            val n = cs.size
            n >= 1 && range(cs[n - 1]) > 0 && bull(cs[n - 1]) && body(cs[n - 1]) >= 0.9 * range(cs[n - 1])
        },
        PatternDef("Bearish Marubozu", "bearish", "A full-bodied bearish candle with little/no shadows — sellers controlled the session start to finish.") { cs ->
            val n = cs.size
            n >= 1 && range(cs[n - 1]) > 0 && bear(cs[n - 1]) && body(cs[n - 1]) >= 0.9 * range(cs[n - 1])
        },
        PatternDef("Tweezer Bottom", "bullish", "Two sessions print nearly identical lows after a decline, marking a potential support level.") { cs ->
            val n = cs.size
            n >= 2 && cs[n - 2].low != 0.0 && abs(cs[n - 2].low - cs[n - 1].low) / cs[n - 2].low <= 0.002 && trendBefore(cs, n - 2) < 0
        },
        PatternDef("Tweezer Top", "bearish", "Two sessions print nearly identical highs after an advance, marking potential resistance.") { cs ->
            val n = cs.size
            n >= 2 && cs[n - 2].high != 0.0 && abs(cs[n - 2].high - cs[n - 1].high) / cs[n - 2].high <= 0.002 && trendBefore(cs, n - 2) > 0
        },
        PatternDef("Rising Window", "bullish", "Price gaps up leaving an unfilled window between consecutive ranges — bullish energy.") { cs ->
            val n = cs.size
            n >= 2 && cs[n - 1].low > cs[n - 2].high && cs[n - 2].high > 0
        },
        PatternDef("Falling Window", "bearish", "Price gaps down leaving an unfilled window between consecutive ranges — bearish energy.") { cs ->
            val n = cs.size
            n >= 2 && cs[n - 1].high < cs[n - 2].low && cs[n - 2].low > 0
        },
    )

    fun candlestickPatterns(app: AppData): List<CandlePatternGroup> {
        val byPattern = HashMap<String, MutableList<RankedStock>>()
        val counts = HashMap<String, Int>()
        for (st in app.stocks) {
            val cs = app.tools.candles(st.symbol).sortedBy { it.time }
            if (cs.size < 6) continue
            val last = cs.last()
            if (last.volume <= 0L && st.volume > 0) continue
            for (def in patternDefs) {
                if (def.detect(cs)) {
                    byPattern.getOrPut(def.name) { ArrayList() }.add(
                        RankedStock(
                            symbol = st.symbol, name = st.name, iconUrl = st.iconUrl,
                            ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                            sector = st.sector,
                        ),
                    )
                    counts[def.name] = (counts[def.name] ?: 0) + 1
                }
            }
        }
        return patternDefs.mapNotNull { def ->
            val stocks = byPattern[def.name]
            if (stocks.isNullOrEmpty()) null
            else CandlePatternGroup(def.type, def.name, def.summary, "", counts[def.name] ?: stocks.size, stocks.take(60))
        }
    }

    // ---------- breakouts / breakdowns ----------

    fun trendLabel(closes: List<Double>): String {
        if (closes.size < 200) {
            if (closes.size >= 50) {
                val s50 = lastOf(smaSeries(closes, 50))
                return if (closes.last() > s50) "UPTREND" else "DOWNTREND"
            }
            return "SIDEWAYS"
        }
        val s50 = lastOf(smaSeries(closes, 50))
        val s200 = lastOf(smaSeries(closes, 200))
        val price = closes.last()
        return when {
            price > s50 && s50 > s200 -> "UPTREND"
            price < s50 && s50 < s200 -> "DOWNTREND"
            else -> "SIDEWAYS"
        }
    }

    fun breakouts(app: AppData): Pair<List<BreakoutRow>, List<BreakoutRow>> {
        val breakouts = ArrayList<BreakoutRow>()
        val breakdowns = ArrayList<BreakoutRow>()
        for (st in app.stocks) {
            val cs = app.tools.candles(st.symbol).sortedBy { it.time }
            if (cs.size < 30) continue
            val closes = closesOf(cs)
            val lastIdx = cs.size - 1
            var found: BreakoutRow? = null
            for (idx in lastIdx downTo maxOf(20, lastIdx - 7)) {
                val window = cs.subList(maxOf(0, idx - 20), idx)
                if (window.size < 20) continue
                var levelHigh = window[0].high
                var levelLow = window[0].low
                var avgVol = 0.0
                for (c in window) {
                    levelHigh = max(levelHigh, c.high)
                    levelLow = min(levelLow, c.low)
                    avgVol += c.volume.toDouble()
                }
                avgVol /= window.size
                val c = cs[idx]
                if (avgVol <= 0 || c.volume.toDouble() < 1.5 * avgVol) continue
                val isBreakout = c.close > levelHigh
                val isBreakdown = c.close < levelLow
                if (!isBreakout && !isBreakdown) continue
                val surge = (c.volume.toDouble() / avgVol - 1) * 100
                val level = if (isBreakout) levelHigh else levelLow
                val extension = if (level > 0) abs(c.close - level) / level * 100 else 0.0
                var strength = (40 + min(35.0, surge / 8) + min(20.0, extension * 4)).toInt()
                if (strength > 100) strength = 100
                val postChange = if (c.close > 0) (st.ltp - c.close) / c.close * 100 else 0.0
                val reversal = when {
                    isBreakout && postChange < -3 -> "FAILED_BREAKOUT"
                    isBreakdown && postChange > 3 -> "FAILED_BREAKDOWN"
                    else -> null
                }
                found = BreakoutRow(
                    symbol = st.symbol, name = st.name, iconUrl = st.iconUrl, sector = st.sector,
                    ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                    signalDate = dateOf(c.time), daysAgo = lastIdx - idx,
                    breakoutClose = c.close, volume = c.volume, avgVolume = avgVol.toLong(),
                    volumeSurgePct = round2(surge), turnover = st.turnover,
                    strength = strength.toDouble(), trend = trendLabel(closes),
                    type = if (isBreakout) "BREAKOUT" else "BREAKDOWN",
                    postChangePct = round2(postChange), reversalPattern = reversal,
                    support = if (isBreakout) levelLow else level,
                    resistance = if (isBreakout) level else levelHigh,
                )
                break
            }
            if (found == null) continue
            if (found.type == "BREAKOUT") breakouts.add(found) else breakdowns.add(found)
        }
        fun sortRows(rows: MutableList<BreakoutRow>) {
            rows.sortWith(compareByDescending<BreakoutRow> { it.signalDate }.thenByDescending { it.strength })
        }
        sortRows(breakouts)
        sortRows(breakdowns)
        return breakouts to breakdowns
    }

    // ---------- screener (computed) ----------

    fun screener(app: AppData): List<ScreenerRow> {
        val marketByDate = HashMap<String, Double>()
        val marketDates = ArrayList<String>()
        app.tools.candles("NEPSE").sortedBy { it.time }.forEach { c ->
            val d = dateOf(c.time)
            marketByDate[d] = c.close
            marketDates.add(d)
        }
        fun marketRet(bars: Int): Double {
            if (marketDates.size <= bars) return 0.0
            val to = marketByDate[marketDates.last()] ?: return 0.0
            val from = marketByDate[marketDates[marketDates.size - 1 - bars]] ?: return 0.0
            if (from == 0.0) return 0.0
            return (to - from) / from * 100
        }
        val marketRet1m = marketRet(21)
        val rows = ArrayList<ScreenerRow>()
        for (st in app.stocks) {
            val cs = app.tools.candles(st.symbol).sortedBy { it.time }
            if (cs.size < 60) continue
            val closes = closesOf(cs)
            val price = closes.last()
            val rsi = lastOf(rsiSeries(closes, 14))
            val (adx, _, _) = adxSeries(cs, 14)
            val adxVal = lastOf(adx)
            val adTrend = when {
                adx.size > 6 && adxVal > adx[adx.size - 6] -> "rising"
                adx.size > 6 && adxVal < adx[adx.size - 6] -> "falling"
                else -> "flat"
            }
            val atr = lastOf(atrSeries(cs, 14))
            val atrPct = if (price > 0) atr / price * 100 else 0.0
            var volatility = 0.0
            if (closes.size > 30) {
                val rets = ArrayList<Double>()
                for (i in 1 until closes.size) {
                    if (closes[i - 1] > 0) rets.add((closes[i] - closes[i - 1]) / closes[i - 1])
                }
                if (rets.size > 2) {
                    val mean = rets.average()
                    val variance = rets.sumOf { (it - mean) * (it - mean) } / (rets.size - 1)
                    volatility = sqrt(variance) * sqrt(252.0) * 100
                }
            }
            val sma20v = lastOf(smaSeries(closes, 20))
            val sma50v = lastOf(smaSeries(closes, 50))
            val sma200v = if (closes.size >= 200) lastOf(smaSeries(closes, 200)) else 0.0
            val maStack = when {
                sma200v > 0 && sma20v > sma50v && sma50v > sma200v -> "bullish"
                sma200v > 0 && sma20v < sma50v && sma50v < sma200v -> "bearish"
                else -> "mixed"
            }
            val trend3m = when {
                pctRet(closes, 63) > 2 -> "up"
                pctRet(closes, 63) < -2 -> "down"
                else -> "flat"
            }
            val ema12 = emaSeries(closes, 12)
            val ema26 = emaSeries(closes, 26)
            val macdLine = closes.indices.map { ema12[it] - ema26[it] }
            val signalLine = emaSeries(macdLine, 9)
            val stochK = cs.mapIndexed { i, c ->
                val loIdx = maxOf(0, i - 13)
                var hi = cs[loIdx].high
                var lo = cs[loIdx].low
                for (j in loIdx..i) {
                    hi = max(hi, cs[j].high)
                    lo = min(lo, cs[j].low)
                }
                if (hi > lo) (c.close - lo) / (hi - lo) * 100 else 50.0
            }
            val stochD = smaSeries(stochK, 3)
            val n20 = min(20, cs.size)
            var avgVol20 = 0.0
            var avgTurn20 = 0.0
            for (c in cs.takeLast(n20)) {
                avgVol20 += c.volume.toDouble()
                avgTurn20 += c.close * c.volume.toDouble()
            }
            avgVol20 /= n20
            avgTurn20 /= n20
            val lastVol = cs.last().volume.toDouble()
            var vol5 = 0.0
            for (c in cs.takeLast(5)) vol5 += c.volume.toDouble()
            vol5 /= min(5, cs.size)
            val volSpike = when {
                avgVol20 > 0 && lastVol / avgVol20 >= 2.5 -> "spike"
                avgVol20 > 0 && lastVol / avgVol20 >= 1.5 -> "high"
                else -> "normal"
            }
            val volCross = when {
                vol5 > avgVol20 * 1.05 -> "bullish"
                vol5 < avgVol20 * 0.95 -> "bearish"
                else -> "none"
            }
            var bbw = 0.0
            if (sma20v > 0) {
                var variance = 0.0
                for (c in closes.takeLast(20)) variance += (c - sma20v) * (c - sma20v)
                val sd = sqrt(variance / 20)
                bbw = (4 * sd) / sma20v * 100
            }
            val window252 = if (closes.size > 252) closes.takeLast(252) else closes
            val hi52 = window252.max()
            val lo52 = window252.min()
            val weekLevel = if (hi52 > lo52) (price - lo52) / (hi52 - lo52) * 100 else 0.0
            val new52w = when {
                price >= hi52 -> "high"
                lo52 > 0 && price <= lo52 -> "low"
                else -> "none"
            }
            var beta = 0.0
            if (marketByDate.isNotEmpty()) {
                val pairs = ArrayList<Pair<Double, Double>>()
                var prevClose = 0.0
                var prevMkt = 0.0
                for (c in cs.takeLast(252)) {
                    val mkt = marketByDate[dateOf(c.time)]
                    if (mkt != null && prevClose > 0 && prevMkt > 0) {
                        pairs.add((c.close - prevClose) / prevClose to (mkt - prevMkt) / prevMkt)
                    }
                    if (mkt != null) prevMkt = mkt
                    prevClose = c.close
                }
                if (pairs.size > 30) {
                    val meanA = pairs.map { it.first }.average()
                    val meanB = pairs.map { it.second }.average()
                    var num = 0.0
                    var den = 0.0
                    for ((a, b) in pairs) {
                        num += (a - meanA) * (b - meanB)
                        den += (b - meanB) * (b - meanB)
                    }
                    if (den > 0) beta = num / den
                }
            }
            var sharpe = 0.0
            if (volatility > 0 && closes.size > 30) {
                val rets = ArrayList<Double>()
                for (i in 1 until closes.size) {
                    if (closes[i - 1] > 0) rets.add((closes[i] - closes[i - 1]) / closes[i - 1])
                }
                if (rets.isNotEmpty()) {
                    val mean = rets.average()
                    sharpe = mean * 252 / (volatility / 100)
                }
            }
            var golden = "none"
            if (closes.size >= 200) {
                val cross = crossState(smaSeries(closes, 50), smaSeries(closes, 200), 20)
                golden = when (cross) {
                    "bullish" -> "golden"
                    "bearish" -> "death"
                    else -> "none"
                }
            }
            var streak = 0
            for (i in closes.size - 1 downTo 1) {
                when {
                    streak == 0 && closes[i] > closes[i - 1] -> streak = 1
                    streak == 0 && closes[i] < closes[i - 1] -> streak = -1
                    streak == 0 -> break
                    streak > 0 && closes[i] > closes[i - 1] -> streak++
                    streak < 0 && closes[i] < closes[i - 1] -> streak--
                    else -> break
                }
            }
            var breakoutState = "none"
            for (idx in cs.size - 1 downTo maxOf(20, cs.size - 5)) {
                val w = cs.subList(maxOf(0, idx - 20), idx)
                val hi = w.maxOf { it.high }
                if (cs[idx].close > hi) {
                    breakoutState = "breakout"
                    break
                }
            }
            fun vsSma(v: Double): String = when {
                v == 0.0 -> "none"
                price > v -> "above"
                else -> "below"
            }
            rows.add(
                ScreenerRow(
                    symbol = st.symbol, name = st.name, iconUrl = st.iconUrl, sector = st.sector,
                    ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                    rsi = round2(rsi), adx = round2(adxVal), atrPct = round2(atrPct),
                    trend3M = trend3m, maStack = maStack,
                    supertrend = supertrendDir(cs, 10, 3.0),
                    macdCross = crossState(macdLine, signalLine, 5),
                    stochCross = crossState(stochK, stochD, 5),
                    volumeSpike = volSpike, volatility = round2(volatility),
                    bbBandwidth = round2(bbw),
                    ret1w = round2(pctRet(closes, 5)), ret1m = round2(pctRet(closes, 21)),
                    ret3m = round2(pctRet(closes, 63)), ret1y = round2(pctRet(closes, 252)),
                    avgVolume = avgVol20, avgTurnover = avgTurn20,
                    week52Level = round2(weekLevel), beta = round2(beta),
                    sharpe = round2(sharpe),
                    relativeStrength = round2(pctRet(closes, 21) - marketRet1m),
                    adTrend = adTrend, volumeCrossover = volCross, goldenCross = golden,
                    priceVsSma20 = vsSma(sma20v), priceVsSma50 = vsSma(sma50v),
                    priceVsSma200 = vsSma(sma200v),
                    emaCross = crossState(emaSeries(closes, 20), emaSeries(closes, 50), 5),
                    breakout = breakoutState, new52w = new52w,
                    distHigh = round2(if (hi52 > 0) (price - hi52) / hi52 * 100 else 0.0),
                    distLow = round2(if (lo52 > 0) (price - lo52) / lo52 * 100 else 0.0),
                    streak = streak,
                ),
            )
        }
        return rows.sortedBy { it.symbol }
    }

    // ---------- support / resistance ----------

    fun supportResistance(app: AppData): List<SupportRow> {
        val rows = ArrayList<SupportRow>()
        for (st in app.stocks) {
            val all = app.tools.candles(st.symbol).sortedBy { it.time }
            if (all.size < 120) continue
            val window = if (all.size > 180) all.takeLast(180) else all
            val highs = ArrayList<Double>()
            val lows = ArrayList<Double>()
            for (i in 2 until window.size - 2) {
                if (window[i].high >= window[i - 1].high && window[i].high >= window[i + 1].high &&
                    window[i].high >= window[i - 2].high && window[i].high >= window[i + 2].high
                ) highs.add(window[i].high)
                if (window[i].low <= window[i - 1].low && window[i].low <= window[i + 1].low &&
                    window[i].low <= window[i - 2].low && window[i].low <= window[i + 2].low
                ) lows.add(window[i].low)
            }
            fun clusters(levels: List<Double>): List<Double> {
                if (levels.isEmpty()) return emptyList()
                val sorted = levels.sorted()
                val out = ArrayList<Double>()
                var start = sorted[0]
                var sum = sorted[0]
                var count = 1
                for (v in sorted.drop(1)) {
                    if (start > 0 && (v - start) / start <= 0.015) {
                        sum += v; count++
                    } else {
                        out.add(sum / count)
                        start = v; sum = v; count = 1
                    }
                }
                out.add(sum / count)
                return out
            }
            val price = if (st.ltp > 0) st.ltp else all.last().close
            val resLevels = clusters(highs)
            val supLevels = clusters(lows)
            var resistance = resLevels.firstOrNull { it > price } ?: 0.0
            var support = supLevels.lastOrNull { it < price } ?: 0.0
            var position = "Between S and R"
            if (resistance == 0.0) {
                resistance = resLevels.lastOrNull() ?: price * 1.05
                if (resLevels.isNotEmpty()) position = "Above Resistance"
            }
            if (support == 0.0) {
                support = supLevels.firstOrNull() ?: price * 0.95
                if (supLevels.isNotEmpty()) position = "Below Support"
            }
            val reward = (resistance - price) / price * 100
            val risk = (price - support) / price * 100
            val rr = if (risk > 0) reward / risk else 0.0
            rows.add(
                SupportRow(
                    symbol = st.symbol, name = st.name, iconUrl = st.iconUrl, sector = st.sector,
                    ltp = st.ltp, change = st.change, changePercent = st.changePercent,
                    support = round2(support), resistance = round2(resistance), position = position,
                    rewardPercent = round2(reward), riskPercent = round2(risk),
                    riskRewardRatio = round2(rr),
                ),
            )
        }
        return rows.sortedByDescending { it.riskRewardRatio }
    }

}
