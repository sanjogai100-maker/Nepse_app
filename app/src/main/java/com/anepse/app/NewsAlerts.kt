package com.anepse.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.time.Instant

/**
 * Watchlist news-mention alerts + price-crossing alerts, persisted in
 * LocalDb.notifications. Scanned on every news refresh and market-hours
 * poll; duplicates are suppressed by the primary key.
 */
object NewsAlerts {

    var items by mutableStateOf<List<LocalDb.NotificationRow>>(emptyList())
        private set
    var unreadCount by mutableStateOf(0)
        private set

    var aliasMap by mutableStateOf<Map<String, List<String>>>(emptyMap())
        private set

    fun init(ctx: android.content.Context) {
        runCatching {
            val db = LocalDb.get()
            if (db.metaGet("aliases_seeded") == null) {
                seedAliasesFromAssets(ctx, db)
                db.metaSet("aliases_seeded", "1")
            }
            aliasMap = db.allAliases()
            reload()
        }
    }

    private fun seedAliasesFromAssets(ctx: android.content.Context, db: LocalDb) {
        val text = runCatching {
            ctx.assets.open("data/company_aliases.json").bufferedReader().use { it.readText() }
        }.getOrNull() ?: return
        val root = org.json.JSONObject(text)
        val keys = root.keys()
        val wdb = db.writableDatabase
        wdb.beginTransaction()
        try {
            while (keys.hasNext()) {
                val symbol = keys.next()
                val arr = root.optJSONArray(symbol) ?: continue
                for (i in 0 until arr.length()) {
                    db.addAlias(symbol, arr.optString(i))
                }
            }
            wdb.setTransactionSuccessful()
        } finally {
            wdb.endTransaction()
        }
    }

    fun reload() {
        runCatching {
            val db = LocalDb.get()
            items = db.notifications()
            unreadCount = db.unreadNotificationCount()
        }
    }

    fun markRead(id: String) {
        runCatching { LocalDb.get().markNotificationRead(id) }
        reload()
    }

    fun clearAll() {
        runCatching { LocalDb.get().clearNotifications() }
        reload()
    }

    fun scan(app: AppData) {
        val db = runCatching { LocalDb.get() }.getOrNull() ?: return
        val watch = WatchlistStore.symbols.toList()
        val nameBySymbol = app.stocks.associate { it.symbol to it.name }
        var fresh = 0
        if (watch.isNotEmpty()) {
            for (item in app.news) {
                if (item.title.isBlank()) continue
                val hit = watch.firstOrNull { sym ->
                    mentions(item, sym, nameBySymbol[sym] ?: "", aliasMap[sym].orEmpty())
                }
                if (hit != null) learnAliases(item, hit)
                if (hit != null) {
                    val inserted = db.insertNotification(
                        id = "news:${item.title.hashCode()}",
                        title = item.title,
                        source = item.sourceLabel,
                        url = item.launchUrl,
                        timeIso = item.createdDate.ifBlank { Instant.now().toString() },
                        symbol = hit,
                        kind = "news",
                    )
                    if (inserted) fresh++
                }
            }
        }
        // Price alerts: fire only on an actual side change vs the alert price.
        val state = runCatching {
            JSONObject(db.metaGet("alert_state") ?: "{}")
        }.getOrDefault(JSONObject())
        for (alert in AlertStore.items) {
            val stock = app.stock(alert.symbol) ?: continue
            if (stock.ltp <= 0) continue
            val side = if (stock.ltp >= alert.price) "above" else "below"
            val prev = state.optString(alert.symbol)
            if (prev.isNotBlank() && prev != side) {
                val verb = if (side == "above") "rose above" else "fell below"
                val hourBucket = System.currentTimeMillis() / 3_600_000
                val inserted = db.insertNotification(
                    id = "price:${alert.symbol}:${alert.price}:$hourBucket",
                    title = "${alert.symbol} $verb Rs ${plainNum(alert.price, 1)} — now Rs ${plainNum(stock.ltp, 1)}",
                    source = "Price alert",
                    url = "",
                    timeIso = Instant.now().toString(),
                    symbol = alert.symbol,
                    kind = "price",
                )
                if (inserted) fresh++
            }
            state.put(alert.symbol, side)
        }
        db.metaSet("alert_state", state.toString())
        if (fresh > 0 || items.isEmpty()) reload()
    }

    private val devanagariWord = Regex("[\u0900-\u097F]+(?:-[\u0900-\u097F]+)?")
    private val aliasSuffixStems = listOf(
        "बैंक", "लिमिटेड", "इन्स्योरेन्स", "हाइड्रोपावर", "हाइड्रो", "फाइनान्स",
        "ऊर्जा", "पावर", "विकास", "कम्पनी", "होटल", "सिमेन्ट", "समूह",
    )
    private val caseEndings = listOf("द्वारा", "लाई", "बाट", "सँग", "सम्म", "हरू", "ले", "को", "का", "की", "मा")

    private fun stemPhrase(phrase: String): String {
        val words = phrase.split(" ")
        var last = words.last()
        for (e in caseEndings) {
            if (last.endsWith(e) && last.length - e.length >= 3) {
                last = last.dropLast(e.length)
                break
            }
        }
        return (words.dropLast(1) + last).joinToString(" ")
    }

    /** Learn Devanagari name phrases from a matched story for future matching. */
    private fun learnAliases(item: NewsItem, symbol: String) {
        val text = item.title + " " + item.description
        val words = devanagariWord.findAll(text).map { it.value }.toList()
        val candidates = HashSet<String>()
        for (n in 2..3) {
            for (i in 0..words.size - n) {
                val gram = words.subList(i, i + n)
                if (gram.first() in aliasSuffixStems) continue
                if (aliasSuffixStems.any { gram.last().startsWith(it) }) {
                    candidates.add(stemPhrase(gram.joinToString(" ")))
                }
            }
        }
        // Guard against pollution: only learn phrases anchored on a known
        // alias's first word (e.g. प्रभु बैंक -> other प्रभु ... phrases),
        // never unrelated companies merely co-mentioned in the same story.
        val knownFirstWords = aliasMap[symbol].orEmpty()
            .mapNotNull { it.split(" ").firstOrNull() }
            .toSet()
        val db = runCatching { LocalDb.get() }.getOrNull() ?: return
        var learned = false
        for (alias in candidates) {
            if (alias.split(" ").firstOrNull() !in knownFirstWords) continue
            if (db.addAlias(symbol, alias)) learned = true
        }
        if (learned) {
            aliasMap = db.allAliases()
        }
    }

    private fun mentions(item: NewsItem, symbol: String, companyName: String, aliases: List<String>): Boolean {
        val haystack = (item.title + " " + item.description)
        if (aliases.any { it.isNotBlank() && haystack.contains(it) }) return true
        val symbolRe = Regex("(?<![A-Za-z0-9])" + Regex.escape(symbol) + "(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
        if (symbolRe.containsMatchIn(haystack)) return true
        val lower = haystack.lowercase()
        if (companyName.isNotBlank() && lower.contains(companyName.lowercase())) return true
        val distinctive = companyName.lowercase().split(Regex("\\s+"))
            .filter { it.length >= 4 }
            .take(2)
            .joinToString(" ")
        return distinctive.length >= 8 && lower.contains(distinctive)
    }
}
