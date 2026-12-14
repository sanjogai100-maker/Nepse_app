package com.anepse.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

const val CDN_BASE = "https://cdn.arthakendra.com/"

data class IndexItem(
    val name: String,
    val symbol: String,
    val value: Double,
    val change: Double,
    val changePercent: Double,
    val sector: String? = null,
)

data class Mover(
    val symbol: String,
    val name: String,
    val icon: String?,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
)

data class NewsItem(
    val id: Long,
    val title: String,
    val description: String,
    val imageUrl: String,
    val createdDate: String,
    val launchUrl: String,
    val reactionCount: Int,
    val commentCount: Int,
    val vendor: String = "",
) {
    /** Display source for the vendor slug carried by the bundled feed. */
    val sourceLabel: String
        get() = when (vendor) {
            "artha-sansar" -> "Artha Sansar"
            "artha-kendra" -> "Artha Kendra"
            "corporate-khabar" -> "Corporate Khabar"
            "google-news" -> "Google News"
            "merolagani" -> "Merolagani"
            "onlinekhabar" -> "Online Khabar"
            "ratopati" -> "Ratopati"
            "nepse" -> "NEPSE"
            "karobar" -> "Karobar Daily"
            "setopati" -> "Setopati"
            "baahrakhari" -> "Baahrakhari"
            else -> vendor.ifBlank { "Anepse" }
        }
}

data class Stock(
    val symbol: String,
    val name: String,
    val ltp: Double,
    val change: Double,
    val changePercent: Double,
    val iconUrl: String?,
    val sector: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val previousClose: Double,
    val turnover: Double,
    val volume: Long,
    val transactions: Long,
    val marketCap: Double,
    val eps: Double,
    val peRatio: Double,
    val bookValue: Double,
    val fiftyTwoWeekHigh: Double,
    val fiftyTwoWeekLow: Double,
    val oneYearYield: Double,
    val listedShares: Long,
    val publicShares: Long,
    val promoterShares: Long,
    val paidUpCapital: Double,
    val faceValue: Double,
    val instrumentType: String,
    val fiscalYear: String,
    val lastUpdatedTime: String,
)

data class Broker(
    val id: Int,
    val code: String,
    val name: String,
    val imageUrl: String?,
    val rating: Double,
    val ratings: Int,
    val turnover30: Double,
)

data class HomeData(
    val status: String,
    val statusTime: String,
    val totalTurnover: Double,
    val tradedShares: Double,
    val transactions: Double,
    val scrips: Double,
    val advanced: Int,
    val declined: Int,
    val unchanged: Int,
    val posCircuit: Int,
    val negCircuit: Int,
    val indices: List<IndexItem>,
    val subIndices: List<IndexItem>,
    val gainers: List<Mover>,
    val losers: List<Mover>,
    val turnoverLeaders: List<Mover>,
    val tradedLeaders: List<Mover>,
)

class AppData(
    home: HomeData,
    news: List<NewsItem>,
    stocks: List<Stock>,
    val brokers: List<Broker>,
    val chartPoints: List<Pair<Long, Double>>,
    val tools: ToolData,
    val stockDetails: StockDetailData,
) {
    // Mutable so a live backend sync (ApiSync) can overlay fresh quotes
    // onto the bundled snapshot without restarting the composition.
    var home by mutableStateOf(home)
    var stocks by mutableStateOf(stocks)
    var news by mutableStateOf(news)
    fun stock(symbol: String): Stock? = stocks.firstOrNull { it.symbol == symbol }
    fun stockRows(): List<RankedStock> = stocks.map {
        RankedStock(it.symbol, it.name, it.iconUrl, it.ltp, it.change, it.changePercent, it.sector)
    }
}

/** Keeps the Search screen's query alive when a result opens a stock detail. */
object SearchState {
    var query by mutableStateOf("")
}

/** Keeps the Services zone tab (All / Premium / Traders) across tool navigation. */
object ServicesState {
    var tab by mutableIntStateOf(0)
}

object DataLoader {

