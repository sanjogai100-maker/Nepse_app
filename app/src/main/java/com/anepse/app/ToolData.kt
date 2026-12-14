package com.anepse.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

// ---------------------------------------------------------------------------
// Offline tool data. Every payload in assets/data/tools mirrors the normalized
// responses from the Go backend (docs/backend-contract.md), so screens do not
// need to change when the data source is switched to HTTP.
// ---------------------------------------------------------------------------

data class RankedStock(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val sector: String = "",
    val badge: String? = null,
    val extras: List<Pair<String, String>> = emptyList(),
)

data class DividendItem(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val bonus: Double,
    val cash: Double,
    val total: Double,
    val fiscalYear: String,
    val status: String,
    val bookClosureDate: String,
    val announcementDate: String,
)

data class IpoItem(
    val symbol: String,
    val name: String,
    val sector: String,
    val units: Long,
    val price: Double,
    val totalAmount: Double,
    val applicationDate: String,
    val issueManager: String,
    val remarks: String,
    val stage: String,
)

data class MergerItem(
    val one: String,
    val oneSymbol: String,
    val two: String,
    val twoSymbol: String,
    val merged: String,
    val mergedSymbol: String,
    val sector: String,
    val swapRatio: String,
    val isAcquisition: Boolean,
    val mouDate: String,
    val approvalDate: String,
    val effectiveDate: String,
    val completed: Boolean,
)

data class MutualFundItem(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val ltp: Double,
    val weeklyNav: Double?,
    val weeklyDate: String,
    val monthlyNav: Double?,
    val monthlyDate: String,
    val discountPercent: Double?,
    val maturityDate: String,
    val maturityPeriod: String,
    val type: String,
    val holdingStocks: Int,
    val size: Double,
)

data class BreakoutRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val sector: String,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val signalDate: String,
    val daysAgo: Int,
    val breakoutClose: Double,
    val volume: Long,
    val avgVolume: Long,
    val volumeSurgePct: Double,
    val turnover: Double,
    val strength: Double,
    val trend: String,
    val type: String,
    val postChangePct: Double?,
    val reversalPattern: String?,
    val support: Double?,
    val resistance: Double?,
) {
    fun ranked() = RankedStock(
        symbol, name, iconUrl, ltp, change, changePercent, sector,
        badge = type,
        extras = buildList {
            add("Signal" to signalDate.ifBlank { "—" })
            add("Strength" to Fmt.trim(strength) + "/100")
            add("Vol surge" to Fmt.trim(volumeSurgePct) + "%")
            if (support != null) add("S / R" to "${Fmt.trim(support)} / ${Fmt.trim(resistance ?: 0.0)}")
        },
    )
}

data class ConsolidatingRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val sector: String,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val score: Double,
    val type: String,
    val readiness: String,
    val baseDepthPct: Double,
    val baseLengthBars: Int,
    val pivotPoint: Double,
    val pivotFloor: Double,
    val distFromPivotPct: Double,
    val trendBias: String,
    val volumeTrend: String,
    val stage: Int,
) {
    fun ranked() = RankedStock(
        symbol, name, iconUrl, ltp, change, changePercent, sector,
        badge = readiness.replace('_', ' '),
        extras = listOf(
            "Score" to Fmt.trim(score) + "/100",
            "Base" to "${baseLengthBars}d • ${Fmt.trim(baseDepthPct)}%",
            "Pivot" to Fmt.trim(pivotPoint),
            "To pivot" to Fmt.trim(distFromPivotPct) + "%",
        ),
    )
}

