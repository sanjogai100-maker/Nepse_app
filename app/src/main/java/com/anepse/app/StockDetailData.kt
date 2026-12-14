package com.anepse.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------------------
// Stock-detail data bundled from the same public endpoints the original app
// uses. Keeping it in one place means the detail tabs stay fully functional
// offline and can later be swapped to the Go API without changing the UI.
// ---------------------------------------------------------------------------

data class GeneralInfo(
    val marketCap: Double = 0.0,
    val floatCap: Double = 0.0,
    val paidUpCapital: Double = 0.0,
    val faceValue: Double = 0.0,
    val high52: Double = 0.0,
    val high52Adj: Double = 0.0,
    val low52: Double = 0.0,
    val low52Adj: Double = 0.0,
    val avg120: Double = 0.0,
    val avg120Adj: Double = 0.0,
    val avg180: Double = 0.0,
    val avg180Adj: Double = 0.0,
    val allTimeHigh: Double = 0.0,
    val allTimeHighDate: String = "",
    val allTimeHighAdj: Double = 0.0,
    val allTimeHighAdjDate: String = "",
    val allTimeLow: Double = 0.0,
    val allTimeLowDate: String = "",
    val allTimeLowAdj: Double = 0.0,
    val allTimeLowAdjDate: String = "",
    val listingDate: String = "",
    val unlockingDate: String = "",
    val description: String = "",
)

data class FundamentalQuarter(
    val fiscalYear: String,
    val quarter: String,
    val values: Map<String, Double>,
) {
    val label: String get() = "$fiscalYear $quarter"
}

data class DailyPrice(
    val date: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long,
    val changePercent: Double,
    val turnover: Double,
    val transactions: Long,
    val averageTradedPrice: Double,
)

data class SignalEvent(
    val code: String,
    val title: String,
    val description: String,
    val category: String,
    val severity: String,
    val badgeType: String,
    val sessionDate: String,
    val createdDate: String,
)

data class StockSignals(
    val sessionDate: String,
    val bullish: Int,
    val bearish: Int,
    val events: List<SignalEvent>,
)

data class ArticleItem(
    val title: String,
    val url: String,
    val thumbnailUrl: String = "",
    val overview: String = "",
    val date: String,
)

class StockDetailData(private val ctx: Context) {

    val general: Map<String, GeneralInfo> by lazy {
        readObjectMap("data/stock_details/general_info.json") { o ->
            GeneralInfo(
                marketCap = o.dbl("marketCap"),
                floatCap = o.dbl("floatCap"),
                paidUpCapital = o.dbl("paidUpCapital"),
                faceValue = o.dbl("faceValue"),
                high52 = o.dbl("fiftyTwoWeekHigh"),
                high52Adj = o.dbl("fiftyTwoWeekHighAdj"),
                low52 = o.dbl("fiftyTwoWeekLow"),
                low52Adj = o.dbl("fiftyTwoWeekLowAdj"),
                avg120 = o.dbl("average120Days"),
                avg120Adj = o.dbl("average120DaysAdj"),
                avg180 = o.dbl("average180Days"),
                avg180Adj = o.dbl("average180DaysAdj"),
                allTimeHigh = o.dbl("allTimeHigh"),
                allTimeHighDate = o.str("allTimeHighDate"),
                allTimeHighAdj = o.dbl("allTimeHighAdj"),
                allTimeHighAdjDate = o.str("allTimeHighAdjDate"),
                allTimeLow = o.dbl("allTimeLow"),
                allTimeLowDate = o.str("allTimeLowDate"),
                allTimeLowAdj = o.dbl("allTimeLowAdj"),
                allTimeLowAdjDate = o.str("allTimeLowAdjDate"),
                listingDate = o.str("listingDate"),
                unlockingDate = o.str("unlockingDate"),
                description = o.str("description"),
            )
        }
    }

