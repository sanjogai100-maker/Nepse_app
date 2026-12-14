package com.anepse.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Direct public-data fetches (the aggregator endpoints the original app
 * uses), cached in LocalDb fixtures/sections. Everything here is
 * best-effort: bundled assets remain the fallback, so the app works fully
 * offline and simply gets fresher wherever the network allows.
 */
object PublicData {

    private const val anepseBase = "https://sharehubnepal.com/data/api/v1"
    private const val newsBase = "https://api.nepsesharehub.com/news"
    private val ua = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 Chrome/120 Safari/537.36"

    private suspend fun fetchText(url: String, readMs: Int = 20_000): String? = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = readMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Referer", "https://charts.nepsesharehub.com/")
            }
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
            conn.disconnect()
            body?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    /** Unwrap the aggregator envelope: {success,data:{content}|data:[...]} or bare array. */
    fun unwrapArray(text: String): JSONArray? {
        val root = runCatching { org.json.JSONTokener(text).nextValue() }.getOrNull() ?: return null
        return when (root) {
            is JSONArray -> root
            is JSONObject -> {
                val data = root.opt("data") ?: return null
                when (data) {
                    is JSONArray -> data
                    is JSONObject -> data.optJSONArray("content") ?: JSONArray()
                    else -> JSONArray()
                }
            }
            else -> null
        }
    }

    fun unwrapObject(text: String): JSONObject? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        return root.optJSONObject("data") ?: root
    }

    private fun db(): LocalDb? = runCatching { LocalDb.get() }.getOrNull()

    /** Cached-or-network array for [key]; falls back to [assetArray] when both miss. */
    suspend fun cachedArray(
        ctx: Context,
        key: String,
        url: String,
        maxAgeMs: Long = 6 * 3600_000L,
        assetArray: () -> JSONArray? = { null },
    ): JSONArray? {
        val store = db()
        val cached = store?.getFixture(key)
        val fresh = cached != null && store != null &&
            (System.currentTimeMillis() - store.fixtureTime(key) < maxAgeMs)
        if (fresh && cached != null) {
            unwrapArray(cached)?.let { return it }
        }
        val text = fetchText(url)
        if (text != null) {
            val arr = unwrapArray(text)
            if (arr != null) {
                store?.putFixture(key, text)
                return arr
            }
            // Non-envelope payloads (e.g. economy objects) still cache raw.
            store?.putFixture(key, text)
        }
        if (cached != null) unwrapArray(cached)?.let { return it }
        return assetArray()
    }

    suspend fun refreshAll(app: AppData, ctx: Context) {
        runCatching { refreshNews(app) }
        runCatching { refreshDividends(app) }
        runCatching { refreshBrokers(app) }
        runCatching {
            refreshIpoSets(ctx)
            pendingIpo?.let { app.tools.ipoOverride = it }
            pendingMergers?.let { app.tools.mergersOverride = it }
            pendingMutualFunds?.let { app.tools.mutualFundsOverride = it }
        }
        runCatching { refreshEconomy(ctx) }
        val symbols = (WatchlistStore.symbols + PortfolioStore.items.map { it.symbol }).distinct().take(12)
        for (symbol in symbols) {
            runCatching { refreshGeneralInfo(symbol) }
            runCatching { refreshFundamentals(symbol) }
        }
        runCatching { refreshGeneralInfoBulk() }
        // Also refresh the hero stock's fundamentals for FundPro/Compare freshness.
        if (symbols.isEmpty()) {
            runCatching { refreshGeneralInfo("NABIL") }
        }
    }

    // ---------- news ----------

    fun parseNewsArray(arr: JSONArray, vendor: String): List<NewsItem> {
        val out = ArrayList<NewsItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            // Live shape: {title, newsUrl, thumbnailUrl, newsOverView, publishedDate}
            // Bundled shape: {id,title,description,imageUrl,createdDate,launchUrl,vendor,engagements}
            val title = o.optString("title")
            if (title.isBlank()) continue
            val isLive = o.has("newsUrl")
            val description = if (isLive) stripHtml(o.optString("newsOverView")) else o.optString("description")
            val engagements = if (isLive) null else o.optJSONObject("engagements")
            out.add(
                NewsItem(
                    id = if (isLive) -(title.hashCode().toLong()) else o.optLong("id", 0L),
                    title = title,
                    description = description,
                    imageUrl = if (isLive) o.optString("thumbnailUrl") else o.optString("imageUrl"),
                    createdDate = if (isLive) o.optString("publishedDate") else o.optString("createdDate"),
                    launchUrl = if (isLive) o.optString("newsUrl") else o.optString("launchUrl"),
                    reactionCount = engagements?.optInt("reactionCount", 0) ?: 0,
                    commentCount = engagements?.optInt("commentCount", 0) ?: 0,
                    vendor = if (isLive) vendor else o.optString("vendor", vendor),
                ),
            )
        }
        return out
    }

    suspend fun fetchNewsVendor(vendor: String): List<NewsItem> {
        val store = db()
        val key = "news-$vendor"
        val cached = store?.getFixture(key)
        if (cached != null && store != null &&
            System.currentTimeMillis() - store.fixtureTime(key) < 3600_000L
        ) {
            runCatching { JSONArray(cached) }.getOrNull()?.let { return parseNewsArray(it, vendor) }
        }
        val text = fetchText("$newsBase/$vendor") ?: run {
            // fall back to stale cache
            return cached?.let { runCatching { JSONArray(it) }.getOrNull()?.let { a -> parseNewsArray(a, vendor) } }
                ?: emptyList()
        }
        store?.putFixture(key, text)
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return parseNewsArray(arr, vendor)
    }

    suspend fun refreshNews(app: AppData) {
        val fetched = ArrayList<NewsItem>()
        for (vendor in listOf("artha-sansar", "artha-kendra", "corporate-khabar")) {
            fetched.addAll(fetchNewsVendor(vendor))
        }
        runCatching { fetched.addAll(fetchGoogleNews()) }
        runCatching { fetched.addAll(fetchMerolagani()) }
        runCatching { fetched.addAll(fetchOnlineKhabarBusiness()) }
        runCatching { fetched.addAll(fetchRatopati()) }
        runCatching { fetched.addAll(fetchNepseCompanyNews()) }
        runCatching { fetched.addAll(fetchNepseAlerts()) }
        runCatching { fetched.addAll(fetchKarobar()) }
        runCatching { fetched.addAll(fetchSetopati()) }
        runCatching { fetched.addAll(fetchBaahrakhari()) }
        if (fetched.isEmpty()) return
        val merged = (fetched + app.news)
            .distinctBy { it.title }
            .sortedByDescending { it.createdDate }
        app.news = merged
        runCatching { NewsAlerts.scan(app) }
    }

    private fun stripHtml(s: String): String {
        val noTags = s.replace(Regex("<[^>]*>"), " ")
        val out = noTags.replace("&nbsp;", " ").replace("&amp;", "&").trim()
        return if (out.length > 300) out.substring(0, 300) + "…" else out
    }

    // ---------- dividends / brokers ----------

    suspend fun refreshDividends(app: AppData) {
        val text = fetchText("$anepseBase/dividend?page=1&size=200") ?: return
        val arr = unwrapArray(text) ?: return
        db()?.putFixture("dividends", text)
        val items = ArrayList<DividendItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            items.add(
                DividendItem(
                    symbol = o.optString("symbol"), name = o.optString("name"),
                    iconUrl = o.optString("iconUrl").takeIf { it.isNotBlank() },
                    bonus = o.optDouble("bonus", 0.0), cash = o.optDouble("cash", 0.0),
                    total = o.optDouble("total", 0.0), fiscalYear = o.optString("fiscalYear"),
                    status = o.optString("status"),
                    bookClosureDate = o.optString("bookClosureDate").take(10),
                    announcementDate = o.optString("announcementDate").take(10),
                ),
            )
        }
        if (items.isNotEmpty()) app.tools.dividendsOverride = items
    }

    suspend fun refreshBrokers(app: AppData) {
        val text = fetchText("$anepseBase/broker/mini-analysis") ?: return
        val arr = unwrapArray(text) ?: return
        db()?.putFixture("brokers-mini", text)
        val items = ArrayList<BrokerInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            items.add(
                BrokerInfo(
                    id = o.optInt("id", 0), code = o.optString("code"), name = o.optString("name"),
                    imageUrl = o.optString("imageUrl").takeIf { it.isNotBlank() },
                    rating = o.optDouble("averageRating", o.optDouble("rating", 0.0)),
                    ratings = o.optInt("totalRatings", o.optInt("ratings", 0)),
                    turnover30 = o.optDouble("thirtyDaysTurnover", o.optDouble("turnover30", 0.0)),
                    latestTurnover = o.optDouble("latestTurnover", 0.0),
                    branches = o.optInt("totalBranches", o.optInt("branches", 0)),
                    transferDays = o.optDouble("averageShareTransferDays", o.optDouble("transferDays", 0.0)),
                    depositDays = o.optDouble("averageCashDepositDays", o.optDouble("depositDays", 0.0)),
                ),
            )
        }
        if (items.isNotEmpty()) app.tools.brokersOverride = items
    }

    // ---------- IPO sets / mergers / mutual funds (fixture-cached raw) ----------

    suspend fun refreshIpoSets(ctx: Context) {
        refreshIpoSetsInternal(ctx)
    }

    private suspend fun refreshIpoSetsInternal(ctx: Context) {
        val endpoints = mapOf(
            "ipo-pipeline" to "$anepseBase/public-offering/pipeline?page=1&size=150",
            "public-offerings" to "$anepseBase/public-offering?page=1&size=100",
            "auction" to "$anepseBase/public-offering/auction?page=1&size=100",
            "current-issues" to "$anepseBase/other/cdsc/current-issue-details",
            "mergers" to "$anepseBase/company/merger?page=1&size=100",
            "mutual-nav" to "$anepseBase/mutual-fund/nav",
        )
        for ((key, url) in endpoints) {
            val text = fetchText(url) ?: continue
            db()?.putFixture(key, text)
        }
        // Parse the three datasets the screens consume as typed lists.
        db()?.getFixture("ipo-pipeline")?.let { text ->
            unwrapArray(text)?.let { arr ->
                val items = ArrayList<IpoItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val remarks = o.optString("remarks")
                    val stage = o.optString("stage").ifBlank {
                        Regex("^Stage \\d+").find(remarks)?.value ?: ""
                    }
                    items.add(
                        IpoItem(
                            symbol = o.optString("symbol"), name = o.optString("name"),
                            sector = o.optString("sector"),
                            units = o.optLong("units", 0L), price = o.optDouble("price", 0.0),
                            totalAmount = o.optDouble("totalAmount", 0.0),
                            applicationDate = o.optString("applicationDate").take(10),
                            issueManager = o.optString("issueManager"),
                            remarks = remarks, stage = stage,
                        ),
                    )
                }
                if (items.isNotEmpty()) pendingIpo = items
            }
        }
        db()?.getFixture("mergers")?.let { text ->
            unwrapArray(text)?.let { arr ->
                val items = ArrayList<MergerItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    items.add(
                        MergerItem(
                            one = o.optString("companyOneName"), oneSymbol = o.optString("companyOneSymbol"),
                            two = o.optString("companyTwoName"), twoSymbol = o.optString("companyTwoSymbol"),
                            merged = o.optString("mergedName"), mergedSymbol = o.optString("mergedSymbol"),
                            sector = o.optString("sector"),
                            swapRatio = if (o.isNull("swapRatio")) "" else o.opt("swapRatio").toString(),
                            isAcquisition = o.optBoolean("isAcquisition", false),
                            mouDate = o.optString("mouDate").take(10),
                            approvalDate = o.optString("approvalDate").take(10),
                            effectiveDate = o.optString("effectiveDate").take(10),
                            completed = o.optBoolean("completed", false),
                        ),
                    )
                }
                if (items.isNotEmpty()) pendingMergers = items
            }
        }
        db()?.getFixture("mutual-nav")?.let { text ->
            unwrapArray(text)?.let { arr ->
                val items = ArrayList<MutualFundItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    items.add(
                        MutualFundItem(
                            symbol = o.optString("symbol"), name = o.optString("name"),
                            iconUrl = o.optString("iconUrl").takeIf { it.isNotBlank() },
                            ltp = o.optDouble("ltp", 0.0),
                            weeklyNav = if (o.isNull("weeklyNavPrice")) null else o.optDouble("weeklyNavPrice", 0.0),
                            weeklyDate = o.optString("weeklyDate"),
                            monthlyNav = if (o.isNull("monthlyNavPrice")) null else o.optDouble("monthlyNavPrice", 0.0),
                            monthlyDate = o.optString("monthlyDate"),
                            discountPercent = if (o.isNull("discountPercent")) null else o.optDouble("discountPercent", 0.0),
                            maturityDate = o.optString("maturityDate"),
                            maturityPeriod = o.optString("maturityPeriod"),
                            type = o.optString("type"),
                            holdingStocks = o.optInt("holdingStocks", 0),
                            size = o.optDouble("size", 0.0),
                        ),
                    )
                }
                if (items.isNotEmpty()) pendingMutualFunds = items
            }
        }
    }

    var pendingIpo: List<IpoItem>? = null
    var pendingMergers: List<MergerItem>? = null
    var pendingMutualFunds: List<MutualFundItem>? = null

    // ---------- economy ----------

    private val economyUrls = mapOf(
        "forex" to "$anepseBase/economy/forex-rate",
        "gold-silver" to "$anepseBase/economy/gold-silver",
        "fuel" to "$anepseBase/economy/fuel-rate",
        "inflation" to "$anepseBase/economy/inflation-rate/monthly",
        "global-markets" to "$anepseBase/economy/global-indices",
        "nepse-vs-gdp" to "$anepseBase/economy/nepse-vs-gdp-data",
        "nrb-annual-reports" to "$anepseBase/economy/nrb/annual-reports",
        "nrb-board-members" to "$anepseBase/economy/nrb/board-members",
        "nrb-circulars" to "$anepseBase/economy/nrb/circulars",
        "nrb-financial-indicators" to "$anepseBase/economy/nrb/financial-indicators",
        "nrb-media-releases" to "$anepseBase/economy/nrb/media-releases",
        "nrb-monetary-policy" to "$anepseBase/economy/nrb/monetary-policy",
        "nrb-monthly-statistics" to "$anepseBase/economy/nrb/monthly-statistics",
        "nrb-notices" to "$anepseBase/economy/nrb/notices",
    )

    suspend fun refreshEconomy(ctx: Context) {
        for ((item, url) in economyUrls) {
            val text = fetchText(url) ?: continue
            db()?.putFixture("economy-$item", text)
        }
        // Events need a date range.
        val to = java.time.LocalDate.now(Engines.nepalZone)
        val from = to.minusDays(365)
        val fmt = java.time.format.DateTimeFormatter.ISO_LOCAL_DATE
        fetchText("$anepseBase/other/event?from=${from.format(fmt)}&to=${to.format(fmt)}")?.let { text ->
            db()?.putFixture("economy-events", text)
        }
    }

    // ---------- per-symbol general info + fundamentals (DB sections) ----------

    private fun sectionFresh(symbol: String, kind: String, maxAgeMs: Long): Boolean {
        val db = db() ?: return false
        val at = db.metaGet("section_at:$symbol:$kind")?.toLongOrNull() ?: return false
        return System.currentTimeMillis() - at < maxAgeMs
    }

    suspend fun refreshGeneralInfo(symbol: String) {
        if (sectionFresh(symbol, "general_info", 24 * 3600_000L)) return
        val text = fetchText("$anepseBase/security/general-info/$symbol")
        if (text == null) {
            // Aggregator unavailable: Merolagani company page as fallback
            // (EPS/PE/Book Value/Market Cap table; fundamentals rarely change).
            fetchMerolaganiStats(symbol)?.let { (eps, pe, bv) ->
                db()?.updateStockFields(
                    symbol,
                    mapOf<String, Any>("eps" to eps, "pe_ratio" to pe, "book_value" to bv),
                )
            }
            return
        }
        val data = unwrapObject(text) ?: return
        val store = db() ?: return
        store.putSection(symbol, "general_info", data.toString())
        store.metaSet("section_at:$symbol:general_info", System.currentTimeMillis().toString())
    }

    /**
     * One-call bulk refresh of general fields for ~401 symbols
     * (security/general-info/all). Fields are merged over any richer
     * per-symbol section already stored, so ADJ/average/all-time fields
     * from the per-symbol endpoint are preserved.
     */
    suspend fun refreshGeneralInfoBulk() {
        val text = fetchText("$anepseBase/security/general-info/all") ?: return
        val arr = unwrapArray(text) ?: return
        val store = db() ?: return
        val now = System.currentTimeMillis()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val symbol = o.optString("symbol").uppercase()
            if (symbol.isBlank()) continue
            val existingRaw = store.getSection(symbol, "general_info")
            val merged = if (existingRaw != null) {
                runCatching { JSONObject(existingRaw) }.getOrDefault(JSONObject())
            } else {
                JSONObject()
            }
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (!o.isNull(k)) merged.put(k, o.opt(k))
            }
            store.putSection(symbol, "general_info", merged.toString())
            store.metaSet("section_at:$symbol:general_info", now.toString())
            store.updateStockFields(
                symbol,
                mapOf<String, Any>(
                    "market_cap" to o.optDouble("marketCap", 0.0),
                    "float_cap" to o.optDouble("floatCap", 0.0),
                    "paid_up_capital" to o.optDouble("paidUpCapital", 0.0),
                    "face_value" to o.optDouble("faceValue", 0.0),
                    "listed_shares" to o.optLong("listedShares", 0L),
                    "public_shares" to o.optLong("publicShares", 0L),
                    "promoter_shares" to o.optLong("promoterShares", 0L),
                    "high52" to o.optDouble("fiftyTwoWeekHigh", 0.0),
                    "low52" to o.optDouble("fiftyTwoWeekLow", 0.0),
                ),
            )
        }
    }

    /** Merolagani company-page stats scrape: returns (EPS, P/E, Book Value). */
    suspend fun fetchMerolaganiStats(symbol: String): Triple<Double, Double, Double>? {
        val html = fetchText("https://merolagani.com/CompanyDetail.aspx?symbol=$symbol", readMs = 30_000) ?: return null
        fun stat(label: String): Double? {
            val m = Regex(
                """<th[^>]*>\s*""" + Regex.escape(label) + """\s*</th>\s*<td[^>]*>\s*([0-9][0-9,.-]*)""",
                RegexOption.IGNORE_CASE,
            ).find(html) ?: return null
            return m.groupValues[1].replace(",", "").toDoubleOrNull()
        }
        val eps = stat("EPS") ?: return null
        val pe = stat("P/E Ratio") ?: 0.0
        val bv = stat("Book Value") ?: 0.0
        return Triple(eps, pe, bv)
    }

    suspend fun refreshFundamentals(symbol: String) {
        if (sectionFresh(symbol, "fundamentals", 7 * 24 * 3600_000L)) return
        val text = fetchText("$anepseBase/fundamental/values/$symbol") ?: return
        val arr = unwrapArray(text) ?: return
        // Transform [{fiscalYear,quarter,values:[{key,value}]}] into the
        // bundled asset shape [{fiscalYear,quarter,values:{key:value}}].
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val q = arr.optJSONObject(i) ?: continue
            val values = JSONObject()
            val rawValues = q.optJSONArray("values")
            if (rawValues != null) {
                for (j in 0 until rawValues.length()) {
                    val kv = rawValues.optJSONObject(j) ?: continue
                    val key = kv.optString("key")
                    if (key.isBlank()) continue
                    if (!kv.isNull("value")) values.put(key, kv.optDouble("value", 0.0))
                }
            } else {
                val obj = q.optJSONObject("values")
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        values.put(k, obj.opt(k))
                    }
                }
            }
            out.put(
                JSONObject()
                    .put("fiscalYear", q.optString("fiscalYear"))
                    .put("quarter", q.optString("quarter"))
                    .put("values", values),
            )
        }
        if (out.length() > 0) {
            val store = db()
            store?.putSection(symbol, "fundamentals", out.toString())
            store?.metaSet("section_at:$symbol:fundamentals", System.currentTimeMillis().toString())
        }
    }