data class ScreenerRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val sector: String,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val rsi: Double,
    val adx: Double,
    val atrPct: Double,
    val trend3M: String,
    val maStack: String,
    val supertrend: String,
    val macdCross: String,
    val stochCross: String,
    val volumeSpike: String,
    val volatility: Double,
    val bbBandwidth: Double,
    val ret1w: Double,
    val ret1m: Double,
    val ret3m: Double,
    val ret1y: Double,
    val avgVolume: Double,
    val avgTurnover: Double,
    val week52Level: Double,
    val beta: Double,
    val sharpe: Double,
    val relativeStrength: Double,
    val adTrend: String,
    val volumeCrossover: String,
    val goldenCross: String,
    val priceVsSma20: String,
    val priceVsSma50: String,
    val priceVsSma200: String,
    val emaCross: String,
    val breakout: String,
    val new52w: String,
    val distHigh: Double,
    val distLow: Double,
    val streak: Int,
) {
    fun ranked() = RankedStock(
        symbol, name, iconUrl, ltp, change, changePercent, sector,
        badge = trend3M.ifBlank { maStack },
        extras = listOf(
            "RSI" to Fmt.trim(rsi),
            "ADX" to Fmt.trim(adx),
            "ATR%" to Fmt.trim(atrPct),
            "1M" to Fmt.percent(ret1m) + "%",
        ),
    )
}

data class SupportRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val sector: String,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val support: Double,
    val resistance: Double,
    val position: String,
    val rewardPercent: Double,
    val riskPercent: Double,
    val riskRewardRatio: Double,
) {
    fun ranked() = RankedStock(
        symbol, name, iconUrl, ltp, change, changePercent, sector,
        badge = position,
        extras = listOf(
            "Support" to Fmt.trim(support),
            "Resistance" to Fmt.trim(resistance),
            "R:R" to Fmt.trim(riskRewardRatio),
        ),
    )
}

data class VolumeShockerRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val sector: String,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val volume: Long,
    val averageVolume: Long,
    val volDiffPercent: Double,
    val signal: String,
    val consecutiveDays: Int,
) {
    fun ranked() = RankedStock(
        symbol, name, iconUrl, ltp, change, changePercent, sector,
        badge = signal,
        extras = listOf(
            "Volume" to Fmt.compactShares(volume.toDouble()),
            "vs 20d avg" to Fmt.percent(volDiffPercent) + "%",
            "Avg vol" to Fmt.compactShares(averageVolume.toDouble()),
        ),
    )
}

data class UnusualTradeRow(
    val symbol: String,
    val iconUrl: String?,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val buyerBrokerId: String,
    val buyerBrokerName: String,
    val sellerBrokerId: String,
    val sellerBrokerName: String,
    val priceFrom: Double,
    val priceTo: Double,
    val volume: Long,
    val turnover: Double,
    val time: String,
)

data class BulkTradeRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val quantity: Long,
    val rate: Double,
    val amount: Double,
    val buyerBrokerId: String,
    val buyerBrokerName: String,
    val sellerBrokerId: String,
    val sellerBrokerName: String,
    val time: String,
)

data class CandlePatternGroup(
    val type: String,
    val pattern: String,
    val summary: String,
    val image: String,
    val count: Int,
    val stocks: List<RankedStock>,
)

data class FreshSignalGroup(
    val key: String,
    val name: String,
    val stocks: List<RankedStock>,
)

data class TrendSignalRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val positive: List<String>,
    val negative: List<String>,
) {
    val score: Int get() = positive.size - negative.size
}

data class BrokerInfo(
    val id: Int,
    val code: String,
    val name: String,
    val imageUrl: String?,
    val rating: Double,
    val ratings: Int,
    val turnover30: Double,
    val latestTurnover: Double,
    val branches: Int,
    val transferDays: Double,
    val depositDays: Double,
)

data class TechnicalSummaryRow(
    val symbol: String,
    val name: String,
    val date: String,
    val buy: Int,
    val sell: Int,
    val neutral: Int,
    val score: Int,
)

data class TechnicalInfo(
    val symbol: String,
    val name: String,
    val date: String,
    val averages: List<Triple<String, String, Double>>,
    val averageSummary: Map<String, Int>,
    val oscillators: List<Triple<String, String, Double>>,
    val oscillatorSummary: Map<String, Int>,
)

data class FloorsheetTrade(
    val contractId: Long,
    val buyerBrokerId: String,
    val sellerBrokerId: String,
    val quantity: Long,
    val rate: Double,
    val amount: Double,
    val buyerBrokerName: String,
    val sellerBrokerName: String,
    val time: String,
)