    val fundamentals: Map<String, List<FundamentalQuarter>> by lazy {
        readArrayMap("data/stock_details/fundamentals.json") { arr ->
            val out = ArrayList<FundamentalQuarter>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val valuesJson = o.optJSONObject("values") ?: JSONObject()
                val values = LinkedHashMap<String, Double>()
                val keys = valuesJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (!valuesJson.isNull(key)) values[key] = valuesJson.optDouble(key, 0.0)
                }
                if (values.isEmpty()) continue
                out.add(
                    FundamentalQuarter(
                        fiscalYear = o.str("fiscalYear"),
                        quarter = o.str("quarter"),
                        values = values,
                    )
                )
            }
            out
        }
    }

    val priceHistory: Map<String, List<DailyPrice>> by lazy {
        readArrayMap("data/stock_details/price_history.json") { arr ->
            val out = ArrayList<DailyPrice>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    DailyPrice(
                        date = o.str("date"),
                        open = o.dbl("open"),
                        high = o.dbl("high"),
                        low = o.dbl("low"),
                        close = o.dbl("close"),
                        volume = o.lng("volume"),
                        changePercent = o.dbl("changePercent"),
                        turnover = o.dbl("turnover"),
                        transactions = o.lng("transactions"),
                        averageTradedPrice = o.dbl("averageTradedPrice"),
                    )
                )
            }
            out
        }
    }

    val signals: Map<String, StockSignals> by lazy {
        readObjectMap("data/stock_details/signals.json") { o ->
            val eventsJson = o.optJSONArray("events")
            val events = ArrayList<SignalEvent>()
            if (eventsJson != null) {
                for (i in 0 until eventsJson.length()) {
                    val e = eventsJson.optJSONObject(i) ?: continue
                    events.add(
                        SignalEvent(
                            code = e.str("code"),
                            title = e.str("title"),
                            description = e.str("description"),
                            category = e.str("category"),
                            severity = e.str("severity"),
                            badgeType = e.str("badgeType"),
                            sessionDate = e.str("sessionDate"),
                            createdDate = e.str("createdDate"),
                        )
                    )
                }
            }
            StockSignals(
                sessionDate = o.str("sessionDate"),
                bullish = o.optInt("bullish"),
                bearish = o.optInt("bearish"),
                events = events,
            )
        }
    }

    val companyNews: Map<String, List<ArticleItem>> by lazy {
        readArticleMap("data/stock_details/company_news.json")
    }

    val announcements: Map<String, List<ArticleItem>> by lazy {
        readArticleMap("data/stock_details/announcements.json")
    }

    val financialReports: Map<String, List<ArticleItem>> by lazy {
        readArticleMap("data/stock_details/financial_reports.json")
    }

    fun general(symbol: String): GeneralInfo? = dbGeneral(symbol) ?: general[symbol]

    fun fundamentals(symbol: String): List<FundamentalQuarter> =
        dbFundamentals(symbol) ?: fundamentals[symbol].orEmpty()

    private fun dbGeneral(symbol: String): GeneralInfo? = runCatching {
        val raw = LocalDb.get().getSection(symbol, "general_info") ?: return null
        val o = JSONObject(raw)
        GeneralInfo(
            marketCap = o.dbl("marketCap"),
            floatCap = o.dbl("floatCap"),
            paidUpCapital = o.dbl("paidUpCapital"),
            faceValue = o.dbl("faceValue"),
            high52 = o.dbl("fiftyTwoWeekHigh"),
            high52Adj = o.dbl("fiftyTwoWeekHighAdj"),
            low52 = o.dbl("fiftyTwoWeekLow"),
            low52Adj = o.dbl("fiftyTwoWeekLowAdj"),
            avg120 = o.dbl("average120Days"),
            avg120Adj = o.dbl("average120DaysAdj"),
            avg180 = o.dbl("average180Days"),
            avg180Adj = o.dbl("average180DaysAdj"),
            allTimeHigh = o.dbl("allTimeHigh"),
            allTimeHighDate = o.str("allTimeHighDate"),
            allTimeHighAdj = o.dbl("allTimeHighAdj"),
            allTimeHighAdjDate = o.str("allTimeHighAdjDate"),
            allTimeLow = o.dbl("allTimeLow"),
            allTimeLowDate = o.str("allTimeLowDate"),
            allTimeLowAdj = o.dbl("allTimeLowAdj"),
            allTimeLowAdjDate = o.str("allTimeLowAdjDate"),
            listingDate = o.str("listingDate"),
            unlockingDate = o.str("unlockingDate"),
            description = o.str("description"),
        )
    }.getOrNull()

    private fun dbFundamentals(symbol: String): List<FundamentalQuarter>? = runCatching {
        val raw = LocalDb.get().getSection(symbol, "fundamentals") ?: return null
        val arr = JSONArray(raw)
        val out = ArrayList<FundamentalQuarter>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val valuesJson = o.optJSONObject("values") ?: JSONObject()
            val values = LinkedHashMap<String, Double>()
            val keys = valuesJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!valuesJson.isNull(key)) values[key] = valuesJson.optDouble(key, 0.0)
            }
            if (values.isEmpty()) continue
            out.add(
                FundamentalQuarter(
                    fiscalYear = o.str("fiscalYear"),
                    quarter = o.str("quarter"),
                    values = values,
                ),
            )
        }
        out.takeIf { it.isNotEmpty() }
    }.getOrNull()
    fun priceHistory(symbol: String): List<DailyPrice> = priceHistory[symbol].orEmpty()
    fun signals(symbol: String): StockSignals? = signals[symbol]
    fun companyNews(symbol: String): List<ArticleItem> = companyNews[symbol].orEmpty()
    fun announcements(symbol: String): List<ArticleItem> = announcements[symbol].orEmpty()
    fun financialReports(symbol: String): List<ArticleItem> = financialReports[symbol].orEmpty()

    private fun readArticleMap(path: String): Map<String, List<ArticleItem>> =
        readArrayMap(path) { arr ->
            val out = ArrayList<ArticleItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    ArticleItem(
                        title = o.str("title"),
                        url = o.str("url"),
                        thumbnailUrl = o.str("thumbnailUrl"),
                        overview = o.str("overview"),
                        date = o.str("date"),
                    )
                )
            }
            out
        }

    private fun <T> readObjectMap(path: String, parse: (JSONObject) -> T): Map<String, T> {
        val text = readAssetText(path) ?: return emptyMap()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, T>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = root.optJSONObject(key) ?: continue
            out[key] = parse(value)
        }
        return out
    }

    private fun <T> readArrayMap(path: String, parse: (JSONArray) -> T): Map<String, T> {
        val text = readAssetText(path) ?: return emptyMap()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, T>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = root.optJSONArray(key) ?: continue
            out[key] = parse(value)
        }
        return out
    }

    private fun readAssetText(path: String): String? = runCatching {
        ctx.assets.open(path).bufferedReader().use { it.readText() }
    }.getOrNull()

    private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")
    private fun JSONObject.dbl(key: String): Double = if (isNull(key)) 0.0 else optDouble(key, 0.0)
    private fun JSONObject.lng(key: String): Long = if (isNull(key)) 0L else optLong(key, 0L)
}

object StockDetailDataLoader {
    fun load(ctx: Context): StockDetailData = StockDetailData(ctx.applicationContext)
}