    fun load(ctx: Context): AppData {
        val homeJson = JSONObject(readAsset(ctx, "data/homepage.json"))
        val newsJson = JSONArray(readAsset(ctx, "data/news.json"))
        val stockJson = JSONArray(readAsset(ctx, "data/stocks.json"))
        val brokerJson = JSONArray(readAsset(ctx, "data/brokers.json"))
        val graphJson = JSONObject(readAsset(ctx, "data/nepseGraph.json"))

        val summary = homeJson.getJSONArray("marketSummary")
        fun summaryValue(name: String): Double {
            for (i in 0 until summary.length()) {
                val o = summary.getJSONObject(i)
                if (o.getString("name") == name) return o.getDouble("value")
            }
            return 0.0
        }

        val status = homeJson.getJSONObject("marketStatus")
        val stockSummary = homeJson.getJSONObject("stockSummary")
        val home = HomeData(
            status = status.getString("status"),
            statusTime = status.getString("time"),
            totalTurnover = summaryValue("Total Turnover Rs:"),
            tradedShares = summaryValue("Total Traded Shares"),
            transactions = summaryValue("Total Transactions"),
            scrips = summaryValue("Total Scrips Traded"),
            advanced = stockSummary.getInt("advanced"),
            declined = stockSummary.getInt("declined"),
            unchanged = stockSummary.getInt("unchanged"),
            posCircuit = stockSummary.getInt("positiveCircuit"),
            negCircuit = stockSummary.getInt("negativeCircuit"),
            indices = parseIndices(homeJson.getJSONArray("indices")),
            subIndices = parseIndices(homeJson.getJSONArray("subIndices")),
            gainers = parseMovers(homeJson.getJSONArray("topGainers")),
            losers = parseMovers(homeJson.getJSONArray("topLosers")),
            turnoverLeaders = parseMovers(homeJson.getJSONArray("topTurnover")),
            tradedLeaders = parseMovers(homeJson.getJSONArray("topTradedShares")),
        )

        val news = (0 until newsJson.length()).map { i ->
            val o = newsJson.getJSONObject(i)
            val e = o.optJSONObject("engagements")
            NewsItem(
                id = o.getLong("id"),
                title = o.getString("title"),
                description = o.optString("description", ""),
                imageUrl = o.optString("imageUrl", ""),
                createdDate = o.optString("createdDate", ""),
                launchUrl = o.optString("launchUrl", ""),
                reactionCount = e?.optInt("reactionCount", 0) ?: 0,
                commentCount = e?.optInt("commentCount", 0) ?: 0,
                vendor = o.optString("vendor", ""),
            )
        }

        val stocks = (0 until stockJson.length()).map { i ->
            val o = stockJson.getJSONObject(i)
            Stock(
                symbol = o.getString("symbol"),
                name = o.getString("name"),
                ltp = o.optDouble("ltp", 0.0),
                change = o.optDouble("change", 0.0),
                changePercent = o.optDouble("changePercent", 0.0),
                iconUrl = o.optString("iconUrl").takeIf { it.isNotBlank() },
                sector = o.optString("sector", ""),
                open = o.optDouble("open", 0.0),
                high = o.optDouble("high", 0.0),
                low = o.optDouble("low", 0.0),
                previousClose = o.optDouble("previousClose", 0.0),
                turnover = o.optDouble("turnover", 0.0),
                volume = o.optLong("volume", 0),
                transactions = o.optLong("transactions", 0),
                marketCap = o.optDouble("marketCap", 0.0),
                eps = o.optDouble("eps", 0.0),
                peRatio = o.optDouble("peRatio", 0.0),
                bookValue = o.optDouble("bookValue", 0.0),
                fiftyTwoWeekHigh = o.optDouble("fiftyTwoWeekHigh", 0.0),
                fiftyTwoWeekLow = o.optDouble("fiftyTwoWeekLow", 0.0),
                oneYearYield = o.optDouble("oneYearYield", 0.0),
                listedShares = o.optLong("listedShares", 0),
                publicShares = o.optLong("publicShares", 0),
                promoterShares = o.optLong("promoterShares", 0),
                paidUpCapital = o.optDouble("paidUpCapital", 0.0),
                faceValue = o.optDouble("faceValue", 0.0),
                instrumentType = o.optString("instrumentType", ""),
                fiscalYear = o.optString("fiscalYear", ""),
                lastUpdatedTime = o.optString("lastUpdatedTime", ""),
            )
        }

        val brokers = (0 until brokerJson.length()).map { i ->
            val o = brokerJson.getJSONObject(i)
            Broker(
                id = o.optInt("id"),
                code = o.optString("code"),
                name = o.optString("name"),
                imageUrl = o.optString("imageUrl").takeIf { it.isNotBlank() },
                rating = o.optDouble("averageRating", 0.0),
                ratings = o.optInt("totalRatings"),
                turnover30 = o.optDouble("thirtyDaysTurnover", 0.0),
            )
        }

        val pointsJson = graphJson.getJSONArray("points")
        val points = (0 until pointsJson.length()).map { i ->
            val p = pointsJson.getJSONArray(i)
            p.getLong(0) to p.getDouble(1)
        }

        return AppData(
            home, news, stocks, brokers, points,
            ToolDataLoader.load(ctx),
            StockDetailDataLoader.load(ctx),
        )
    }