data class FloorsheetData(
    val totalAmount: Double,
    val totalQty: Long,
    val totalTrades: Int,
    val trades: List<FloorsheetTrade>,
)

data class ContributionData(
    val date: String,
    val symbol: String,
    val name: String,
    val currentValue: Double,
    val change: Double,
    val changePercent: Double,
    val positiveSectors: List<RankedStock>,
    val negativeSectors: List<RankedStock>,
    val positiveStocks: List<RankedStock>,
    val negativeStocks: List<RankedStock>,
)

data class IndexMeta(val symbol: String, val name: String, val isSubIndex: Boolean)

data class CompetitionInfo(
    val name: String,
    val description: String,
    val rules: String,
    val phase: String,
    val registrationOpen: Boolean,
    val registrationStart: String,
    val registrationEnd: String,
    val startDate: String,
    val endDate: String,
    val startingBalance: Double,
    val participantCount: Int,
    val winnerCount: Int,
    val eligibleCompanyCount: Int,
    val ordersEnabled: Boolean,
)

data class TrainingInfo(
    val id: Int,
    val name: String,
    val description: String,
    val imageUrl: String?,
    val trainer: String,
    val mode: String,
    val date: String,
    val rating: Double,
    val enrollments: Int,
    val price: Double,
    val markedPrice: Double,
    val upcoming: Boolean,
)

data class HotStock(
    val ranked: RankedStock,
    val volumePercent: Double,
)

data class DivergenceRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val sector: String,
    val type: String,
    val signalDate: String,
    val barsAgo: Int,
    val priceChangePct: Double,
    val rsiNow: Double,
    val rsiAtSignal: Double,
    val rsiDelta: Double,
) {
    fun ranked() = RankedStock(
        symbol, name, iconUrl, ltp, change, changePercent, sector,
        badge = type,
        extras = listOf(
            "Signal" to signalDate,
            "RSI" to "${Fmt.trim(rsiAtSignal, 1)} → ${Fmt.trim(rsiNow, 1)}",
            "Price Δ" to Fmt.percent(priceChangePct) + "%",
        ),
    )
}

class ToolData(private val ctx: Context) {
    val dividends: List<DividendItem> get() = dividendsOverride ?: dividendsLazy
    private val dividendsLazy: List<DividendItem> by lazy {
        readArray("data/tools/dividends.json").map { o ->
            DividendItem(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"),
                o.dbl("bonus"), o.dbl("cash"), o.dbl("total"),
                o.str("fiscalYear"), o.str("status"),
                o.str("bookClosureDate").take(10), o.str("announcementDate").take(10),
            )
        }
    }

    val ipo: List<IpoItem> get() = ipoOverride ?: ipoLazy
    private val ipoLazy: List<IpoItem> by lazy {
        readArray("data/tools/ipo.json").map { o ->
            IpoItem(
                o.str("symbol"), o.str("name"), o.str("sector"), o.lng("units"),
                o.dbl("price"), o.dbl("totalAmount"), o.str("applicationDate"),
                o.str("issueManager"), o.str("remarks"), o.str("stage"),
            )
        }
    }

    val mergers: List<MergerItem> get() = mergersOverride ?: mergersLazy
    private val mergersLazy: List<MergerItem> by lazy {
        readArray("data/tools/mergers.json").map { o ->
            MergerItem(
                o.str("one"), o.str("oneSymbol"), o.str("two"), o.str("twoSymbol"),
                o.str("merged"), o.str("mergedSymbol"), o.str("sector"),
                o.str("swapRatio"), o.bool("isAcquisition"), o.str("mouDate"),
                o.str("approvalDate"), o.str("effectiveDate"), o.bool("completed"),
            )
        }
    }