// ---------- additional public feeds: Google News RSS, Merolagani, OnlineKhabar ----------

private fun parseRssItems(xml: String, vendor: String, keywords: List<String>?): List<NewsItem> {
    val items = ArrayList<NewsItem>()
    val parser = android.util.Xml.newPullParser()
    parser.setInput(java.io.StringReader(xml))
    var evt = parser.eventType
    var inItem = false
    var title = ""; var link = ""; var pubDate = ""; var desc = ""; var image = ""
    var field = ""
    val sb = StringBuilder()
    while (evt != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
        when (evt) {
            org.xmlpull.v1.XmlPullParser.START_TAG -> {
                field = parser.name
                when (parser.name) {
                    "item" -> {
                        inItem = true
                        title = ""; link = ""; pubDate = ""; desc = ""; image = ""
                    }
                    "media:thumbnail", "media:content" -> {
                        val url = parser.getAttributeValue(null, "url")
                        if (!url.isNullOrBlank()) image = url
                    }
                }
                sb.clear()
            }
            org.xmlpull.v1.XmlPullParser.TEXT -> if (inItem) sb.append(parser.text)
            org.xmlpull.v1.XmlPullParser.END_TAG -> {
                if (inItem) {
                    when (field) {
                        "title" -> title = sb.toString().trim()
                        "link" -> link = sb.toString().trim()
                        "pubDate" -> pubDate = sb.toString().trim()
                        "description" -> desc = stripHtml(sb.toString())
                        "content:encoded" -> if (desc.isBlank()) desc = stripHtml(sb.toString())
                    }
                }
                if (parser.name == "item" && inItem) {
                    inItem = false
                    if (title.isNotBlank() && link.isNotBlank()) {
                        val haystack = title + " " + desc
                        val relevant = keywords == null || keywords.any { haystack.contains(it, true) }
                        if (relevant) {
                            val iso = runCatching {
                                val rfc = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
                                java.time.ZonedDateTime.parse(pubDate, rfc).toInstant().toString()
                            }.getOrDefault("")
                            items.add(
                                NewsItem(
                                    id = -(title.hashCode().toLong()),
                                    title = title,
                                    description = desc,
                                    imageUrl = image,
                                    createdDate = iso,
                                    launchUrl = link,
                                    reactionCount = 0,
                                    commentCount = 0,
                                    vendor = vendor,
                                ),
                            )
                        }
                    }
                }
                field = ""
            }
        }
        evt = parser.next()
    }
    return items
}

