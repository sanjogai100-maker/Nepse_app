package com.anepse.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// ---------------------------------------------------------------------------
// Compare Stocks — faithful clone of the original's standalone screen
// (Services > Market Tools > Compare Stocks) and stock-detail Tab 7, which
// share one component there. The clone mirrors that: CompareTable below is
// used by both, prefilled with the current stock inside the detail tab.
// Layout/rows/colors mirror the original: pinned Select V/S header,
// same-sector suggestion chips, alternating full-bleed rows, blue
// LTP/Change values, section bands with rules.
// ---------------------------------------------------------------------------

internal fun openWebUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

/** Plain (ungrouped) trimmed number matching the original's formatting. */
internal fun plainNum(v: Double, decimals: Int = 2): String {
    var s = String.format(Locale.US, "%.${decimals}f", v)
    if (s.contains('.')) s = s.trimEnd('0').trimEnd('.')
    if (s == "-0") s = "0"
    return s
}

internal fun plain1(v: Double): String = String.format(Locale.US, "%.1f", v)

internal fun plainPct(v: Double): String {
    var s = String.format(Locale.US, "%.2f", v)
    if (s.contains('.')) {
        s = s.trimEnd('0')
        if (s.endsWith('.')) s += "0"
    }
    return s
}

internal fun cmpMoney(v: Double): String {
    val a = abs(v)
    val sign = if (v < 0) "-" else ""
    return when {
        a >= 100_000_000_000 -> sign + String.format(Locale.US, "%.2f Kharab", a / 100_000_000_000)
        a >= 1_000_000_000 -> sign + String.format(Locale.US, "%.2f Arba", a / 1_000_000_000)
        a >= 10_000_000 -> sign + String.format(Locale.US, "%.2f Cr", a / 10_000_000)
        a >= 100_000 -> sign + String.format(Locale.US, "%.2f Lkh", a / 100_000)
        else -> plain1(v)
    }
}

internal fun cmpShares(v: Long): String = when {
    v == 0L -> "0 Units"
    abs(v.toDouble()) >= 100_000 -> String.format(Locale.US, "%.2f Lkh Units", v / 100_000.0)
    else -> "${Fmt.indian(v.toDouble(), 0)} Units"
}

private val cmpDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
private val cmpZone: ZoneId = ZoneId.of("Asia/Kathmandu")

/** General-info values with candle-derived fallbacks when bundled general info is absent. */
internal class CompareGeneral(
    val floatCap: Double,
    val high52: Double,
    val low52: Double,
    val paidUpCapital: Double,
    val faceValue: Double,
    val high52Adj: Double,
    val low52Adj: Double,
    val avg120: Double,
    val avg120Adj: Double,
    val avg180: Double,
    val avg180Adj: Double,
    val allTimeHigh: Double,
    val allTimeHighDate: String,
    val allTimeHighAdj: Double,
    val allTimeLow: Double,
    val allTimeLowDate: String,
    val allTimeLowAdj: Double,
    val listingDate: String,
    val unlockingDate: String,
)

internal fun compareGeneral(app: AppData, stock: Stock): CompareGeneral {
    app.stockDetails.general(stock.symbol)?.let { g ->
        return CompareGeneral(
            floatCap = if (g.floatCap > 0) g.floatCap else marketFloatCap(stock),
            high52 = if (g.high52 > 0) g.high52 else stock.fiftyTwoWeekHigh,
            low52 = if (g.low52 > 0) g.low52 else stock.fiftyTwoWeekLow,
            paidUpCapital = g.paidUpCapital,
            faceValue = if (g.faceValue > 0) g.faceValue else stock.faceValue,
            high52Adj = g.high52Adj,
            low52Adj = g.low52Adj,
            avg120 = g.avg120,
            avg120Adj = g.avg120Adj,
            avg180 = g.avg180,
            avg180Adj = g.avg180Adj,
            allTimeHigh = g.allTimeHigh,
            allTimeHighDate = g.allTimeHighDate,
            allTimeHighAdj = if (g.allTimeHighAdj > 0) g.allTimeHighAdj else g.allTimeHigh,
            allTimeLow = g.allTimeLow,
            allTimeLowDate = g.allTimeLowDate,
            allTimeLowAdj = if (g.allTimeLowAdj > 0) g.allTimeLowAdj else g.allTimeLow,
            listingDate = g.listingDate,
            unlockingDate = g.unlockingDate,
        )
    }
    // Derived from bundled daily candles (ADJ == raw when no adjustment series).
    val candles = app.tools.candles(stock.symbol)
    fun avgLast(n: Int): Double =
        if (candles.size >= 20) candles.takeLast(n).map { it.close }.average() else 0.0
    val ath = candles.maxByOrNull { it.close }
    val atl = candles.minByOrNull { it.close }
    fun dateOf(ts: Long): String =
        runCatching { Instant.ofEpochSecond(ts).atZone(cmpZone).format(cmpDateFmt) }.getOrDefault("")
    return CompareGeneral(
        floatCap = marketFloatCap(stock),
        high52 = stock.fiftyTwoWeekHigh,
        low52 = stock.fiftyTwoWeekLow,
        paidUpCapital = stock.paidUpCapital,
        faceValue = stock.faceValue,
        high52Adj = stock.fiftyTwoWeekHigh,
        low52Adj = stock.fiftyTwoWeekLow,
        avg120 = avgLast(120),
        avg120Adj = avgLast(120),
        avg180 = avgLast(180),
        avg180Adj = avgLast(180),
        allTimeHigh = ath?.close ?: 0.0,
        allTimeHighDate = ath?.let { dateOf(it.time) } ?: "",
        allTimeHighAdj = ath?.close ?: 0.0,
        allTimeLow = atl?.close ?: 0.0,
        allTimeLowDate = atl?.let { dateOf(it.time) } ?: "",
        allTimeLowAdj = atl?.close ?: 0.0,
        listingDate = candles.firstOrNull()?.let { dateOf(it.time) } ?: "",
        unlockingDate = "",
    )
}