    val mutualFunds: List<MutualFundItem> get() = mutualFundsOverride ?: mutualFundsLazy
    private val mutualFundsLazy: List<MutualFundItem> by lazy {
        readArray("data/tools/mutual_funds.json").map { o ->
            MutualFundItem(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.dbl("ltp"),
                o.dblOrNull("weeklyNavPrice"), o.str("weeklyDate"),
                o.dblOrNull("monthlyNavPrice"), o.str("monthlyDate"),
                o.dblOrNull("discountPercent"), o.str("maturityDate"),
                o.str("maturityPeriod"), o.str("type"), o.int("holdingStocks"), o.dbl("size"),
            )
        }
    }

    val hot: List<HotStock> by lazy {
        val obj = readObject("data/tools/hot.json")
        readArray(obj, "stocks").map { o ->
            HotStock(ranked(o, extras = listOf("Volume share" to Fmt.trim(o.dbl("volumePercent")) + "%")), o.dbl("volumePercent"))
        }
    }

    val breakouts: List<BreakoutRow> by lazy { readArray(readObject("data/tools/breakout.json"), "breakouts").map(::breakoutRow) }
    val breakdowns: List<BreakoutRow> by lazy { readArray(readObject("data/tools/breakout.json"), "breakdowns").map(::breakoutRow) }
    val breakoutDate: String by lazy { readObject("data/tools/breakout.json").str("date") }

    val candlePatterns: List<CandlePatternGroup> by lazy {
        readArray(readObject("data/tools/candlestick.json"), "groups").map { o ->
            CandlePatternGroup(
                o.str("type"), o.str("pattern"), o.str("summary"), o.str("image"), o.int("count"),
                readArray(o, "stocks").map { s -> ranked(s) },
            )
        }
    }

    val screener: List<ScreenerRow> by lazy {
        readArray(readObject("data/tools/screener.json"), "rows").map { o ->
            ScreenerRow(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.str("sector"),
                o.dbl("ltp"), o.dbl("change"), o.dbl("changePercent"), o.dbl("rsi14"),
                o.dbl("adx"), o.dbl("atrPct"), o.str("trend3M"), o.str("maStack"),
                o.str("supertrendDir"), o.str("macdCross"), o.str("stochCross"),
                o.str("volumeSpike"), o.dbl("volatility"), o.dbl("bbBandwidth"),
                o.dbl("ret1w"), o.dbl("ret1m"), o.dbl("ret3m"), o.dbl("ret1y"),
                o.dbl("avgVolume20"), o.dbl("avgTurnover20"), o.dbl("week52Level"),
                o.dbl("beta1y"), o.dbl("sharpe"), o.dbl("relativeStrength"),
                o.str("adTrend"), o.str("volumeCrossover"), o.str("goldenCross"),
                o.str("priceVsSma20"), o.str("priceVsSma50"), o.str("priceVsSma200"),
                o.str("emaCross"), o.str("breakout"), o.str("new52w"),
                o.dbl("distHigh"), o.dbl("distLow"), o.int("streak"),
            )
        }
    }
    val screenerDate: String by lazy { readObject("data/tools/screener.json").str("date") }

    val supportResistance: List<SupportRow> by lazy {
        readArray(readObject("data/tools/support_resistance.json"), "stocks").map { o ->
            SupportRow(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.str("sector"),
                o.dbl("ltp"), o.dbl("change"), o.dbl("changePercent"),
                o.dbl("support"), o.dbl("resistance"), o.str("position"),
                o.dbl("rewardPercent"), o.dbl("riskPercent"), o.dbl("riskRewardRatio"),
            )
        }
    }
    val supportDate: String by lazy { readObject("data/tools/support_resistance.json").str("date") }

    val volumeShockers: List<VolumeShockerRow> by lazy {
        readArray(readObject("data/tools/volume_shockers.json"), "stocks").map { o ->
            VolumeShockerRow(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.str("sector"),
                o.dbl("ltp"), o.dbl("change"), o.dbl("changePercent"), o.lng("volume"),
                o.lng("averageVolume"), o.dbl("volDiffPercent"), o.str("signal"), o.int("consecutiveDays"),
            )
        }
    }