    private fun parseIndices(arr: JSONArray): List<IndexItem> = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        IndexItem(
            name = o.getString("name"),
            symbol = o.getString("symbol"),
            value = o.optDouble("currentValue", 0.0),
            change = o.optDouble("change", 0.0),
            changePercent = o.optDouble("changePercent", 0.0),
            sector = if (o.isNull("sector")) null else o.optString("sector"),
        )
    }

    private fun parseMovers(arr: JSONArray): List<Mover> = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        Mover(
            symbol = o.getString("symbol"),
            name = o.getString("name"),
            icon = o.optString("icon").takeIf { it.isNotBlank() },
            ltp = o.optDouble("lastTradedPrice", 0.0),
            change = o.optDouble("change", 0.0),
            changePercent = o.optDouble("changePercent", 0.0),
        )
    }

    private fun readAsset(ctx: Context, path: String): String =
        ctx.assets.open(path).bufferedReader().use { it.readText() }
}

object Fmt {
    private val timeFmt = DateTimeFormatter.ofPattern("EEE, MMM d h:mm:ss a", Locale.US)
    private val dayFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

    fun indexTime(iso: String): String = runCatching {
        Instant.parse(iso).atZone(ZoneOffset.UTC).format(timeFmt)
    }.getOrDefault(iso)

    fun day(iso: String): String = runCatching {
        Instant.parse(iso).atZone(ZoneId.systemDefault()).format(dayFmt)
    }.getOrDefault(iso)

    fun num(v: Double, decimals: Int = 2): String {
        val format = if (decimals == 0) "%,.0f" else "%,.${decimals}f"
        return String.format(Locale.US, format, v)
    }

    fun trim(v: Double, decimals: Int = 2): String {
        val s = String.format(Locale.US, "%,.${decimals}f", v)
        return if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s
    }

    fun signed(v: Double, decimals: Int = 2): String {
        val formatted = num(kotlin.math.abs(v), decimals)
        return if (v > 0) "+$formatted" else if (v < 0) "-$formatted" else "0.00"
    }

    fun percent(v: Double): String {
        val s = String.format(Locale.US, "%.2f", v)
        return if (v > 0) "+$s" else s
    }

    /** Full rupees in the Indian digit grouping used by NEPSE/Anepse. */
    fun indian(v: Double, decimals: Int = 0): String {
        val negative = v < 0
        val a = kotlin.math.abs(v)
        val whole = kotlin.math.floor(a).toLong()
        val digits = whole.toString()
        val grouped = if (digits.length <= 3) digits else {
            val last3 = digits.takeLast(3)
            val rest = digits.dropLast(3)
            val parts = ArrayList<String>()
            var end = rest.length
            while (end > 0) {
                val start = kotlin.math.max(0, end - 2)
                parts.add(0, rest.substring(start, end))
                end = start
            }
            parts.joinToString(",") + "," + last3
        }
        val fraction = if (decimals > 0) {
            val raw = String.format(Locale.US, "%.${decimals}f", a - whole)
            raw.substring(1)
        } else ""
        return (if (negative) "-" else "") + grouped + fraction
    }

    fun indianTrim(v: Double, decimals: Int = 2): String {
        val s = indian(v, decimals)
        return if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s
    }

    /** Compact Nepali units: Kharab, Arba, Crore, Lakh. */
    fun nepaliMoney(v: Double): String {
        val sign = if (v < 0) "-" else ""
        val a = kotlin.math.abs(v)
        return when {
            a >= 100_000_000_000 -> sign + String.format(Locale.US, "%.2f Kharab", a / 100_000_000_000)
            a >= 1_000_000_000 -> sign + String.format(Locale.US, "%.2f Arba", a / 1_000_000_000)
            a >= 10_000_000 -> sign + String.format(Locale.US, "%.2f Crore", a / 10_000_000)
            a >= 100_000 -> sign + String.format(Locale.US, "%.2f Lakh", a / 100_000)
            else -> trim(v, 2)
        }
    }