suspend fun fetchGoogleNews(query: String = "NEPSE share market"): List<NewsItem> {
    val key = "news-google-" + query.hashCode()
    val store = db()
    val cached = store?.getFixture(key)
    if (cached != null && store != null &&
        System.currentTimeMillis() - store.fixtureTime(key) < 3600_000L
    ) {
        return parseRssItems(cached, "google-news", null)
    }
    val encoded = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20")
    val text = fetchText("https://news.google.com/rss/search?q=$encoded&hl=en&gl=NP&ceid=NP:en") ?: run {
        return cached?.let { parseRssItems(it, "google-news", null) } ?: emptyList()
    }
    store?.putFixture(key, text)
    return parseRssItems(text, "google-news", null)
}

suspend fun fetchOnlineKhabarBusiness(): List<NewsItem> {
    val key = "news-onlinekhabar"
    val store = db()
    val cached = store?.getFixture(key)
    if (cached != null && store != null &&
        System.currentTimeMillis() - store.fixtureTime(key) < 3600_000L
    ) {
        return parseRssItems(cached, "onlinekhabar", okKeywords)
    }
    val text = fetchText("https://www.onlinekhabar.com/feed") ?: run {
        return cached?.let { parseRssItems(it, "onlinekhabar", okKeywords) } ?: emptyList()
    }
    store?.putFixture(key, text)
    return parseRssItems(text, "onlinekhabar", okKeywords)
}