    val unusualTrades: List<UnusualTradeRow> by lazy {
        readArray(readObject("data/tools/unusual_trades.json"), "trades").map { o ->
            UnusualTradeRow(
                o.str("symbol"), o.strOrNull("iconUrl"), o.dbl("ltp"), o.dbl("change"),
                o.dbl("changePercent"), o.str("buyerBrokerId"), o.str("buyerBrokerName"),
                o.str("sellerBrokerId"), o.str("sellerBrokerName"), o.dbl("priceFrom"),
                o.dbl("priceTo"), o.lng("volume"), o.dbl("turnover"), o.str("time"),
            )
        }
    }

    val bulkTrades: List<BulkTradeRow> by lazy {
        readArray("data/tools/bulk_transactions.json").map { o ->
            BulkTradeRow(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.lng("quantity"),
                o.dbl("rate"), o.dbl("amount"), o.str("buyerBrokerId"), o.str("buyerBrokerName"),
                o.str("sellerBrokerId"), o.str("sellerBrokerName"), o.str("time"),
            )
        }
    }

    val consolidating: List<ConsolidatingRow> by lazy {
        readArray(readObject("data/tools/consolidating.json"), "stocks").map { o ->
            ConsolidatingRow(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.str("sector"),
                o.dbl("ltp"), o.dbl("change"), o.dbl("changePercent"), o.dbl("score"),
                o.str("type"), o.str("readiness"), o.dbl("baseDepthPct"), o.int("baseLengthBars"),
                o.dbl("pivotPoint"), o.dbl("pivotFloor"), o.dbl("distFromPivotPct"),
                o.str("trendBias"), o.str("volumeTrend"), o.int("stage"),
            )
        }
    }

    val freshSignals: List<FreshSignalGroup> by lazy {
        readArray(readObject("data/tools/fresh_signals.json"), "groups").map { o ->
            FreshSignalGroup(
                o.str("key"), o.str("name"),
                readArray(o, "stocks").map { s -> ranked(s) },
            )
        }
    }
    val freshDate: String by lazy { readObject("data/tools/fresh_signals.json").str("date") }

    val trendSignals: List<TrendSignalRow> by lazy {
        readArray(readObject("data/tools/trend_signals.json"), "stocks").map { o ->
            TrendSignalRow(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.dbl("ltp"),
                o.dbl("change"), o.dbl("changePercent"),
                readStrings(o, "positive"), readStrings(o, "negative"),
            )
        }
    }

    val indices: List<IndexMeta> by lazy {
        readArray("data/tools/indices.json").map { o ->
            IndexMeta(o.str("symbol"), o.str("name"), o.bool("isSubIndex"))
        }
    }

    val contribution: ContributionData by lazy {
        val o = readObject("data/tools/contribution.json")
        ContributionData(
            o.str("date"), o.str("symbol"), o.str("name"), o.dbl("currentValue"),
            o.dbl("change"), o.dbl("changePercent"),
            readArray(o, "positiveSectors").map { ranked(it) },
            readArray(o, "negativeSectors").map { ranked(it) },
            readArray(o, "positiveStocks").map { ranked(it) },
            readArray(o, "negativeStocks").map { ranked(it) },
        )
    }

    val brokers: List<BrokerInfo> get() = brokersOverride ?: brokersLazy
    private val brokersLazy: List<BrokerInfo> by lazy {
        readArray("data/tools/brokers.json").map { o ->
            BrokerInfo(
                o.int("id"), o.str("code"), o.str("name"), o.strOrNull("imageUrl"),
                o.dbl("rating"), o.int("ratings"), o.dbl("turnover30"),
                o.dbl("latestTurnover"), o.int("branches"), o.dbl("transferDays"),
                o.dbl("depositDays"),
            )
        }
    }

    val training: List<TrainingInfo> by lazy {
        readArray("data/tools/live_training.json").map { o ->
            TrainingInfo(
                o.int("id"), o.str("name"), o.str("description"), o.strOrNull("imageUrl"),
                o.str("trainer"), o.str("mode"), o.str("date"), o.dbl("rating"),
                o.int("enrollments"), o.dbl("price"), o.dbl("markedPrice"), o.bool("upcoming"),
            )
        }
    }