internal fun marketFloatCap(stock: Stock): Double =
    if (stock.listedShares > 0) stock.marketCap * stock.publicShares.toDouble() / stock.listedShares else 0.0

/** Same-sector suggestion chips: peers ranked by turnover (backend rule). */
internal fun suggestedPeers(app: AppData, stock: Stock, limit: Int = 5): List<Stock> =
    if (stock.sector.isBlank()) emptyList()
    else app.stocks.filter { it.symbol != stock.symbol && it.sector == stock.sector }
        .sortedByDescending { it.turnover }
        .take(limit)

internal fun epsLabel(app: AppData, stock: Stock): String {
    val latest = app.stockDetails.fundamentals(stock.symbol).firstOrNull()
    val quarter = latest?.let { "${it.quarter}/${it.fiscalYear.replace("/", "-")}" } ?: "Q/"
    val eps = latest?.values?.get("eps") ?: stock.eps
    return if (latest != null || stock.eps != 0.0) "${plainNum(eps, 2)} ($quarter)" else " ($quarter)"
}

private data class CmpRow(val label: String, val left: String, val right: String, val blue: Boolean = false)

private fun cmpVal(stock: Stock?, text: String): String = if (stock == null) text else text

@Composable
fun CompareStocksScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar("Compare Stocks", onBack = back)
        CompareTable(app, initialLeft = null)
    }
}

@Composable
fun CompareTable(app: AppData, initialLeft: String?) {
    var leftSymbol by rememberSaveable(initialLeft) { mutableStateOf(initialLeft ?: "") }
    var rightSymbol by rememberSaveable(initialLeft) { mutableStateOf("") }
    var picking by remember { mutableStateOf<String?>(null) } // "L" or "R"
    val left = leftSymbol.takeIf { it.isNotBlank() }?.let { app.stock(it) }
    val right = rightSymbol.takeIf { it.isNotBlank() }?.let { app.stock(it) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Pinned header row: Stocks | Select v/s Select
            Row(
                Modifier.fillMaxWidth().background(Color(0xFFD9E2E2))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Stocks", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Spacer(Modifier.width(12.dp))
                CompareSelectButton(left?.symbol ?: "Select", Modifier.weight(1f)) { picking = "L" }
                Text(
                    "V/S",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = DarkText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
                CompareSelectButton(right?.symbol ?: "Select", Modifier.weight(1f)) { picking = "R" }
            }
            LazyColumn(Modifier.weight(1f)) {
                if (left != null && right == null) {
                    item {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                "Suggested Comparable Stocks for (${left.symbol})",
                                fontSize = 13.sp,
                                color = DarkText,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                suggestedPeers(app, left).forEach { peer ->
                                    Text(
                                        peer.symbol,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = DarkText,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFEFF4F4))
                                            .clickable { rightSymbol = peer.symbol }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                compareSections(app, left, right).forEach { (title, rows) ->
                    item { CompareSectionHeader(title) }
                    itemsIndexed(rows) { idx, row ->
                        CompareDataRow(row.label, row.left, row.right, row.blue, idx % 2 == 0)
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
        if (picking != null) {
            StockPicker(
                title = "Select Stock",
                app = app,
                exclude = setOfNotNull(
                    if (picking == "L") rightSymbol.takeIf { it.isNotBlank() } else leftSymbol.takeIf { it.isNotBlank() },
                ),
                onDismiss = { picking = null },
            ) { picked ->
                if (picking == "L") leftSymbol = picked else rightSymbol = picked
                picking = null
            }
        }
    }
}

@Composable
private fun CompareSelectButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF7E9694))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun CompareSectionHeader(title: String) {
    Row(
        Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF9DB3B1)))
        Text(
            title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = DarkText,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF9DB3B1)))
    }
}

@Composable
private fun CompareDataRow(label: String, left: String, right: String, blue: Boolean, shaded: Boolean) {
    val bg = if (shaded) Color(0xFFDCE4E4) else Color.White
    val valueColor = if (blue) Color(0xFF2E7CD6) else DarkText
    Row(
        Modifier.fillMaxWidth().background(bg).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = DarkText, modifier = Modifier.weight(1.05f), maxLines = 2)
        Text(left, fontSize = 14.sp, color = valueColor, modifier = Modifier.weight(1f), maxLines = 2)
        Text(
            right,
            fontSize = 14.sp,
            color = valueColor,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
            maxLines = 2,
        )
    }
}