private val okKeywords = listOf(
    "नेप्से", "सेयर", "शेयर", "बैंक", "बीमा", "आईपीओ", "लाभांश", "धितोपत्र", "कारोबार", "बजार",
    "nepse", "share market", "stock", "ipo", "dividend", "bank", "insurance",
)

/** Merolagani homepage scrape: headline links + media-label dates + lazy thumbnails. */
suspend fun fetchMerolagani(): List<NewsItem> {
    val key = "news-merolagani"
    val store = db()
    val cached = store?.getFixture(key)
    if (cached != null && store != null &&
        System.currentTimeMillis() - store.fixtureTime(key) < 3600_000L
    ) {
        val arr = runCatching { JSONArray(cached) }.getOrNull()
        if (arr != null) return parseNewsArray(arr, "merolagani")
    }
    val html = fetchText("https://merolagani.com/", readMs = 30_000) ?: run {
        return cached?.let { runCatching { JSONArray(it) }.getOrNull()?.let { a -> parseNewsArray(a, "merolagani") } }
            ?: emptyList()
    }
    val items = parseMerolaganiHtml(html)
    if (items.isNotEmpty()) {
        val arr = JSONArray()
        items.forEach { n ->
            arr.put(
                JSONObject()
                    .put("id", n.id).put("title", n.title).put("description", n.description)
                    .put("imageUrl", n.imageUrl).put("createdDate", n.createdDate)
                    .put("launchUrl", n.launchUrl).put("vendor", n.vendor)
                    .put("engagements", JSONObject().put("reactionCount", 0).put("commentCount", 0).put("shareCount", 0)),
            )
        }
        store?.putFixture(key, arr.toString())
    }
    return items
}

