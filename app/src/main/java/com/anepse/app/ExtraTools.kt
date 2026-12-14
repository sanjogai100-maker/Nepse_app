package com.anepse.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------------------
// Screens for Services sections the clone was missing: Proposed Dividends,
// Dividend Analysis, Upcoming/Current Issues, Auction, Prospectus,
// Gdp vs Nepse, YoY Growth Lens, Price Volume Actions, Datewise Summary.
// Data is bundled snapshots of the same public endpoints the original app
// uses (also served by the Go backend's /tools fixtures).
// ---------------------------------------------------------------------------

private fun readToolArray(ctx: Context, file: String): JSONArray {
    val fixtureKey = when (file) {
        "current_issues.json" -> "current-issues"
        "auction.json" -> "auction"
        "public_offerings.json" -> "public-offerings"
        else -> null
    }
    if (fixtureKey != null) {
        val cached = runCatching { LocalDb.get().getFixture(fixtureKey) }.getOrNull()
        if (!cached.isNullOrBlank()) {
            PublicData.unwrapArray(cached)?.let { return it }
        }
    }
    val text = runCatching {
        ctx.assets.open("data/tools/$file").bufferedReader().use { it.readText() }
    }.getOrNull() ?: return JSONArray()
    val root = runCatching { org.json.JSONTokener(text).nextValue() }.getOrNull() ?: return JSONArray()
    return when (root) {
        is JSONArray -> root
        is JSONObject -> root.optJSONArray("data") ?: root.optJSONArray("content") ?: JSONArray()
        else -> JSONArray()
    }
}

@Composable
fun ProposedDividendsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = remember(app.tools.dividends) {
        app.tools.dividends
            .filter { it.status.equals("Open", true) }
            .sortedByDescending { it.announcementDate }
            .map { d ->
                RankedStock(
                    d.symbol, d.name, d.iconUrl,
                    app.stock(d.symbol)?.ltp ?: 0.0,
                    app.stock(d.symbol)?.change ?: 0.0,
                    app.stock(d.symbol)?.changePercent ?: 0.0,
                    sector = app.stock(d.symbol)?.sector ?: "",
                    extras = listOf(
                        "Bonus" to "${plainNum(d.bonus)}%",
                        "Cash" to "${plainNum(d.cash)}%",
                        "Total" to "${plainNum(d.total)}%",
                        "FY" to d.fiscalYear,
                    ),
                )
            }
    }
    RankedListScreen(
        "Proposed Dividends",
        "Announced dividends not yet closed · bundled snapshot",
        rows,
        back,
        open,
    )
}

@Composable
fun DividendAnalysisScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = remember(app.tools.dividends, app.stocks) {
        val bySymbol = app.stockDetails
        app.tools.dividends
            .groupBy { it.symbol }
            .mapNotNull { (symbol, items) ->
                val stock = app.stock(symbol) ?: return@mapNotNull null
                val sorted = items.sortedByDescending { it.fiscalYear }
                val latest = sorted.firstOrNull() ?: return@mapNotNull null
                val faceValue = stock.faceValue.takeIf { it > 0 } ?: 100.0
                val cashPerShare = latest.total / 100.0 * faceValue
                val estYield = if (stock.ltp > 0) cashPerShare / stock.ltp * 100 else 0.0
                RankedStock(
                    stock.symbol, stock.name, stock.iconUrl, stock.ltp, stock.change, stock.changePercent, stock.sector,
                    extras = listOf(
                        "Latest div" to "${plainNum(latest.total)}% (${latest.fiscalYear})",
                        "Est. yield" to "${plainNum(estYield)}%",
                        "Years in data" to items.size.toString(),
                        "Avg total" to "${plainNum(items.map { it.total }.average())}%",
                    ),
                ) to estYield
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }
    RankedListScreen(
        "Dividend Analysis",
        "Estimated yield from latest dividend vs face value · derived",
        rows,
        back,
        open,
    )
}

