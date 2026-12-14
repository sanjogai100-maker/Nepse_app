package com.anepse.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Direct-from-NEPSE sync + local computation orchestration (the app-side
 * replacement for the Go backend):
 *
 * 1. First run imports the bundled snapshot into LocalDb.
 * 2. Refresh pulls the live snapshot (indices/daily stats/company list +
 *    security ids) and the floorsheet incrementally from
 *    nepalstock.com.np, stores trades, and recomputes day candles/quotes.
 * 3. AppData stocks/home are reloaded from the DB.
 * 4. Every computed dataset (technicals, screener, patterns, breakouts,
 *    signals, contribution...) is recomputed on-device into ToolData
 *    overrides, so screens render backend-grade results with no server.
 *
 * Everything is best-effort: any failure keeps the previous data.
 */
object NepseSync {

    var lastSyncAt by mutableStateOf<String?>(null)
    var lastSyncMessage by mutableStateOf("Not synced this session")
    var marketStatusText by mutableStateOf("—")

    private val zone: ZoneId = ZoneId.of("Asia/Kathmandu")
    private val client = NepseClient()

    /** NEPSE session: Sun–Thu (NPT) 11:00–15:00, with a small lead/lag. */
    fun isMarketOpen(now: ZonedDateTime = ZonedDateTime.now(zone)): Boolean {
        val dow = now.dayOfWeek
        val tradingDay = dow == DayOfWeek.SUNDAY || dow == DayOfWeek.MONDAY ||
            dow == DayOfWeek.TUESDAY || dow == DayOfWeek.WEDNESDAY || dow == DayOfWeek.THURSDAY
        if (!tradingDay) return false
        val t = now.toLocalTime()
        return !t.isBefore(LocalTime.of(10, 55)) && t.isBefore(LocalTime.of(15, 5))
    }

    fun markSynced(message: String) {
        lastSyncAt = Instant.now().toString()
        lastSyncMessage = message
    }

    suspend fun sync(app: AppData, ctx: Context) {
        val db = LocalDb.get()
        withContext(Dispatchers.IO) {
            runCatching { if (!db.seeded()) db.importFromAssets(ctx.applicationContext) }
        }
        val reachable = refreshFromNepse(app)
        reloadFromDb(app)
        withContext(Dispatchers.Default) {
            runCatching { computeOverrides(app) }
        }
        runCatching { PublicData.refreshAll(app, ctx) }
        markSynced(
            if (reachable) "Synced directly from NEPSE · ${db.stockCount()} stocks · ${db.tradeCount()} trades stored"
            else "NEPSE unreachable — using on-device data (${db.stockCount()} stocks)",
        )
    }

    /** Lightweight in-hours poll: snapshot + incremental floorsheet. */
    suspend fun poll(app: AppData) {
        refreshFromNepse(app)
        reloadFromDb(app)
        runCatching { NewsAlerts.scan(app) }
    }

    /** One-symbol refresh used when a stock detail opens. */
    suspend fun refreshSymbol(app: AppData, symbol: String) {
        val db = LocalDb.get()
        runCatching {
            val date = latestSessionDate(db)
            if (date.isNotBlank()) {
                val watermark = db.maxContractId(date)
                val rows = client.fetchFloorsheetIncremental(date, watermark)
                if (rows.isNotEmpty()) {
                    db.insertTrades(enrichBrokerNames(rows))
                    db.recomputeDay(date)
                    reloadFromDb(app)
                }
            }
        }
        // Lazy fundamentals refresh (guarded by freshness inside PublicData):
        // quarterly data changes rarely, so this is at most weekly per symbol.
        runCatching { PublicData.refreshGeneralInfo(symbol) }
        runCatching { PublicData.refreshFundamentals(symbol) }
        // Refresh computed overrides that depend on this symbol's candles.
        withContext(Dispatchers.Default) {
            runCatching {
                Engines.technicalRating(app, symbol)?.let { tech ->
                    app.tools.technicalOverrides = app.tools.technicalOverrides + (symbol to tech)
                }
            }
        }
    }