    fun compactMoney(v: Double): String {
        val sign = if (v < 0) "-" else ""
        val a = kotlin.math.abs(v)
        return when {
            a >= 1_000_000_000 -> sign + String.format(Locale.US, "%.2f Arba", a / 1_000_000_000)
            a >= 10_000_000 -> sign + String.format(Locale.US, "%.2f Cr", a / 10_000_000)
            a >= 100_000 -> sign + String.format(Locale.US, "%.2f Lkh", a / 100_000)
            else -> num(v)
        }
    }

    fun compactShares(v: Double): String {
        val sign = if (v < 0) "-" else ""
        val a = kotlin.math.abs(v)
        return when {
            a >= 1_000_000 -> sign + String.format(Locale.US, "%.2fM", a / 1_000_000)
            a >= 1_000 -> sign + String.format(Locale.US, "%.1fK", a / 1_000)
            else -> num(v, 0)
        }
    }

    fun ago(iso: String): String = runCatching {
        val then = Instant.parse(iso)
        val minutes = Duration.between(then, Instant.now()).toMinutes()
        when {
            minutes < 1 -> "just now"
            minutes < 60 -> "$minutes minutes ago"
            minutes < 120 -> "an hour ago"
            minutes < 1440 -> "${minutes / 60} hours ago"
            minutes < 2880 -> "1 day ago"
            else -> "${minutes / 1440} days ago"
        }
    }.getOrDefault("")

    fun iconUrl(path: String?): String? =
        path?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("http")) it else CDN_BASE + it }

    private val stockTimeFmt = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)
    private val shortTimeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun stockTime(iso: String): String {
        if (iso.isBlank()) return ""
        return runCatching {
            LocalDateTime.parse(iso).format(stockTimeFmt)
        }.getOrElse {
            runCatching {
                Instant.parse(iso).atZone(ZoneId.of("Asia/Kathmandu")).format(stockTimeFmt)
            }.getOrDefault("")
        }
    }

    fun shortTime(seconds: Long): String =
        Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).format(shortTimeFmt)

    private val historyDateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val dividendDateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
    private val signalDateFmt = DateTimeFormatter.ofPattern("MMM d, hh:mm a", Locale.US)

    /** "2026-12-11" -> "Dec 11, 2026" */
    fun historyDate(iso: String): String = runCatching {
        LocalDate.parse(iso.take(10)).format(historyDateFmt)
    }.getOrDefault(iso)

    /** "2026-09-07" -> "7 Sep 2026" */
    fun dividendDate(iso: String): String = runCatching {
        LocalDate.parse(iso.take(10)).format(dividendDateFmt)
    }.getOrDefault(if (iso.isBlank()) "—" else iso)

    /** Broker signal timestamps arrive without a zone suffix. */
    fun signalTime(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            LocalDateTime.parse(raw.take(19)).format(signalDateFmt)
        }.getOrElse {
            runCatching {
                Instant.parse(raw).atZone(ZoneId.of("Asia/Kathmandu")).format(signalDateFmt)
            }.getOrDefault(raw)
        }
    }

    fun articleDate(raw: String): String {
        if (raw.isBlank()) return ""
        val first = raw.substringBefore(',').trim()
        return runCatching {
            LocalDate.parse(first).format(historyDateFmt)
        }.getOrElse { raw }
    }
}

// ---------------------------------------------------------------------------
// Local, account-free state. The clone starts with every feature unlocked and
// keeps user-created items in memory for the session.
// ---------------------------------------------------------------------------

object LocalStores {
    private lateinit var prefs: SharedPreferences

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.getSharedPreferences("anepse_local", Context.MODE_PRIVATE)
        WatchlistStore.restore(prefs.getString("watchlist", null))
        PortfolioStore.restore(prefs.getString("portfolios", null))
        NotesStore.restore(prefs.getString("notes", null))
        AlertStore.restore(prefs.getString("alerts", null))
        SettingsStore.restore(prefs.getString("settings", null))
        CommunityStore.restore(prefs.getString("community", null))
    }

    fun save(key: String, value: String) {
        if (::prefs.isInitialized) prefs.edit().putString(key, value).apply()
    }

    fun clearAll() {
        if (::prefs.isInitialized) prefs.edit().clear().apply()
    }
}

object WatchlistStore {
    private const val KEY = "watchlist"
    val symbols = mutableStateListOf<String>()

    fun toggle(symbol: String) {
        if (!symbols.remove(symbol)) symbols.add(symbol)
        persist()
    }

    fun contains(symbol: String): Boolean = symbols.contains(symbol)

    fun clear() {
        symbols.clear()
        persist()
    }

