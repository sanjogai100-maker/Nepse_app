package com.anepse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// Shared tool chrome
// ---------------------------------------------------------------------------

@Composable
fun ToolScaffold(
    title: String,
    back: () -> Unit,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable (Modifier) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(title, onBack = back, trailing = {
            if (trailing != null) trailing()
        })
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                modifier = Modifier.fillMaxWidth().background(HeaderBg).padding(horizontal = 16.dp, vertical = 7.dp),
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
                maxLines = 2,
            )
        }
        content(Modifier.weight(1f))
    }
}

@Composable
fun ToolSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CardWhite)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = GrayText, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.sp, color = DarkText),
            cursorBrush = SolidColor(HeaderBg),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 14.sp, color = GrayText, maxLines = 1)
                }
                inner()
            },
        )
        if (value.isNotEmpty()) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = "Clear",
                tint = GrayText,
                modifier = Modifier.size(19.dp).clickable { onValueChange("") },
            )
        }
    }
}

@Composable
fun SortChips(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            Icons.Outlined.FilterList,
            contentDescription = null,
            tint = GrayText,
            modifier = Modifier.size(18.dp).align(Alignment.CenterVertically),
        )
        options.forEachIndexed { index, label ->
            Box(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (index == selected) HeaderBg else CardWhite)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    label,
                    color = if (index == selected) Color.White else Color(0xFF526266),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun RankedRow(
    stock: RankedStock,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(CardWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StockLogo(stock.iconUrl, 42.dp)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (stock.symbol.isBlank()) stock.name else "(${stock.symbol}) ${stock.name}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DarkText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!stock.badge.isNullOrBlank()) {
                    Spacer(Modifier.width(5.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(HeaderBg.copy(alpha = 0.09f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            stock.badge.replace('_', ' '),
                            color = HeaderBg,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                if (stock.extras.isEmpty()) stock.sector.ifBlank { "NEPSE listed" }
                else stock.extras.joinToString("  ·  ") { "${it.first} ${it.second}" },
                fontSize = 11.sp,
                color = GrayText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) {
            trailing()
        } else {
            Column(horizontalAlignment = Alignment.End) {
                if (stock.ltp > 0) {
                    Text(Fmt.trim(stock.ltp), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(4.dp))
                }
                Chip(
                    "${if (stock.changePercent > 0) "+" else ""}${Fmt.trim(stock.changePercent)}%",
                    bg = changeBg(stock.change),
                    fontSize = 10,
                    horizontal = 6.dp,
                    vertical = 3.dp,
                )
            }
        }
    }
}

@Composable
fun RankedListScreen(
    title: String,
    subtitle: String,
    stocks: List<RankedStock>,
    back: () -> Unit,
    open: (Route) -> Unit,
    sortOptions: List<String> = listOf("Default", "Change %", "Price", "Name"),
    defaultSort: Int = 0,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(defaultSort) }

    val filtered = remember(stocks, query, sort) {
        val q = query.trim().lowercase()
        val base = if (q.isEmpty()) stocks else stocks.filter {
            it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q) || it.sector.lowercase().contains(q)
        }
        when (sortOptions.getOrNull(sort)) {
            "Change %" -> base.sortedByDescending { it.changePercent }
            "Change % ↑" -> base.sortedBy { it.changePercent }
            "Price" -> base.sortedByDescending { it.ltp }
            "Price ↑" -> base.sortedBy { it.ltp }
            "Name" -> base.sortedBy { it.symbol }
            "Turnover" -> base.sortedByDescending { it.extras.firstOrNull { e -> e.first == "Turnover" }?.second?.replace(Regex("[^0-9.]"), "")?.toDoubleOrNull() ?: 0.0 }
            else -> base
        }
    }

    ToolScaffold(title, back) { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search symbol, company or sector")
                Spacer(Modifier.height(8.dp))
                SortChips(sortOptions, sort) { sort = it }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    subtitle.ifBlank { "Live market snapshot" },
                    Modifier.weight(1f),
                    fontSize = 11.sp,
                    color = GrayText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${filtered.size} results",
                    fontSize = 11.sp,
                    color = HeaderBg,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(filtered, key = { it.symbol + it.name }) { stock ->
                    RankedRow(stock) { open(Route.StockDetail(stock.symbol)) }
                }
                if (filtered.isEmpty()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("No matches", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
                            Spacer(Modifier.height(4.dp))
                            Text("Try a different symbol, company name or sector.", fontSize = 12.sp, color = GrayText)
                        }
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Named stock-list tools
// ---------------------------------------------------------------------------

@Composable
fun StockListToolScreen(app: AppData, name: String, back: () -> Unit, open: (Route) -> Unit) {
    androidx.compose.runtime.LaunchedEffect(name) {
        if (name == "Hot/Trending Stocks" && app.tools.hotOverride == null) NepseSync.fetchHot(app)
    }
    val tools = app.tools
    val (subtitle, list) = when (name) {
        "Top Gainers" -> "Sorted by change % · snapshot ${Fmt.day(app.home.statusTime)}" to
            app.stocks.sortedByDescending { it.changePercent }.map { it.toRanked() }
        "Top Losers" -> "Sorted by change % · snapshot ${Fmt.day(app.home.statusTime)}" to
            app.stocks.sortedBy { it.changePercent }.map { it.toRanked() }
        "Top Turnover" -> "Sorted by turnover · all listed scrips" to
            app.stocks.sortedByDescending { it.turnover }.map { it.toRanked("Turnover" to Fmt.compactMoney(it.turnover)) }
        "Top Transactions" -> "Sorted by number of trades" to
            app.stocks.sortedByDescending { it.transactions }.map {
                it.toRanked("Trades" to Fmt.num(it.transactions.toDouble(), 0))
            }
        "Top Traded" -> "Sorted by traded shares" to
            app.stocks.sortedByDescending { it.volume }.map {
                it.toRanked("Volume" to Fmt.compactShares(it.volume.toDouble()))
            }
        "Top Traders" -> "Sorted by 30-day broker turnover" to
            tools.brokers.sortedByDescending { it.turnover30 }.map { it.toRanked() }
        "Stocks By M. Cap" -> "Listed companies ranked by market capitalisation" to
            app.stocks.sortedByDescending { it.marketCap }.map {
                it.toRanked("M. Cap" to Fmt.compactMoney(it.marketCap))
            }
        "Stocks By M. Cap." -> "Listed companies ranked by market capitalisation" to
            app.stocks.sortedByDescending { it.marketCap }.map {
                it.toRanked("M. Cap" to Fmt.compactMoney(it.marketCap))
            }
        "Promoter Shares Unlock" -> "Promoter holdings; unlock dates are published by each company" to
            app.stocks.filter { it.promoterShares > 0 && it.ltp > 0 }
                .sortedByDescending { it.promoterShares }.map {
                    it.toRanked("Promoter" to Fmt.compactShares(it.promoterShares.toDouble()))
                }
        "Hot/Trending Stocks" -> "Today's most active names by volume and turnover" to
            (tools.hotOverride ?: tools.hot).map { it.ranked }
        "Aggressive Holdings" -> "Volume shockers with the strongest surge over their 20-day average" to
            tools.volumeShockers.sortedByDescending { it.volDiffPercent }.map { it.ranked() }
        "Volume Scan" -> "Unusual volume behaviour across the market" to
            tools.volumeShockers.sortedByDescending { it.volume }.map { it.ranked() }
        "Volatile Stocks" -> "Screened by annualised volatility" to
            tools.screener.sortedByDescending { it.volatility }.map { it.ranked() }
        "52 Week High/Low" -> "Distance from the 52-week band" to
            app.stocks.filter { it.fiftyTwoWeekHigh > 0 }.sortedByDescending {
                if (it.ltp > 0) it.ltp / it.fiftyTwoWeekHigh else 0.0
            }.map {
                it.toRanked("52W H/L" to "${Fmt.trim(it.fiftyTwoWeekHigh)} / ${Fmt.trim(it.fiftyTwoWeekLow)}")
            }
        "Listed Stocks" -> "All listed companies · tap a row for detail" to
            app.stocks.sortedBy { it.symbol }.map { it.toRanked() }
        else -> "" to emptyList()
    }
    if (list.isEmpty()) {
        ToolScaffold(name, back) { EmptyState("No data for $name", "This snapshot does not contain this dataset.") }
        return
    }
    RankedListScreen(name, subtitle, list, back, open)
}

private fun Stock.toRanked(vararg extras: Pair<String, String>): RankedStock = RankedStock(
    symbol, name, iconUrl, ltp, change, changePercent, sector,
    extras = extras.toList(),
)

private fun BrokerInfo.toRanked(): RankedStock = RankedStock(
    code, name, imageUrl, rating, 0.0, 0.0, "Broker",
    badge = "Broker $code",
    extras = listOf(
        "30d turnover" to Fmt.compactMoney(turnover30),
        "Latest" to Fmt.compactMoney(latestTurnover),
        "Branches" to branches.toString(),
        "Rating" to "${Fmt.trim(rating, 1)} (${ratings})",
    ),
)

// ---------------------------------------------------------------------------
// Market summary and sector views
// ---------------------------------------------------------------------------

@Composable
fun MarketSummaryScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val home = app.home
    val turnover = app.stocks.sumOf { it.turnover }
    val volume = app.stocks.sumOf { it.volume }
    val txns = app.stocks.sumOf { it.transactions }
    val mcap = app.stocks.sumOf { it.marketCap }
    val fcap = app.stocks.sumOf { it.floatCapOrZero() }
    ToolScaffold("Market Summary", back) { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(HeaderBg)
                        .padding(15.dp)
                ) {
                    Text("NEPSE ${Fmt.trim(home.indices.firstOrNull()?.value ?: 0.0, 1)}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        val first = home.indices.firstOrNull()
                        if (first != null) {
                            Chip(Fmt.signed(first.change), bg = changeBg(first.change), fontSize = 11)
                            Chip("${Fmt.percent(first.changePercent)}%", bg = changeBg(first.change), fontSize = 11)
                        }
                        Chip(home.status, bg = Color(0xFFE8C86B), fg = Color(0xFF2B2100), fontSize = 11)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Snapshot ${Fmt.indexTime(home.statusTime)}", color = Color.White.copy(alpha = 0.68f), fontSize = 11.sp)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Turnover", Fmt.compactMoney(turnover), Modifier.weight(1f))
                    SummaryTile("Traded", Fmt.compactShares(volume.toDouble()), Modifier.weight(1f))
                    SummaryTile("Trades", Fmt.compactShares(txns.toDouble()), Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Market cap", Fmt.compactMoney(mcap), Modifier.weight(1f))
                    SummaryTile("Float cap", Fmt.compactMoney(fcap), Modifier.weight(1f))
                }
            }
            item { BreadthCard(home) }
            item { SectionTitle("Indices") }
            items(home.indices + home.subIndices) { index ->
                MarketIndexRow(index) { open(Route.MarketIndices) }
            }
            item { SectionTitle("Top gainers") }
            items(app.stocks.sortedByDescending { it.changePercent }.take(5)) { stock ->
                RankedRow(stock.toRanked()) { open(Route.StockDetail(stock.symbol)) }
            }
            item { SectionTitle("Top losers") }
            items(app.stocks.sortedBy { it.changePercent }.take(5)) { stock ->
                RankedRow(stock.toRanked()) { open(Route.StockDetail(stock.symbol)) }
            }
            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

private fun Stock.floatCapOrZero(): Double = marketCap * if (listedShares > 0) publicShares.toDouble() / listedShares else 0.0

@Composable
fun SummaryTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(CardWhite)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Text(label, fontSize = 10.sp, color = GrayText, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1)
    }
}

@Composable
private fun BreadthCard(home: HomeData) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(13.dp)
    ) {
        Text("Market breadth", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BreadthCell("Advanced", home.advanced, Green, Modifier.weight(1f))
            BreadthCell("Declined", home.declined, Red, Modifier.weight(1f))
            BreadthCell("Unchanged", home.unchanged, GrayText, Modifier.weight(1f))
            BreadthCell("Circuits", home.posCircuit + home.negCircuit, Blue, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BreadthCell(label: String, value: Int, color: Color, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(9.dp))
            .background(color.copy(alpha = 0.1f))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value.toString(), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 9.sp, color = GrayText, maxLines = 1)
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        title,
        modifier = Modifier.padding(top = 6.dp, bottom = 1.dp),
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = DarkText,
    )
}

data class SectorStat(
    val name: String,
    val count: Int,
    val turnover: Double,
    val avgChange: Double,
    val marketCap: Double,
    val advanced: Int,
    val declined: Int,
    val stocks: List<Stock>,
)

fun sectorStats(stocks: List<Stock>): List<SectorStat> {
    return stocks.groupBy { it.sector.ifBlank { "Others" } }.map { (sector, list) ->
        SectorStat(
            name = sector,
            count = list.size,
            turnover = list.sumOf { it.turnover },
            avgChange = list.map { it.changePercent }.average().takeIf { !it.isNaN() } ?: 0.0,
            marketCap = list.sumOf { it.marketCap },
            advanced = list.count { it.changePercent > 0 },
            declined = list.count { it.changePercent < 0 },
            stocks = list.sortedByDescending { it.turnover },
        )
    }
}

@Composable
fun SectorScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit, performance: Boolean) {
    val stats = remember(app.stocks) { sectorStats(app.stocks) }
    var selected by remember { mutableStateOf<SectorStat?>(null) }
    val current = selected
    if (current != null) {
        RankedListScreen(
            current.name,
            "${current.count} companies · ${Fmt.compactMoney(current.turnover)} turnover",
            current.stocks.map {
                RankedStock(
                    it.symbol, it.name, it.iconUrl, it.ltp, it.change, it.changePercent, it.sector,
                    extras = listOf("M. Cap" to Fmt.compactMoney(it.marketCap), "Turnover" to Fmt.compactMoney(it.turnover)),
                )
            },
            back = { selected = null },
            open = open,
        )
        return
    }
    val sorted = if (performance) stats.sortedByDescending { it.avgChange } else stats.sortedByDescending { it.turnover }
    ToolScaffold(if (performance) "Sector Performance" else "Sectorwise Summary", back) { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            item {
                Text(
                    if (performance) "Average change by sector, ordered best to worst."
                    else "Sector turnover, market cap and breadth across ${app.stocks.size} listed securities.",
                    fontSize = 12.sp,
                    color = GrayText,
                )
            }
            items(sorted, key = { it.name }) { sector ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(CardWhite)
                        .clickable { selected = sector }
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sector.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.weight(1f))
                        Chip(
                            "${Fmt.percent(sector.avgChange)}%",
                            bg = changeBg(sector.avgChange),
                            fontSize = 10,
                            horizontal = 7.dp,
                            vertical = 3.dp,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${sector.count} scrips", fontSize = 11.sp, color = GrayText)
                        Text("Turnover ${Fmt.compactMoney(sector.turnover)}", fontSize = 11.sp, color = GrayText)
                        Text("M. Cap ${Fmt.compactMoney(sector.marketCap)}", fontSize = 11.sp, color = GrayText)
                    }
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${sector.advanced} advanced", fontSize = 10.sp, color = Green, fontWeight = FontWeight.SemiBold)
                        Text("${sector.declined} declined", fontSize = 10.sp, color = Red, fontWeight = FontWeight.SemiBold)
                        Text("Tap for companies", fontSize = 10.sp, color = Blue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Circuit setup
// ---------------------------------------------------------------------------

@Composable
fun CircuitSetupScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = app.stocks.map { stock ->
        val distance = 10.0 - kotlin.math.abs(stock.changePercent)
        stock to distance
    }.sortedBy { it.second }
    RankedListScreen(
        "Circuit Setup",
        "Closest to the 10% circuit band; values within 1.5% are highlighted",
        rows.map { (stock, distance) ->
            RankedStock(
                stock.symbol, stock.name, stock.iconUrl, stock.ltp, stock.change, stock.changePercent, stock.sector,
                badge = if (distance <= 1.5) "Near circuit" else null,
                extras = listOf(
                    "Distance" to Fmt.trim(distance) + "%",
                    "Day range" to "${Fmt.trim(stock.low)} – ${Fmt.trim(stock.high)}",
                ),
            )
        }.filter { it.extras.first().second.toDoubleOrNull()?.let { d -> d <= 3.5 } ?: true }.take(80),
        back, open,
        sortOptions = listOf("Closest", "Change %", "Change % ↑"),
    )
}

// ---------------------------------------------------------------------------
// Technical screener with live filters
// ---------------------------------------------------------------------------

@Composable
fun ScreenerToolScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    val filters = listOf("All", "RSI < 30", "RSI > 70", "Uptrend", "Downtrend", "Breakout", "Near 52W high")
    val screenerSource = app.tools.screenerOverride ?: app.tools.screener
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.screenerOverride == null) NepseSync.fetchScreener(app)
    }
    val rows = remember(screenerSource, query, filter, sort) {
        val q = query.trim().lowercase()
        var base = screenerSource.filter {
            q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q) || it.sector.lowercase().contains(q)
        }
        base = when (filters[filter]) {
            "RSI < 30" -> base.filter { it.rsi < 30 }
            "RSI > 70" -> base.filter { it.rsi > 70 }
            "Uptrend" -> base.filter { it.trend3M.contains("up", true) || it.maStack.contains("bull", true) }
            "Downtrend" -> base.filter { it.trend3M.contains("down", true) || it.maStack.contains("bear", true) }
            "Breakout" -> base.filter { it.breakout != "none" && it.breakout.isNotBlank() }
            "Near 52W high" -> base.filter { it.distHigh > -5 && it.distHigh < 0 }
            else -> base
        }
        when (sort) {
            1 -> base.sortedByDescending { it.rsi }
            2 -> base.sortedBy { it.rsi }
            3 -> base.sortedByDescending { it.ret1m }
            4 -> base.sortedByDescending { it.adx }
            else -> base
        }
    }
    ToolScaffold("Advanced Screener", back) { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search screened stocks")
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    filters.forEachIndexed { index, label ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (index == filter) HeaderBg else CardWhite)
                                .clickable { filter = index }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(label, color = if (index == filter) Color.White else Color(0xFF526266), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${rows.size} of ${app.tools.screener.size} screened · ${app.tools.screenerDate}", fontSize = 11.sp, color = GrayText)
                    Spacer(Modifier.weight(1f))
                    listOf("Default", "RSI ↓", "RSI ↑", "1M ↓", "ADX ↓").forEachIndexed { index, label ->
                        Text(
                            label,
                            modifier = Modifier.clickable { sort = index }.padding(horizontal = 5.dp, vertical = 3.dp),
                            fontSize = 10.sp,
                            color = if (sort == index) HeaderBg else GrayText,
                            fontWeight = if (sort == index) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rows, key = { it.symbol }) { row ->
                    RankedRow(row.ranked()) { open(Route.StockDetail(row.symbol)) }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
fun MarketIndexRow(index: IndexItem, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(index.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1)
            Text(index.symbol, fontSize = 10.sp, color = GrayText)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.trim(index.value, 2), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Chip(Fmt.signed(index.change), bg = changeBg(index.change), fontSize = 9, horizontal = 5.dp, vertical = 2.dp)
                Chip("${Fmt.percent(index.changePercent)}%", bg = changeBg(index.change), fontSize = 9, horizontal = 5.dp, vertical = 2.dp)
            }
        }
    }
}