    private fun latestSessionDate(db: LocalDb): String {
        val stored = db.latestTradeDate()
        val today = LocalDate.now(zone).format(DateTimeFormatter.BASIC_ISO_DATE)
        return stored.ifBlank { today }
    }

    private suspend fun refreshFromNepse(app: AppData): Boolean {
        val db = LocalDb.get()
        var anyOk = false
        val ids = runCatching { client.fetchSecurityIDs() }.getOrDefault(emptyMap())
        if (ids.isNotEmpty()) {
            runCatching { withContext(Dispatchers.IO) { db.setSecurityIds(ids) } }
            anyOk = true
        }
        val snap = runCatching { client.fetchLiveSnapshot(includeSecurities = true) }.getOrNull()
        if (snap != null) {
            anyOk = true
            marketStatusText = snap.marketStatus.ifBlank { "—" }
            withContext(Dispatchers.IO) {
                applySnapshot(db, snap)
            }
        }
        // Floorsheet: try today, then walk back to the latest served session.
        val today = LocalDate.now(zone)
        for (offset in 0..6) {
            val date = today.minusDays(offset.toLong()).format(DateTimeFormatter.BASIC_ISO_DATE)
            try {
                val watermark = withContext(Dispatchers.IO) { db.maxContractId(date) }
                val rows = client.fetchFloorsheetIncremental(date, watermark)
                withContext(Dispatchers.IO) {
                    if (rows.isNotEmpty()) {
                        db.insertTrades(enrichBrokerNames(rows))
                    }
                    db.recomputeDay(date)
                }
                anyOk = true
                break
            } catch (e: Exception) {
                if (offset == 6) {
                    lastSyncMessage = "Floorsheet: ${e.message ?: "unavailable"}"
                }
                continue
            }
        }
        return anyOk
    }

    private fun applySnapshot(db: LocalDb, snap: NepseClient.LiveSnapshot) {
        // Market status meta in the same shape the seed homepage used.
        val statusTime = snap.asOf.ifBlank { Instant.now().toString() }
        val statusObj = JSONObject()
            .put("status", snap.marketStatus)
            .put("time", statusTime)
        db.metaSet("market_status", statusObj.toString())

        // Indices with original name normalisation (NEPSE Index -> NEPSE,
        // strip " SubIndex"/" Index" suffixes, dedupe).
        fun normalize(name: String): String {
            var n = name.trim()
            for (suffix in listOf(" SubIndex", " Index")) {
                if (n.endsWith(suffix)) n = n.dropLast(suffix.length).trim()
            }
            return if (n.equals("NEPSE", true)) "NEPSE" else n
        }
        val existing = db.indices()
        val existingByName = (existing.first + existing.second).associateBy { it.name.lowercase() }
        val mainItems = ArrayList<IndexItem>()
        val seenMain = HashSet<String>()
        val mains = snap.mains.ifEmpty { listOfNotNull(snap.nepseIndex) }
        for (q in mains) {
            val name = normalize(q.name)
            if (name.isBlank() || !seenMain.add(name.lowercase())) continue
            val old = existingByName[name.lowercase()]
            mainItems.add(
                IndexItem(
                    name = name,
                    symbol = if (name == "NEPSE") "NEPSE" else old?.symbol ?: normalizeSymbol(name),
                    value = q.value, change = q.change, changePercent = q.changePct,
                    sector = old?.sector,
                ),
            )
        }
        db.upsertIndices(mainItems, sub = false)
        val seenSub = HashSet<String>()
        val subItems = ArrayList<IndexItem>()
        for (q in snap.sectors) {
            val name = normalize(q.name)
            if (name.isBlank() || name == "NEPSE" || !seenSub.add(name.lowercase())) continue
            val old = existingByName[name.lowercase()]
            subItems.add(
                IndexItem(
                    name = name,
                    symbol = old?.symbol ?: normalizeSymbol(name),
                    value = q.value, change = q.change, changePercent = q.changePct,
                    sector = old?.sector,
                ),
            )
        }
        if (subItems.isNotEmpty()) db.upsertIndices(subItems, sub = true)

        // Securities meta (official name/sector/instrument type).
        for (sec in snap.securities) {
            db.upsertStockMeta(sec.symbol, sec.name, sec.sector, sec.instrumentType, "nepse-securities")
        }
        // Daily stats quotes.
        for (ds in snap.dailyStats) {
            db.upsertQuote(
                ds.symbol, ds.lastTradedPrice, ds.previousClose,
                ds.percentageChange, ds.totalTradeQty, "nepse-daily-stat",
            )
        }
    }