    val divergence: List<DivergenceRow> by lazy {
        readArray(readObject("data/tools/divergence.json"), "signals").map { o ->
            DivergenceRow(
                o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.dbl("ltp"),
                o.dbl("change"), o.dbl("changePercent"), o.str("sector"), o.str("type"),
                o.str("signalDate"), o.int("barsAgo"), o.dbl("priceChangePct"),
                o.dbl("rsiNow"), o.dbl("rsiAtSignal"), o.dbl("rsiDelta"),
            )
        }
    }

    val floorsheetSymbols: List<String> by lazy { readStrings("data/tools/floorsheet_symbols.json") }
    val technicalSymbols: List<String> by lazy { readStrings("data/tools/technical_symbols.json") }
    val candleSymbols: List<String> by lazy { readStrings("data/tools/candle_symbols.json") }

    val competition: CompetitionInfo by lazy {
        val o = readObject("data/tools/competition.json")
        CompetitionInfo(
            o.str("name"), o.str("description"), o.str("rules"), o.str("phase"),
            o.bool("registrationOpen"), o.str("registrationStart").take(10),
            o.str("registrationEnd").take(10), o.str("startDate").take(10),
            o.str("endDate").take(10), o.dbl("startingBalance"), o.int("participantCount"),
            o.int("winnerCount"), o.int("eligibleCompanyCount"), o.bool("ordersEnabled"),
        )
    }

    // Backend overrides (ApiSync). Empty until the self-hosted backend
    // answers; every accessor below falls back to bundled assets.
    var candleOverrides by mutableStateOf<Map<String, List<Candle>>>(emptyMap())
    var intradayOverrides by mutableStateOf<Map<String, List<Candle>>>(emptyMap())
    var technicalOverrides by mutableStateOf<Map<String, TechnicalInfo>>(emptyMap())
    var floorsheetOverrides by mutableStateOf<Map<String, FloorsheetData>>(emptyMap())
    var computedOverrides by mutableStateOf<Map<String, List<RankedStock>>>(emptyMap())
    var technicalListOverride by mutableStateOf<List<TechnicalSummaryRow>?>(null)
    var screenerOverride by mutableStateOf<List<ScreenerRow>?>(null)
    var breakoutOverride by mutableStateOf<Pair<List<BreakoutRow>, List<BreakoutRow>>?>(null)
    var supportResistanceOverride by mutableStateOf<List<SupportRow>?>(null)
    var candlePatternsOverride by mutableStateOf<List<CandlePatternGroup>?>(null)
    var consolidatingOverride by mutableStateOf<List<ConsolidatingRow>?>(null)
    var freshOverride by mutableStateOf<List<FreshSignalGroup>?>(null)
    var trendOverride by mutableStateOf<List<TrendSignalRow>?>(null)
    var divergenceOverride by mutableStateOf<List<DivergenceRow>?>(null)
    var hotOverride by mutableStateOf<List<HotStock>?>(null)
    var shockerOverride by mutableStateOf<List<VolumeShockerRow>?>(null)
    var unusualOverride by mutableStateOf<List<UnusualTradeRow>?>(null)
    var bulkOverride by mutableStateOf<List<BulkTradeRow>?>(null)
    var contributionOverride by mutableStateOf<ContributionData?>(null)
    var dividendsOverride by mutableStateOf<List<DividendItem>?>(null)
    var brokersOverride by mutableStateOf<List<BrokerInfo>?>(null)
    var ipoOverride by mutableStateOf<List<IpoItem>?>(null)
    var mergersOverride by mutableStateOf<List<MergerItem>?>(null)
    var mutualFundsOverride by mutableStateOf<List<MutualFundItem>?>(null)