private fun compareSections(app: AppData, left: Stock?, right: Stock?): List<Pair<String, List<CmpRow>>> {
    fun v(stock: Stock?, present: (Stock) -> String, empty: String): String = stock?.let(present) ?: empty
    val lg = left?.let { compareGeneral(app, it) }
    val rg = right?.let { compareGeneral(app, it) }
    fun localShares(s: Stock?): Long {
        if (s == null) return 0
        val v = s.listedShares - s.publicShares - s.promoterShares
        return if (v < 0) 0 else v
    }
    fun hl(g: CompareGeneral?, adj: Boolean, s: Stock?): String {
        if (s == null || g == null) return "--"
        val h = if (adj) g.high52Adj else g.high52
        val l = if (adj) g.low52Adj else g.low52
        if (h == 0.0 && l == 0.0) return "--"
        return "Rs ${plain1(h)} / ${plain1(l)}"
    }
    fun athText(g: CompareGeneral?, withDate: Boolean): String {
        if (g == null) return "--"
        val value = if (withDate) g.allTimeHigh else g.allTimeHighAdj
        if (value == 0.0) return "--"
        val date = if (withDate) g.allTimeHighDate else ""
        return if (date.isNotBlank()) "Rs ${plain1(value)}\n($date)" else "Rs ${plain1(value)}"
    }
    fun atlText(g: CompareGeneral?, withDate: Boolean): String {
        if (g == null) return "--"
        val value = if (withDate) g.allTimeLow else g.allTimeLowAdj
        if (value == 0.0) return "--"
        val date = if (withDate) g.allTimeLowDate else ""
        return if (date.isNotBlank()) "Rs ${plain1(value)}\n($date)" else "Rs ${plain1(value)}"
    }
    fun avgText(v: Double): String = if (v == 0.0) "--" else "Rs ${plainNum(v, 2)}"
    fun pbv(s: Stock?): String =
        if (s != null && s.bookValue > 0 && s.ltp > 0) plainNum(s.ltp / s.bookValue, 2) else ""

    val today = listOf(
        CmpRow("Sector", v(left, { it.sector.ifBlank { "--" } }, "--"), v(right, { it.sector.ifBlank { "--" } }, "--")),
        CmpRow("LTP", v(left, { "Rs ${plain1(it.ltp)}" }, "Rs --"), v(right, { "Rs ${plain1(it.ltp)}" }, "Rs --"), blue = true),
        CmpRow(
            "Change",
            v(left, { "Rs ${plain1(it.change)}" }, "Rs 0.0"),
            v(right, { "Rs ${plain1(it.change)}" }, "Rs 0.0"),
            blue = true,
        ),
        CmpRow(
            "Change %",
            v(left, { "${plainPct(it.changePercent)} %" }, "0.0 %"),
            v(right, { "${plainPct(it.changePercent)} %" }, "0.0 %"),
            blue = true,
        ),
        CmpRow(
            "Pr. Close",
            v(left, { if (it.previousClose > 0) "Rs ${plain1(it.previousClose)}" else "Rs --" }, "Rs --"),
            v(right, { if (it.previousClose > 0) "Rs ${plain1(it.previousClose)}" else "Rs --" }, "Rs --"),
        ),
        CmpRow(
            "Total Trades",
            v(left, { Fmt.indian(it.transactions.toDouble(), 0) }, "--"),
            v(right, { Fmt.indian(it.transactions.toDouble(), 0) }, "--"),
        ),
        CmpRow(
            "Traded Qty.",
            v(left, { "${Fmt.indian(it.volume.toDouble(), 0)} Units" }, "-- Units"),
            v(right, { "${Fmt.indian(it.volume.toDouble(), 0)} Units" }, "-- Units"),
        ),
        CmpRow("Open Price", v(left, { "Rs ${plain1(it.open)}" }, "Rs 0.0"), v(right, { "Rs ${plain1(it.open)}" }, "Rs 0.0")),
        CmpRow("High Price", v(left, { "Rs ${plain1(it.high)}" }, "Rs 0.0"), v(right, { "Rs ${plain1(it.high)}" }, "Rs 0.0")),
        CmpRow("Low Price", v(left, { "Rs ${plain1(it.low)}" }, "Rs 0.0"), v(right, { "Rs ${plain1(it.low)}" }, "Rs 0.0")),
    )
    val performance = listOf(
        CmpRow("1 Year Yield", v(left, { if (it.oneYearYield != 0.0) "${plainNum(it.oneYearYield)}%" else "--%" }, "--%"), v(right, { if (it.oneYearYield != 0.0) "${plainNum(it.oneYearYield)}%" else "--%" }, "--%")),
        CmpRow("EPS", left?.let { epsLabel(app, it) } ?: " (Q/)", right?.let { epsLabel(app, it) } ?: " (Q/)"),
        CmpRow("P/E Ratio", v(left, { if (it.peRatio != 0.0) plain1(it.peRatio) else "" }, ""), v(right, { if (it.peRatio != 0.0) plain1(it.peRatio) else "" }, "")),
        CmpRow("Book Value", v(left, { if (it.bookValue != 0.0) plain1(it.bookValue) else "" }, ""), v(right, { if (it.bookValue != 0.0) plain1(it.bookValue) else "" }, "")),
        CmpRow("PBV", pbv(left), pbv(right)),
    )
    val ownership = listOf(
        CmpRow("Public Shares", v(left, { cmpShares(it.publicShares) }, "--"), v(right, { cmpShares(it.publicShares) }, "--")),
        CmpRow("Promoter Shares", v(left, { cmpShares(it.promoterShares) }, "--"), v(right, { cmpShares(it.promoterShares) }, "--")),
        CmpRow("Local Shares", if (left != null) cmpShares(localShares(left)) else "--", if (right != null) cmpShares(localShares(right)) else "--"),
        CmpRow("Total Listed Shares", v(left, { cmpShares(it.listedShares) }, "--"), v(right, { cmpShares(it.listedShares) }, "--")),
    )
    val general = listOf(
        CmpRow("Market Cap", v(left, { "Rs ${cmpMoney(it.marketCap)}" }, "--"), v(right, { "Rs ${cmpMoney(it.marketCap)}" }, "--")),
        CmpRow("Market Cap (Float)", if (lg != null) "Rs ${cmpMoney(lg.floatCap)}" else "--", if (rg != null) "Rs ${cmpMoney(rg.floatCap)}" else "--"),
        CmpRow("Paid Up Capital", v(left, { "Rs ${cmpMoney(it.paidUpCapital)}" }, "--"), v(right, { "Rs ${cmpMoney(it.paidUpCapital)}" }, "--")),
        CmpRow("Face Value", v(left, { "Rs ${plain1(it.faceValue)}" }, "--"), v(right, { "Rs ${plain1(it.faceValue)}" }, "--")),
        CmpRow("52 Week H/L", hl(lg, false, left), hl(rg, false, right)),
        CmpRow("52 Week H/L (ADJ.)", hl(lg, true, left), hl(rg, true, right)),
        CmpRow("Avg 120 Days", if (lg != null) avgText(lg.avg120) else "--", if (rg != null) avgText(rg.avg120) else "--"),
        CmpRow("Avg 120 Days (ADJ.)", if (lg != null) avgText(lg.avg120Adj) else "--", if (rg != null) avgText(rg.avg120Adj) else "--"),
        CmpRow("Avg 180 Days", if (lg != null) avgText(lg.avg180) else "--", if (rg != null) avgText(rg.avg180) else "--"),
        CmpRow("Avg 180 Days (ADJ.)", if (lg != null) avgText(lg.avg180Adj) else "--", if (rg != null) avgText(rg.avg180Adj) else "--"),
        CmpRow("All Time High", athText(lg, true), athText(rg, true)),
        CmpRow("All Time High (ADJ.)", athText(lg, false), athText(rg, false)),
        CmpRow("All Time Low", atlText(lg, true), atlText(rg, true)),
        CmpRow("All Time Low (ADJ.)", atlText(lg, false), atlText(rg, false)),
        CmpRow("Listing Date", lg?.listingDate?.ifBlank { "--" } ?: "--", rg?.listingDate?.ifBlank { "--" } ?: "--"),
        CmpRow("Unlocking Date", lg?.unlockingDate?.ifBlank { "--" } ?: "--", rg?.unlockingDate?.ifBlank { "--" } ?: "--"),
    )
    return listOf(
        "Today's Data" to today,
        "Performance Values" to performance,
        "Ownership Structure" to ownership,
        "General Information" to general,
    )
}