private fun parseMerolaganiHtml(html: String): List<NewsItem> {
    // Blocks: <a href="/NewsDetail.aspx?newsID=NNN">TITLE</a> ... <span class="media-label">DATE</span>
    val pattern = Regex(
        """href=\"/NewsDetail\.aspx\?newsID=(\d+)\"[^>]*>([^<]{4,300})</a>\s*</h4>\s*<span class=\"media-label\">\s*([^<]+)""",
    )
    val out = ArrayList<NewsItem>()
    val seen = HashSet<Long>()
    val dateFmt = java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy hh:mm a", java.util.Locale.US)
    for (m in pattern.findAll(html)) {
        val id = m.groupValues[1].toLongOrNull() ?: continue
        if (!seen.add(id)) continue
        val title = m.groupValues[2].trim()
        val dateRaw = m.groupValues[3].trim()
        val iso = runCatching {
            java.time.LocalDateTime.parse(dateRaw, dateFmt)
                .atZone(NepseSyncZone).toInstant().toString()
        }.getOrDefault("")
        // Thumbnail: nearest data-original before the link within 700 chars.
        val windowStart = maxOf(0, m.range.first - 700)
        val window = html.substring(windowStart, m.range.first)
        val img = Regex("""data-original=\"([^\"]+)\"""").findAll(window).lastOrNull()?.groupValues?.get(1)
            ?.replace("\\", "/")
        out.add(
            NewsItem(
                id = -id,
                title = title,
                description = "",
                imageUrl = img ?: "",
                createdDate = iso,
                launchUrl = "https://merolagani.com/NewsDetail.aspx?newsID=$id",
                reactionCount = 0,
                commentCount = 0,
                vendor = "merolagani",
            ),
        )
        if (out.size >= 30) break
    }
    return out
}