    fun restore(raw: String?) {
        symbols.clear()
        if (raw.isNullOrBlank()) return
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                array.optString(i).takeIf { it.isNotBlank() }?.let { symbols.add(it) }
            }
        }
    }

    private fun persist() = LocalStores.save(KEY, JSONArray(symbols.toList()).toString())
}

data class Portfolio(
    val name: String,
    val symbol: String,
    val quantity: Double,
    val buyPrice: Double,
)

object PortfolioStore {
    private const val KEY = "portfolios"
    val items = mutableStateListOf<Portfolio>()

    fun add(portfolio: Portfolio) {
        items.add(portfolio)
        persist()
    }

    fun clear() {
        items.clear()
        persist()
    }

    fun restore(raw: String?) {
        items.clear()
        if (raw.isNullOrBlank()) return
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val symbol = o.optString("symbol")
                if (symbol.isBlank()) continue
                items.add(
                    Portfolio(
                        o.optString("name", symbol),
                        symbol,
                        o.optDouble("quantity", 0.0),
                        o.optDouble("buyPrice", 0.0),
                    )
                )
            }
        }
    }

    private fun persist() {
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject()
                    .put("name", it.name)
                    .put("symbol", it.symbol)
                    .put("quantity", it.quantity)
                    .put("buyPrice", it.buyPrice)
            )
        }
        LocalStores.save(KEY, array.toString())
    }
}

data class Note(val id: Long, val text: String)

object NotesStore {
    private const val KEY = "notes"
    val items = mutableStateListOf<Note>()
    private var nextId = 1L

    fun add(text: String) {
        if (text.isNotBlank()) {
            items.add(0, Note(nextId++, text.trim()))
            persist()
        }
    }

    fun remove(note: Note) {
        items.remove(note)
        persist()
    }

    fun clear() {
        items.clear()
        persist()
    }

    fun restore(raw: String?) {
        items.clear()
        nextId = 1L
        if (raw.isNullOrBlank()) return
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                val text = o.optString("text")
                if (text.isBlank()) continue
                items.add(Note(id, text))
                if (id >= nextId) nextId = id + 1
            }
        }
    }

    private fun persist() {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text)) }
        LocalStores.save(KEY, array.toString())
    }
}

data class PriceAlert(val symbol: String, val price: Double)

object AlertStore {
    private const val KEY = "alerts"
    val items = mutableStateListOf<PriceAlert>()

    fun add(symbol: String, price: Double) {
        if (symbol.isNotBlank() && price > 0) {
            items.add(PriceAlert(symbol.trim().uppercase(), price))
            persist()
        }
    }

    fun remove(alert: PriceAlert) {
        items.remove(alert)
        persist()
    }

    fun clear() {
        items.clear()
        persist()
    }

    fun restore(raw: String?) {
        items.clear()
        if (raw.isNullOrBlank()) return
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val symbol = o.optString("symbol")
                val price = o.optDouble("price", 0.0)
                if (symbol.isNotBlank() && price > 0) items.add(PriceAlert(symbol, price))
            }
        }
    }

    private fun persist() {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("symbol", it.symbol).put("price", it.price)) }
        LocalStores.save(KEY, array.toString())
    }
}

/** Persisted settings switches (previously session-only). */
object SettingsStore {
    private const val KEY = "settings"
    var priceAlerts by mutableStateOf(true)
        private set
    var newsAlerts by mutableStateOf(true)
        private set
    var marketReminder by mutableStateOf(false)
        private set

    fun updatePriceAlerts(v: Boolean) { priceAlerts = v; persist() }
    fun updateNewsAlerts(v: Boolean) { newsAlerts = v; persist() }
    fun updateMarketReminder(v: Boolean) { marketReminder = v; persist() }

    fun restore(raw: String?) {
        if (raw.isNullOrBlank()) return
        runCatching {
            val o = JSONObject(raw)
            priceAlerts = o.optBoolean("priceAlerts", true)
            newsAlerts = o.optBoolean("newsAlerts", true)
            marketReminder = o.optBoolean("marketReminder", false)
        }
    }

    private fun persist() {
        LocalStores.save(
            KEY,
            JSONObject()
                .put("priceAlerts", priceAlerts)
                .put("newsAlerts", newsAlerts)
                .put("marketReminder", marketReminder)
                .toString(),
        )
    }
}

data class ForumPost(
    val id: Long,
    val title: String,
    val body: String,
    val author: String,
    val createdAt: Long,
    val reactions: Int = 0,
    val comments: List<ForumComment> = emptyList(),
)

data class ForumComment(val author: String, val body: String, val createdAt: Long)