/** Full-screen stock selector mirroring the original's Select Stock page. */
@Composable
fun StockPicker(
    title: String,
    app: AppData,
    exclude: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, app.stocks) {
        val q = query.trim().lowercase(Locale.US)
        val pool = app.stocks.filter { it.symbol !in exclude }
        if (q.isEmpty()) pool.sortedBy { it.symbol }
        else pool.filter {
            it.symbol.lowercase(Locale.US).contains(q) || it.name.lowercase(Locale.US).contains(q)
        }.sortedBy { it.symbol }
    }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(title, onBack = onDismiss)
        Column(Modifier.padding(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = Color(0xFF8B9999), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Search symbol or company", fontSize = 13.sp, color = Color(0xFF9AA7A7))
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = DarkText),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(results, key = { it.symbol }) { stock ->
                Row(
                    Modifier.fillMaxWidth().background(CardWhite)
                        .clickable { onPick(stock.symbol) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "(${stock.symbol}) ${stock.name}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DarkText,
                            maxLines = 2,
                        )
                        Text(stock.sector, fontSize = 12.sp, color = GrayText)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Fmt.trim(stock.ltp, 1), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                        Text(
                            "${if (stock.changePercent > 0) "+" else ""}${plainNum(stock.changePercent)}%",
                            fontSize = 12.sp,
                            color = if (stock.changePercent < 0) Red else if (stock.changePercent > 0) Green else GrayText,
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFF0F2F2)))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Fundamentals Pro (Premium Zone #16): max-4 fundamentals comparison with
// Overview / Compare / Reports / Stock-vs-Industry tabs.
// ---------------------------------------------------------------------------

private val fundKeyLabels = linkedMapOf(
    "eps" to "EPS", "eps_a" to "EPS (Annualised)", "dps" to "DPS", "net_worth" to "Net Worth",
    "roe" to "ROE %", "roa" to "ROA %", "net_profit" to "Net Profit",
    "operating_profit" to "Operating Profit", "distributable_profit" to "Distributable Profit",
    "npl" to "NPL %", "cd_ratio" to "C-D Ratio %", "base_rate" to "Base Rate %",
    "cost_of_fund" to "Cost of Fund %", "interest_spread" to "Interest Spread %",
    "capital_fund_to_rwa" to "Capital Fund / RWA %",
)

internal fun fundValueText(key: String, v: Double): String = when (key) {
    "net_profit", "operating_profit", "distributable_profit", "net_dps_profit", "paidup_capital",
    "reserve", "reserve_surplus", "retained_earning", "total_equity", "total_assets",
    "total_liabilities", "deposit", "loan", "loan_and_advance_bfi", "net_interest_income",
    "net_fee_commission_income", "cash" -> "Rs ${cmpMoney(v)}"
    else -> plainNum(v, 2)
}

@Composable
fun FundamentalsProScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var selected by rememberSaveable { mutableStateOf("") } // comma-joined symbols
    var picking by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val symbols = selected.split(",").filter { it.isNotBlank() }
    val stocks = symbols.mapNotNull { app.stock(it) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(AppBg)) {
            AnepseTopBar("Fundamentals Pro", onBack = back)
            Column(Modifier.background(HeaderBg)) {
                DarkTabs(listOf("Overview", "Compare", "Reports", "Stock Vs Industry"), tab, fontSize = 13) { tab = it }
                Spacer(Modifier.height(6.dp))
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text("Add stocks to compare (max 4)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Spacer(Modifier.height(4.dp))
                Text("You can compare up to 4 stocks at a time.", fontSize = 12.sp, color = GrayText)
                if (stocks.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        stocks.forEach { st ->
                            Row(
                                Modifier.clip(RoundedCornerShape(18.dp)).background(HeaderBg)
                                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    st.symbol,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        // Tapping a chip makes it the primary stock.
                                        selected = (listOf(st.symbol) + symbols.filter { it != st.symbol }).joinToString(",")
                                    },
                                )
                                IconButton(
                                    onClick = {
                                        selected = symbols.filter { it != st.symbol }.joinToString(",")
                                    },
                                    modifier = Modifier.size(24.dp),
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                        if (symbols.size < 4) {
                            Text(
                                "+ ADD",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = HeaderBg,
                                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White)
                                    .clickable { picking = true }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "+ ADD STOCKS",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(HeaderBg)
                            .clickable { picking = true }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                    )
                }
            }
            if (stocks.isEmpty()) {
                EmptyState(
                    "No stocks selected",
                    "Add up to 4 stocks to compare fundamentals side by side.",
                )
            } else {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> FundProOverview(app, stocks, open)
                        1 -> FundProCompare(app, stocks)
                        2 -> FundProReports(app, stocks)
                        else -> FundProVsIndustry(app, stocks)
                    }
                }
            }
        }
        if (picking) {
            StockPicker(
                title = "Select Stock",
                app = app,
                exclude = symbols.toSet(),
                onDismiss = { picking = false },
            ) { picked ->
                if (symbols.size < 4) {
                    selected = (symbols + picked).joinToString(",")
                }
                picking = false
            }
        }
    }
}