    private fun normalizeSymbol(name: String): String =
        name.uppercase().replace(" ", "").replace("&", "").replace("/", "")

    private fun enrichBrokerNames(rows: List<StoredTrade>): List<StoredTrade> {
        val db = LocalDb.get()
        val names = HashMap<Int, String>()
        runCatching {
            db.readableDatabase.rawQuery(
                "SELECT buyer_id, buyer_name FROM trades WHERE buyer_name != '' GROUP BY buyer_id", null,
            ).use { c ->
                while (c.moveToNext()) {
                    val nm = c.getString(1)
                    if (!nm.isNullOrBlank()) names[c.getInt(0)] = nm
                }
            }
            db.readableDatabase.rawQuery(
                "SELECT seller_id, seller_name FROM trades WHERE seller_name != '' GROUP BY seller_id", null,
            ).use { c ->
                while (c.moveToNext()) {
                    val nm = c.getString(1)
                    if (!nm.isNullOrBlank()) names[c.getInt(0)] = nm
                }
            }
        }
        return rows.map { t ->
            t.copy(
                buyerName = t.buyerName.ifBlank { names[t.buyerId] ?: "" },
                sellerName = t.sellerName.ifBlank { names[t.sellerId] ?: "" },
            )
        }
    }

    internal fun reloadFromDb(app: AppData) {
        val db = LocalDb.get()
        val stocks = runCatching { withDb { db.allStocks() } }.getOrNull()
        if (!stocks.isNullOrEmpty()) {
            app.stocks = stocks
        }
        val (mains, subs) = runCatching { db.indices() }.getOrNull() ?: (emptyList<IndexItem>() to emptyList())
        val statusRaw = runCatching { db.metaGet("market_status") }.getOrNull()
        val statusObj = statusRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
        val old = app.home
        app.home = old.copy(
            status = statusObj?.optString("status")?.ifBlank { old.status } ?: old.status,
            statusTime = statusObj?.optString("time")?.ifBlank { old.statusTime } ?: old.statusTime,
            indices = mains.ifEmpty { old.indices },
            subIndices = subs.ifEmpty { old.subIndices },
        )
        marketStatusText = app.home.status
    }

    private inline fun <T> withDb(block: () -> T): T = block()

    /** Recompute every derived dataset on-device into ToolData overrides. */
    internal fun computeOverrides(app: AppData) {
        val tools = app.tools
        runCatching { tools.technicalListOverride = Engines.technicalSummaries(app) }
        runCatching { tools.screenerOverride = Engines.screener(app) }
        runCatching { tools.breakoutOverride = Engines.breakouts(app) }
        runCatching { tools.candlePatternsOverride = Engines.candlestickPatterns(app) }
        runCatching { tools.supportResistanceOverride = Engines.supportResistance(app) }
        runCatching { tools.consolidatingOverride = Engines2.consolidating(app) }
        runCatching { tools.freshOverride = Engines2.freshSignals(app) }
        runCatching { tools.trendOverride = Engines2.trendSignals(app) }
        runCatching { tools.divergenceOverride = Engines2.divergence(app) }
        runCatching { tools.hotOverride = Engines2.hot(app) }
        runCatching { tools.shockerOverride = Engines2.volumeShockers(app) }
        runCatching { tools.unusualOverride = Engines2.unusualTrades(app) }
        runCatching { tools.bulkOverride = Engines2.bulkTrades(app) }
        runCatching { tools.contributionOverride = Engines2.contribution(app) }
        runCatching { computePlayerChoices(app) }
    }

