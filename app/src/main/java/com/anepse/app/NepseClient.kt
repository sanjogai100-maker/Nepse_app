package com.anepse.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Direct NEPSE exchange client (port of backend/nepse.go).
 *
 * The exchange exposes a stable public JSON API behind a "Salter" token
 * handshake: GET /api/authenticate/prove returns an access token plus salts,
 * the token is cut up with salterToken(), and floorsheet POSTs carry an
 * obfuscated id derived from the market-open id and the day of month.
 * Origins fall back between nepalstock.com.np and its .com mirror; only
 * HTTPS origins are trusted (loopback excepted, for tests).
 */
class NepseClient(
    private val baseUrl: String = "https://www.nepalstock.com.np",
) {

    data class Prove(val token: String, val salts: List<Int>, val marketOpenId: Int, val marketOpen: MarketOpen)
    data class MarketOpen(val id: Int, val isOpen: String, val asOf: String)
    data class LiveIndexQuote(
        val id: Int, val name: String, val value: Double, val change: Double,
        val changePct: Double, val high: Double, val low: Double, val prevClose: Double,
    )
    data class LiveSecurity(
        val symbol: String, val name: String, val sector: String,
        val instrumentType: String, val activeStatus: String,
    )
    data class LiveDailyStat(
        val symbol: String, val lastTradedPrice: Double, val previousClose: Double,
        val percentageChange: Double, val totalTradeQty: Long,
    )
    data class LiveSnapshot(
        val marketOpen: Boolean,
        val marketStatus: String,
        val asOf: String,
        val nepseIndex: LiveIndexQuote?,
        val mains: List<LiveIndexQuote>,
        val sectors: List<LiveIndexQuote>,
        val securities: List<LiveSecurity>,
        val dailyStats: List<LiveDailyStat>,
    )

    companion object {
        val nepalZone: ZoneId = ZoneId.of("Asia/Kathmandu")

        fun candidateBaseURLs(baseUrl: String): List<String> {
            val urls = mutableListOf(baseUrl.trimEnd('/'))
            deriveMirror(baseUrl)?.let { if (it !in urls) urls.add(it) }
            return urls.filter { allowed(it) }
        }

        private fun allowed(raw: String): Boolean {
            val u = runCatching { URL(raw) }.getOrNull() ?: return false
            if (u.protocol.equals("https", true)) return true
            val host = u.host.lowercase()
            return host == "localhost" || host == "127.0.0.1" || host == "::1"
        }

        private fun deriveMirror(raw: String): String? {
            val u = runCatching { URL(raw) }.getOrNull() ?: return null
            val host = u.host.lowercase()
            val mirrorHost = when (host) {
                "www.nepalstock.com.np", "nepalstock.com.np" -> "www.nepalstock.com"
                "www.nepalstock.com", "nepalstock.com" -> "www.nepalstock.com.np"
                else -> return null
            }
            return URL(u.protocol, mirrorHost, u.port, "").toString().trimEnd('/')
        }

        /** Exchange Salter-token derivation (ported from the Go backend). */
        fun salterToken(accessToken: String, salts: List<Int>): String {
            if (salts.size < 5) return accessToken
            fun digits(v: Int): Triple<Int, Int, Int> {
                val n = v
                return Triple((n / 100) % 10, (n / 10) % 10, n % 10)
            }
            val (h, t, u) = digits(salts[1])
            val table = listOf(5, 8, 4, 7, 9, 4, 6, 9, 5, 5, 6, 5, 3, 5, 4, 4, 9, 6, 6, 8, 8, 6, 8, 6, 5, 8, 4, 7, 3, 4, 7, 3)
            fun load(i: Int): Int = when {
                i in table.indices -> table[i]
                i == table.size -> 9
                else -> 0
            }
            val cuts = listOf(
                load(t + u + h) + 22,
                h + t + load(h + t + u) + 32,
                h + t + load(h + t + u) + 60,
                t + load(t + u + h) + 88,
                h + load(h + t + u) + 110,
            ).map { it.coerceIn(0, accessToken.length) }
            if (!(cuts[0] < cuts[1] && cuts[1] < cuts[2] && cuts[2] < cuts[3] && cuts[3] < cuts[4] && cuts[4] < accessToken.length)) {
                return accessToken
            }
            val sb = StringBuilder(accessToken)
            for (idx in cuts.sortedDescending()) {
                sb.deleteCharAt(idx)
            }
            return sb.toString()
        }

        /** Obfuscated floorsheet POST id (exchange protocol, ported verbatim). */
        fun obfuscatedID(market: Int, day: Int, salts: List<Int>): Int {
            val table = listOf(
                147, 117, 239, 143, 157, 312, 161, 612, 512, 804, 411, 527, 170, 511, 421, 667, 764,
                621, 301, 106, 133, 793, 411, 511, 312, 423, 344, 346, 653, 758, 342, 222, 236, 811,
                711, 611, 122, 447, 128, 199, 183, 135, 489, 703, 800, 745, 152, 863, 134, 211, 142,
                564, 375, 793, 212, 153, 138, 153, 648, 611, 151, 649, 318, 143, 117, 756, 119, 141,
                717, 113, 112, 146, 162, 660, 693, 261, 362, 354, 251, 641, 157, 178, 631, 192, 734,
                445, 192, 591, 731, 852, 384, 565, 596, 451, 772, 624, 691,
            )
            val dummy = if (market in table.indices) table[market] else 0
            val e = dummy + market + 2 * day
            val idx = if (e % 10 < 4) 1 else 3
            val s = salts.padTo(5)
            return e + s[idx] * day - s[idx - 1]
        }

        private fun List<Int>.padTo(n: Int): List<Int> =
            if (size >= n) this else this + List(n - size) { 0 }
    }

    private fun headers(conn: HttpURLConnection, base: String, auth: String?) {
        conn.setRequestProperty("Referer", base)
        conn.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36",
        )
        if (!auth.isNullOrBlank()) conn.setRequestProperty("Authorization", "Salter $auth")
        conn.setRequestProperty("Connection", "close")
    }

    private class HttpStatusException(val code: Int) : Exception("nepse status $code")

    private fun isRetryable(e: Exception): Boolean =
        e !is HttpStatusException || e.code == 429 || e.code >= 500

    private fun open(base: String, path: String, auth: String?, body: String?): Pair<HttpURLConnection, Int> {
        val url = URL(base + path)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            headers(this, base, auth)
            if (body != null) {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        var code = conn.responseCode
        var hops = 0
        var current = conn
        while (code in 300..399 && hops < 5) {
            val loc = current.getHeaderField("Location") ?: break
            val next = URL(url, loc)
            if (!next.host.equals(url.host, true)) {
                current.disconnect()
                throw HttpStatusException(code)
            }
            current.disconnect()
            val nextConn = (next.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                headers(this, base, auth)
                if (body != null) {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            current = nextConn
            code = current.responseCode
            hops++
        }
        return current to code
    }

    private fun getJson(base: String, path: String, auth: String?): JSONObject {
        val (conn, code) = open(base, path, auth, null)
        try {
            if (code != 200) throw HttpStatusException(code)
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun getJsonArray(base: String, path: String, auth: String?): JSONArray {
        val (conn, code) = open(base, path, auth, null)
        try {
            if (code != 200) throw HttpStatusException(code)
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            return JSONArray(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(base: String, path: String, auth: String?, body: String): JSONObject {
        val (conn, code) = open(base, path, auth, body)
        try {
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            if (code != 200) throw HttpStatusException(code)
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun prove(base: String): Prove = withContext(Dispatchers.IO) {
        val p = getJson(base, "/api/authenticate/prove", null)
        val salts = listOf(
            p.optInt("salt1", 0), p.optInt("salt2", 0), p.optInt("salt3", 0),
            p.optInt("salt4", 0), p.optInt("salt5", 0),
        )
        val token = salterToken(p.optString("accessToken"), salts)
        val mo = getJson(base, "/api/nots/nepse-data/market-open", token)
        val marketOpen = MarketOpen(
            id = mo.optInt("id", 0), isOpen = mo.optString("isOpen"), asOf = mo.optString("asOf"),
        )
        val day = LocalDate.now(nepalZone).dayOfMonth
        Prove(token, salts, obfuscatedID(marketOpen.id, day, salts), marketOpen)
    }

    /** Authenticated raw GET (news/disclosure endpoints). Null on any failure. */
    suspend fun getAuthedText(path: String): String? = withContext(Dispatchers.IO) {
        for (base in candidateBaseURLs(baseUrl)) {
            try {
                val proof = prove(base)
                val (conn, code) = open(base, path, proof.token, null)
                val text = try {
                    if (code != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    conn.disconnect()
                }
                if (!text.isNullOrBlank()) return@withContext text
            } catch (_: Exception) {
                continue
            }
        }
        null
    }

    suspend fun ping(): MarketOpen? = withContext(Dispatchers.IO) {
        for (base in candidateBaseURLs(baseUrl)) {
            try {
                return@withContext prove(base).marketOpen
            } catch (_: Exception) {
                continue
            }
        }
        null
    }

    data class IndexDto(
        val id: Int, val name: String, val value: Double, val change: Double,
        val changePct: Double, val high: Double, val low: Double, val prevClose: Double,
    ) {
        fun toQuote(): LiveIndexQuote = LiveIndexQuote(
            id, name.trim(), value, change, changePct, high, low, prevClose,
        )
    }

    private fun indexDto(o: JSONObject): IndexDto {
        val current = o.optDouble("currentValue", 0.0)
        val value = if (current > 0) current else o.optDouble("close", 0.0)
        return IndexDto(
            id = o.optInt("id", 0), name = o.optString("index"),
            value = value, change = o.optDouble("change", 0.0),
            changePct = o.optDouble("perChange", 0.0),
            high = o.optDouble("high", 0.0), low = o.optDouble("low", 0.0),
            prevClose = o.optDouble("previousClose", 0.0),
        )
    }

    private fun hasNumericIndices(list: List<IndexDto>): Boolean =
        list.any { dto -> dto.name.isNotBlank() && dto.value > 0 }

    private fun pickMainIndex(list: List<IndexDto>): LiveIndexQuote? {
        for (dto in list) {
            val q = dto.toQuote()
            if (q.name.equals("NEPSE Index", true) || dto.id == 58) {
                if (q.value > 0) return q
            }
        }
        return list.firstOrNull { it.toQuote().value > 0 }?.toQuote()
    }

    suspend fun fetchLiveSnapshot(includeSecurities: Boolean = true): LiveSnapshot? =
        withContext(Dispatchers.IO) {
            var best: LiveSnapshot? = null
            var bestScore = -1
            val maxScore = if (includeSecurities) 5 else 4
            for (base in candidateBaseURLs(baseUrl)) {
                try {
                    val snap = fetchLiveFromOrigin(base, includeSecurities) ?: continue
                    val score = liveScore(snap, includeSecurities)
                    if (score > bestScore) {
                        best = snap
                        bestScore = score
                    }
                    if (bestScore >= maxScore) break
                } catch (_: Exception) {
                    continue
                }
            }
            best
        }

    private fun liveScore(snap: LiveSnapshot, includeSecurities: Boolean): Int {
        var score = 0
        if (snap.marketStatus.isNotBlank()) score++
        if (snap.nepseIndex != null) score++
        if (snap.sectors.isNotEmpty()) score++
        if (snap.dailyStats.isNotEmpty()) score++
        if (includeSecurities && snap.securities.isNotEmpty()) score++
        return score
    }

    private fun fetchLiveFromOrigin(base: String, includeSecurities: Boolean): LiveSnapshot? {
        val proof = try {
            kotlinx.coroutines.runBlocking { prove(base) }
        } catch (e: Exception) {
            throw e
        }
        val auth = proof.token
        val mo = proof.marketOpen
        val status = mo.isOpen.trim().uppercase()
        var nepseIndex: LiveIndexQuote? = null
        val mains = ArrayList<LiveIndexQuote>()
        try {
            val arr = getJsonArray(base, "/api/nots/nepse-index", auth)
            val dtos = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> indexDto(o) } }
            nepseIndex = pickMainIndex(dtos)
            dtos.forEach { dto ->
                val q = dto.toQuote()
                if (q.name.isNotBlank() && q.value > 0) mains.add(q)
            }
        } catch (_: Exception) {
        }
        val sectors = ArrayList<LiveIndexQuote>()
        var subs: List<IndexDto> = emptyList()
        try {
            val arr = getJsonArray(base, "/api/nots", auth)
            subs = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> indexDto(o) } }
            if (!hasNumericIndices(subs)) {
                try {
                    val alt = getJsonArray(base, "/api/nots/index", auth)
                    val altDtos = (0 until alt.length()).mapNotNull { alt.optJSONObject(it)?.let { o -> indexDto(o) } }
                    if (hasNumericIndices(altDtos)) subs = altDtos
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        for (dto in subs) {
            val q = dto.toQuote()
            if (q.name.isBlank() || q.value <= 0) continue
            if (nepseIndex == null && q.name.equals("NEPSE Index", true)) nepseIndex = q
            sectors.add(q)
        }
        val dailyStats = ArrayList<LiveDailyStat>()
        try {
            val arr = getJsonArray(base, "/api/nots/securityDailyTradeStat/58", auth)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val symbol = o.optString("symbol").uppercase().trim()
                if (symbol.isBlank()) continue
                dailyStats.add(
                    LiveDailyStat(
                        symbol = symbol,
                        lastTradedPrice = o.optDouble("lastTradedPrice", 0.0),
                        previousClose = o.optDouble("previousClose", 0.0),
                        percentageChange = o.optDouble("percentageChange", 0.0),
                        totalTradeQty = o.optLong("totalTradeQuantity", 0L),
                    ),
                )
            }
        } catch (_: Exception) {
        }
        val securities = if (includeSecurities) fetchSecurities(base, auth) else emptyList()
        val gotAny = status.isNotBlank() || nepseIndex != null || sectors.isNotEmpty() ||
            dailyStats.isNotEmpty() || securities.isNotEmpty()
        if (!gotAny) return null
        return LiveSnapshot(
            marketOpen = status == "OPEN", marketStatus = status, asOf = mo.asOf.trim(),
            nepseIndex = nepseIndex, mains = mains, sectors = sectors,
            securities = securities, dailyStats = dailyStats,
        )
    }

    private fun fetchSecurities(base: String, auth: String): List<LiveSecurity> {
        var raw: JSONArray? = null
        try {
            raw = getJsonArray(base, "/api/nots/company/list", auth)
        } catch (_: Exception) {
            try {
                raw = getJsonArray(base, "/api/nots/security?nonDelisted=true", auth)
            } catch (_: Exception) {
            }
        }
        val arr = raw ?: return emptyList()
        val out = ArrayList<LiveSecurity>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val symbol = o.optString("symbol").uppercase().trim()
            if (symbol.isBlank()) continue
            val name = o.optString("securityName").ifBlank { o.optString("companyName") }
            val instType = when (val v = o.opt("instrumentType")) {
                is JSONObject -> v.optString("code").ifBlank { v.optString("description") }
                is String -> v.trim()
                else -> ""
            }
            val active = o.optString("activeStatus").ifBlank { o.optString("status") }
            out.add(
                LiveSecurity(
                    symbol = symbol, name = name.trim(), sector = o.optString("sectorName").trim(),
                    instrumentType = instType.trim(), activeStatus = active.trim(),
                ),
            )
        }
        return out
    }

    suspend fun fetchSecurityIDs(): Map<String, Int> = withContext(Dispatchers.IO) {
        for (base in candidateBaseURLs(baseUrl)) {
            try {
                val proof = prove(base)
                val arr = getJsonArray(base, "/api/nots/security", proof.token)
                val out = HashMap<String, Int>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val sym = o.optString("symbol").uppercase()
                    val id = o.optInt("id", 0)
                    if (sym.isNotBlank() && id > 0) out[sym] = id
                }
                if (out.isNotEmpty()) return@withContext out
            } catch (_: Exception) {
                continue
            }
        }
        emptyMap()
    }

    // ---------- floorsheet ----------

    private data class RawTradeRow(
        val contractId: Long, val symbol: String, val buyerId: Int, val sellerId: Int,
        val qty: Double, val rate: Double, val amount: Double?, val timeRaw: String,
    )

    suspend fun fetchFloorsheetDay(businessDate: String): List<StoredTrade> =
        fetchFloorsheet(businessDate, afterContractId = 0L, incremental = false)

    suspend fun fetchFloorsheetIncremental(businessDate: String, afterContractId: Long): List<StoredTrade> =
        fetchFloorsheet(businessDate, afterContractId, incremental = true)

    private suspend fun fetchFloorsheet(businessDate: String, afterContractId: Long, incremental: Boolean): List<StoredTrade> =
        withContext(Dispatchers.IO) {
            var lastErr: Exception? = null
            var semanticErr: Exception? = null
            for (base in candidateBaseURLs(baseUrl)) {
                try {
                    return@withContext fetchFloorsheetFrom(base, businessDate, afterContractId, incremental)
                } catch (e: Exception) {
                    if (e.message?.contains("not for date") == true || e.message?.contains("no data") == true) {
                        if (semanticErr == null) semanticErr = e
                    } else if (semanticErr == null) {
                        lastErr = e
                    }
                }
            }
            throw semanticErr ?: lastErr ?: Exception("no NEPSE origin configured")
        }

    private fun fetchFloorsheetFrom(base: String, businessDate: String, afterContractId: Long, incremental: Boolean): List<StoredTrade> {
        val proof = kotlinx.coroutines.runBlocking { prove(base) }
        val auth = proof.token
        val sortDir = if (incremental) "desc" else "asc"
        val seen = HashSet<Long>()
        val out = ArrayList<StoredTrade>()
        var expectedPages = 0
        var page = 0
        while (page < 1000) {
            val endpoint = "$base/api/nots/nepse-data/floorsheet?page=$page&size=500&businessDate=$businessDate&sort=contractId,$sortDir"
            var resp: JSONObject? = null
            var pageErr: Exception? = null
            var attempt = 0
            while (attempt < 3) {
                try {
                    resp = postJson(base, endpoint.substring(base.length), auth, """{"id":${proof.marketOpenId}}""")
                    pageErr = null
                    break
                } catch (e: Exception) {
                    pageErr = e
                    if (!isRetryable(e)) break
                    attempt++
                    if (attempt < 3) Thread.sleep((attempt * 300).toLong())
                }
            }
            if (pageErr != null) throw pageErr
            val root = resp ?: break
            val fp = root.optJSONObject("floorsheets") ?: JSONObject()
            val pageNum = fp.optInt("number", page)
            if (pageNum != page) throw Exception("response page $page identified as $pageNum")
            val totalPages = fp.optInt("totalPages", 0)
            if (totalPages > 0) {
                if (expectedPages == 0) {
                    expectedPages = totalPages
                } else if (incremental) {
                    if (totalPages < expectedPages) throw Exception("total pages shrank")
                    expectedPages = totalPages
                } else if (totalPages != expectedPages) {
                    throw Exception("total pages changed")
                }
            }
            val content = fp.optJSONArray("content") ?: JSONArray()
            var hitWatermark = false
            for (i in 0 until content.length()) {
                val o = content.optJSONObject(i) ?: continue
                val row = RawTradeRow(
                    contractId = o.optLong("contractId", 0L),
                    symbol = o.optString("stockSymbol").uppercase().trim(),
                    buyerId = o.optInt("buyerMemberId", 0),
                    sellerId = o.optInt("sellerMemberId", 0),
                    qty = o.optDouble("contractQuantity", 0.0),
                    rate = o.optDouble("contractRate", 0.0),
                    amount = if (o.isNull("contractAmount")) null else o.optDouble("contractAmount", 0.0),
                    timeRaw = o.optString("tradeTime", ""),
                )
                val trade = validateRow(row, businessDate, seen, incremental) ?: continue
                if (incremental && afterContractId > 0 && trade.contractId <= afterContractId) {
                    hitWatermark = true
                    break
                }
                out.add(trade)
            }
            if (hitWatermark) break
            val count = content.length()
            if (totalPages > 0) {
                if (count == 0) throw Exception("empty page $page before final page")
                if (page + 1 >= totalPages) break
            } else if (count < 500) {
                break
            }
            page++
        }
        if (out.isEmpty() && !incremental) throw Exception("no data for $businessDate")
        return out.sortedBy { it.contractId }
    }

    private fun validateRow(row: RawTradeRow, businessDate: String, seen: MutableSet<Long>, allowMissingBrokers: Boolean): StoredTrade? {
        val cidStr = row.contractId.toString()
        if (cidStr.length < 9 || cidStr.substring(0, 8) != businessDate) {
            throw Exception("contract \"$cidStr\" not for date $businessDate")
        }
        if (!seen.add(row.contractId)) return null // duplicate (intraday pagination overlap)
        var buyer = row.buyerId
        var seller = row.sellerId
        if (buyer == 0 || seller == 0) {
            val today = LocalDate.now(nepalZone).format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
            val hour = java.time.ZonedDateTime.now(nepalZone).hour
            val intradayToday = businessDate == today && hour < 15
            if (!allowMissingBrokers && !intradayToday) {
                throw Exception("contract \"$cidStr\" missing broker ids")
            }
            buyer = 0; seller = 0
        }
        if (row.symbol.isBlank()) throw Exception("contract \"$cidStr\" empty symbol")
        if (row.qty <= 0 || row.qty != row.qty.toLong().toDouble() || row.rate <= 0) {
            throw Exception("contract \"$cidStr\" invalid qty/rate")
        }
        var amount = row.qty * row.rate
        row.amount?.let { amt ->
            if (amt <= 0) throw Exception("contract \"$cidStr\" invalid amount")
            val diff = abs(amt - amount)
            if (diff > amount * 0.001 && diff > 1) throw Exception("contract \"$cidStr\" amount mismatch")
            amount = amt
        }
        val hms = tradeClockHms(row.timeRaw)
        if (row.timeRaw.isNotBlank() && hms.isBlank()) {
            throw Exception("contract \"$cidStr\" unparseable tradeTime")
        }
        return StoredTrade(
            contractId = row.contractId, businessDate = businessDate, symbol = row.symbol,
            buyerId = buyer, sellerId = seller,
            buyerName = "", sellerName = "",
            qty = row.qty.toLong(), rate = row.rate, amount = amount, time = hms,
        )
    }

    // ---------- official market depth ----------

    /**
     * Official live order-book payload for a security id. Empty outside
     * market hours (the exchange only publishes depth in-session).
     * Returns the raw body, or null when empty/unavailable.
     */
    suspend fun fetchMarketDepth(securityId: Int): String? = withContext(Dispatchers.IO) {
        val paths = listOf(
            "/api/nots/nepse-data/marketdepth/$securityId",
            "/api/nots/nepse-data/marketdepth-ol/$securityId",
        )
        for (base in candidateBaseURLs(baseUrl)) {
            try {
                val proof = prove(base)
                for (path in paths) {
                    var trimmed: String? = null
                    try {
                        val (conn, code) = open(base, path, proof.token, null)
                        try {
                            if (code == 200) {
                                trimmed = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                            }
                        } finally {
                            conn.disconnect()
                        }
                    } catch (_: Exception) {
                        continue
                    }
                    if (!trimmed.isNullOrBlank() && trimmed != "null") return@withContext trimmed
                }
            } catch (_: Exception) {
                continue
            }
        }
        null
    }
}