@Composable
private fun FundProOverview(app: AppData, stocks: List<Stock>, open: (Route) -> Unit) {
    // Original: single-symbol selector + multi-quarter + multi-label
    // selectors with a Graph/Table toggle. Primary = first selected stock.
    val stock = stocks.first()
    val allQuarters = remember(stock.symbol) {
        app.stockDetails.fundamentals(stock.symbol).sortedWith(compareBy({ it.fiscalYear }, { it.quarter }))
    }
    var selectedQuarters by rememberSaveable(stock.symbol) {
        mutableStateOf(allQuarters.takeLast(4).joinToString(",") { "${it.quarter}/${it.fiscalYear}" })
    }
    var selectedLabels by rememberSaveable(stock.symbol) {
        mutableStateOf(listOf("eps", "net_worth", "roe", "net_profit").joinToString(","))
    }
    var graphView by rememberSaveable(stock.symbol) { mutableStateOf(true) }
    val labelKeys = remember(stock.symbol) {
        val present = LinkedHashSet<String>()
        allQuarters.forEach { present.addAll(it.values.keys) }
        (fundKeyLabels.keys.filter { it in present } + present.filter { it !in fundKeyLabels }).take(14)
    }
    val chosenQuarters = allQuarters.filter { "${it.quarter}/${it.fiscalYear}" in selectedQuarters.split(",") }
    val chosenLabels = selectedLabels.split(",").filter { it.isNotBlank() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("${stock.symbol} · ${stock.name}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Text(stock.sector, fontSize = 12.sp, color = GrayText)
        }
        item {
            Text("Select Quarters", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                allQuarters.takeLast(12).reversed().forEach { q ->
                    val id = "${q.quarter}/${q.fiscalYear}"
                    val active = id in selectedQuarters.split(",")
                    Text(
                        id,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Color.White else HeaderBg,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp))
                            .background(if (active) HeaderBg else Color.White)
                            .clickable {
                                val set = selectedQuarters.split(",").filter { it.isNotBlank() }.toMutableSet()
                                if (active) set.remove(id) else set.add(id)
                                selectedQuarters = set.joinToString(",")
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Select Labels", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                labelKeys.forEach { key ->
                    val active = key in chosenLabels
                    Text(
                        fundKeyLabels[key] ?: key.replace('_', ' '),
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Color.White else HeaderBg,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp))
                            .background(if (active) HeaderBg else Color.White)
                            .clickable {
                                val set = chosenLabels.toMutableSet()
                                if (active) set.remove(key) else set.add(key)
                                selectedLabels = set.joinToString(",")
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Graph View", "Table view").forEachIndexed { idx, label ->
                    val active = (idx == 0) == graphView
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Color.White else HeaderBg,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp))
                            .background(if (active) HeaderBg else Color.White)
                            .clickable { graphView = idx == 0 }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (chosenQuarters.isEmpty() || chosenLabels.isEmpty()) {
            item {
                EmptyState(
                    if (chosenLabels.isEmpty()) "Select at least one label to view graphs" else "No selected quarter data found",
                    if (chosenLabels.isEmpty()) "Tap a label chip above to add a series." else "No data matches the selected quarters and labels.",
                )
            }
        } else if (graphView) {
            items(chosenLabels, key = { "graph-$it" }) { key ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(14.dp),
                ) {
                    Text(
                        "Data Series (${fundKeyLabels[key] ?: key})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = DarkText,
                    )
                    Spacer(Modifier.height(8.dp))
                    FundLineChart(chosenQuarters.mapNotNull { it.values[key] })
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        chosenQuarters.forEach { q ->
                            Text(
                                "${q.quarter}/${q.fiscalYear}",
                                fontSize = 9.sp,
                                color = GrayText,
                                modifier = Modifier.width(56.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        } else {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)) {
                    Row(Modifier.fillMaxWidth().background(HeaderBg).padding(10.dp)) {
                        Text("Label", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1.1f))
                        chosenQuarters.forEach { q ->
                            Text(
                                "${q.quarter}/${q.fiscalYear}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                    chosenLabels.forEachIndexed { idx, key ->
                        FundCompareRow(
                            fundKeyLabels[key] ?: key.replace('_', ' '),
                            chosenQuarters.map { q -> q.values[key]?.let { fundValueText(key, it) } ?: "--" },
                            shaded = idx % 2 == 1,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun FundLineChart(values: List<Double>) {
    if (values.isEmpty()) return
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(110.dp)) {
        if (values.size == 1) {
            drawCircle(Color(0xFF2E7CD6), radius = 5f, center = center)
            return@Canvas
        }
        val min = values.min()
        val max = values.max()
        val range = (max - min).takeIf { it > 0 } ?: 1.0
        val path = androidx.compose.ui.graphics.Path()
        values.forEachIndexed { i, v ->
            val x = 10f + (size.width - 20f) * i / (values.size - 1)
            val y = size.height - 10f - ((v - min) / range).toFloat() * (size.height - 20f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Color(0xFF2E7CD6), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
        values.forEachIndexed { i, v ->
            val x = 10f + (size.width - 20f) * i / (values.size - 1)
            val y = size.height - 10f - ((v - min) / range).toFloat() * (size.height - 20f)
            drawCircle(Color(0xFF2E7CD6), radius = 4f, center = androidx.compose.ui.geometry.Offset(x, y))
        }
    }
}


@Composable
private fun FundProCompare(app: AppData, stocks: List<Stock>) {
    // Quarter labels across selected stocks (newest first by first stock's order).
    val quartersBySymbol = stocks.associate { it.symbol to app.stockDetails.fundamentals(it.symbol) }
    val quarterLabels = remember(stocks) {
        val seen = LinkedHashSet<String>()
        stocks.forEach { st ->
            quartersBySymbol[st.symbol].orEmpty().forEach { seen.add("${it.quarter}/${it.fiscalYear}") }
        }
        seen.toList()
    }
    var selectedQuarter by rememberSaveable(stocks.joinToString(",")) {
        mutableStateOf(quarterLabels.firstOrNull() ?: "")
    }
    fun quarterFor(symbol: String): FundamentalQuarter? =
        quartersBySymbol[symbol].orEmpty().firstOrNull { "${it.quarter}/${it.fiscalYear}" == selectedQuarter }
            ?: quartersBySymbol[symbol].orEmpty().firstOrNull()

    val fundKeys = remember(selectedQuarter, stocks) {
        val keys = LinkedHashSet<String>()
        fundKeyLabels.keys.forEach { keys.add(it) }
        stocks.forEach { st ->
            quarterFor(st.symbol)?.values?.keys?.let { keys.addAll(it) }
        }
        keys.toList()
    }
    Column(Modifier.fillMaxSize()) {
        if (quarterLabels.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quarterLabels.take(12).forEach { label ->
                    val active = label == selectedQuarter
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Color.White else HeaderBg,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp))
                            .background(if (active) HeaderBg else Color.White)
                            .clickable { selectedQuarter = label }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(HeaderBg).padding(10.dp)) {
                    Text("Metric", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1.1f))
                    stocks.forEach { st ->
                        Text(
                            st.symbol, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                            modifier = Modifier.weight(1f), textAlign = TextAlign.End,
                        )
                    }
                }
            }
            val priceRows = listOf(
                "LTP" to { s: Stock -> "Rs ${plain1(s.ltp)}" },
                "Change %" to { s: Stock -> "${plainNum(s.changePercent)}%" },
                "Market Cap" to { s: Stock -> "Rs ${cmpMoney(s.marketCap)}" },
                "EPS (snapshot)" to { s: Stock -> plainNum(s.eps) },
                "P/E" to { s: Stock -> plainNum(s.peRatio, 1) },
                "Book Value" to { s: Stock -> plainNum(s.bookValue, 1) },
                "PBV" to { s: Stock -> if (s.bookValue > 0) plainNum(s.ltp / s.bookValue) else "--" },
                "1Y Yield" to { s: Stock -> "${plainNum(s.oneYearYield)}%" },
            )
            items(priceRows) { (label, fn) ->
                FundCompareRow(label, stocks.map { fn(it) }, shaded = false)
            }
            items(fundKeys) { key ->
                val label = fundKeyLabels[key] ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }
                FundCompareRow(
                    label,
                    stocks.map { st -> quarterFor(st.symbol)?.values?.get(key)?.let { fundValueText(key, it) } ?: "--" },
                    shaded = true,
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun FundCompareRow(label: String, values: List<String>, shaded: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(if (shaded) Color(0xFFEFF3F3) else Color.White)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 12.sp, color = DarkText, modifier = Modifier.weight(1.1f), maxLines = 2)
        values.forEach { v ->
            Text(v, fontSize = 12.sp, color = DarkText, modifier = Modifier.weight(1f), textAlign = TextAlign.End, maxLines = 2)
        }
    }
}


@Composable
private fun FundProReports(app: AppData, stocks: List<Stock>) {
    // Original: single symbol + multi-quarter filter + values table for
    // all key definitions, footer "* Data generated from Anepse(Premium)".
    val stock = stocks.first()
    val context = LocalContext.current
    val allQuarters = remember(stock.symbol) {
        app.stockDetails.fundamentals(stock.symbol).sortedWith(compareBy({ it.fiscalYear }, { it.quarter }))
    }
    var selectedQuarters by rememberSaveable(stock.symbol) {
        mutableStateOf(allQuarters.takeLast(4).joinToString(",") { "${it.quarter}/${it.fiscalYear}" })
    }
    val chosen = allQuarters.filter { "${it.quarter}/${it.fiscalYear}" in selectedQuarters.split(",") }
    val keys = remember(stock.symbol, chosen) {
        val present = LinkedHashSet<String>()
        fundKeyLabels.keys.forEach { present.add(it) }
        chosen.forEach { present.addAll(it.values.keys) }
        present.toList()
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        item {
            Text("${stock.symbol} · ${stock.name}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Text(stock.sector, fontSize = 12.sp, color = GrayText)
            Spacer(Modifier.height(8.dp))
            Text("Select Quarters", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                allQuarters.takeLast(12).reversed().forEach { q ->
                    val id = "${q.quarter}/${q.fiscalYear}"
                    val active = id in selectedQuarters.split(",")
                    Text(
                        id,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Color.White else HeaderBg,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp))
                            .background(if (active) HeaderBg else Color.White)
                            .clickable {
                                val set = selectedQuarters.split(",").filter { it.isNotBlank() }.toMutableSet()
                                if (active) set.remove(id) else set.add(id)
                                selectedQuarters = set.joinToString(",")
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        if (chosen.isEmpty()) {
            item { EmptyState("No report data", "No figures are available for the selected quarters.") }
        } else {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)) {
                    Row(Modifier.fillMaxWidth().background(HeaderBg).padding(10.dp)) {
                        Text("Metric", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1.1f))
                        chosen.forEach { q ->
                            Text(
                                "${q.quarter}/${q.fiscalYear}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                    keys.forEachIndexed { idx, key ->
                        FundCompareRow(
                            fundKeyLabels[key] ?: key.replace('_', ' '),
                            chosen.map { q -> q.values[key]?.let { fundValueText(key, it) } ?: "--" },
                            shaded = idx % 2 == 1,
                        )
                    }
                }
            }
            val reports = app.stockDetails.financialReports(stock.symbol)
            if (reports.isNotEmpty()) {
                item {
                    Text("Financial report documents", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                }
                items(reports.take(6), key = { "doc-" + it.title }) { report ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)
                            .clickable { openWebUrl(context, report.url) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(report.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 2)
                            if (report.date.isNotBlank()) Text(report.date.take(10), fontSize = 11.sp, color = GrayText)
                        }
                        Text("›", fontSize = 18.sp, color = GrayText)
                    }
                }
            }
        }
        item {
            Text(
                "* Data generated from Anepse(Premium)",
                fontSize = 11.sp,
                color = GrayText,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FundProVsIndustry(app: AppData, stocks: List<Stock>) {
    // Original: range bars with industry min/avg/max, stock marker, status
    // badge, TOTAL STOCKS count.
    val stock = stocks.first()
    val peers = remember(app.stocks, stock.symbol) {
        app.stocks.filter { it.sector == stock.sector && it.symbol != stock.symbol }
    }
    val latest = remember(stock.symbol) { app.stockDetails.fundamentals(stock.symbol).firstOrNull() }
    val metrics = listOf("eps", "dps", "net_worth", "roe", "roa", "net_profit")
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StockLogo(stock.iconUrl, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stock.symbol, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(stock.name, fontSize = 12.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stock.sector, fontSize = 11.sp, color = GrayText)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("TOTAL STOCKS", fontSize = 9.sp, color = GrayText)
                        Text("${peers.size + 1}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text("All Stocks (${peers.size + 1})", fontSize = 10.sp, color = GrayText)
                    }
                }
                if (latest != null) {
                    Spacer(Modifier.height(4.dp))
                    Text("Quarter: ${latest.quarter} ${latest.fiscalYear}", fontSize = 11.sp, color = GrayText)
                }
            }
        }
        items(metrics) { key ->
            val label = fundKeyLabels[key] ?: key
            val stockValue = latest?.values?.get(key)
            val peerValues = peers.mapNotNull {
                app.stockDetails.fundamentals(it.symbol).firstOrNull()?.values?.get(key)
            }
            if (stockValue == null || peerValues.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                ) {
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Text("Range data unavailable", fontSize = 11.sp, color = GrayText)
                }
            } else {
                val min = peerValues.min()
                val max = peerValues.max()
                val avg = peerValues.average()
                val status = when {
                    stockValue > avg -> "Above Average"
                    stockValue < avg -> "Below Average"
                    else -> "At Average"
                }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.weight(1f))
                        Text(
                            status,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .background(if (status == "Above Average") Green else if (status == "Below Average") Red else GrayText)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(fundValueText(key, stockValue), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(8.dp))
                    IndustryRangeBar(min = min, avg = avg, max = max, value = stockValue)
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Text("MIN ${fundValueText(key, min)}", fontSize = 10.sp, color = GrayText, modifier = Modifier.weight(1f))
                        Text("AVG ${fundValueText(key, avg)}", fontSize = 10.sp, color = GrayText, fontWeight = FontWeight.SemiBold)
                        Text(
                            "MAX ${fundValueText(key, max)}",
                            fontSize = 10.sp,
                            color = GrayText,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.End,
                        )
                    }
                    Text(
                        "Industry min / avg / max across ${peerValues.size} sector peers with data",
                        fontSize = 10.sp,
                        color = GrayText,
                    )
                }
            }
        }
        item {
            Text(
                "Industry extrema computed from same-sector peers' latest fundamentals in the bundled snapshot.",
                fontSize = 11.sp,
                color = GrayText,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun IndustryRangeBar(min: Double, avg: Double, max: Double, value: Double) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(20.dp)) {
        val w = maxWidth
        fun frac(v: Double): Float {
            if (max <= min) return 0.5f
            return ((v - min) / (max - min)).toFloat().coerceIn(0f, 1f)
        }
        Box(
            Modifier.fillMaxWidth().height(6.dp).align(Alignment.CenterStart)
                .clip(RoundedCornerShape(3.dp)).background(Color(0xFFE3E9E9)),
        )
        Box(
            Modifier.width(3.dp).height(14.dp).align(Alignment.CenterStart)
                .offset(x = w * frac(avg) - 1.5.dp)
                .clip(RoundedCornerShape(2.dp)).background(Color(0xFF5A6C6E)),
        )
        Box(
            Modifier.size(14.dp).align(Alignment.CenterStart)
                .offset(x = w * frac(value) - 7.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(HeaderBg)
                .border(2.dp, Color.White, androidx.compose.foundation.shape.CircleShape),
        )
    }
}

private fun industryAverage(app: AppData, reference: Stock, key: String): Double? {
    val values = app.stocks
        .filter { it.sector == reference.sector && it.symbol != reference.symbol }
        .mapNotNull { app.stockDetails.fundamentals(it.symbol).firstOrNull()?.values?.get(key) }
    return if (values.isEmpty()) null else values.average()
}
