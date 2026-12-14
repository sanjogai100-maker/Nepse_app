package com.anepse.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

/**
 * On-device SQLite store (replaces the Go backend's database when the app
 * runs standalone). Schema mirrors backend/store.go:
 * stocks, indices, candles, trades, meta.
 *
 * First run imports the bundled asset snapshot (stocks, indices, candles,
 * floorsheets, intraday) in a background coroutine; after that the DB is
 * the live store: NepseSync upserts quotes and appends floorsheet trades,
 * recomputing candles/aggregates locally.
 */
class LocalDb private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx.applicationContext, "anepse.db", null, 4) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE stocks(
                symbol TEXT PRIMARY KEY, name TEXT, sector TEXT, instrument_type TEXT, fiscal_year TEXT,
                ltp REAL, change REAL, change_pct REAL, open REAL, high REAL, low REAL, previous_close REAL,
                turnover REAL, volume INTEGER, transactions INTEGER, market_cap REAL, float_cap REAL,
                eps REAL, pe_ratio REAL, book_value REAL, high52 REAL, low52 REAL, one_year_yield REAL,
                listed_shares INTEGER, public_shares INTEGER, promoter_shares INTEGER,
                paid_up_capital REAL, face_value REAL, icon_url TEXT, last_updated_time TEXT,
                security_id INTEGER, source TEXT, updated_at TEXT)""",
        )
        db.execSQL("CREATE INDEX idx_stocks_sector ON stocks(sector)")
        db.execSQL(
            """CREATE TABLE indices(
                name TEXT PRIMARY KEY, symbol TEXT, current_value REAL, change REAL, change_pct REAL,
                sector TEXT, is_sub INTEGER DEFAULT 0, updated_at TEXT)""",
        )
        db.execSQL(
            """CREATE TABLE candles(
                symbol TEXT NOT NULL, ts INTEGER NOT NULL, intraday INTEGER NOT NULL DEFAULT 0,
                o REAL, h REAL, l REAL, c REAL, v REAL,
                PRIMARY KEY(symbol, ts, intraday))""",
        )
        db.execSQL(
            """CREATE TABLE trades(
                contract_id INTEGER PRIMARY KEY, business_date TEXT NOT NULL, symbol TEXT NOT NULL,
                buyer_id INTEGER, seller_id INTEGER, buyer_name TEXT, seller_name TEXT,
                qty INTEGER, rate REAL, amount REAL, trade_time TEXT)""",
        )
        db.execSQL("CREATE INDEX idx_trades_symbol_date ON trades(symbol, business_date)")
        db.execSQL("CREATE INDEX idx_trades_date ON trades(business_date)")
        db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        createCacheTables(db)
        createNotificationTable(db)
        createAliasTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createCacheTables(db)
        if (oldVersion < 3) createNotificationTable(db)
        if (oldVersion < 4) createAliasTable(db)
    }

    private fun createNotificationTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS notifications(
                id TEXT PRIMARY KEY, title TEXT, source TEXT, url TEXT,
                time_iso TEXT, symbol TEXT, kind TEXT, is_read INTEGER DEFAULT 0)""",
        )
    }

    data class NotificationRow(
        val id: String, val title: String, val source: String, val url: String,
        val timeIso: String, val symbol: String, val kind: String, val read: Boolean,
    )

    fun insertNotification(id: String, title: String, source: String, url: String, timeIso: String, symbol: String, kind: String): Boolean {
        val cv = ContentValues().apply {
            put("id", id); put("title", title); put("source", source); put("url", url)
            put("time_iso", timeIso); put("symbol", symbol); put("kind", kind); put("is_read", 0)
        }
        return writableDatabase.insertWithOnConflict("notifications", null, cv, SQLiteDatabase.CONFLICT_IGNORE) >= 0 &&
            writableDatabase.rawQuery("SELECT changes()", null).use { it.moveToFirst() && it.getInt(0) > 0 }
    }

    fun notifications(limit: Int = 100): List<NotificationRow> {
        val out = ArrayList<NotificationRow>()
        readableDatabase.rawQuery(
            "SELECT id,title,source,url,time_iso,symbol,kind,is_read FROM notifications ORDER BY rowid DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    NotificationRow(
                        id = c.getString(0) ?: "", title = c.getString(1) ?: "",
                        source = c.getString(2) ?: "", url = c.getString(3) ?: "",
                        timeIso = c.getString(4) ?: "", symbol = c.getString(5) ?: "",
                        kind = c.getString(6) ?: "news", read = c.getInt(7) != 0,
                    ),
                )
            }
        }
        return out
    }

    fun unreadNotificationCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM notifications WHERE is_read=0", null,
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun markNotificationRead(id: String) {
        val cv = ContentValues().apply { put("is_read", 1) }
        writableDatabase.update("notifications", cv, "id=?", arrayOf(id))
    }

    fun markAllNotificationsRead() {
        val cv = ContentValues().apply { put("is_read", 1) }
        writableDatabase.update("notifications", cv, null, null)
    }

    fun clearNotifications() {
        writableDatabase.delete("notifications", null, null)
    }

    private fun createCacheTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS fixtures(key TEXT PRIMARY KEY, json TEXT NOT NULL, fetched_at TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS sections(symbol TEXT NOT NULL, kind TEXT NOT NULL, json TEXT NOT NULL, PRIMARY KEY(symbol, kind))")
    }

    // ---------- fixture cache (direct public-data fetches) ----------
    fun getFixture(key: String): String? = readableDatabase.rawQuery(
        "SELECT json FROM fixtures WHERE key=?", arrayOf(key),
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    fun fixtureTime(key: String): Long = readableDatabase.rawQuery(
        "SELECT fetched_at FROM fixtures WHERE key=?", arrayOf(key),
    ).use { c ->
        if (c.moveToFirst()) {
            runCatching { java.time.Instant.parse(c.getString(0)).toEpochMilli() }.getOrDefault(0L)
        } else 0L
    }

    fun putFixture(key: String, json: String) {
        val cv = ContentValues().apply {
            put("key", key); put("json", json); put("fetched_at", Instant.now().toString())
        }
        writableDatabase.insertWithOnConflict("fixtures", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun putSection(symbol: String, kind: String, json: String) {
        val cv = ContentValues().apply {
            put("symbol", symbol); put("kind", kind); put("json", json)
        }
        writableDatabase.insertWithOnConflict("sections", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getSection(symbol: String, kind: String): String? = readableDatabase.rawQuery(
        "SELECT json FROM sections WHERE symbol=? AND kind=?", arrayOf(symbol, kind),
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    // ---------- meta ----------
    fun metaGet(key: String): String? = readableDatabase.rawQuery(
        "SELECT value FROM meta WHERE key=?", arrayOf(key),
    ).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    fun metaSet(key: String, value: String) {
        val cv = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        writableDatabase.insertWithOnConflict("meta", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun seeded(): Boolean = metaGet("seed_version") == "1"

    // ---------- stocks ----------
    private fun stockCv(s: Stock, source: String): ContentValues = ContentValues().apply {
        put("symbol", s.symbol); put("name", s.name); put("sector", s.sector)
        put("instrument_type", s.instrumentType); put("fiscal_year", s.fiscalYear)
        put("ltp", s.ltp); put("change", s.change); put("change_pct", s.changePercent)
        put("open", s.open); put("high", s.high); put("low", s.low); put("previous_close", s.previousClose)
        put("turnover", s.turnover); put("volume", s.volume); put("transactions", s.transactions)
        put("market_cap", s.marketCap); put("float_cap", s.marketCap * 0.0 + floatCapOf(s))
        put("eps", s.eps); put("pe_ratio", s.peRatio); put("book_value", s.bookValue)
        put("high52", s.fiftyTwoWeekHigh); put("low52", s.fiftyTwoWeekLow)
        put("one_year_yield", s.oneYearYield)
        put("listed_shares", s.listedShares); put("public_shares", s.publicShares)
        put("promoter_shares", s.promoterShares)
        put("paid_up_capital", s.paidUpCapital); put("face_value", s.faceValue)
        put("icon_url", s.iconUrl ?: "")
        put("last_updated_time", s.lastUpdatedTime)
        put("source", source); put("updated_at", Instant.now().toString())
    }

    private fun floatCapOf(s: Stock): Double =
        if (s.listedShares > 0) s.marketCap * s.publicShares.toDouble() / s.listedShares else 0.0

    fun upsertStocks(stocks: List<Stock>, source: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            stocks.forEach { st ->
                db.insertWithOnConflict("stocks", null, stockCv(st, source), SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Quote-only upsert from a live daily-stat row (keeps fundamentals). */
    fun upsertQuote(symbol: String, ltp: Double, prevClose: Double, changePct: Double, qty: Long, source: String) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("symbol", symbol); put("ltp", ltp); put("previous_close", prevClose)
            put("change", ltp - prevClose); put("change_pct", changePct); put("volume", qty)
            put("source", source); put("updated_at", Instant.now().toString())
        }
        val exists = db.rawQuery("SELECT 1 FROM stocks WHERE symbol=?", arrayOf(symbol)).use { it.moveToFirst() }
        if (exists) {
            db.update("stocks", cv, "symbol=?", arrayOf(symbol))
        } else {
            db.insertWithOnConflict("stocks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun upsertStockMeta(symbol: String, name: String, sector: String, instrumentType: String, source: String) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("symbol", symbol)
            if (name.isNotBlank()) put("name", name)
            if (sector.isNotBlank()) put("sector", sector)
            if (instrumentType.isNotBlank()) put("instrument_type", instrumentType)
            put("source", source); put("updated_at", Instant.now().toString())
        }
        val exists = db.rawQuery("SELECT 1 FROM stocks WHERE symbol=?", arrayOf(symbol)).use { it.moveToFirst() }
        if (exists) db.update("stocks", cv, "symbol=?", arrayOf(symbol))
        else db.insertWithOnConflict("stocks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun updateStockFields(symbol: String, fields: Map<String, Any>) {
        if (fields.isEmpty()) return
        val cv = ContentValues()
        fields.forEach { (k, v) ->
            when (v) {
                is String -> cv.put(k, v)
                is Double -> cv.put(k, v)
                is Long -> cv.put(k, v)
                is Int -> cv.put(k, v)
            }
        }
        cv.put("updated_at", Instant.now().toString())
        writableDatabase.update("stocks", cv, "symbol=?", arrayOf(symbol))
    }

    fun setSecurityId(symbol: String, id: Int) {
        val cv = ContentValues().apply { put("security_id", id) }
        writableDatabase.update("stocks", cv, "symbol=?", arrayOf(symbol))
    }

    fun setSecurityIds(ids: Map<String, Int>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { (sym, id) -> setSecurityId(sym, id) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun securityId(symbol: String): Int? = readableDatabase.rawQuery(
        "SELECT security_id FROM stocks WHERE symbol=?", arrayOf(symbol),
    ).use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getInt(0).takeIf { it > 0 } else null
    }

    fun allStocks(): List<Stock> {
        val out = ArrayList<Stock>()
        readableDatabase.rawQuery("SELECT * FROM stocks ORDER BY symbol", null).use { c ->
            val cols = (0 until c.columnCount).map { c.getColumnName(it) }
            fun idx(n: String) = cols.indexOf(n)
            while (c.moveToNext()) {
                fun d(n: String): Double = c.getDouble(idx(n))
                fun l(n: String): Long = c.getLong(idx(n))
                fun s(n: String): String = c.getString(idx(n)) ?: ""
                out.add(
                    Stock(
                        symbol = s("symbol"), name = s("name"),
                        ltp = d("ltp"), change = d("change"), changePercent = d("change_pct"),
                        iconUrl = s("icon_url").takeIf { it.isNotBlank() },
                        sector = s("sector"),
                        open = d("open"), high = d("high"), low = d("low"), previousClose = d("previous_close"),
                        turnover = d("turnover"), volume = l("volume"), transactions = l("transactions"),
                        marketCap = d("market_cap"), eps = d("eps"), peRatio = d("pe_ratio"),
                        bookValue = d("book_value"),
                        fiftyTwoWeekHigh = d("high52"), fiftyTwoWeekLow = d("low52"),
                        oneYearYield = d("one_year_yield"),
                        listedShares = l("listed_shares"), publicShares = l("public_shares"),
                        promoterShares = l("promoter_shares"),
                        paidUpCapital = d("paid_up_capital"), faceValue = d("face_value"),
                        instrumentType = s("instrument_type"), fiscalYear = s("fiscal_year"),
                        lastUpdatedTime = s("last_updated_time"),
                    ),
                )
            }
        }
        return out
    }

    fun stockCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM stocks", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    // ---------- indices ----------
    fun upsertIndices(items: List<IndexItem>, sub: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            items.forEach { itm ->
                val cv = ContentValues().apply {
                    put("name", itm.name)
                    put("symbol", itm.symbol.ifBlank { itm.name })
                    put("current_value", itm.value); put("change", itm.change)
                    put("change_pct", itm.changePercent)
                    put("sector", itm.sector)
                    put("is_sub", if (sub) 1 else 0)
                    put("updated_at", Instant.now().toString())
                }
                db.insertWithOnConflict("indices", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun indices(): Pair<List<IndexItem>, List<IndexItem>> {
        val mains = ArrayList<IndexItem>()
        val subs = ArrayList<IndexItem>()
        readableDatabase.rawQuery(
            "SELECT name,symbol,current_value,change,change_pct,sector,is_sub FROM indices ORDER BY is_sub, (symbol='NEPSE') DESC, name",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val item = IndexItem(
                    name = c.getString(0) ?: "",
                    symbol = c.getString(1) ?: "",
                    value = c.getDouble(2), change = c.getDouble(3), changePercent = c.getDouble(4),
                    sector = c.getString(5),
                )
                if (c.getInt(6) != 0) subs.add(item) else mains.add(item)
            }
        }
        return mains to subs
    }

    // ---------- candles ----------
    fun candles(symbol: String, intraday: Boolean): List<Candle> {
        val flag = if (intraday) 1 else 0
        val out = ArrayList<Candle>()
        readableDatabase.rawQuery(
            "SELECT ts,o,h,l,c,v FROM candles WHERE symbol=? AND intraday=? ORDER BY ts",
            arrayOf(symbol, flag.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(Candle(c.getLong(0), c.getDouble(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getLong(5)))
            }
        }
        return out
    }

    fun insertCandles(symbol: String, candles: List<Candle>, intraday: Boolean) {
        if (candles.isEmpty()) return
        val db = writableDatabase
        val flag = if (intraday) 1 else 0
        db.beginTransaction()
        try {
            val stmt = db.compileStatement(
                "INSERT OR REPLACE INTO candles(symbol,ts,intraday,o,h,l,c,v) VALUES(?,?,?,?,?,?,?,?)",
            )
            for (c in candles) {
                stmt.bindString(1, symbol); stmt.bindLong(2, c.time); stmt.bindLong(3, flag.toLong())
                stmt.bindDouble(4, c.open); stmt.bindDouble(5, c.high); stmt.bindDouble(6, c.low)
                stmt.bindDouble(7, c.close); stmt.bindDouble(8, c.volume.toDouble())
                stmt.executeInsert()
                stmt.clearBindings()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun candleSymbols(): List<String> = readableDatabase.rawQuery(
        "SELECT DISTINCT symbol FROM candles WHERE intraday=0 ORDER BY symbol", null,
    ).use { c ->
        val out = ArrayList<String>()
        while (c.moveToNext()) out.add(c.getString(0))
        out
    }

    // ---------- trades ----------
    fun insertTrades(trades: List<StoredTrade>): Int {
        if (trades.isEmpty()) return 0
        val db = writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            val stmt = db.compileStatement(
                "INSERT OR IGNORE INTO trades(contract_id,business_date,symbol,buyer_id,seller_id,buyer_name,seller_name,qty,rate,amount,trade_time) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
            )
            for (t in trades) {
                stmt.bindLong(1, t.contractId); stmt.bindString(2, t.businessDate); stmt.bindString(3, t.symbol)
                stmt.bindLong(4, t.buyerId.toLong()); stmt.bindLong(5, t.sellerId.toLong())
                stmt.bindString(6, t.buyerName); stmt.bindString(7, t.sellerName)
                stmt.bindLong(8, t.qty); stmt.bindDouble(9, t.rate); stmt.bindDouble(10, t.amount)
                stmt.bindString(11, t.time)
                if (stmt.executeInsert() >= 0) inserted++
                stmt.clearBindings()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return inserted
    }

    fun maxContractId(date: String): Long = readableDatabase.rawQuery(
        "SELECT COALESCE(MAX(contract_id),0) FROM trades WHERE business_date=?", arrayOf(date),
    ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun latestTradeDate(): String = readableDatabase.rawQuery(
        "SELECT COALESCE(MAX(business_date),'') FROM trades", null,
    ).use { if (it.moveToFirst()) it.getString(0) ?: "" else "" }

    fun tradesForSymbol(symbol: String, date: String): List<StoredTrade> {
        val out = ArrayList<StoredTrade>()
        readableDatabase.rawQuery(
            "SELECT contract_id,business_date,symbol,buyer_id,seller_id,buyer_name,seller_name,qty,rate,amount,trade_time FROM trades WHERE symbol=? AND business_date=? ORDER BY contract_id",
            arrayOf(symbol, date),
        ).use { c ->
            while (c.moveToNext()) out.add(scanTrade(c))
        }
        return out
    }

    fun tradesForDate(date: String): List<StoredTrade> {
        val out = ArrayList<StoredTrade>()
        readableDatabase.rawQuery(
            "SELECT contract_id,business_date,symbol,buyer_id,seller_id,buyer_name,seller_name,qty,rate,amount,trade_time FROM trades WHERE business_date=? ORDER BY contract_id",
            arrayOf(date),
        ).use { c ->
            while (c.moveToNext()) out.add(scanTrade(c))
        }
        return out
    }

    private fun scanTrade(c: android.database.Cursor): StoredTrade = StoredTrade(
        contractId = c.getLong(0), businessDate = c.getString(1) ?: "", symbol = c.getString(2) ?: "",
        buyerId = c.getInt(3), sellerId = c.getInt(4),
        buyerName = c.getString(5) ?: "", sellerName = c.getString(6) ?: "",
        qty = c.getLong(7), rate = c.getDouble(8), amount = c.getDouble(9),
        time = c.getString(10) ?: "",
    )

    fun tradeCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM trades", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }

    /**
     * Rebuilds daily + 1-minute candles and stock quotes for one business
     * date from stored trades (mirror of backend recomputeDay).
     */
    fun recomputeDay(date: String): Int {
        val trades = tradesForDate(date)
        if (trades.isEmpty()) return 0
        val zone = ZoneId.of("Asia/Kathmandu")
        val dayStart = java.time.LocalDate.parse(
            "${date.substring(0, 4)}-${date.substring(4, 6)}-${date.substring(6, 8)}",
        ).atStartOfDay(zone).toEpochSecond()
        val bySymbol = trades.groupBy { it.symbol }
        var symbols = 0
        val db = writableDatabase
        for ((symbol, rows) in bySymbol) {
            val sorted = rows.sortedBy { it.contractId }
            val first = sorted.first()
            val last = sorted.last()
            var high = first.rate
            var low = first.rate
            var qtySum = 0L
            var amtSum = 0.0
            for (r in sorted) {
                high = maxOf(high, r.rate)
                low = minOf(low, r.rate)
                qtySum += r.qty
                amtSum += r.amount
            }
            insertCandles(symbol, listOf(Candle(dayStart, first.rate, high, low, last.rate, qtySum)), false)
            // 1-minute candles
            val minutes = LinkedHashMap<Long, Candle>()
            for (r in sorted) {
                if (r.time.isBlank()) continue
                val parts = r.time.split(":")
                if (parts.size < 2) continue
                val hh = parts[0].toIntOrNull() ?: continue
                val mm = parts[1].toIntOrNull() ?: continue
                val ts = dayStart + hh * 3600L + mm * 60L
                val existing = minutes[ts]
                if (existing == null) {
                    minutes[ts] = Candle(ts, r.rate, r.rate, r.rate, r.rate, r.qty)
                } else {
                    existing.let {
                        minutes[ts] = Candle(
                            ts, it.open, maxOf(it.high, r.rate), minOf(it.low, r.rate), r.rate, it.volume + r.qty,
                        )
                    }
                }
            }
            insertCandles(symbol, minutes.values.toList().sortedBy { it.time }, true)
            var prevClose = 0.0
            db.rawQuery("SELECT previous_close FROM stocks WHERE symbol=?", arrayOf(symbol)).use { c ->
                if (c.moveToFirst()) prevClose = c.getDouble(0)
            }
            val exists = db.rawQuery("SELECT 1 FROM stocks WHERE symbol=?", arrayOf(symbol)).use { it.moveToFirst() }
            if (!exists) continue
            val change = last.rate - prevClose
            val pct = if (prevClose > 0) change / prevClose * 100 else 0.0
            val cv = ContentValues().apply {
                put("open", first.rate); put("high", high); put("low", low); put("ltp", last.rate)
                put("turnover", amtSum); put("volume", qtySum); put("transactions", sorted.size.toLong())
                put("change", change); put("change_pct", pct)
                put("source", "nepse-floorsheet"); put("updated_at", Instant.now().toString())
            }
            db.update("stocks", cv, "symbol=?", arrayOf(symbol))
            symbols++
        }
        return symbols
    }

    // ---------- first-run asset import ----------
    fun importFromAssets(ctx: Context) {
        if (seeded()) return
        val assets = ctx.assets
        fun text(path: String): String? = runCatching {
            assets.open(path).bufferedReader().use { it.readText() }
        }.getOrNull()

        // stocks
        text("data/stocks.json")?.let { raw ->
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: JSONArray()
            val list = ArrayList<Stock>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    Stock(
                        symbol = o.optString("symbol"), name = o.optString("name"),
                        ltp = o.optDouble("ltp"), change = o.optDouble("change"),
                        changePercent = o.optDouble("changePercent"),
                        iconUrl = o.optString("iconUrl").takeIf { it.isNotBlank() },
                        sector = o.optString("sector"),
                        open = o.optDouble("open"), high = o.optDouble("high"), low = o.optDouble("low"),
                        previousClose = o.optDouble("previousClose"),
                        turnover = o.optDouble("turnover"), volume = o.optLong("volume"),
                        transactions = o.optLong("transactions"),
                        marketCap = o.optDouble("marketCap"), eps = o.optDouble("eps"),
                        peRatio = o.optDouble("peRatio"), bookValue = o.optDouble("bookValue"),
                        fiftyTwoWeekHigh = o.optDouble("fiftyTwoWeekHigh"),
                        fiftyTwoWeekLow = o.optDouble("fiftyTwoWeekLow"),
                        oneYearYield = o.optDouble("oneYearYield"),
                        listedShares = o.optLong("listedShares"),
                        publicShares = o.optLong("publicShares"),
                        promoterShares = o.optLong("promoterShares"),
                        paidUpCapital = o.optDouble("paidUpCapital"), faceValue = o.optDouble("faceValue"),
                        instrumentType = o.optString("instrumentType"), fiscalYear = o.optString("fiscalYear"),
                        lastUpdatedTime = o.optString("lastUpdatedTime"),
                    ),
                )
            }
            upsertStocks(list, "seed-snapshot")
        }
        // indices + market status from homepage.json
        text("data/homepage.json")?.let { raw ->
            val root = runCatching { JSONObject(raw) }.getOrNull()
            if (root != null) {
                fun parseIndices(key: String, sub: Boolean) {
                    val arr = root.optJSONArray(key) ?: return
                    val items = ArrayList<IndexItem>()
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        items.add(
                            IndexItem(
                                name = o.optString("name"), symbol = o.optString("symbol"),
                                value = o.optDouble("currentValue"), change = o.optDouble("change"),
                                changePercent = o.optDouble("changePercent"),
                                sector = o.optString("sector").takeIf { it.isNotBlank() && it != "null" },
                            ),
                        )
                    }
                    upsertIndices(items, sub)
                }
                parseIndices("indices", false)
                parseIndices("subIndices", true)
                root.optJSONObject("marketStatus")?.let { metaSet("market_status", it.toString()) }
                root.optJSONArray("marketSummary")?.let { metaSet("market_summary", it.toString()) }
            }
        }
        // candles + intraday
        fun importCandles(dir: String, intraday: Boolean) {
            val files = runCatching { assets.list("data/$dir")?.toList() }.getOrNull() ?: return
            files.filter { it.endsWith(".json") }.forEach { file ->
                val symbol = file.removeSuffix(".json")
                val raw = text("data/$dir/$file") ?: return@forEach
                val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@forEach
                val candles = ArrayList<Candle>(arr.length())
                for (i in 0 until arr.length()) {
                    val row = arr.optJSONArray(i) ?: continue
                    if (row.length() < 6) continue
                    candles.add(
                        Candle(
                            time = row.optLong(0), open = row.optDouble(1), high = row.optDouble(2),
                            low = row.optDouble(3), close = row.optDouble(4), volume = row.optLong(5),
                        ),
                    )
                }
                insertCandles(symbol, candles, intraday)
            }
        }
        importCandles("candles", false)
        importCandles("intraday", true)
        // floorsheets (latest-day snapshots per symbol)
        val floorFiles = runCatching { assets.list("data/tools/floorsheets")?.toList() }.getOrNull() ?: emptyList()
        floorFiles.filter { it.endsWith(".json") }.forEach { file ->
            val symbol = file.removeSuffix(".json")
            val raw = text("data/tools/floorsheets/$file") ?: return@forEach
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@forEach
            val arr = root.optJSONArray("trades") ?: return@forEach
            val trades = ArrayList<StoredTrade>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val cid = o.optLong("contractId", 0L)
                val date = cid.toString().take(8)
                trades.add(
                    StoredTrade(
                        contractId = cid, businessDate = date, symbol = symbol,
                        buyerId = o.optString("buyerBrokerId").toIntOrNull() ?: 0,
                        sellerId = o.optString("sellerBrokerId").toIntOrNull() ?: 0,
                        buyerName = o.optString("buyerBrokerName"),
                        sellerName = o.optString("sellerBrokerName"),
                        qty = o.optLong("quantity", 0L), rate = o.optDouble("rate", 0.0),
                        amount = o.optDouble("amount", 0.0),
                        time = tradeClockHms(o.optString("time")),
                    ),
                )
            }
            insertTrades(trades)
        }
        metaSet("seed_version", "1")
        metaSet("seeded_at", Instant.now().toString())
    }

    private fun createAliasTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS aliases(
                symbol TEXT NOT NULL, alias TEXT NOT NULL,
                PRIMARY KEY(symbol, alias))""",
        )
    }

    fun addAlias(symbol: String, alias: String): Boolean {
        if (alias.isBlank()) return false
        val cv = ContentValues().apply {
            put("symbol", symbol); put("alias", alias)
        }
        return writableDatabase.insertWithOnConflict("aliases", null, cv, SQLiteDatabase.CONFLICT_IGNORE) >= 0 &&
            writableDatabase.rawQuery("SELECT changes()", null).use { it.moveToFirst() && it.getInt(0) > 0 }
    }

    fun allAliases(): Map<String, List<String>> {
        val out = HashMap<String, ArrayList<String>>()
        readableDatabase.rawQuery("SELECT symbol, alias FROM aliases ORDER BY symbol, alias", null).use { c ->
            while (c.moveToNext()) {
                val sym = c.getString(0) ?: continue
                val a = c.getString(1) ?: continue
                out.getOrPut(sym) { ArrayList() }.add(a)
            }
        }
        return out
    }

    companion object {
        @Volatile
        private var instance: LocalDb? = null

        fun init(ctx: Context): LocalDb = instance ?: synchronized(this) {
            instance ?: LocalDb(ctx.applicationContext).also { instance = it }
        }

        fun get(): LocalDb = instance ?: error("LocalDb not initialized")
    }
}

data class StoredTrade(
    val contractId: Long,
    val businessDate: String,
    val symbol: String,
    val buyerId: Int,
    val sellerId: Int,
    val buyerName: String,
    val sellerName: String,
    val qty: Long,
    val rate: Double,
    val amount: Double,
    val time: String,
)

/** HH:MM:SS from floorsheet timestamps (seed rows carry NPT wall-clock with a trailing Z). */
internal fun tradeClockHms(raw: String): String {
    val tIdx = raw.indexOf('T')
    return if (tIdx >= 0 && raw.length >= tIdx + 9) raw.substring(tIdx + 1, tIdx + 9)
    else if (raw.length >= 8) raw.take(8) else ""
}