data class ChatMessage(val id: Long, val author: String, val body: String, val createdAt: Long)

/**
 * Local-only community state behind Group Chat / Discussion Forum.
 * The original app's forum (Khula Manch) is account-backed; this clone has
 * no accounts, so posts and chat live on-device and persist locally.
 */
object CommunityStore {
    private const val KEY = "community"
    val posts = mutableStateListOf<ForumPost>()
    val chat = mutableStateListOf<ChatMessage>()
    private var nextPostId = 1L
    private var nextChatId = 1L

    fun addPost(title: String, body: String, author: String) {
        if (title.isBlank()) return
        posts.add(
            0,
            ForumPost(
                id = nextPostId++,
                title = title.trim(),
                body = body.trim(),
                author = author.ifBlank { "You" },
                createdAt = System.currentTimeMillis(),
            ),
        )
        persist()
    }

    fun react(postId: Long) {
        val idx = posts.indexOfFirst { it.id == postId }
        if (idx < 0) return
        val p = posts[idx]
        posts[idx] = p.copy(reactions = p.reactions + 1)
        persist()
    }

    fun addComment(postId: Long, author: String, body: String) {
        if (body.isBlank()) return
        val idx = posts.indexOfFirst { it.id == postId }
        if (idx < 0) return
        val p = posts[idx]
        posts[idx] = p.copy(
            comments = p.comments + ForumComment(
                author.ifBlank { "You" }, body.trim(), System.currentTimeMillis(),
            ),
        )
        persist()
    }

    fun removePost(postId: Long) {
        posts.removeAll { it.id == postId }
        persist()
    }

    fun addChat(author: String, body: String) {
        if (body.isBlank()) return
        chat.add(
            ChatMessage(
                id = nextChatId++,
                author = author.ifBlank { "You" },
                body = body.trim(),
                createdAt = System.currentTimeMillis(),
            ),
        )
        persist()
    }

    fun restore(raw: String?) {
        posts.clear()
        chat.clear()
        if (raw.isNullOrBlank()) return
        runCatching {
            val root = JSONObject(raw)
            val postArr = root.optJSONArray("posts")
            if (postArr != null) {
                for (i in 0 until postArr.length()) {
                    val o = postArr.optJSONObject(i) ?: continue
                    val comments = mutableListOf<ForumComment>()
                    val cArr = o.optJSONArray("comments")
                    if (cArr != null) {
                        for (j in 0 until cArr.length()) {
                            val c = cArr.optJSONObject(j) ?: continue
                            comments.add(
                                ForumComment(
                                    c.optString("author", "You"),
                                    c.optString("body"),
                                    c.optLong("createdAt"),
                                ),
                            )
                        }
                    }
                    val id = o.optLong("id", 0L)
                    posts.add(
                        ForumPost(
                            id = id,
                            title = o.optString("title"),
                            body = o.optString("body"),
                            author = o.optString("author", "You"),
                            createdAt = o.optLong("createdAt"),
                            reactions = o.optInt("reactions", 0),
                            comments = comments,
                        ),
                    )
                    if (id >= nextPostId) nextPostId = id + 1
                }
            }
            val chatArr = root.optJSONArray("chat")
            if (chatArr != null) {
                for (i in 0 until chatArr.length()) {
                    val o = chatArr.optJSONObject(i) ?: continue
                    val id = o.optLong("id", 0L)
                    chat.add(
                        ChatMessage(
                            id,
                            o.optString("author", "You"),
                            o.optString("body"),
                            o.optLong("createdAt"),
                        ),
                    )
                    if (id >= nextChatId) nextChatId = id + 1
                }
            }
        }
    }

    private fun persist() {
        val postArr = JSONArray()
        posts.forEach { p ->
            val cArr = JSONArray()
            p.comments.forEach {
                cArr.put(
                    JSONObject().put("author", it.author).put("body", it.body).put("createdAt", it.createdAt),
                )
            }
            postArr.put(
                JSONObject()
                    .put("id", p.id).put("title", p.title).put("body", p.body)
                    .put("author", p.author).put("createdAt", p.createdAt)
                    .put("reactions", p.reactions).put("comments", cArr),
            )
        }
        val chatArr = JSONArray()
        chat.forEach {
            chatArr.put(
                JSONObject().put("id", it.id).put("author", it.author).put("body", it.body).put("createdAt", it.createdAt),
            )
        }
        LocalStores.save(KEY, JSONObject().put("posts", postArr).put("chat", chatArr).toString())
    }
}