@Composable
fun CurrentIssuesScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val rows = remember {
        val arr = readToolArray(ctx, "current_issues.json")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    ToolScaffold("Current Issues", back, "Open public offerings right now (CDSC snapshot)") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(rows, key = { it.optString("companyName") }) { o ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(14.dp),
                ) {
                    Text(o.optString("companyName"), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(4.dp))
                    Text("Issue manager: ${o.optString("issueManager")}", fontSize = 12.sp, color = GrayText)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        IssueMetric("Issued units", Fmt.indian(o.optLong("issuedUnit").toDouble(), 0))
                        IssueMetric("Applied", Fmt.indian(o.optLong("appliedUnit").toDouble(), 0))
                        IssueMetric("Applications", Fmt.indian(o.optLong("numberOfApplications").toDouble(), 0))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Open ${o.optString("openDate")} · Close ${o.optString("closeDate")}",
                        fontSize = 12.sp,
                        color = DarkText,
                    )
                }
            }
            if (rows.isEmpty()) {
                item { EmptyState("No open issues", "No public offering is open in the bundled snapshot.") }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun IssueMetric(label: String, value: String) {
    Column {
        Text(label, fontSize = 9.sp, color = GrayText)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1)
    }
}

@Composable
fun UpcomingIssuesScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val ctx = LocalContext.current
    val today = "2026-12-11"
    val rows = remember {
        val arr = readToolArray(ctx, "public_offerings.json")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { it.optString("openingDate").take(10) >= today }
            .sortedBy { it.optString("openingDate") }
    }
    ToolScaffold("Upcoming Issues", back, "Public offerings with an opening date ahead · bundled snapshot") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(rows, key = { it.optString("slug") + it.optString("symbol") }) { o ->
                val symbol = o.optString("symbol")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite)
                        .clickable(enabled = app.stock(symbol) != null) { open(Route.StockDetail(symbol)) }
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "$symbol · ${o.optString("name")}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = DarkText,
                                maxLines = 2,
                            )
                            Text(o.optString("sector").ifBlank { "Public offering" }, fontSize = 11.sp, color = GrayText)
                        }
                        Chip("Opens ${o.optString("openingDate").take(10)}", bg = Color(0xFF2E7D7B), fontSize = 9, horizontal = 7.dp, vertical = 3.dp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        IssueMetric("Price", "Rs ${plainNum(o.optDouble("price"), 0)}")
                        IssueMetric("Units", Fmt.compactShares(o.optLong("units").toDouble()))
                        IssueMetric("Amount", Fmt.compactMoney(o.optDouble("totalAmount")))
                        IssueMetric("Closes", o.optString("closingDate").take(10).ifBlank { "—" })
                    }
                }
            }
            if (rows.isEmpty()) {
                item { EmptyState("No upcoming issues", "No public offering in the bundled snapshot opens after the snapshot date.") }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun AuctionScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val ctx = LocalContext.current
    val rows = remember {
        val arr = readToolArray(ctx, "auction.json")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .sortedByDescending { it.optString("openingDate") }
    }
    ToolScaffold("Auction", back, "Promoter/auction offerings · bundled snapshot (latest 100)") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(rows, key = { it.optInt("id").toString() + it.optString("symbol") }) { o ->
                val symbol = o.optString("symbol")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite)
                        .clickable(enabled = app.stock(symbol) != null) { open(Route.StockDetail(symbol)) }
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "$symbol · ${o.optString("name")}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = DarkText,
                                maxLines = 2,
                            )
                            Text(o.optString("sector").ifBlank { "Auction offering" }, fontSize = 11.sp, color = GrayText)
                        }
                        if (o.optString("status").isNotBlank()) {
                            Chip(o.optString("status"), bg = Color(0xFF6E66B8), fontSize = 9, horizontal = 7.dp, vertical = 3.dp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        IssueMetric("Units", Fmt.indian(o.optLong("units").toDouble(), 0))
                        IssueMetric("Cut-off", "Rs ${plainNum(o.optDouble("cutOffPrice"), 2)}")
                        IssueMetric("Closing", "Rs ${plainNum(o.optDouble("closingPrice"), 2)}")
                        IssueMetric("Opens", o.optString("openingDate").take(10).ifBlank { "—" })
                    }
                    if (o.optString("issueManager").isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Issue manager: ${o.optString("issueManager")}", fontSize = 11.sp, color = GrayText)
                    }
                }
            }
            if (rows.isEmpty()) {
                item { EmptyState("No auction listings", "No auction offerings in the bundled snapshot.") }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun ProspectusScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val rows = remember(app.tools.ipo, query) {
        val q = query.trim().lowercase()
        app.tools.ipo.filter {
            q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q) ||
                it.sector.lowercase().contains(q)
        }.sortedByDescending { it.applicationDate }
    }
    ToolScaffold("Prospectus", back, "SEBON pipeline companies with published prospectuses · snapshot") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search company or symbol")
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(rows, key = { it.symbol + it.applicationDate }) { item ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(13.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${item.symbol} · ${item.name}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 2)
                                Text(item.sector.ifBlank { "Public offering" }, fontSize = 11.sp, color = GrayText)
                            }
                            Chip(item.stage, bg = Color(0xFF2E7D7B), fontSize = 9, horizontal = 7.dp, vertical = 3.dp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(item.remarks.ifBlank { "No remarks published." }, fontSize = 12.sp, color = DarkText)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Issue manager: ${item.issueManager.ifBlank { "—" }} · Applied ${item.applicationDate.ifBlank { "—" }}",
                            fontSize = 11.sp,
                            color = GrayText,
                        )
                    }
                }
                if (rows.isEmpty()) {
                    item { EmptyState("No prospectuses", "No pipeline companies match the search.") }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Gdp vs Nepse
// ---------------------------------------------------------------------------

private data class GdpRow(
    val fiscalYear: String,
    val growth: Double,
    val marketCap: Double,
    val turnoverRatio: Double,
    val gdp: Double,
    val nepseIndex: Double,
)

@Composable
fun GdpVsNepseScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val rows = remember {
        val arr = economyDataArray(ctx, "nepse-vs-gdp")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { o ->
            GdpRow(
                fiscalYear = o.optString("fiscalYear"),
                growth = o.optDouble("economyGrowthRate"),
                marketCap = o.optDouble("marketCap"),
                turnoverRatio = o.optDouble("turnoverToMarketCap"),
                gdp = o.optDouble("gdp"),
                nepseIndex = o.optDouble("nepseIndex"),
            )
        }.sortedBy { it.fiscalYear }
    }
    ToolScaffold("Gdp vs Nepse", back, "NEPSE index vs GDP (Rs Kharab) by fiscal year") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(14.dp),
                ) {
                    Row {
                        Box(Modifier.size(width = 18.dp, height = 4.dp).background(Color(0xFF2E7CD6)))
                        Spacer(Modifier.width(6.dp))
                        Text("NEPSE Index", fontSize = 12.sp, color = DarkText)
                        Spacer(Modifier.width(14.dp))
                        Box(Modifier.size(width = 18.dp, height = 4.dp).background(Color(0xFF2E9E67)))
                        Spacer(Modifier.width(6.dp))
                        Text("GDP (Kharab)", fontSize = 12.sp, color = DarkText)
                    }
                    Spacer(Modifier.height(10.dp))
                    GdpDualChart(rows)
                }
            }
            items(rows.reversed(), key = { it.fiscalYear }) { r ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                ) {
                    Text(r.fiscalYear, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "NEPSE ${plainNum(r.nepseIndex, 0)} · GDP Rs ${plainNum(r.gdp, 1)} Kharab · Growth ${plainNum(r.growth)}%",
                        fontSize = 12.sp,
                        color = DarkText,
                    )
                    Text(
                        "Market cap Rs ${plainNum(r.marketCap, 1)} Kharab · Turnover/MCap ${plainNum(r.turnoverRatio)}%",
                        fontSize = 11.sp,
                        color = GrayText,
                    )
                }
            }
            if (rows.isEmpty()) {
                item { EmptyState("No GDP data", "The bundled snapshot has no nepse-vs-gdp rows.") }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun GdpDualChart(rows: List<GdpRow>) {
    if (rows.size < 2) return
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val w = size.width
        val h = size.height
        val pad = 8f
        fun series(values: List<Double>, color: Color) {
            val min = values.min()
            val max = values.max()
            val range = (max - min).takeIf { it > 0 } ?: 1.0
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = pad + (w - 2 * pad) * i / (values.size - 1)
                val y = h - pad - ((v - min) / range).toFloat() * (h - 2 * pad)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = 3f))
            values.forEachIndexed { i, v ->
                val x = pad + (w - 2 * pad) * i / (values.size - 1)
                val y = h - pad - ((v - min) / range).toFloat() * (h - 2 * pad)
                drawCircle(color, radius = 4f, center = Offset(x, y))
            }
        }
        series(rows.map { it.nepseIndex }, Color(0xFF2E7CD6))
        series(rows.map { it.gdp }, Color(0xFF2E9E4F))
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        rows.forEach { r ->
            Text(
                r.fiscalYear,
                fontSize = 10.sp,
                color = GrayText,
                modifier = Modifier.width(52.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// YoY Growth Lens — server-driven tile in the original (no interior UI in
// this build); implemented from the same fundamentals data: same-quarter
// prior-year comparison per symbol.
// ---------------------------------------------------------------------------

private val yoyMetrics = listOf(
    "eps" to "EPS",
    "eps_a" to "EPS (Annualised)",
    "net_profit" to "Net Profit",
    "dps" to "DPS",
    "net_worth" to "Net Worth",
    "roe" to "ROE",
    "roa" to "ROA",
    "paidup_capital" to "Paid-up Capital",
    "total_assets" to "Total Assets",
)

@Composable
fun YoYScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    ToolScaffold("YoY Growth Lens", back, "Year-on-year growth vs same quarter last fiscal year") { modifier ->
        Column(modifier.fillMaxSize()) {
            var metric by rememberSaveable { mutableStateOf("eps") }
            var quarter by rememberSaveable { mutableStateOf("") }
            var query by rememberSaveable { mutableStateOf("") }
            val quarters = remember {
                listOf("Q1", "Q2", "Q3", "Q4")
            }
            if (quarter.isBlank()) quarter = "Q1"
            val rows = remember(app.stocks, metric, quarter, query) {
                fun prevFy(fy: String): String {
                    val parts = fy.split("/")
                    if (parts.size != 2) return ""
                    val a = parts[0].toIntOrNull() ?: return ""
                    val b = parts[1].toIntOrNull() ?: return ""
                    return "${a - 1}/${b - 1}"
                }
                app.stocks.mapNotNull { st ->
                    val quartersList = app.stockDetails.fundamentals(st.symbol)
                    val cur = quartersList.firstOrNull { it.quarter == quarter } ?: return@mapNotNull null
                    val prevFy = prevFy(cur.fiscalYear)
                    val prev = quartersList.firstOrNull { it.quarter == quarter && it.fiscalYear == prevFy }
                        ?: return@mapNotNull null
                    val curVal = cur.values[metric] ?: return@mapNotNull null
                    val prevVal = prev.values[metric] ?: return@mapNotNull null
                    val q = query.trim().lowercase()
                    if (q.isNotEmpty() && !st.symbol.lowercase().contains(q) && !st.name.lowercase().contains(q)) {
                        return@mapNotNull null
                    }
                    val yoy = if (prevVal != 0.0 && kotlin.math.abs(prevVal) >= 0.5) {
                        (curVal - prevVal) / kotlin.math.abs(prevVal) * 100
                    } else null
                    Triple(st, curVal to prevVal, yoy)
                }.sortedByDescending { it.third ?: Double.NEGATIVE_INFINITY }
            }
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search symbol or company")
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    yoyMetrics.forEach { (key, label) ->
                        val active = key == metric
                        Text(
                            label,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) Color.White else HeaderBg,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp))
                                .background(if (active) HeaderBg else Color.White)
                                .clickable { metric = key }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    quarters.forEach { qtr ->
                        val active = qtr == quarter
                        Text(
                            qtr,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) Color.White else HeaderBg,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp))
                                .background(if (active) HeaderBg else Color.White)
                                .clickable { quarter = qtr }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(rows, key = { it.first.symbol }) { (st, vals, yoy) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)
                            .clickable { open(Route.StockDetail(st.symbol, 5)) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StockLogo(st.iconUrl, 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${st.symbol} · ${st.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Now ${fundValueText(metric, vals.first)} · Prev ${fundValueText(metric, vals.second)}",
                                fontSize = 11.sp,
                                color = GrayText,
                            )
                        }
                        if (yoy != null) {
                            Text(
                                "${if (yoy > 0) "+" else ""}${plainNum(yoy)}%",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (yoy < 0) Red else Green,
                            )
                        } else {
                            Text("—", fontSize = 13.sp, color = GrayText)
                        }
                    }
                }
                if (rows.isEmpty()) {
                    item { EmptyState("No YoY pairs", "No symbol has both this quarter and the same quarter a year earlier in the bundled data.") }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Price Volume Actions + Datewise Summary (computed from bundled candles)
// ---------------------------------------------------------------------------

@Composable
fun PriceVolumeActionsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = remember(app.stocks) {
        app.stocks.mapNotNull { st ->
            val candles = app.tools.candles(st.symbol)
            if (candles.size < 21) return@mapNotNull null
            val last = candles.last()
            val prevClose = candles[candles.size - 2].close
            val dayPct = if (prevClose > 0) (last.close - prevClose) / prevClose * 100 else 0.0
            val avgVol20 = candles.takeLast(20).dropLast(1).map { it.volume.toDouble() }.average()
            val volRatio = if (avgVol20 > 0) last.volume / avgVol20 else 0.0
            if (kotlin.math.abs(dayPct) >= 1.5 && volRatio >= 1.8) {
                RankedStock(
                    st.symbol, st.name, st.iconUrl, st.ltp, st.change, st.changePercent, st.sector,
                    extras = listOf(
                        "Volume vs 20D avg" to "${plainNum(volRatio, 1)}x",
                        "Day move" to "${plainNum(dayPct)}%",
                    ),
                ) to volRatio
            } else null
        }.sortedByDescending { it.second }.map { it.first }.take(100)
    }
    RankedListScreen(
        "Price Volume Actions",
        "Price move ≥1.5% with volume ≥1.8× the 20-day average · derived from bundled candles",
        rows,
        back,
        open,
    )
}

private val datewiseFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
private val datewiseZone: ZoneId = ZoneId.of("Asia/Kathmandu")

@Composable
fun DatewiseSummaryScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val dates = remember(app.tools) {
        val set = sortedSetOf<Long>()
        app.tools.candles("NEPSE").forEach { set.add(it.time) }
        if (set.isEmpty()) {
            app.stocks.take(20).forEach { st -> app.tools.candles(st.symbol).forEach { set.add(it.time) } }
        }
        set.toList().reversed().take(90)
    }
    var selectedTs by rememberSaveable { mutableStateOf(dates.firstOrNull() ?: 0L) }
    val summary = remember(app.stocks, selectedTs) {
        var traded = 0
        var adv = 0
        var dec = 0
        var unch = 0
        var volume = 0L
        var turnover = 0.0
        app.stocks.forEach { st ->
            val candles = app.tools.candles(st.symbol)
            val idx = candles.indexOfFirst { it.time == selectedTs }
            if (idx < 0) return@forEach
            val c = candles[idx]
            if (c.volume <= 0) return@forEach
            traded++
            volume += c.volume
            turnover += c.close * c.volume
            val prev = if (idx > 0) candles[idx - 1].close else c.open
            when {
                c.close > prev -> adv++
                c.close < prev -> dec++
                else -> unch++
            }
        }
        Triple(traded, volume, turnover) to Triple(adv, dec, unch)
    }
    val dateLabel = remember(selectedTs) {
        if (selectedTs == 0L) "—"
        else runCatching { Instant.ofEpochSecond(selectedTs).atZone(datewiseZone).format(datewiseFmt) }.getOrDefault(selectedTs.toString())
    }
    ToolScaffold("Datewise Summary", back, "Market aggregates for a trading date · derived from bundled candles") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            item {
                Text("Trading date", fontSize = 12.sp, color = GrayText)
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    dates.take(30).forEach { ts ->
                        val label = runCatching {
                            Instant.ofEpochSecond(ts).atZone(datewiseZone).format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
                        }.getOrDefault(ts.toString())
                        val active = ts == selectedTs
                        Text(
                            label,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) Color.White else HeaderBg,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp))
                                .background(if (active) HeaderBg else Color.White)
                                .clickable { selectedTs = ts }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(16.dp),
                ) {
                    Text(dateLabel, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(10.dp))
                    val (agg, counts) = summary
                    val (traded, volume, turnover) = agg
                    val (adv, dec, unch) = counts
                    DatewiseMetric("Scrips traded", traded.toString())
                    DatewiseMetric("Advanced / Declined / Unchanged", "$adv / $dec / $unch")
                    DatewiseMetric("Total traded quantity", Fmt.indian(volume.toDouble(), 0))
                    DatewiseMetric("Approx. turnover (Σ close × qty)", "Rs ${cmpMoney(turnover)}")
                }
            }
            item {
                Text(
                    "Turnover is approximated from daily closes × quantity because the bundled candle snapshot has no per-day turnover field; scrip counts and volume are exact candle sums.",
                    fontSize = 11.sp,
                    color = GrayText,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DatewiseMetric(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, fontSize = 13.sp, color = GrayText, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
    }
}

/** Stock Information tools: pick a stock first (original /fundamentals/:symbol style routes). */
@Composable
fun StockInfoToolScreen(app: AppData, tool: String, back: () -> Unit, open: (Route) -> Unit) {
    val tab = when (tool) {
        "Fundamentals" -> 5
        "Dividends" -> 7
        "Financial Reports" -> 10
        "Stock News" -> 11
        "Announcements" -> 12
        else -> 0
    }
    StockPicker(
        title = "Select Stock",
        app = app,
        onDismiss = back,
    ) { symbol ->
        open(Route.StockDetail(symbol, tab))
    }
}