private val NepseSyncZone: java.time.ZoneId = java.time.ZoneId.of("Asia/Kathmandu")

    suspend fun fetchRatopati(): List<NewsItem> {
        val key = "news-ratopati"
        val store = db()
        val cached = store?.getFixture(key)
        if (cached != null && store != null &&
            System.currentTimeMillis() - store.fixtureTime(key) < 3600_000L
        ) {
            return parseRssItems(cached, "ratopati", okKeywords)
        }
        val text = fetchText("https://www.ratopati.com/feed") ?: run {
            return cached?.let { parseRssItems(it, "ratopati", okKeywords) } ?: emptyList()
        }
        store?.putFixture(key, text)
        return parseRssItems(text, "ratopati", okKeywords)
    }

    // ---------- official NEPSE feeds (Salter-authenticated, via NepseClient) ----------

    suspend fun fetchNepseCompanyNews(): List<NewsItem> {
        val key = "news-nepse-company"
        val store = db()
        val cached = store?.getFixture(key)
        if (cached != null && store != null &&
            System.currentTimeMillis() - store.fixtureTime(key) < 3600_000L
        ) {
            runCatching { JSONArray(cached) }.getOrNull()?.let { return parseNewsArray(it, "nepse") }
        }
        val text = NepseClient().getAuthedText("/api/nots/news/media/company-news") ?: run {
            return cached?.let { runCatching { JSONArray(it) }.getOrNull()?.let { a -> parseNewsArray(a, "nepse") } }
                ?: emptyList()
        }
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val items = ArrayList<NewsItem>()
        val stored = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("newsHeadline").trim()
            if (title.isBlank()) continue
            val filePath = o.optString("filePath")
            val launch = if (filePath.isNotBlank()) {
                "https://www.nepalstock.com.np/" + filePath.replace(" ", "%20")
            } else ""
            val item = NewsItem(
                id = -o.optLong("id", 0L),
                title = title,
                description = stripHtml(o.optString("newsBody")).take(2000),
                imageUrl = "",
                createdDate = o.optString("publishedDate"),
                launchUrl = launch,
                reactionCount = 0, commentCount = 0,
                vendor = "nepse",
            )
            items.add(item)
            stored.put(
                JSONObject()
                    .put("id", item.id).put("title", item.title).put("description", item.description)
                    .put("imageUrl", "").put("createdDate", item.createdDate)
                    .put("launchUrl", item.launchUrl).put("vendor", "nepse")
                    .put("engagements", JSONObject().put("reactionCount", 0).put("commentCount", 0).put("shareCount", 0)),
            )
        }
        if (items.isNotEmpty()) store?.putFixture(key, stored.toString())
        return items
    }

    suspend fun fetchNepseAlerts(): List<NewsItem> {
        val key = "news-nepse-alerts"
        val store = db()
        val cached = store?.getFixture(key)
        if (cached != null && store != null &&
            System.currentTimeMillis() - store.fixtureTime(key) < 3600_000L
        ) {
            runCatching { JSONArray(cached) }.getOrNull()?.let { return parseNewsArray(it, "nepse") }
        }
        val nowIso = java.time.Instant.now().toString()
        val items = ArrayList<NewsItem>()
        val client = NepseClient()
        // Exchange messages (news-and-alerts + corporate disclosures).
        val seenTitles = HashSet<String>()
        fun collect(titles: List<Pair<String, String>>, imageId: Long) {
            for ((title, body) in titles) {
                val t = title.trim()
                if (t.isBlank() || !seenTitles.add(t)) continue
                items.add(
                    NewsItem(
                        id = -(t.hashCode().toLong()),
                        title = t,
                        description = stripHtml(body).take(2000),
                        imageUrl = "",
                        createdDate = nowIso,
                        launchUrl = "",
                        reactionCount = 0, commentCount = 0,
                        vendor = "nepse",
                    ),
                )
            }
        }
        client.getAuthedText("/api/nots/news/media/news-and-alerts")?.let { text ->
            runCatching { JSONArray(text) }.getOrNull()?.let { arr ->
                val pairs = ArrayList<Pair<String, String>>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    pairs.add(o.optString("messageTitle") to o.optString("messageBody"))
                }
                collect(pairs, 0L)
            }
        }
        client.getAuthedText("/api/nots/news/companies/disclosure")?.let { text ->
            runCatching { JSONObject(text) }.getOrNull()?.let { root ->
                val arr = root.optJSONArray("exchangeMessages")
                if (arr != null) {
                    val pairs = ArrayList<Pair<String, String>>()
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        pairs.add(o.optString("messageTitle") to o.optString("messageBody"))
                    }
                    collect(pairs, 0L)
                }
            }
        }
        if (items.isEmpty()) {
            return cached?.let { runCatching { JSONArray(it) }.getOrNull()?.let { a -> parseNewsArray(a, "nepse") } }
                ?: emptyList()
        }
        val stored = JSONArray()
        items.forEach { n ->
            stored.put(
                JSONObject()
                    .put("id", n.id).put("title", n.title).put("description", n.description)
                    .put("imageUrl", "").put("createdDate", n.createdDate)
                    .put("launchUrl", n.launchUrl).put("vendor", "nepse")
                    .put("engagements", JSONObject().put("reactionCount", 0).put("commentCount", 0).put("shareCount", 0)),
            )
        }
        store?.putFixture(key, stored.toString())
        return items
    }

    // ---------- additional RSS sources (keyword-filtered) ----------

    suspend fun fetchRssSource(key: String, url: String, vendor: String): List<NewsItem> {
        val store = db()
        val cached = store?.getFixture(key)
        if (cached != null && store != null &&
            System.currentTimeMillis() - store.fixtureTime(key) < 3600_000L
        ) {
            return parseRssItems(cached, vendor, okKeywords)
        }
        val text = fetchText(url) ?: run {
            return cached?.let { parseRssItems(it, vendor, okKeywords) } ?: emptyList()
        }
        store?.putFixture(key, text)
        return parseRssItems(text, vendor, okKeywords)
    }

    suspend fun fetchKarobar(): List<NewsItem> =
        fetchRssSource("news-karobar", "https://www.karobardaily.com/feed", "karobar")

    suspend fun fetchSetopati(): List<NewsItem> =
        fetchRssSource("news-setopati", "https://www.setopati.com/feed", "setopati")

    suspend fun fetchBaahrakhari(): List<NewsItem> =
        fetchRssSource("news-baahrakhari", "https://baahrakhari.com/feed", "baahrakhari")

}