    private val candleCache = ConcurrentHashMap<String, List<Candle>>()
    private val intradayCache = ConcurrentHashMap<String, List<Candle>>()
    private val technicalCache = ConcurrentHashMap<String, TechnicalInfo?>()
    private val floorsheetCache = ConcurrentHashMap<String, FloorsheetData?>()

    fun candles(symbol: String): List<Candle> =
        candleOverrides[symbol]
            ?: dbCandles(symbol, intraday = false)
            ?: candleCache.getOrPut(symbol) {
                readCandles("data/candles/$symbol.json")
            }

    private fun dbCandles(symbol: String, intraday: Boolean): List<Candle>? = runCatching {
        val rows = LocalDb.get().candles(symbol, intraday)
        rows.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun intraday(symbol: String): List<Candle> =
        intradayOverrides[symbol]
            ?: dbCandles(symbol, intraday = true)
            ?: intradayCache.getOrPut(symbol) {
                readCandles("data/intraday/$symbol.json")
            }

    fun technical(symbol: String): TechnicalInfo? {
        technicalOverrides[symbol]?.let { return it }
        technicalCache[symbol]?.let { return it }
        val obj = runCatching { JSONObject(readAsset("data/tools/technicals/$symbol.json")) }.getOrNull()
            ?: return null
        val info = TechnicalInfo(
            obj.str("symbol"), obj.str("name"), obj.str("date"),
            readArray(obj, "averages").map {
                Triple(it.str("name"), it.str("action"), it.dbl("value"))
            },
            readObjectMap(readObject(obj, "averageSummary")),
            readArray(obj, "oscillators").map {
                Triple(it.str("name"), it.str("action"), it.dbl("value"))
            },
            readObjectMap(readObject(obj, "oscillatorSummary")),
        )
        technicalCache[symbol] = info
        return info
    }

    fun floorsheet(symbol: String): FloorsheetData? {
        floorsheetOverrides[symbol]?.let { return it }
        dbFloorsheet(symbol)?.let { return it }
        floorsheetCache[symbol]?.let { return it }
        val obj = runCatching { JSONObject(readAsset("data/tools/floorsheets/$symbol.json")) }.getOrNull()
            ?: return null
        val data = FloorsheetData(
            obj.dbl("totalAmount"), obj.lng("totalQty"), obj.int("totalTrades"),
            readArray(obj, "trades").map {
                FloorsheetTrade(
                    it.lng("contractId"), it.str("buyerBrokerId"), it.str("sellerBrokerId"),
                    it.lng("quantity"), it.dbl("rate"), it.dbl("amount"),
                    it.str("buyerBrokerName"), it.str("sellerBrokerName"), it.str("time"),
                )
            },
        )
        floorsheetCache[symbol] = data
        return data
    }

    private fun dbFloorsheet(symbol: String): FloorsheetData? = runCatching {
        val db = LocalDb.get()
        val date = db.latestTradeDate()
        if (date.isBlank()) return null
        val trades = db.tradesForSymbol(symbol, date)
        if (trades.isEmpty()) return null
        FloorsheetData(
            totalAmount = trades.sumOf { it.amount },
            totalQty = trades.sumOf { it.qty },
            totalTrades = trades.size,
            trades = trades.map { t ->
                FloorsheetTrade(
                    contractId = t.contractId,
                    buyerBrokerId = t.buyerId.toString(),
                    sellerBrokerId = t.sellerId.toString(),
                    quantity = t.qty, rate = t.rate, amount = t.amount,
                    buyerBrokerName = t.buyerName, sellerBrokerName = t.sellerName,
                    time = t.time,
                )
            },
        )
    }.getOrNull()

    fun hasCandles(symbol: String): Boolean = candles(symbol).isNotEmpty()

    fun nepseCandles(): List<Candle> = candles("NEPSE")

    fun bankingCandles(): List<Candle> = candles("BANKING")

    fun latestCandle(symbol: String): Candle? = candles(symbol).lastOrNull()

    /** Distinct symbols that have a bundled latest-day floorsheet. */
    fun allFloorsheets(): List<Pair<String, FloorsheetData>> =
        floorsheetSymbols.mapNotNull { symbol -> floorsheet(symbol)?.let { symbol to it } }

    private fun breakoutRow(o: JSONObject) = BreakoutRow(
        o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"), o.str("sector"),
        o.dbl("ltp"), o.dbl("change"), o.dbl("changePercent"), o.str("signalDate"),
        o.int("daysAgo"), o.dbl("breakoutClose"), o.lng("volume"), o.lng("avgVolume20d"),
        o.dbl("volumeSurgePct"), o.dbl("turnover"), o.dbl("strength"), o.str("trend"),
        o.str("type"), o.dblOrNull("postBreakoutChangePct"), o.strOrNull("reversalPattern"),
        o.dblOrNull("support"), o.dblOrNull("resistance"),
    )

    private fun ranked(o: JSONObject, extras: List<Pair<String, String>> = emptyList()): RankedStock {
        val known = mutableSetOf("symbol", "name", "iconUrl", "ltp", "change", "changePercent", "sector", "badge")
        val auto = buildList {
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k in known) continue
                val v = if (o.isNull(k)) "" else o.opt(k).toString()
                if (v.isNotBlank() && v != "null") add(prettyKey(k) to v)
            }
        }
        return RankedStock(
            o.str("symbol"), o.str("name"), o.strOrNull("iconUrl"),
            if (o.has("ltp")) o.dbl("ltp") else o.dbl("close"),
            o.dbl("change"), o.dbl("changePercent"), o.str("sector"),
            o.strOrNull("badge"), (extras + auto).take(6),
        )
    }

    private fun prettyKey(key: String): String = key
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .replaceFirstChar { it.uppercase() }

    private fun readCandles(path: String): List<Candle> {
        val text = runCatching { readAsset(path) }.getOrNull() ?: return emptyList()
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.optJSONArray(i) ?: continue
            if (row.length() < 5) continue
            out.add(
                Candle(
                    time = row.optLong(0),
                    open = row.optDouble(1),
                    high = row.optDouble(2),
                    low = row.optDouble(3),
                    close = row.optDouble(4),
                    volume = if (row.length() > 5) row.optLong(5) else 0L,
                )
            )
        }
        return out.sortedBy { it.time }
    }

    private fun readAsset(path: String): String = ctx.assets.open(path).bufferedReader().use { it.readText() }

    private fun readArray(path: String): List<JSONObject> = jsonRows(JSONArray(readAsset(path)))

    private fun readArray(o: JSONObject, key: String): List<JSONObject> = jsonRows(o.optJSONArray(key) ?: JSONArray())

    private fun jsonRows(arr: JSONArray): List<JSONObject> {
        val out = ArrayList<JSONObject>(arr.length())
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(it) }
        return out
    }

    private fun readStrings(o: JSONObject, key: String): List<String> {
        val arr = o.optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }
    }

    private fun readStrings(path: String): List<String> {
        val arr = runCatching { JSONArray(readAsset(path)) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }
    }

    private fun readObject(path: String): JSONObject = JSONObject(readAsset(path))

    private fun readObject(o: JSONObject, key: String): JSONObject = o.optJSONObject(key) ?: JSONObject()

    private fun readObjectMap(o: JSONObject): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = o.optInt(k)
        }
        return out
    }

    private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")
    private fun JSONObject.strOrNull(key: String): String? = str(key).takeIf { it.isNotBlank() }
    private fun JSONObject.dbl(key: String): Double = if (isNull(key)) 0.0 else optDouble(key, 0.0)
    private fun JSONObject.dblOrNull(key: String): Double? = if (isNull(key) || !has(key)) null else optDouble(key)
    private fun JSONObject.lng(key: String): Long = if (isNull(key)) 0L else optLong(key, 0L)
    private fun JSONObject.int(key: String): Int = if (isNull(key)) 0 else optInt(key, 0)
    private fun JSONObject.bool(key: String): Boolean = optBoolean(key, false)
}

object ToolDataLoader {
    fun load(ctx: Context): ToolData = ToolData(ctx.applicationContext)
}