    private fun computePlayerChoices(app: AppData) {
        val db = LocalDb.get()
        val date = db.latestTradeDate()
        if (date.isBlank()) return
        val trades = db.tradesForDate(date)
        if (trades.isEmpty()) return
        val brokerAmount = HashMap<Int, Double>()
        for (t in trades) {
            brokerAmount[t.buyerIdShell()] = (brokerAmount[t.buyerIdShell()] ?: 0.0) + t.amount
            brokerAmount[t.sellerIdShell()] = (brokerAmount[t.sellerIdShell()] ?: 0.0) + t.amount
        }
        val players = brokerAmount.entries.sortedByDescending { it.value }.take(10).map { it.key }.toSet()
        val bySymbol = HashMap<String, Pair<Double, Double>>()
        for (t in trades) {
            val cur = bySymbol[t.symbol] ?: (0.0 to 0.0)
            val playerAmt = if (t.buyerIdShell() in players || t.sellerIdShell() in players) cur.first + t.amount else cur.first
            bySymbol[t.symbol] = playerAmt to (cur.second + t.amount)
        }
        val rows = bySymbol.entries.mapNotNull { (symbol, amounts) ->
            val st = app.stock(symbol) ?: return@mapNotNull null
            if (amounts.second <= 0) return@mapNotNull null
            st to amounts
        }.sortedByDescending { it.second.first / it.second.second }.take(100).map { (st, amounts) ->
            RankedStock(
                st.symbol, st.name, st.iconUrl, st.ltp, st.change, st.changePercent, st.sector,
                extras = listOf(
                    "Player turnover" to Fmt.compactMoney(amounts.first),
                    "Player share" to "${plainNum(amounts.first / amounts.second * 100)}%",
                ),
            )
        }
        if (rows.isNotEmpty()) {
            app.tools.computedOverrides = app.tools.computedOverrides + ("player-choices" to rows)
        }
    }

    private fun StoredTrade.buyerIdShell(): Int = buyerId
    private fun StoredTrade.sellerIdShell(): Int = sellerId

    // ---- per-screen fetch helpers (local compute, same names screens used) ----

    suspend fun fetchTechnicalList(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.technicalListOverride = Engines.technicalSummaries(app) }
        }
    }

    suspend fun fetchPatterns(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.candlePatternsOverride = Engines.candlestickPatterns(app) }
        }
    }

    suspend fun fetchBreakouts(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.breakoutOverride = Engines.breakouts(app) }
        }
    }

    suspend fun fetchSupportResistance(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.supportResistanceOverride = Engines.supportResistance(app) }
        }
    }

    suspend fun fetchScreener(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.screenerOverride = Engines.screener(app) }
        }
    }

    suspend fun fetchConsolidating(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.consolidatingOverride = Engines2.consolidating(app) }
        }
    }

    suspend fun fetchFresh(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.freshOverride = Engines2.freshSignals(app) }
        }
    }

    suspend fun fetchTrend(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.trendOverride = Engines2.trendSignals(app) }
        }
    }

    suspend fun fetchDivergence(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.divergenceOverride = Engines2.divergence(app) }
        }
    }

    suspend fun fetchHot(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.hotOverride = Engines2.hot(app) }
        }
    }

    suspend fun fetchShockers(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.shockerOverride = Engines2.volumeShockers(app) }
        }
    }

    suspend fun fetchUnusual(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.unusualOverride = Engines2.unusualTrades(app) }
        }
    }

    suspend fun fetchBulk(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.bulkOverride = Engines2.bulkTrades(app) }
        }
    }

    suspend fun fetchContribution(app: AppData) {
        withContext(Dispatchers.Default) {
            runCatching { app.tools.contributionOverride = Engines2.contribution(app) }
        }
    }

    /** Scans compute locally in their screens from DB candles; this fills
     *  the player-choices override (DB-trades based) when asked. */
    suspend fun fetchComputedTool(app: AppData, key: String, path: String) {
        withContext(Dispatchers.Default) {
            runCatching {
                if (key == "player-choices") computePlayerChoices(app)
                // Other presets compute in-screen from candles (Scans.kt).
            }
        }
    }
}
