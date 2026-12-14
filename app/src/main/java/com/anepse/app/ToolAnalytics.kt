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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timeline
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

// ---------------------------------------------------------------------------
// Shared helpers for candle-backed tools
// ---------------------------------------------------------------------------

private val NepseTz: ZoneId = ZoneId.of("Asia/Kathmandu")
private val ShortDateFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val MediumDateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val ClockFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val TradeMomentFmt = DateTimeFormatter.ofPattern("MMM d · h:mm a", Locale.US)

fun dateLabel(seconds: Long): String =
    Instant.ofEpochSecond(seconds).atZone(NepseTz).format(ShortDateFmt)

fun fullDateLabel(seconds: Long): String =
    Instant.ofEpochSecond(seconds).atZone(NepseTz).format(MediumDateFmt)

/**
 * Floorsheet and contract timestamps are already Nepal market time even though
 * the upstream string ends in "Z" (trades arrive between 11:00 and 15:00).
 * Format the literal clock instead of shifting it into another timezone.
 */
fun tradeClock(raw: String): String {
    val local = parseTradeLocal(raw)
        ?: return raw.substringAfter('T', raw).take(8).trimEnd('Z')
    return local.format(ClockFmt)
}

/** Full date and 12-hour clock for broker contracts, e.g. "Dec 11 · 4:43 PM". */
fun tradeDateTime(raw: String): String {
    val local = parseTradeLocal(raw)
        ?: return raw.take(16).replace('T', ' ')
    return local.format(TradeMomentFmt)
}

private fun parseTradeLocal(raw: String): java.time.LocalDateTime? {
    if (raw.isBlank()) return null
    return runCatching { java.time.LocalDateTime.parse(raw.removeSuffix("Z")) }
        .getOrElse { runCatching { OffsetDateTime.parse(raw).toLocalDateTime() }.getOrNull() }
}

/** Timeframes used by every candle-backed chart, in range order. */
val chartRanges = listOf("1D", "1W", "1M", "3M", "6M", "1Y", "All")

fun rangeCandles(daily: List<Candle>, intraday: List<Candle>, range: Int): List<Candle> {
    if (daily.isEmpty()) return intraday
    if (range == 0) return intraday.ifEmpty { daily.takeLast(1) }
    val count = when (range) {
        1 -> 5
        2 -> 22
        3 -> 66
        4 -> 132
        5 -> 264
        else -> daily.size
    }
    return daily.takeLast(count.coerceAtMost(daily.size))
}

fun toolCandles(tools: ToolData, symbol: String, range: Int): List<Candle> =
    rangeCandles(tools.candles(symbol), tools.intraday(symbol), range)

@Composable
fun ToolInfoNote(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFE8F2F3))
            .padding(11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text(text, fontSize = 11.sp, color = Color(0xFF40585A), lineHeight = 16.sp)
    }
}

@Composable
fun ToolSectionTitle(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 11.sp, color = GrayText)
        }
    }
}

@Composable
fun ChartTypeAndRange(
    candle: Boolean,
    onCandle: (Boolean) -> Unit,
    range: Int,
    onRange: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Price history", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Spacer(Modifier.weight(1f))
            SegmentPill(listOf("Line", "Candle"), if (candle) 1 else 0, onSelect = { onCandle(it == 1) })
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            chartRanges.forEachIndexed { index, label ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (range == index) HeaderBg else Color(0xFFE8EFF0))
                        .clickable { onRange(index) }
                        .padding(horizontal = 13.dp, vertical = 6.dp)
                ) {
                    Text(
                        label,
                        color = if (range == index) Color.White else Color(0xFF526266),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/**
 * Search field plus compact result list for choosing a candle-backed stock.
 * The list only contains symbols that actually have bundled price history.
 */
@Composable
fun CandleSymbolSearch(
    app: AppData,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search a stock for price history",
) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(query, selected) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else app.tools.candleSymbols.asSequence()
            .filter { symbol ->
                val stock = app.stock(symbol)
                symbol.lowercase().contains(q) || (stock?.name?.lowercase()?.contains(q) == true)
            }
            .take(8)
            .toList()
    }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(CardWhite)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StockLogo(app.stock(selected)?.iconUrl, 32.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(selected, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Text(
                    app.stock(selected)?.name ?: "Bundled price history",
                    fontSize = 10.sp,
                    color = GrayText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        ToolSearchField(query, { query = it }, placeholder)
        if (matches.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(CardWhite)
            ) {
                matches.forEach { symbol ->
                    val stock = app.stock(symbol)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(symbol)
                                query = ""
                            }
                            .padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(symbol, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            stock?.name ?: "Listed security",
                            fontSize = 11.sp,
                            color = GrayText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(Fmt.trim(stock?.ltp ?: 0.0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                    }
                }
            }
        }
    }
}

private fun candleChange(candles: List<Candle>): Pair<Double, Double> {
    if (candles.size < 2) return 0.0 to 0.0
    val first = candles.first().open.takeIf { it > 0 } ?: candles.first().close
    val last = candles.last().close
    val diff = last - first
    return diff to if (first != 0.0) diff / first * 100.0 else 0.0
}

// ---------------------------------------------------------------------------
// Advanced interactive chart
// ---------------------------------------------------------------------------

@Composable
fun AdvancedChartScreen(app: AppData, initialSymbol: String?, back: () -> Unit) {
    val symbols = app.tools.candleSymbols
    val start = initialSymbol?.takeIf { it in symbols }
        ?: symbols.firstOrNull { it == "NABIL" }
        ?: symbols.firstOrNull()
        ?: "NABIL"
    var symbol by rememberSaveable { mutableStateOf(start) }
    var range by rememberSaveable { mutableIntStateOf(2) }
    var candleMode by rememberSaveable { mutableStateOf(false) }
    var showVolume by rememberSaveable { mutableStateOf(true) }
    var scrubbed by remember { mutableStateOf<Candle?>(null) }
    val daily = remember(symbol) { app.tools.candles(symbol) }
    val intraday = remember(symbol) { app.tools.intraday(symbol) }
    val candles = remember(daily, intraday, range) { rangeCandles(daily, intraday, range) }
    val stock = app.stock(symbol)
    val last = candles.lastOrNull()
    val (change, changePct) = candleChange(candles)
    val line = if (change >= 0) Green else Red
    val fill = if (change >= 0) Color(0x4D6DBC70) else Color(0x59FC5857)

    ToolScaffold("Advanced Charts", back, "Interactive line and candlestick charts from bundled NEPSE history") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            item { CandleSymbolSearch(app, symbol, { symbol = it }) }
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(CardWhite)
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${stock?.name ?: symbol} ($symbol)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DarkText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                if (range == 0 && intraday.isNotEmpty()) "Intraday 1-minute · ${fullDateLabel(last?.time ?: 0)}"
                                else "Daily candles · ${fullDateLabel(last?.time ?: 0)}",
                                fontSize = 10.sp,
                                color = GrayText,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                Fmt.trim(scrubbed?.close ?: last?.close ?: 0.0),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = line,
                            )
                            Text(
                                "${Fmt.signed(change)} (${Fmt.percent(changePct)}%)",
                                fontSize = 11.sp,
                                color = line,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    ChartTypeAndRange(candleMode, { candleMode = it }, range, { range = it })
                    Spacer(Modifier.height(8.dp))
                    PriceChart(
                        candles = candles,
                        mode = if (candleMode) ChartMode.Candle else ChartMode.Line,
                        lineColor = line,
                        fillColor = fill,
                        showVolume = showVolume,
                        modifier = Modifier.fillMaxWidth().height(280.dp),
                        onScrub = { scrubbed = it },
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (scrubbed != null) fullDateLabel(scrubbed!!.time) else "Press and drag to inspect a candle",
                            fontSize = 10.sp,
                            color = GrayText,
                        )
                        Spacer(Modifier.weight(1f))
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (showVolume) HeaderBg else Color(0xFFE8EFF0))
                                .clickable { showVolume = !showVolume }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(Icons.Outlined.Timeline, contentDescription = null, tint = if (showVolume) Color.White else GrayText, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Volume", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (showVolume) Color.White else GrayText)
                        }
                    }
                }
            }
            item {
                val source = scrubbed ?: last
                if (source != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        OhlcTile("Open", source.open, Modifier.weight(1f))
                        OhlcTile("High", source.high, Modifier.weight(1f))
                        OhlcTile("Low", source.low, Modifier.weight(1f))
                        OhlcTile("Close", source.close, Modifier.weight(1f))
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Volume", Fmt.compactShares((candles.sumOf { it.volume }).toDouble()), Modifier.weight(1f))
                    SummaryTile("Candles", candles.size.toString(), Modifier.weight(1f))
                    SummaryTile("Range", chartRanges[range], Modifier.weight(1f))
                }
            }
            item {
                ToolInfoNote(
                    "Charts use bundled NEPSE daily candles through ${fullDateLabel(app.tools.candles("NEPSE").lastOrNull()?.time ?: 0)}. " +
                        "1D uses bundled intraday prints when available, otherwise the latest daily bar. " +
                        "No values are generated on the device.",
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun OhlcTile(label: String, value: Double, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(9.dp))
            .background(CardWhite)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Text(label, fontSize = 9.sp, color = GrayText)
        Text(Fmt.trim(value), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------
// Floorsheet explorer
// ---------------------------------------------------------------------------

private data class FloorRow(
    val symbol: String,
    val trade: FloorsheetTrade,
)

@Composable
fun FloorsheetScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit, initialSymbol: String? = null) {
    var query by rememberSaveable { mutableStateOf("") }
    var onlySymbol by rememberSaveable { mutableStateOf(initialSymbol?.takeIf { it in app.tools.floorsheetSymbols }) }
    val allRows = remember(app.tools) {
        app.tools.allFloorsheets().flatMap { (symbol, sheet) ->
            sheet.trades.map { FloorRow(symbol, it) }
        }.sortedByDescending { it.trade.time }
    }
    val rows = remember(allRows, query, onlySymbol) {
        val q = query.trim().lowercase()
        allRows.filter {
            (onlySymbol == null || it.symbol == onlySymbol) &&
                (q.isEmpty() || it.symbol.lowercase().contains(q) ||
                    it.trade.buyerBrokerName.lowercase().contains(q) ||
                    it.trade.sellerBrokerName.lowercase().contains(q))
        }
    }
    val sheetTotal = remember(onlySymbol) {
        app.tools.allFloorsheets().filter { onlySymbol == null || it.first == onlySymbol }
            .sumOf { it.second.totalAmount }
    }
    ToolScaffold("Floorsheet", back, "Bundled latest-day contracts for ${app.tools.floorsheetSymbols.size} symbols") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search symbol, buyer or seller broker")
                Spacer(Modifier.height(7.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FloorChip("All symbols", onlySymbol == null) { onlySymbol = null }
                    app.tools.floorsheetSymbols.take(12).forEach { symbol ->
                        FloorChip(symbol, onlySymbol == symbol) { onlySymbol = if (onlySymbol == symbol) null else symbol }
                    }
                }
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${rows.size} contracts · ${Fmt.compactMoney(sheetTotal)}", fontSize = 11.sp, color = GrayText)
                    Spacer(Modifier.weight(1f))
                    Text("Derived totals", fontSize = 10.sp, color = HeaderBg, fontWeight = FontWeight.Bold)
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(HeaderBg)
                    .padding(horizontal = 7.dp, vertical = 7.dp)
            ) {
                listOf("SYMBOL" to 0.8f, "TIME" to 0.8f, "BUYER" to 1.35f, "SELLER" to 1.35f, "QTY" to 0.7f, "RATE" to 0.7f).forEach {
                    Text(
                        it.first,
                        Modifier.weight(it.second).padding(end = 3.dp),
                        color = Color.White,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(rows.take(600), key = { it.symbol + it.trade.contractId + it.trade.time }) { row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(CardWhite)
                            .clickable { open(Route.StockDetail(row.symbol)) }
                            .padding(horizontal = 7.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(row.symbol, Modifier.weight(0.8f).padding(end = 3.dp), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = HeaderBg, maxLines = 1)
                        Text(tradeClock(row.trade.time), Modifier.weight(0.8f).padding(end = 3.dp), fontSize = 8.sp, color = GrayText, maxLines = 1)
                        Text(row.trade.buyerBrokerName.ifBlank { row.trade.buyerBrokerId }, Modifier.weight(1.35f).padding(end = 3.dp), fontSize = 8.sp, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(row.trade.sellerBrokerName.ifBlank { row.trade.sellerBrokerId }, Modifier.weight(1.35f).padding(end = 3.dp), fontSize = 8.sp, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(row.trade.quantity.toString(), Modifier.weight(0.7f), fontSize = 8.sp, color = DarkText, maxLines = 1)
                        Text(Fmt.trim(row.trade.rate), Modifier.weight(0.7f), fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1)
                    }
                }
                if (rows.isEmpty()) item { EmptyState("No matching contracts", "Try clearing the broker search or symbol filter.") }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun FloorChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) HeaderBg else CardWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else Color(0xFF526266))
    }
}

// ---------------------------------------------------------------------------
// Market depth derived from real floorsheet prints
// ---------------------------------------------------------------------------

internal data class BrokerFlow(
    val id: String,
    val name: String,
    val buyQty: Long = 0,
    val buyAmount: Double = 0.0,
    val sellQty: Long = 0,
    val sellAmount: Double = 0.0,
    val contracts: Int = 0,
) {
    val netAmount: Double get() = buyAmount - sellAmount
}

internal fun brokerFlows(trades: List<FloorsheetTrade>, contractSymbol: String? = null): List<BrokerFlow> {
    val map = LinkedHashMap<String, BrokerFlow>()
    for (trade in trades) {
        val buyerKey = trade.buyerBrokerId.ifBlank { trade.buyerBrokerName }
        val sellerKey = trade.sellerBrokerId.ifBlank { trade.sellerBrokerName }
        val buyer = map[buyerKey] ?: BrokerFlow(buyerKey, trade.buyerBrokerName.ifBlank { "Broker $buyerKey" })
        map[buyerKey] = buyer.copy(
            buyQty = buyer.buyQty + trade.quantity,
            buyAmount = buyer.buyAmount + trade.amount,
            contracts = buyer.contracts + 1,
        )
        val seller = map[sellerKey] ?: BrokerFlow(sellerKey, trade.sellerBrokerName.ifBlank { "Broker $sellerKey" })
        map[sellerKey] = seller.copy(
            sellQty = seller.sellQty + trade.quantity,
            sellAmount = seller.sellAmount + trade.amount,
            contracts = seller.contracts + 1,
        )
    }
    return map.values.sortedByDescending { it.buyAmount + it.sellAmount }
}

@Composable
fun MarketDepthScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit, initialSymbol: String? = null) {
    val symbols = app.tools.floorsheetSymbols
    var symbol by rememberSaveable { mutableStateOf(initialSymbol?.takeIf { it in symbols } ?: symbols.firstOrNull() ?: "ACLBSL") }
    var query by rememberSaveable { mutableStateOf("") }
    val sheet = remember(symbol) { app.tools.floorsheet(symbol) }
    val flows = remember(sheet) { brokerFlows(sheet?.trades.orEmpty()) }
    val stock = app.stock(symbol)
    val matches = remember(query, symbols) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else symbols.filter { s ->
            s.lowercase().contains(q) || (app.stock(s)?.name?.lowercase()?.contains(q) == true)
        }.take(6)
    }
    ToolScaffold("Market Depth", back, "Broker-level depth derived from bundled floorsheet contracts") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                ToolSearchField(query, { query = it }, "Search symbol for depth")
                if (matches.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)) {
                        matches.forEach { s ->
                            Row(
                                Modifier.fillMaxWidth().clickable { symbol = s; query = "" }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(s, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText)
                                Spacer(Modifier.width(6.dp))
                                Text(app.stock(s)?.name ?: "", fontSize = 10.sp, color = GrayText, modifier = Modifier.weight(1f), maxLines = 1)
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    symbols.forEach { s ->
                        FloorChip(s, symbol == s) { symbol = s }
                    }
                }
            }
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(HeaderBg).padding(14.dp)
                ) {
                    Text("$symbol · ${stock?.name ?: "Latest floorsheet"}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        BrokerStatText("Contracts", sheet?.totalTrades?.toString() ?: "0")
                        BrokerStatText("Quantity", Fmt.compactShares(sheet?.totalQty?.toDouble() ?: 0.0))
                        BrokerStatText("Turnover", Fmt.compactMoney(sheet?.totalAmount ?: 0.0))
                    }
                }
            }
            item {
                ToolInfoNote(
                    "NEPSE does not publish live order-book depth through a public endpoint. This view is derived from the bundled latest-day floorsheet: " +
                        "each contract is attributed to its buyer and seller broker. It shows executed broker flow, not unexecuted bids and asks.",
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DepthFlowCard(
                        "TOP BUYERS",
                        flows.filter { it.buyAmount > 0 }.sortedByDescending { it.buyAmount }.take(8),
                        buy = true,
                        modifier = Modifier.weight(1f),
                    )
                    DepthFlowCard(
                        "TOP SELLERS",
                        flows.filter { it.sellAmount > 0 }.sortedByDescending { it.sellAmount }.take(8),
                        buy = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item { ToolSectionTitle("All broker flows", "${flows.size} brokers in this symbol's bundled floorsheet") }
            items(flows, key = { it.id + it.name }) { flow ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(CardWhite)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(flow.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${flow.contracts} contracts · net ${if (flow.netAmount >= 0) "bought" else "sold"} ${Fmt.compactMoney(abs(flow.netAmount))}", fontSize = 9.sp, color = GrayText)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("B ${Fmt.compactMoney(flow.buyAmount)}", fontSize = 10.sp, color = Green, fontWeight = FontWeight.SemiBold)
                        Text("S ${Fmt.compactMoney(flow.sellAmount)}", fontSize = 10.sp, color = Red, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Color(0xFF2E7D7B)).clickable { open(Route.StockDetail(symbol)) }.padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Open $symbol stock detail", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun BrokerStatText(label: String, value: String) {
    Column {
        Text(label, color = Color.White.copy(alpha = 0.62f), fontSize = 9.sp)
        Text(value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DepthFlowCard(title: String, flows: List<BrokerFlow>, buy: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(CardWhite)
            .padding(10.dp)
    ) {
        Text(title, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (buy) Green else Red)
        Spacer(Modifier.height(7.dp))
        if (flows.isEmpty()) {
            Text("No contracts", fontSize = 10.sp, color = GrayText)
        }
        flows.forEachIndexed { index, flow ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1}", fontSize = 9.sp, color = GrayText, modifier = Modifier.width(15.dp))
                Text(
                    flow.name,
                    fontSize = 9.sp,
                    color = DarkText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    Fmt.compactMoney(if (buy) flow.buyAmount else flow.sellAmount),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (buy) Green else Red,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Live NEPSE dashboard
// ---------------------------------------------------------------------------

@Composable
fun LiveNepseScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val home = app.home
    val index = home.indices.firstOrNull()
    val points = remember { app.chartPoints }
    val last = points.lastOrNull()?.second ?: index?.value ?: 0.0
    val first = points.firstOrNull()?.second ?: last
    // Prefer the official previous-close change over the first intraday print,
    // which can gap away from the previous close.
    val change = index?.change ?: (last - first)
    val pct = index?.changePercent ?: if (first != 0.0) change / first * 100.0 else 0.0
    ToolScaffold("Live Nepse", back, "Snapshot ${Fmt.indexTime(home.statusTime)} · ${home.status}") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(HeaderBg).padding(15.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("NEPSE", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Spacer(Modifier.weight(1f))
                        Chip(home.status, bg = if (home.status.equals("open", true)) Green else Gold, fg = if (home.status.equals("open", true)) Color.White else Color(0xFF2B2100), fontSize = 9, horizontal = 7.dp, vertical = 3.dp)
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(Fmt.num(last, 2), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text("${Fmt.signed(change)} (${Fmt.percent(pct)}%) today", color = if (change >= 0) Color(0xFF9BE29F) else Color(0xFFFFB4B3), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    NepseChart(points, false, Modifier.fillMaxWidth().height(170.dp), lineColor = if (change >= 0) Color(0xFF9BE29F) else Color(0xFFFF8D8C), fillColor = Color(0x33FFFFFF))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Turnover", Fmt.compactMoney(home.totalTurnover), Modifier.weight(1f))
                    SummaryTile("Traded", Fmt.compactShares(home.tradedShares), Modifier.weight(1f))
                    SummaryTile("Transactions", Fmt.compactShares(home.transactions), Modifier.weight(1f))
                }
            }
            item { BreadthCardPublic(home) }
            item { ToolSectionTitle("Indices", "All bundled index quotes") }
            items(home.indices + home.subIndices) { item ->
                MarketIndexRow(item) { open(Route.MarketIndices) }
            }
            item { ToolSectionTitle("Top gainers") }
            items(home.gainers.take(5)) { mover ->
                val stock = app.stock(mover.symbol)
                if (stock != null) RankedRow(stock.toRankedRow()) { open(Route.StockDetail(stock.symbol)) }
            }
            item { ToolSectionTitle("Top losers") }
            items(home.losers.take(5)) { mover ->
                val stock = app.stock(mover.symbol)
                if (stock != null) RankedRow(stock.toRankedRow()) { open(Route.StockDetail(stock.symbol)) }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun BreadthCardPublic(home: HomeData) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(12.dp)) {
        Text("Market breadth", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            BreadthPublic("Advanced", home.advanced, Green, Modifier.weight(1f))
            BreadthPublic("Declined", home.declined, Red, Modifier.weight(1f))
            BreadthPublic("Unchanged", home.unchanged, GrayText, Modifier.weight(1f))
            BreadthPublic("Circuits", home.posCircuit + home.negCircuit, Blue, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BreadthPublic(label: String, value: Int, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.09f)).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 9.sp, color = GrayText)
    }
}

fun Stock.toRankedRow(vararg extras: Pair<String, String>): RankedStock = RankedStock(
    symbol, name, iconUrl, ltp, change, changePercent, sector, extras = extras.toList(),
)

// ---------------------------------------------------------------------------
// Index contribution
// ---------------------------------------------------------------------------

@Composable
fun ContributionScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val c = app.tools.contributionOverride ?: app.tools.contribution
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.contributionOverride == null) NepseSync.fetchContribution(app)
    }
    val positiveSectors = remember(c) { c.positiveSectors.map { sectorRow(it) } }
    val negativeSectors = remember(c) { c.negativeSectors.map { sectorRow(it) } }
    ToolScaffold("Index Contribution", back, "${c.name.ifBlank { "NEPSE" }} contribution · ${c.date.take(10)}") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(HeaderBg).padding(14.dp)) {
                    Text(c.name.ifBlank { "NEPSE" }, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Text(Fmt.trim(c.currentValue, 2), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("${Fmt.signed(c.change)} (${Fmt.percent(c.changePercent)}%)", color = if (c.change >= 0) Color(0xFF9BE29F) else Color(0xFFFFB4B3), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            item { ToolInfoNote("Contribution measures how much each sector or stock added to or subtracted from the index move. Positive and negative contributors are published by the upstream data provider for this trading day.") }
            item { ToolSectionTitle("Positive sectors", "Largest index contributors") }
            items(positiveSectors, key = { "ps" + it.name }) { row ->
                RankedRow(row, trailing = { ContributionBadge(row) }) {
                    open(Route.Tool("Sectorwise Summary"))
                }
            }
            item { ToolSectionTitle("Negative sectors", "Largest index drags") }
            items(negativeSectors, key = { "ns" + it.name }) { row ->
                RankedRow(row, trailing = { ContributionBadge(row) }) {
                    open(Route.Tool("Sectorwise Summary"))
                }
            }
            item { ToolSectionTitle("Positive stocks") }
            items(c.positiveStocks, key = { "p" + it.symbol }) { row ->
                RankedRow(row) { open(Route.StockDetail(row.symbol)) }
            }
            item { ToolSectionTitle("Negative stocks") }
            items(c.negativeStocks, key = { "n" + it.symbol }) { row ->
                RankedRow(row) { open(Route.StockDetail(row.symbol)) }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private fun sectorRow(row: RankedStock): RankedStock {
    val points = row.extras.firstOrNull { it.first == "Contribution" }?.second?.toDoubleOrNull() ?: 0.0
    val share = row.extras.firstOrNull { it.first == "Contribution Percent" }?.second?.toDoubleOrNull() ?: 0.0
    val turnover = row.extras.firstOrNull { it.first == "Turnover" }?.second?.toDoubleOrNull() ?: 0.0
    return row.copy(
        symbol = "",
        extras = listOf(
            "Contribution" to Fmt.trim(points, 2),
            "Share" to "${Fmt.trim(share, 1)}%",
            "Turnover" to Fmt.compactMoney(turnover),
        ),
    )
}

@Composable
private fun ContributionBadge(row: RankedStock) {
    val points = row.extras.firstOrNull { it.first == "Contribution" }?.second?.toDoubleOrNull() ?: 0.0
    val share = row.extras.firstOrNull { it.first == "Share" }?.second?.removeSuffix("%") ?: "0"
    Column(horizontalAlignment = Alignment.End) {
        Text(
            "${if (points > 0) "+" else ""}${Fmt.trim(points, 2)} pts",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (points < 0) Red else Green,
        )
        Spacer(Modifier.height(4.dp))
        Chip(
            "$share% of move",
            bg = changeBg(points),
            fontSize = 9,
            horizontal = 6.dp,
            vertical = 3.dp,
        )
    }
}

// ---------------------------------------------------------------------------
// Datewise NEPSE / banking history
// ---------------------------------------------------------------------------

@Composable
fun DatewiseIndexScreen(app: AppData, back: () -> Unit) {
    var series by rememberSaveable { mutableIntStateOf(0) }
    var showCount by rememberSaveable { mutableIntStateOf(160) }
    val candles = remember(series) {
        if (series == 0) app.tools.nepseCandles() else app.tools.bankingCandles()
    }
    val rows = remember(candles, showCount) {
        val start = (candles.size - 1).coerceAtLeast(0)
        val end = (start - showCount).coerceAtLeast(-1)
        (start downTo (end + 1)).map { i ->
            val c = candles[i]
            val prev = candles.getOrNull(i - 1)?.close ?: c.open
            val change = c.close - prev
            val pct = if (prev != 0.0) change / prev * 100.0 else 0.0
            Triple(c, change, pct)
        }
    }
    ToolScaffold("Datewise Indices", back, "Daily NEPSE and Banking index history from bundled candles") { modifier ->
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("NEPSE" to 0, "Banking" to 1).forEach { (label, value) ->
                    FloorChip(label, series == value) { series = value; showCount = 160 }
                }
            }
            if (candles.isNotEmpty()) {
                val last = candles.last()
                Column(Modifier.padding(horizontal = 11.dp)) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(11.dp)) {
                        Text(
                            if (series == 0) "NEPSE Index" else "Banking Sub-Index",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(Fmt.trim(last.close, 2), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(fullDateLabel(last.time), fontSize = 10.sp, color = GrayText)
                        Spacer(Modifier.height(7.dp))
                        PriceChart(
                            candles.takeLast(180),
                            mode = ChartMode.Line,
                            lineColor = if (last.close >= candles[max(0, candles.size - 2)].close) Green else Red,
                            fillColor = Color(0x336DBC70),
                            showVolume = false,
                            modifier = Modifier.fillMaxWidth().height(150.dp),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 8.dp).clip(RoundedCornerShape(5.dp)).background(HeaderBg).padding(horizontal = 8.dp, vertical = 7.dp)
            ) {
                listOf("DATE" to 1.05f, "OPEN" to 0.8f, "HIGH" to 0.8f, "LOW" to 0.8f, "CLOSE" to 0.9f, "CHANGE" to 0.9f).forEach {
                    Text(it.first, Modifier.weight(it.second), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(rows, key = { it.first.time }) { row ->
                    val c = row.first
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(CardWhite).padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(fullDateLabel(c.time), Modifier.weight(1.05f), fontSize = 8.sp, color = DarkText, maxLines = 1)
                        Text(Fmt.trim(c.open, 1), Modifier.weight(0.8f), fontSize = 8.sp, color = GrayText)
                        Text(Fmt.trim(c.high, 1), Modifier.weight(0.8f), fontSize = 8.sp, color = GrayText)
                        Text(Fmt.trim(c.low, 1), Modifier.weight(0.8f), fontSize = 8.sp, color = GrayText)
                        Text(Fmt.trim(c.close, 1), Modifier.weight(0.9f), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(
                            "${Fmt.percent(row.third)}%",
                            Modifier.weight(0.9f),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (row.second >= 0) Green else Red,
                        )
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(9.dp)).background(HeaderBg).clickable { showCount += 240 }.padding(11.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text("Load earlier dates (${candles.size} total)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Datewise market cap (clearly labelled estimate)
// ---------------------------------------------------------------------------

@Composable
fun DatewiseMarketCapScreen(app: AppData, back: () -> Unit) {
    var showCount by rememberSaveable { mutableIntStateOf(160) }
    val candles = app.tools.nepseCandles()
    val currentMcap = remember(app.stocks) { app.stocks.sumOf { it.marketCap } }
    val latestClose = candles.lastOrNull()?.close ?: 0.0
    val rows = remember(candles, showCount, currentMcap, latestClose) {
        if (latestClose <= 0.0) emptyList()
        else {
            val start = (candles.size - 1).coerceAtLeast(0)
            val end = (start - showCount).coerceAtLeast(-1)
            (start downTo (end + 1)).map { i ->
                val c = candles[i]
                val prev = candles.getOrNull(i - 1)?.close ?: c.open
                val cap = currentMcap * c.close / latestClose
                val prevCap = currentMcap * prev / latestClose
                Triple(c, cap, if (prevCap != 0.0) (cap - prevCap) / prevCap * 100.0 else 0.0)
            }
        }
    }
    ToolScaffold("Datewise Market Cap", back, "Estimated listed market capitalisation from NEPSE closes") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(11.dp)) {
                ToolInfoNote(
                    "NEPSE does not expose a public daily market-cap history endpoint. This table scales the current listed market capitalisation " +
                        "of ${app.stocks.size} securities by each day's NEPSE close. Treat it as an estimate, not an official market-cap print.",
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 11.dp).clip(RoundedCornerShape(5.dp)).background(HeaderBg).padding(horizontal = 8.dp, vertical = 7.dp)
            ) {
                listOf("DATE" to 1.1f, "NEPSE" to 0.85f, "EST. M. CAP" to 1.1f, "CHANGE" to 0.85f).forEach {
                    Text(it.first, Modifier.weight(it.second), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(rows, key = { it.first.time }) { row ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(CardWhite).padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(fullDateLabel(row.first.time), Modifier.weight(1.1f), fontSize = 8.sp, color = DarkText)
                        Text(Fmt.trim(row.first.close, 1), Modifier.weight(0.85f), fontSize = 8.sp, color = GrayText)
                        Text(Fmt.compactMoney(row.second), Modifier.weight(1.1f), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(Fmt.percent(row.third) + "%", Modifier.weight(0.85f), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = if (row.third >= 0) Green else Red)
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(9.dp)).background(HeaderBg).clickable { showCount += 240 }.padding(11.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text("Load earlier dates", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Technical ratings
// ---------------------------------------------------------------------------

private fun actionColor(action: String): Color = when {
    action.contains("STRONG BUY") -> Color(0xFF2E7D32)
    action.contains("BUY") -> Green
    action.contains("STRONG SELL") -> Color(0xFFB3261E)
    action.contains("SELL") -> Red
    else -> GrayText
}

@Composable
fun TechnicalListScreen(app: AppData, back: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<String?>(null) }
    val current = selected
    if (current != null) {
        TechnicalDetailScreen(app, current, onBack = { selected = null })
        return
    }
    val all = remember(app.tools) {
        app.tools.technicalSymbols.mapNotNull { app.tools.technical(it) }
    }
    val remoteList = app.tools.technicalListOverride
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (remoteList == null) NepseSync.fetchTechnicalList(app)
    }
    val rows = remember(all, query, remoteList) {
        val q = query.trim().lowercase()
        if (remoteList != null) {
            // Backend summaries: adapt into TechnicalInfo-shaped minimal rows
            // is overkill — instead the list below renders backend rows when
            // present (see backendRows branch). Keep bundled rows as fallback.
            all.filter {
                q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q)
            }
        } else {
            all.filter {
                q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q)
            }.sortedByDescending { t ->
                (t.averageSummary["buy"] ?: 0) + (t.oscillatorSummary["buy"] ?: 0) -
                    (t.averageSummary["sell"] ?: 0) - (t.oscillatorSummary["sell"] ?: 0)
            }
        }
    }
    val backendRows = remember(remoteList, query) {
        val list = remoteList ?: return@remember null
        val q = query.trim().lowercase()
        list.filter { q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q) }
            .sortedByDescending { it.score }
    }
    if (backendRows != null) {
        ToolScaffold("Technical Analysis", back, "Moving averages and oscillators for ${backendRows.size} stocks · computed on-device") { modifier ->
            Column(modifier.fillMaxSize()) {
                Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                    ToolSearchField(query, { query = it }, "Search stock technicals")
                    Spacer(Modifier.height(7.dp))
                    Text("${backendRows.size} stocks · ratings computed on-device from stored candles", fontSize = 11.sp, color = GrayText)
                }
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(backendRows, key = { it.symbol }) { row ->
                        val stock = app.stock(row.symbol)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).clickable { selected = row.symbol }.padding(11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StockLogo(stock?.iconUrl, 38.dp)
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${row.symbol} · ${row.name}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Chip("${row.buy} buy", bg = Green, fontSize = 8, horizontal = 5.dp, vertical = 2.dp)
                                    Chip("${row.sell} sell", bg = Red, fontSize = 8, horizontal = 5.dp, vertical = 2.dp)
                                    Chip("${row.neutral} neutral", bg = GrayText, fontSize = 8, horizontal = 5.dp, vertical = 2.dp)
                                }
                            }
                            Text(row.date.take(10), fontSize = 9.sp, color = GrayText)
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
        return
    }
    ToolScaffold("Technical Analysis", back, "Moving averages and oscillators for ${all.size} stocks") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search stock technicals")
                Spacer(Modifier.height(7.dp))
                Text("${rows.size} stocks · ratings computed from bundled price history", fontSize = 11.sp, color = GrayText)
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rows, key = { it.symbol }) { tech ->
                    val stock = app.stock(tech.symbol)
                    val buys = (tech.averageSummary["buy"] ?: 0) + (tech.oscillatorSummary["buy"] ?: 0)
                    val sells = (tech.averageSummary["sell"] ?: 0) + (tech.oscillatorSummary["sell"] ?: 0)
                    val neutral = (tech.averageSummary["neutral"] ?: 0) + (tech.oscillatorSummary["neutral"] ?: 0)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).clickable { selected = tech.symbol }.padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StockLogo(stock?.iconUrl, 38.dp)
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${tech.symbol} · ${tech.name}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Chip("$buys buy", bg = Green, fontSize = 8, horizontal = 5.dp, vertical = 2.dp)
                                Chip("$sells sell", bg = Red, fontSize = 8, horizontal = 5.dp, vertical = 2.dp)
                                Chip("$neutral neutral", bg = GrayText, fontSize = 8, horizontal = 5.dp, vertical = 2.dp)
                            }
                        }
                        Text(tech.date.take(10), fontSize = 9.sp, color = GrayText)
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
fun TechnicalDetailScreen(app: AppData, symbol: String, onBack: () -> Unit) {
    val localTech = remember(symbol, app.tools.technicalOverrides[symbol]) {
        Engines.technicalRating(app, symbol) ?: app.tools.technical(symbol)
    }
    val tech = localTech
    if (tech == null) {
        ToolScaffold("Technical Analysis", onBack) { EmptyState("No technical snapshot", "This symbol has no bundled ratings file.") }
        return
    }
    val candles = app.tools.candles(symbol)
    ToolScaffold("${symbol} Technicals", onBack, "${tech.name} · ${tech.date.take(10)}") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Buy", ((tech.averageSummary["buy"] ?: 0) + (tech.oscillatorSummary["buy"] ?: 0)).toString(), Modifier.weight(1f))
                    SummaryTile("Sell", ((tech.averageSummary["sell"] ?: 0) + (tech.oscillatorSummary["sell"] ?: 0)).toString(), Modifier.weight(1f))
                    SummaryTile("Neutral", ((tech.averageSummary["neutral"] ?: 0) + (tech.oscillatorSummary["neutral"] ?: 0)).toString(), Modifier.weight(1f))
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(11.dp)) {
                    Text("Price context", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(6.dp))
                    PriceChart(candles.takeLast(220), mode = ChartMode.Line, showVolume = false, modifier = Modifier.fillMaxWidth().height(150.dp))
                }
            }
            item { ToolSectionTitle("Moving averages", "${tech.averages.size} averages") }
            items(tech.averages, key = { "a" + it.first }) { row ->
                TechnicalRow(row.first, row.second, row.third)
            }
            item { ToolSectionTitle("Oscillators", "${tech.oscillators.size} indicators") }
            items(tech.oscillators, key = { "o" + it.first }) { row ->
                TechnicalRow(row.first, row.second, row.third)
            }
            item { ToolInfoNote("Ratings are the upstream provider's technical snapshot. They are not investment advice and do not guarantee future performance.") }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun TechnicalRow(name: String, action: String, value: Double) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(CardWhite).padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, fontSize = 11.sp, color = DarkText, modifier = Modifier.weight(1f))
        Text(Fmt.trim(value), fontSize = 11.sp, color = GrayText, modifier = Modifier.padding(end = 9.dp))
        Chip(action.trim(), bg = actionColor(action), fontSize = 8, horizontal = 6.dp, vertical = 2.dp)
    }
}

// ---------------------------------------------------------------------------
// Candlestick patterns
// ---------------------------------------------------------------------------

@Composable
fun ChartPatternsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var type by rememberSaveable { mutableStateOf("all") }
    var pattern by rememberSaveable { mutableStateOf<String?>(null) }
    val groups = app.tools.candlePatternsOverride ?: app.tools.candlePatterns
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.candlePatternsOverride == null) NepseSync.fetchPatterns(app)
    }
    val selectedGroup = groups.firstOrNull { it.pattern == pattern }
    if (selectedGroup != null) {
        ToolScaffold(selectedGroup.pattern, { pattern = null }, "${selectedGroup.count} stocks · ${selectedGroup.type} pattern") { modifier ->
            LazyColumn(
                modifier,
                contentPadding = PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    ToolInfoNote(selectedGroup.summary.ifBlank { "Pattern detected in the latest trading session." })
                }
                items(selectedGroup.stocks, key = { it.symbol }) { stock ->
                    RankedRow(stock) { open(Route.StockDetail(stock.symbol)) }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
        return
    }
    val filtered = remember(groups, type) {
        if (type == "all") groups else groups.filter { it.type == type }
    }
    ToolScaffold("Chart Patterns", back, "Candlestick formations detected in the latest session") { modifier ->
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("All" to "all", "Bullish" to "bullish", "Bearish" to "bearish", "Indecision" to "indecision").forEach { (label, value) ->
                    FloorChip(label, type == value) { type = value }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(filtered, key = { it.pattern }) { group ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(CardWhite)
                            .clickable { pattern = group.pattern }
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(group.pattern, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.weight(1f))
                            Chip(
                                "${group.count} stocks",
                                bg = when (group.type) {
                                    "bullish" -> Green
                                    "bearish" -> Red
                                    else -> GrayText
                                },
                                fontSize = 9,
                                horizontal = 7.dp,
                                vertical = 3.dp,
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(group.summary, fontSize = 11.sp, color = GrayText, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (group.stocks.isNotEmpty()) {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                group.stocks.take(6).joinToString(", ") { it.symbol },
                                fontSize = 10.sp,
                                color = HeaderBg,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (filtered.isEmpty()) item { EmptyState("No patterns in this group") }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Fresh indicator signals
// ---------------------------------------------------------------------------

@Composable
fun FreshSignalsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val groups = app.tools.freshOverride ?: app.tools.freshSignals
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.freshOverride == null) NepseSync.fetchFresh(app)
    }
    var groupIndex by rememberSaveable { mutableIntStateOf(0) }
    val group = groups.getOrNull(groupIndex)
    val stocks = group?.stocks.orEmpty()
    ToolScaffold("Fresh Indicator Signals", back, "New crossovers and indicator flips · ${app.tools.freshDate.take(10)}") { modifier ->
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                groups.forEachIndexed { index, item ->
                    FloorChip(item.name, index == groupIndex) { groupIndex = index }
                }
            }
            Text(
                "${stocks.size} stocks · ${group?.name ?: "Signals"}",
                Modifier.padding(horizontal = 13.dp),
                fontSize = 11.sp,
                color = GrayText,
            )
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(stocks, key = { it.symbol + it.name }) { stock ->
                    RankedRow(stock) { open(Route.StockDetail(stock.symbol)) }
                }
                if (stocks.isEmpty()) item { EmptyState("No fresh signals", "This signal group has no matching stocks in the bundled snapshot.") }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Trend signals
// ---------------------------------------------------------------------------

@Composable
fun TrendSignalsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val all = app.tools.trendOverride ?: app.tools.trendSignals
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.trendOverride == null) NepseSync.fetchTrend(app)
    }
    val rows = remember(all, filter) {
        when (filter) {
            1 -> all.filter { it.score > 0 }.sortedByDescending { it.score }
            2 -> all.filter { it.score < 0 }.sortedBy { it.score }
            else -> all.sortedByDescending { it.score }
        }
    }
    ToolScaffold("Trend Signals", back, "Aggregated bullish and bearish technical signals · ${app.tools.trendSignals.size} stocks") { modifier ->
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("All", "Bullish", "Bearish").forEachIndexed { index, label ->
                    FloorChip(label, filter == index) { filter = index }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rows.take(250), key = { it.symbol }) { row ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).clickable { open(Route.StockDetail(row.symbol)) }.padding(10.dp)
                    ) {
                        StockLogo(row.iconUrl, 36.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("(${row.symbol}) ${row.name}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            if (row.positive.isNotEmpty()) {
                                Text("+ " + row.positive.take(3).joinToString(", "), fontSize = 9.sp, color = Green, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (row.negative.isNotEmpty()) {
                                Text("− " + row.negative.take(3).joinToString(", "), fontSize = 9.sp, color = Red, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Fmt.trim(row.ltp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                            Chip(
                                if (row.score > 0) "+${row.score}" else row.score.toString(),
                                bg = if (row.score > 0) Green else if (row.score < 0) Red else GrayText,
                                fontSize = 9,
                                horizontal = 6.dp,
                                vertical = 2.dp,
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Breakouts / breakdowns
// ---------------------------------------------------------------------------

@Composable
fun BreakoutScreen(app: AppData, breakdown: Boolean, back: () -> Unit, open: (Route) -> Unit) {
    val overridePair = app.tools.breakoutOverride
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (overridePair == null) NepseSync.fetchBreakouts(app)
    }
    val rows = overridePair?.let { if (breakdown) it.second else it.first }
        ?: if (breakdown) app.tools.breakdowns else app.tools.breakouts
    val sorted = remember(rows) { rows.sortedByDescending { abs(it.volumeSurgePct) } }
    RankedListScreen(
        if (breakdown) "Breakdown Stocks" else "Breakout Stocks",
        "${sorted.size} signals · ${app.tools.breakoutDate.take(10)} · sorted by volume surge",
        sorted.map { it.ranked() },
        back,
        open,
        sortOptions = listOf("Default", "Change %", "Change % ↑", "Price", "Name"),
    )
}

// ---------------------------------------------------------------------------
// Consolidating stocks
// ---------------------------------------------------------------------------

@Composable
fun ConsolidatingScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = app.tools.consolidatingOverride ?: app.tools.consolidating
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.consolidatingOverride == null) NepseSync.fetchConsolidating(app)
    }
    val sorted = remember(rows) { rows.sortedByDescending { it.score } }
    RankedListScreen(
        "Consolidating Stocks",
        "${sorted.size} bases · ranked by consolidation score",
        sorted.map { it.ranked() },
        back,
        open,
        sortOptions = listOf("Score", "Change %", "Change % ↑", "Price", "Name"),
    )
}

// ---------------------------------------------------------------------------
// Support / resistance
// ---------------------------------------------------------------------------

@Composable
fun SupportResistanceScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val srOverride = app.tools.supportResistanceOverride
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (srOverride == null) NepseSync.fetchSupportResistance(app)
    }
    val rows = srOverride ?: app.tools.supportResistance
    val sorted = remember(rows) { rows.sortedByDescending { it.riskRewardRatio } }
    RankedListScreen(
        "Support Resistance",
        "${sorted.size} stocks · ${app.tools.supportDate.take(10)} · ranked by risk/reward",
        sorted.map { it.ranked() },
        back,
        open,
        sortOptions = listOf("R:R", "Change %", "Change % ↑", "Price", "Name"),
    )
}

// ---------------------------------------------------------------------------
// Volume shockers
// ---------------------------------------------------------------------------

@Composable
fun VolumeShockersScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = app.tools.shockerOverride ?: app.tools.volumeShockers
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.shockerOverride == null) NepseSync.fetchShockers(app)
    }
    val sorted = remember(rows) { rows.sortedByDescending { it.volDiffPercent } }
    RankedListScreen(
        "Volume Shockers",
        "${sorted.size} stocks trading far above their 20-day average volume",
        sorted.map { it.ranked() },
        back,
        open,
        sortOptions = listOf("Surge", "Change %", "Change % ↑", "Price", "Name"),
    )
}

// ---------------------------------------------------------------------------
// Unusual trades
// ---------------------------------------------------------------------------

@Composable
fun UnusualTradesScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val unusualSource = app.tools.unusualOverride ?: app.tools.unusualTrades
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.unusualOverride == null) NepseSync.fetchUnusual(app)
    }
    val rows = remember(unusualSource, query) {
        val q = query.trim().lowercase()
        unusualSource.filter {
            q.isEmpty() || it.symbol.lowercase().contains(q) || it.buyerBrokerName.lowercase().contains(q) || it.sellerBrokerName.lowercase().contains(q)
        }
    }
    ToolScaffold("Unusual Trades", back, "${app.tools.unusualTrades.size} large or unusual broker-to-broker contracts") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search symbol or broker")
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rows, key = { it.symbol + it.time + it.buyerBrokerId + it.sellerBrokerId + it.volume }) { row ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).clickable { open(Route.StockDetail(row.symbol)) }.padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(row.symbol, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = HeaderBg)
                            Spacer(Modifier.width(7.dp))
                            Text("Rs ${Fmt.trim(row.priceFrom)} – ${Fmt.trim(row.priceTo)}", fontSize = 11.sp, color = DarkText, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            Text(tradeDateTime(row.time), fontSize = 9.sp, color = GrayText)
                        }
                        Spacer(Modifier.height(5.dp))
                        Text("Buyer: ${row.buyerBrokerName.ifBlank { row.buyerBrokerId }}", fontSize = 10.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Seller: ${row.sellerBrokerName.ifBlank { row.sellerBrokerId }}", fontSize = 10.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(5.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Chip("${Fmt.compactShares(row.volume.toDouble())} shares", bg = Color(0xFFE8F2F3), fg = HeaderBg, fontSize = 9, horizontal = 6.dp, vertical = 2.dp)
                            Chip(Fmt.compactMoney(row.turnover), bg = Color(0xFFF3ECDD), fg = Color(0xFF6A5214), fontSize = 9, horizontal = 6.dp, vertical = 2.dp)
                        }
                    }
                }
                if (rows.isEmpty()) item { EmptyState("No matching unusual trades") }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Bulk transactions
// ---------------------------------------------------------------------------

@Composable
fun BulkTransactionsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val bulkSource = app.tools.bulkOverride ?: app.tools.bulkTrades
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.bulkOverride == null) NepseSync.fetchBulk(app)
    }
    val rows = remember(bulkSource, query) {
        val q = query.trim().lowercase()
        bulkSource.filter {
            q.isEmpty() || it.symbol.lowercase().contains(q) || it.buyerBrokerName.lowercase().contains(q) || it.sellerBrokerName.lowercase().contains(q)
        }
    }
    ToolScaffold("Bulk Transactions", back, "${app.tools.bulkTrades.size} bundled bulk contracts") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search symbol or broker")
                Spacer(Modifier.height(6.dp))
                ToolInfoNote("Bulk transactions are large negotiated trades reported separately from the regular order book. Values below are the latest bundled contracts.")
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                items(rows, key = { it.symbol + it.time + it.rate + it.quantity }) { row ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(CardWhite).clickable { open(Route.StockDetail(row.symbol)) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${row.symbol} · ${Fmt.trim(row.rate)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText)
                            Text("${row.buyerBrokerName.ifBlank { row.buyerBrokerId }} → ${row.sellerBrokerName.ifBlank { row.sellerBrokerId }}", fontSize = 9.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tradeDateTime(row.time), fontSize = 8.sp, color = GrayText)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Fmt.compactShares(row.quantity.toDouble()) + " shares", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                            Text(Fmt.compactMoney(row.amount), fontSize = 10.sp, color = HeaderBg, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (rows.isEmpty()) item { EmptyState("No matching bulk contracts") }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Divergence signals
// ---------------------------------------------------------------------------

@Composable
fun DivergenceScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var type by rememberSaveable { mutableStateOf("all") }
    val all = app.tools.divergenceOverride ?: app.tools.divergence
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.tools.divergenceOverride == null) NepseSync.fetchDivergence(app)
    }
    val rows = remember(all, type) {
        if (type == "all") all else all.filter { it.type == type }
    }
    ToolScaffold("Divergence Signals", back, "${all.size} price/RSI divergences detected from bundled candles") { modifier ->
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("All" to "all", "Bullish" to "bullish", "Bearish" to "bearish").forEach { (label, value) ->
                    FloorChip(label, type == value) { type = value }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rows, key = { it.symbol + it.signalDate }) { row ->
                    RankedRow(row.ranked()) { open(Route.StockDetail(row.symbol)) }
                }
                if (rows.isEmpty()) item { EmptyState("No divergences", "No regular price/RSI divergence was detected in the bundled history.") }
                item { ToolInfoNote("Divergence is derived from price pivots and 14-period RSI on bundled daily candles. It is a technical observation, not a trade recommendation.") }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Stock price history
// ---------------------------------------------------------------------------

@Composable
fun StockPriceScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val symbols = app.tools.candleSymbols
    var symbol by rememberSaveable { mutableStateOf(symbols.firstOrNull { it == "NABIL" } ?: symbols.firstOrNull() ?: "NABIL") }
    var range by rememberSaveable { mutableIntStateOf(2) }
    var showCount by rememberSaveable { mutableIntStateOf(120) }
    val candles = remember(symbol) { app.tools.candles(symbol) }
    val intraday = remember(symbol) { app.tools.intraday(symbol) }
    val shown = remember(candles, intraday, range) { rangeCandles(candles, intraday, range) }
    val tableRows = remember(candles, showCount) {
        val start = (candles.size - 1).coerceAtLeast(0)
        val end = (start - showCount).coerceAtLeast(-1)
        (start downTo (end + 1)).map { i ->
            val c = candles[i]
            val prev = candles.getOrNull(i - 1)?.close ?: c.open
            Triple(c, c.close - prev, if (prev != 0.0) (c.close - prev) / prev * 100.0 else 0.0)
        }
    }
    ToolScaffold("Stock Price", back, "Datewise OHLC history for candle-backed symbols") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                CandleSymbolSearch(app, symbol, { symbol = it }, placeholder = "Search stock price history")
                Spacer(Modifier.height(7.dp))
                ChartTypeAndRange(false, {}, range, { range = it })
            }
            if (candles.isNotEmpty()) {
                Column(Modifier.padding(horizontal = 11.dp)) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(10.dp)) {
                        PriceChart(
                            shown,
                            mode = ChartMode.Line,
                            lineColor = if ((shown.lastOrNull()?.close ?: 0.0) >= (shown.firstOrNull()?.open ?: 0.0)) Green else Red,
                            fillColor = Color(0x336DBC70),
                            showVolume = false,
                            modifier = Modifier.fillMaxWidth().height(170.dp),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 8.dp).clip(RoundedCornerShape(5.dp)).background(HeaderBg).padding(horizontal = 8.dp, vertical = 7.dp)
            ) {
                listOf("DATE" to 1.1f, "OPEN" to 0.8f, "HIGH" to 0.8f, "LOW" to 0.8f, "CLOSE" to 0.9f, "CHANGE" to 0.9f).forEach {
                    Text(it.first, Modifier.weight(it.second), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(tableRows, key = { it.first.time }) { row ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(CardWhite).clickable { open(Route.Chart(symbol)) }.padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(fullDateLabel(row.first.time), Modifier.weight(1.1f), fontSize = 8.sp, color = DarkText, maxLines = 1)
                        Text(Fmt.trim(row.first.open), Modifier.weight(0.8f), fontSize = 8.sp, color = GrayText)
                        Text(Fmt.trim(row.first.high), Modifier.weight(0.8f), fontSize = 8.sp, color = GrayText)
                        Text(Fmt.trim(row.first.low), Modifier.weight(0.8f), fontSize = 8.sp, color = GrayText)
                        Text(Fmt.trim(row.first.close), Modifier.weight(0.9f), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(Fmt.percent(row.third) + "%", Modifier.weight(0.9f), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = if (row.second >= 0) Green else Red)
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(9.dp)).background(HeaderBg).clickable { showCount += 240 }.padding(11.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text("Load earlier prices (${candles.size} candles)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Seasonality
// ---------------------------------------------------------------------------

data class MonthReturn(val month: Int, val average: Double, val winRate: Double, val years: Int)

fun monthReturns(candles: List<Candle>): List<MonthReturn> {
    val byMonth = LinkedHashMap<YearMonth, List<Candle>>()
    for (candle in candles) {
        val ym = Instant.ofEpochSecond(candle.time).atZone(NepseTz).let { YearMonth.of(it.year, it.month) }
        byMonth.getOrPut(ym) { mutableListOf() }.let { (it as MutableList<Candle>).add(candle) }
    }
    val monthly = byMonth.map { (ym, rows) ->
        val first = rows.first().open.takeIf { it > 0 } ?: rows.first().close
        val last = rows.last().close
        val ret = if (first != 0.0) (last - first) / first * 100.0 else 0.0
        ym.monthValue to ret
    }
    return (1..12).map { month ->
        val values = monthly.filter { it.first == month }.map { it.second }
        MonthReturn(
            month,
            values.average().takeIf { !it.isNaN() } ?: 0.0,
            if (values.isEmpty()) 0.0 else values.count { it > 0 }.toDouble() / values.size * 100.0,
            values.size,
        )
    }
}

@Composable
fun SeasonalityScreen(app: AppData, back: () -> Unit) {
    val symbols = app.tools.candleSymbols
    var symbol by rememberSaveable { mutableStateOf(symbols.firstOrNull { it == "NABIL" } ?: symbols.firstOrNull() ?: "NABIL") }
    val candles = remember(symbol) { app.tools.candles(symbol) }
    val months = remember(candles) { monthReturns(candles) }
    val usable = months.filter { it.years > 0 }
    val best = usable.maxByOrNull { it.average }
    val worst = usable.minByOrNull { it.average }
    ToolScaffold("Seasonality", back, "Average calendar-month returns from bundled daily candles") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { CandleSymbolSearch(app, symbol, { symbol = it }, placeholder = "Search stock for seasonality") }
            item {
                ToolInfoNote(
                    "Seasonality groups every bundled trading month for $symbol by calendar month. 'Average' is the mean monthly return; " +
                        "'Win rate' is the share of months that closed higher. It is derived from historical candles, not a forecast.",
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Best month", best?.let { "${monthName(it.month)} ${Fmt.percent(it.average)}%" } ?: "—", Modifier.weight(1f))
                    SummaryTile("Worst month", worst?.let { "${monthName(it.month)} ${Fmt.percent(it.average)}%" } ?: "—", Modifier.weight(1f))
                }
            }
            item { ToolSectionTitle("Monthly profile", "${candles.size} candles · ${usable.sumOf { it.years }} monthly observations") }
            items(months, key = { it.month }) { row ->
                val positive = row.average >= 0
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(CardWhite).padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(monthName(row.month), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.width(40.dp))
                    Box(
                        Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFF0F2F3))
                    ) {
                        val fraction = (abs(row.average) / 12.0).coerceIn(0.0, 1.0).toFloat()
                        Box(
                            Modifier
                                .fillMaxWidth(fraction)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (positive) Green else Red)
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            (if (row.average > 0) "+" else "") + Fmt.trim(row.average) + "%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (positive) Green else Red,
                        )
                        Text("${Fmt.trim(row.winRate, 0)}% win · ${row.years}y", fontSize = 8.sp, color = GrayText)
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

fun monthName(month: Int): String = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[month - 1]

// ---------------------------------------------------------------------------
// Backtesting (moving-average crossover)
// ---------------------------------------------------------------------------

private data class BacktestTrade(
    val entryDate: Long,
    val exitDate: Long,
    val entry: Double,
    val exit: Double,
    val returnPct: Double,
)

private data class BacktestResult(
    val equity: List<Candle>,
    val finalValue: Double,
    val returnPct: Double,
    val maxDrawdown: Double,
    val trades: List<BacktestTrade>,
    val winRate: Double,
)

private fun runBacktest(
    candles: List<Candle>,
    fast: Int,
    slow: Int,
    initial: Double = 100_000.0,
    strategy: String = "sma_cross",
    feeBps: Double = 36.0,
): BacktestResult {
    if (candles.size <= slow + 2) {
        return BacktestResult(emptyList(), initial, 0.0, 0.0, emptyList(), 0.0)
    }
    fun smaAt(index: Int, period: Int): Double? {
        if (index + 1 < period) return null
        return candles.subList(index + 1 - period, index + 1).sumOf { it.close } / period
    }
    val closes = candles.map { it.close }
    val rsi = Engines.rsiSeries(closes, 14)
    val feeRate = feeBps / 10000.0
    var cash = initial
    var shares = 0.0
    var entry = 0.0
    var entryTime = 0L
    var entryCost = 0.0
    var peak = initial
    var maxDrawdown = 0.0
    val trades = mutableListOf<BacktestTrade>()
    val equity = mutableListOf<Candle>()
    for (i in candles.indices) {
        val close = candles[i].close
        val buySignal: Boolean
        val sellSignal: Boolean
        when (strategy) {
            "rsi_revert" -> {
                buySignal = rsi[i] < 30
                sellSignal = rsi[i] > 70
            }
            "breakout" -> {
                if (i < 20) {
                    buySignal = false; sellSignal = false
                } else {
                    val window = candles.subList(i - 20, i)
                    buySignal = close > window.maxOf { it.high }
                    sellSignal = close < window.minOf { it.low }
                }
            }
            else -> {
                val fastMa = smaAt(i, fast)
                val slowMa = smaAt(i, slow)
                val prevFast = if (i > 0) smaAt(i - 1, fast) else null
                val prevSlow = if (i > 0) smaAt(i - 1, slow) else null
                buySignal = fastMa != null && slowMa != null && prevFast != null && prevSlow != null &&
                    prevFast <= prevSlow && fastMa > slowMa
                sellSignal = fastMa != null && slowMa != null && prevFast != null && prevSlow != null &&
                    prevFast >= prevSlow && fastMa < slowMa
            }
        }
        if (shares == 0.0 && buySignal) {
            val qty = kotlin.math.floor(cash / (close * (1 + feeRate)))
            if (qty > 0) {
                val cost = qty * close * (1 + feeRate)
                cash -= cost
                shares = qty
                entry = close
                entryTime = candles[i].time
                entryCost = cost
            }
        } else if (shares > 0.0 && sellSignal) {
            val proceeds = shares * close * (1 - feeRate)
            cash += proceeds
            trades.add(
                BacktestTrade(
                    entryTime, candles[i].time, entry, close,
                    if (entry != 0.0) (close - entry) / entry * 100.0 else 0.0,
                ),
            )
            shares = 0.0
            entryCost = 0.0
        }
        val value = cash + shares * close
        peak = maxOf(peak, value)
        if (peak > 0) maxDrawdown = maxOf(maxDrawdown, (peak - value) / peak * 100.0)
        equity.add(Candle(candles[i].time, value, value, value, value, 0))
    }
    if (shares > 0.0) {
        val close = candles.last().close
        trades.add(
            BacktestTrade(
                entryTime, candles.last().time, entry, close,
                if (entry != 0.0) (close - entry) / entry * 100.0 else 0.0,
            ),
        )
        cash += shares * close * (1 - feeRate)
        shares = 0.0
    }
    val finalValue = cash
    return BacktestResult(
        equity,
        finalValue,
        if (initial != 0.0) (finalValue - initial) / initial * 100.0 else 0.0,
        maxDrawdown,
        trades,
        if (trades.isEmpty()) 0.0 else trades.count { it.returnPct > 0 }.toDouble() / trades.size * 100.0,
    )
}

@Composable
fun BacktestScreen(app: AppData, back: () -> Unit) {
    val symbols = app.tools.candleSymbols
    var symbol by rememberSaveable { mutableStateOf(symbols.firstOrNull { it == "NABIL" } ?: symbols.firstOrNull() ?: "NABIL") }
    var fast by rememberSaveable { mutableIntStateOf(0) }
    var slow by rememberSaveable { mutableIntStateOf(1) }
    var strategy by rememberSaveable { mutableStateOf("sma_cross") }
    val fastOptions = listOf(5, 10, 20, 50)
    val slowOptions = listOf(20, 50, 100, 200)
    val candles = remember(symbol, app.tools.candleOverrides[symbol]) { app.tools.candles(symbol) }
    val result = remember(candles, fast, slow, strategy) {
        runBacktest(candles, fastOptions[fast], slowOptions[slow], strategy = strategy)
    }
    ToolScaffold("Backtesting", back, "Moving-average crossover on stored daily candles") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { CandleSymbolSearch(app, symbol, { symbol = it }, placeholder = "Search stock to backtest") }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(11.dp)) {
                    Text("Strategy", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(7.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("sma_cross" to "SMA Cross", "rsi_revert" to "RSI Revert", "breakout" to "Breakout 20").forEach { (key, label) ->
                            val active = strategy == key
                            Box(
                                Modifier.clip(RoundedCornerShape(16.dp))
                                    .background(if (active) HeaderBg else Color(0xFFEAF0F1))
                                    .clickable { strategy = key }
                                    .padding(horizontal = 11.dp, vertical = 6.dp),
                            ) {
                                Text(label, color = if (active) Color.White else HeaderBg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text("Fast SMA", fontSize = 10.sp, color = GrayText)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        fastOptions.forEachIndexed { index, value ->
                            FloorChip("$value", fast == index) { fast = index }
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text("Slow SMA", fontSize = 10.sp, color = GrayText)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        slowOptions.forEachIndexed { index, value ->
                            FloorChip("$value", slow == index) { slow = index }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Buy when SMA(${fastOptions[fast]}) crosses above SMA(${slowOptions[slow]}); sell on the opposite cross. Long-only, fully invested, no fees or slippage.",
                        fontSize = 10.sp,
                        color = GrayText,
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Final value", Fmt.compactMoney(result.finalValue), Modifier.weight(1f))
                    SummaryTile("Return", Fmt.percent(result.returnPct) + "%", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Max drawdown", "-" + Fmt.trim(result.maxDrawdown) + "%", Modifier.weight(1f))
                    SummaryTile("Trades", result.trades.size.toString(), Modifier.weight(1f))
                    SummaryTile("Win rate", Fmt.trim(result.winRate, 0) + "%", Modifier.weight(1f))
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(10.dp)) {
                    Text("Equity curve (Rs 100,000 start)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(6.dp))
                    PriceChart(
                        result.equity,
                        mode = ChartMode.Line,
                        lineColor = if (result.returnPct >= 0) Green else Red,
                        fillColor = Color(0x336DBC70),
                        showVolume = false,
                        yLabelDecimals = 0,
                        modifier = Modifier.fillMaxWidth().height(190.dp),
                    )
                }
            }
            item { ToolSectionTitle("Trade log", "${result.trades.size} closed trades") }
            items(result.trades.takeLast(25).reversed(), key = { it.entryDate.toString() + it.exitDate }) { trade ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(CardWhite).padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${fullDateLabel(trade.entryDate)} → ${fullDateLabel(trade.exitDate)}", fontSize = 10.sp, color = DarkText, fontWeight = FontWeight.SemiBold)
                        Text("${Fmt.trim(trade.entry)} → ${Fmt.trim(trade.exit)}", fontSize = 9.sp, color = GrayText)
                    }
                    Text(Fmt.percent(trade.returnPct) + "%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (trade.returnPct >= 0) Green else Red)
                }
            }
            if (result.trades.isEmpty()) item { EmptyState("No completed trades", "The selected averages did not produce a completed crossover trade in this history.") }
            item { ToolInfoNote("Backtest results use bundled end-of-day candles and ignore brokerage, taxes, slippage and liquidity. They are illustrative, not investment advice.") }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Investment time machine
// ---------------------------------------------------------------------------

@Composable
fun InvestmentTimeMachineScreen(app: AppData, back: () -> Unit) {
    val symbols = app.tools.candleSymbols
    var symbol by rememberSaveable { mutableStateOf(symbols.firstOrNull { it == "NABIL" } ?: symbols.firstOrNull() ?: "NABIL") }
    var amountText by rememberSaveable { mutableStateOf("100000") }
    var years by rememberSaveable { mutableIntStateOf(2) }
    val candles = remember(symbol) { app.tools.candles(symbol) }
    val amount = amountText.toDoubleOrNull()?.takeIf { it > 0 } ?: 100000.0
    val yearOptions = listOf(1, 2, 3, 5, 0)
    val yearLabels = listOf("1Y", "2Y", "3Y", "5Y", "All")
    val lookback = yearOptions[years]
    val startIndex = if (lookback == 0) 0 else {
        val target = candles.lastOrNull()?.let {
            Instant.ofEpochSecond(it.time).atZone(NepseTz).minusYears(lookback.toLong()).toEpochSecond()
        } ?: 0L
        candles.indexOfFirst { it.time >= target }.let { if (it < 0) 0 else it }
    }
    val entry = candles.getOrNull(startIndex)
    val end = candles.lastOrNull()
    val shares = if (entry != null && entry.close > 0) amount / entry.close else 0.0
    val currentValue = if (end != null) shares * end.close else 0.0
    val profit = currentValue - amount
    val profitPct = if (amount > 0) profit / amount * 100.0 else 0.0
    val range = remember(candles, startIndex) { if (startIndex in candles.indices) candles.subList(startIndex, candles.size) else emptyList() }
    ToolScaffold("Investment Time Machine", back, "What a past investment would be worth today") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { CandleSymbolSearch(app, symbol, { symbol = it }, placeholder = "Search stock to time travel") }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(11.dp)) {
                    Text("Investment amount (Rs)", fontSize = 10.sp, color = GrayText)
                    Spacer(Modifier.height(5.dp))
                    BasicAmountField(amountText, { amountText = it.filter { c -> c.isDigit() }.take(9) })
                    Spacer(Modifier.height(8.dp))
                    Text("Lookback", fontSize = 10.sp, color = GrayText)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        yearLabels.forEachIndexed { index, label ->
                            FloorChip(label, years == index) { years = index }
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(HeaderBg).padding(15.dp)) {
                    Text("Rs ${Fmt.num(amount, 0)} invested in $symbol", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Rs ${Fmt.num(currentValue, 0)}", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "${if (profit >= 0) "+" else ""}Rs ${Fmt.num(profit, 0)} (${Fmt.percent(profitPct)}%)",
                        color = if (profit >= 0) Color(0xFF9BE29F) else Color(0xFFFFB4B3),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (entry != null && end != null) "Entry ${Fmt.trim(entry.close)} on ${fullDateLabel(entry.time)} · now ${Fmt.trim(end.close)} on ${fullDateLabel(end.time)} · ${Fmt.trim(shares, 2)} shares"
                        else "No bundled candles for this window.",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 10.sp,
                    )
                }
            }
            if (range.isNotEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(10.dp)) {
                        Text("Price path", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Spacer(Modifier.height(6.dp))
                        PriceChart(
                            range,
                            mode = ChartMode.Line,
                            lineColor = if (profit >= 0) Green else Red,
                            fillColor = Color(0x336DBC70),
                            showVolume = false,
                            modifier = Modifier.fillMaxWidth().height(200.dp),
                        )
                    }
                }
            }
            item { ToolInfoNote("Uses the first bundled close at or after the selected lookback and the latest bundled close. It ignores dividends, bonus shares, splits and transaction costs.") }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun BasicAmountField(value: String, onValueChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xFFF2F4F5))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Rs", fontSize = 13.sp, color = GrayText, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(7.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            modifier = Modifier.weight(1f),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = DarkText),
            decorationBox = { inner ->
                if (value.isEmpty()) Text("100000", fontSize = 13.sp, color = GrayText)
                inner()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Stockwise analysis
// ---------------------------------------------------------------------------

@Composable
fun StockAnalysisScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<String?>(null) }
    val all = app.tools.screenerOverride ?: app.tools.screener
    val current = selected
    if (current != null) {
        ScreenerDetailScreen(app, current, onBack = { selected = null }, open = open)
        return
    }
    val rows = remember(all, query) {
        val q = query.trim().lowercase()
        all.filter { q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q) || it.sector.lowercase().contains(q) }
    }
    ToolScaffold("Stockwise Analysis", back, "${all.size} screened stocks with technical and price fields") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search stock for analysis")
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rows, key = { it.symbol }) { row ->
                    val up = row.changePercent >= 0
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).clickable { selected = row.symbol }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StockLogo(row.iconUrl, 36.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("(${row.symbol}) ${row.name}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("RSI ${Fmt.trim(row.rsi, 1)} · ADX ${Fmt.trim(row.adx, 1)} · ${row.trend3M}", fontSize = 9.sp, color = GrayText)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Fmt.trim(row.ltp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText)
                            Text(Fmt.percent(row.changePercent) + "%", fontSize = 9.sp, color = if (up) Green else Red, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun ScreenerDetailScreen(app: AppData, symbol: String, onBack: () -> Unit, open: (Route) -> Unit) {
    val row = app.tools.screener.firstOrNull { it.symbol == symbol }
    if (row == null) {
        ToolScaffold("Stockwise Analysis", onBack) { EmptyState("No analysis", "This stock is not in the bundled screener.") }
        return
    }
    val stock = app.stock(symbol)
    val technical = app.tools.technical(symbol)
    val candles = app.tools.candles(symbol)
    ToolScaffold("$symbol Analysis", onBack, row.name) { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(HeaderBg).padding(14.dp)) {
                    Text(row.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rs ${Fmt.trim(row.ltp)}", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(9.dp))
                        Chip(Fmt.percent(row.changePercent) + "%", bg = if (row.changePercent >= 0) Green else Red, fontSize = 10)
                    }
                    Spacer(Modifier.height(7.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Chip(row.trend3M.ifBlank { "neutral" }, bg = Color.White.copy(alpha = 0.15f), fontSize = 9)
                        Chip("MA ${row.maStack.ifBlank { "n/a" }}", bg = Color.White.copy(alpha = 0.15f), fontSize = 9)
                        Chip(row.sector.ifBlank { "Listed" }, bg = Color.White.copy(alpha = 0.15f), fontSize = 9)
                    }
                }
            }
            if (candles.isNotEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(10.dp)) {
                        PriceChart(candles.takeLast(220), mode = ChartMode.Candle, showVolume = true, modifier = Modifier.fillMaxWidth().height(200.dp))
                    }
                }
            }
            item { ToolSectionTitle("Momentum and trend") }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(12.dp)) {
                    ScreenerMetric("RSI (14)", Fmt.trim(row.rsi, 1))
                    ScreenerMetric("ADX", Fmt.trim(row.adx, 1))
                    ScreenerMetric("ATR %", Fmt.trim(row.atrPct) + "%")
                    ScreenerMetric("Supertrend", row.supertrend)
                    ScreenerMetric("MACD cross", row.macdCross)
                    ScreenerMetric("Stochastic cross", row.stochCross)
                    ScreenerMetric("Volume spike", row.volumeSpike)
                    ScreenerMetric("A/D trend", row.adTrend)
                    ScreenerMetric("Volume crossover", row.volumeCrossover)
                    ScreenerMetric("Breakout", row.breakout)
                }
            }
            item { ToolSectionTitle("Relative performance") }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(12.dp)) {
                    ScreenerMetric("1 week", Fmt.percent(row.ret1w) + "%")
                    ScreenerMetric("1 month", Fmt.percent(row.ret1m) + "%")
                    ScreenerMetric("3 months", Fmt.percent(row.ret3m) + "%")
                    ScreenerMetric("1 year", Fmt.percent(row.ret1y) + "%")
                    ScreenerMetric("Relative strength", Fmt.trim(row.relativeStrength))
                    ScreenerMetric("Beta (1Y)", Fmt.trim(row.beta))
                    ScreenerMetric("Sharpe", Fmt.trim(row.sharpe))
                    ScreenerMetric("52W high distance", Fmt.percent(row.distHigh) + "%")
                    ScreenerMetric("52W low distance", Fmt.percent(row.distLow) + "%")
                    ScreenerMetric("Streak", row.streak.toString() + " sessions")
                }
            }
            item {
                if (technical != null) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(12.dp)) {
                        Text("Technical summary", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Chip("Buy ${(technical.averageSummary["buy"] ?: 0) + (technical.oscillatorSummary["buy"] ?: 0)}", bg = Green, fontSize = 9)
                            Chip("Sell ${(technical.averageSummary["sell"] ?: 0) + (technical.oscillatorSummary["sell"] ?: 0)}", bg = Red, fontSize = 9)
                            Chip("Neutral ${(technical.averageSummary["neutral"] ?: 0) + (technical.oscillatorSummary["neutral"] ?: 0)}", bg = GrayText, fontSize = 9)
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Color(0xFF2E7D7B)).clickable { open(Route.Chart(symbol)) }.padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Open full interactive chart", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                }
            }
            item { ToolInfoNote("Fields come from the bundled technical screener; the technical summary is the upstream provider's rating snapshot. Derived values are not generated randomly.") }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ScreenerMetric(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.sp, color = GrayText, modifier = Modifier.weight(1f))
        Text(value.ifBlank { "—" }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------
// Price vs volume
// ---------------------------------------------------------------------------

@Composable
fun PriceVolumeScreen(app: AppData, back: () -> Unit) {
    val symbols = app.tools.candleSymbols
    var symbol by rememberSaveable { mutableStateOf(symbols.firstOrNull { it == "NABIL" } ?: symbols.firstOrNull() ?: "NABIL") }
    var range by rememberSaveable { mutableIntStateOf(3) }
    var candleMode by rememberSaveable { mutableStateOf(false) }
    val candles = remember(symbol) { app.tools.candles(symbol) }
    val shown = remember(candles, range) { rangeCandles(candles, app.tools.intraday(symbol), range) }
    val volumes = shown.map { it.volume }.filter { it > 0 }
    val avgVol = if (volumes.isEmpty()) 0.0 else volumes.average()
    val last = shown.lastOrNull()
    val priceChange = candleChange(shown).second
    val volumeChange = if (shown.size >= 2 && shown[shown.size - 2].volume > 0) {
        (shown.last().volume - shown[shown.size - 2].volume).toDouble() / shown[shown.size - 2].volume * 100.0
    } else 0.0
    ToolScaffold("Price vs Volume", back, "See whether price moves are backed by traded volume") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { CandleSymbolSearch(app, symbol, { symbol = it }, placeholder = "Search stock for price vs volume") }
            item { ChartTypeAndRange(candleMode, { candleMode = it }, range, { range = it }) }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(10.dp)) {
                    PriceChart(
                        shown,
                        mode = if (candleMode) ChartMode.Candle else ChartMode.Line,
                        lineColor = if (priceChange >= 0) Green else Red,
                        fillColor = Color(0x336DBC70),
                        showVolume = true,
                        modifier = Modifier.fillMaxWidth().height(260.dp),
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Price change", Fmt.percent(priceChange) + "%", Modifier.weight(1f))
                    SummaryTile("Volume change", Fmt.percent(volumeChange) + "%", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Last volume", Fmt.compactShares((last?.volume ?: 0).toDouble()), Modifier.weight(1f))
                    SummaryTile("Avg volume", Fmt.compactShares(avgVol), Modifier.weight(1f))
                    SummaryTile("Bars", shown.size.toString(), Modifier.weight(1f))
                }
            }
            item {
                ToolInfoNote(
                    "Volume is shown under the price axis. A price move on rising volume is marked as confirmed by the market; " +
                        "falling price on rising volume is treated as distribution. Values come from the bundled candles.",
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Zero-sum broker floorsheet
// ---------------------------------------------------------------------------

@Composable
fun ZeroSumFloorsheetScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val allTrades = remember(app.tools) { app.tools.allFloorsheets().flatMap { it.second.trades } }
    val flows = remember(allTrades) { brokerFlows(allTrades) }
    val totalAmount = remember(allTrades) { allTrades.sumOf { it.amount } }
    ToolScaffold("Zero Sum Floorsheet", back, "Every bundled contract has one buyer and one seller") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(HeaderBg).padding(14.dp)) {
                    Text("Market-wide broker flow", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                    Spacer(Modifier.height(3.dp))
                    Text(Fmt.compactMoney(totalAmount), color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("${allTrades.size} contracts · ${flows.size} brokers · buy total = sell total", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                }
            }
            item { ToolInfoNote("Because every floorsheet contract has one buyer and one seller, the sum of all broker net positions is exactly zero. The table ranks each broker by executed buy and sell value, which reveals real accumulation and distribution even though the market nets to zero.") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DepthFlowCard("TOP NET BUYERS", flows.sortedByDescending { it.netAmount }.take(10), buy = true, modifier = Modifier.weight(1f))
                    DepthFlowCard("TOP NET SELLERS", flows.sortedBy { it.netAmount }.take(10), buy = false, modifier = Modifier.weight(1f))
                }
            }
            item { ToolSectionTitle("Broker ledger", "Executed buy and sell value across bundled symbols") }
            items(flows, key = { it.id + it.name }) { flow ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(CardWhite).clickable { open(Route.Tool("Broker Stock Trading Chart|${flow.id}")) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(flow.name, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${flow.contracts} contracts · net ${if (flow.netAmount >= 0) "+" else "−"}${Fmt.compactMoney(abs(flow.netAmount))}", fontSize = 9.sp, color = GrayText)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Buy ${Fmt.compactMoney(flow.buyAmount)}", fontSize = 9.sp, color = Green, fontWeight = FontWeight.SemiBold)
                        Text("Sell ${Fmt.compactMoney(flow.sellAmount)}", fontSize = 9.sp, color = Red, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Broker stock trading chart
// ---------------------------------------------------------------------------

private data class BrokerSymbolFlow(
    val symbol: String,
    val buyQty: Long,
    val sellQty: Long,
    val buyAmount: Double,
    val sellAmount: Double,
    val contracts: Int,
)

private fun brokerSymbolFlows(trades: List<FloorsheetTrade>, brokerId: String): List<BrokerSymbolFlow> {
    val map = LinkedHashMap<String, BrokerSymbolFlow>()
    for (trade in trades) {
        val symbol = trade.buyerBrokerId.takeIf { it == brokerId }?.let { null } ?: null
        // The floorsheet trade does not carry a symbol here; callers pass per-symbol trades instead.
        if (symbol == null) Unit
    }
    return map.values.toList()
}

@Composable
fun BrokerTradingScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit, initialBroker: String?) {
    val sheets = remember(app.tools) { app.tools.allFloorsheets() }
    val allTrades = remember(sheets) { sheets.flatMap { it.second.trades } }
    val flows = remember(allTrades) { brokerFlows(allTrades) }
    var broker by rememberSaveable { mutableStateOf(initialBroker ?: flows.firstOrNull()?.id ?: "") }
    val brokerName = flows.firstOrNull { it.id == broker }?.name ?: "Broker $broker"
    val perSymbol = remember(sheets, broker) {
        sheets.mapNotNull { (symbol, sheet) ->
            val trades = sheet.trades.filter { it.buyerBrokerId == broker || it.sellerBrokerId == broker }
            if (trades.isEmpty()) null
            else BrokerSymbolFlow(
                symbol,
                trades.filter { it.buyerBrokerId == broker }.sumOf { it.quantity },
                trades.filter { it.sellerBrokerId == broker }.sumOf { it.quantity },
                trades.filter { it.buyerBrokerId == broker }.sumOf { it.amount },
                trades.filter { it.sellerBrokerId == broker }.sumOf { it.amount },
                trades.size,
            )
        }.sortedByDescending { it.buyAmount + it.sellAmount }
    }
    ToolScaffold("Broker Stock Trading", back, "Which stocks a broker bought and sold in the bundled floorsheet") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    flows.take(24).forEach { flow -> FloorChip(flow.id, broker == flow.id) { broker = flow.id } }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(HeaderBg).padding(14.dp)) {
                    Text(brokerName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("${perSymbol.size} stocks · ${perSymbol.sumOf { it.contracts }} contracts", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                    Spacer(Modifier.height(7.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        BrokerStatText("Bought", Fmt.compactMoney(perSymbol.sumOf { it.buyAmount }))
                        BrokerStatText("Sold", Fmt.compactMoney(perSymbol.sumOf { it.sellAmount }))
                        BrokerStatText("Net", Fmt.compactMoney(perSymbol.sumOf { it.buyAmount - it.sellAmount }))
                    }
                }
            }
            item { ToolInfoNote("The bars below use executed contracts from the latest bundled floorsheet for ${app.tools.floorsheetSymbols.size} symbols. A full market-wide broker chart would require the complete floorsheet feed.") }
            items(perSymbol, key = { it.symbol }) { row ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).clickable { open(Route.StockDetail(row.symbol)) }.padding(11.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(row.symbol, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Spacer(Modifier.width(6.dp))
                        Text(app.stock(row.symbol)?.name ?: "", fontSize = 10.sp, color = GrayText, maxLines = 1, modifier = Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
                        Text("${row.contracts} contracts", fontSize = 9.sp, color = GrayText)
                    }
                    Spacer(Modifier.height(6.dp))
                    val total = max(1.0, row.buyAmount + row.sellAmount)
                    Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFF0F2F3))) {
                        if (row.buyAmount > 0) {
                            Box(Modifier.weight((row.buyAmount / total).toFloat()).fillMaxSize().background(Green))
                        }
                        if (row.sellAmount > 0) {
                            Box(Modifier.weight((row.sellAmount / total).toFloat()).fillMaxSize().background(Red))
                        }
                        if (row.buyAmount <= 0 && row.sellAmount <= 0) {
                            Box(Modifier.weight(1f).fillMaxSize().background(Color(0xFFDDE3E4)))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row {
                        Text(
                            if (row.buyAmount > 0) "Bought ${Fmt.compactMoney(row.buyAmount)} · ${Fmt.compactShares(row.buyQty.toDouble())}" else "Bought —",
                            fontSize = 9.sp,
                            color = Green,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (row.sellAmount > 0) "Sold ${Fmt.compactMoney(row.sellAmount)} · ${Fmt.compactShares(row.sellQty.toDouble())}" else "Sold —",
                            fontSize = 9.sp,
                            color = Red,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Accumulation / distribution scan
// ---------------------------------------------------------------------------

@Composable
fun AccumulationScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val all = app.tools.screener
    val rows = remember(all, filter) {
        when (filter) {
            1 -> all.filter { it.adTrend.contains("rising", true) || it.volumeCrossover.contains("bull", true) }
            2 -> all.filter { it.adTrend.contains("falling", true) || it.volumeCrossover.contains("bear", true) }
            3 -> all.filter { it.volumeSpike.contains("spike", true) }
            else -> all
        }.sortedByDescending { it.adx + abs(it.ret1m) }
    }
    ToolScaffold("Accumulation Distribution", back, "A/D trend and volume crossover from the bundled screener") { modifier ->
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("All", "Accumulating", "Distributing", "Volume spike").forEachIndexed { index, label ->
                    FloorChip(label, filter == index) { filter = index }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    ToolInfoNote("Accumulation/Distribution uses the screener's AD trend, volume crossover and volume-spike fields. Rows rank by ADX plus absolute one-month return; no synthetic accumulation values are invented.")
                }
                items(rows, key = { it.symbol }) { row ->
                    RankedRow(
                        RankedStock(
                            row.symbol, row.name, row.iconUrl, row.ltp, row.change, row.changePercent, row.sector,
                            badge = row.adTrend.ifBlank { null },
                            extras = listOf(
                                "Vol cross" to row.volumeCrossover,
                                "Spike" to row.volumeSpike,
                                "RSI" to Fmt.trim(row.rsi, 1),
                                "ADX" to Fmt.trim(row.adx, 1),
                            ),
                        )
                    ) { open(Route.StockDetail(row.symbol)) }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Broker rankings / analysis / favourites
// ---------------------------------------------------------------------------

private fun brokerInfo(app: AppData, flow: BrokerFlow): BrokerInfo? =
    app.tools.brokers.firstOrNull { it.code == flow.id || it.id.toString() == flow.id }

@Composable
fun BrokerRankingsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val sheets = remember(app.tools) { app.tools.allFloorsheets() }
    val flows = remember(sheets) { brokerFlows(sheets.flatMap { it.second.trades }) }
    val total = remember(flows) { flows.sumOf { it.buyAmount + it.sellAmount } }
    val rows = remember(flows, sort, query) {
        val q = query.trim().lowercase()
        val filtered = flows.filter {
            q.isEmpty() || it.id.lowercase().contains(q) || it.name.lowercase().contains(q)
        }
        when (sort) {
            1 -> filtered.sortedByDescending { it.netAmount }
            2 -> filtered.sortedBy { it.netAmount }
            3 -> filtered.sortedByDescending { brokerInfo(app, it)?.turnover30 ?: 0.0 }
            else -> filtered.sortedByDescending { it.buyAmount + it.sellAmount }
        }
    }
    ToolScaffold("Broker Rankings", back, "Executed broker flow from bundled floorsheets plus 30-day turnover") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search broker name or code")
                Spacer(Modifier.height(7.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Executed", "Net buy", "Net sell", "30d turnover").forEachIndexed { index, label ->
                        FloorChip(label, sort == index) { sort = index }
                    }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    "${rows.size} brokers · ${Fmt.compactMoney(total)} executed across ${app.tools.floorsheetSymbols.size} symbols",
                    fontSize = 10.sp,
                    color = GrayText,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 11.dp).clip(RoundedCornerShape(5.dp)).background(HeaderBg).padding(horizontal = 7.dp, vertical = 7.dp)
            ) {
                listOf("BROKER" to 1.7f, "EXECUTED" to 0.95f, "NET" to 0.95f, "30D" to 0.9f).forEach {
                    Text(it.first, Modifier.weight(it.second), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(rows, key = { _, row -> row.id + row.name }) { index, flow ->
                    val info = brokerInfo(app, flow)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(CardWhite)
                            .clickable { open(Route.Tool("Broker Stock Trading Chart|${flow.id}")) }
                            .padding(horizontal = 7.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1.7f)) {
                            Text("${index + 1}. ${flow.name}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                buildString {
                                    append("Broker ${flow.id}")
                                    if (info != null) append(" · ${info.branches} branches · ★ ${Fmt.trim(info.rating, 1)}")
                                },
                                fontSize = 8.sp,
                                color = GrayText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(Fmt.compactMoney(flow.buyAmount + flow.sellAmount), Modifier.weight(0.95f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                        Text(
                            (if (flow.netAmount >= 0) "+" else "−") + Fmt.compactMoney(abs(flow.netAmount)),
                            Modifier.weight(0.95f),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (flow.netAmount >= 0) Green else Red,
                        )
                        Text(
                            info?.let { Fmt.compactMoney(it.turnover30) } ?: "—",
                            Modifier.weight(0.9f),
                            fontSize = 8.sp,
                            color = GrayText,
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun BrokerSelector(
    app: AppData,
    flows: List<BrokerFlow>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(query, flows) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else flows.filter { it.id.lowercase().contains(q) || it.name.lowercase().contains(q) }.take(8)
    }
    Column(Modifier.fillMaxWidth()) {
        ToolSearchField(query, { query = it }, "Search broker to analyse")
        if (matches.isNotEmpty()) {
            Spacer(Modifier.height(5.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)) {
                matches.forEach { flow ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onSelect(flow.id); query = "" }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(flow.id, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = HeaderBg, modifier = Modifier.width(34.dp))
                        Text(flow.name, fontSize = 11.sp, color = DarkText, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Fmt.compactMoney(flow.buyAmount + flow.sellAmount), fontSize = 9.sp, color = GrayText)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            flows.take(24).forEach { flow ->
                FloorChip(flow.id, selected == flow.id) { onSelect(flow.id) }
            }
        }
    }
}

@Composable
fun BrokerAnalysisScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val sheets = remember(app.tools) { app.tools.allFloorsheets() }
    val flows = remember(sheets) {
        brokerFlows(sheets.flatMap { it.second.trades }).sortedByDescending { it.buyAmount + it.sellAmount }
    }
    var broker by rememberSaveable { mutableStateOf("") }
    val selectedId = broker.takeIf { id -> flows.any { it.id == id } } ?: flows.firstOrNull()?.id ?: ""
    val flow = flows.firstOrNull { it.id == selectedId }
    val perSymbol = remember(sheets, selectedId) {
        if (selectedId.isBlank()) emptyList()
        else sheets.mapNotNull { (symbol, sheet) ->
            val trades = sheet.trades.filter { it.buyerBrokerId == selectedId || it.sellerBrokerId == selectedId }
            if (trades.isEmpty()) null
            else BrokerSymbolFlow(
                symbol,
                trades.filter { it.buyerBrokerId == selectedId }.sumOf { it.quantity },
                trades.filter { it.sellerBrokerId == selectedId }.sumOf { it.quantity },
                trades.filter { it.buyerBrokerId == selectedId }.sumOf { it.amount },
                trades.filter { it.sellerBrokerId == selectedId }.sumOf { it.amount },
                trades.size,
            )
        }.sortedByDescending { abs(it.buyAmount - it.sellAmount) }
    }
    val info = flow?.let { brokerInfo(app, it) }
    ToolScaffold("Broker Analysis", back, "Net accumulation and distribution for each broker") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { BrokerSelector(app, flows, selectedId) { broker = it } }
            if (flow != null) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(HeaderBg).padding(14.dp)) {
                        Text(flow.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            buildString {
                                append("Broker ${flow.id}")
                                if (info != null) append(" · ★ ${Fmt.trim(info.rating, 1)} (${info.ratings}) · ${info.branches} branches")
                            },
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 10.sp,
                        )
                        Spacer(Modifier.height(9.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            BrokerStatText("Bought", Fmt.compactMoney(flow.buyAmount))
                            BrokerStatText("Sold", Fmt.compactMoney(flow.sellAmount))
                            BrokerStatText("Net", (if (flow.netAmount >= 0) "+" else "−") + Fmt.compactMoney(abs(flow.netAmount)))
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        SummaryTile("Contracts", flow.contracts.toString(), Modifier.weight(1f))
                        SummaryTile("Symbols", perSymbol.size.toString(), Modifier.weight(1f))
                        SummaryTile(
                            "30d turnover",
                            info?.let { Fmt.compactMoney(it.turnover30) } ?: "—",
                            Modifier.weight(1f),
                        )
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BrokerSideCard(
                            "TOP BOUGHT",
                            perSymbol.filter { it.buyAmount > 0 }.sortedByDescending { it.buyAmount }.take(8),
                            buy = true,
                            modifier = Modifier.weight(1f),
                        ) { open(Route.StockDetail(it)) }
                        BrokerSideCard(
                            "TOP SOLD",
                            perSymbol.filter { it.sellAmount > 0 }.sortedByDescending { it.sellAmount }.take(8),
                            buy = false,
                            modifier = Modifier.weight(1f),
                        ) { open(Route.StockDetail(it)) }
                    }
                }
                item { ToolInfoNote("Net is executed buy value minus executed sell value across the ${app.tools.floorsheetSymbols.size} symbols with a bundled floorsheet. A large positive net means the broker accumulated more than it distributed in this sample.") }
                item { ToolSectionTitle("Symbol flow", "Ranked by absolute net position") }
                items(perSymbol, key = { it.symbol }) { row ->
                    BrokerSymbolBar(app, row) { open(Route.StockDetail(row.symbol)) }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Color(0xFF2E7D7B)).clickable {
                            open(Route.Tool("Broker Stock Trading Chart|$selectedId"))
                        }.padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Open broker trading chart", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                }
            } else {
                item { EmptyState("No broker floorsheet", "No bundled floorsheet contract is available for this broker.") }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun BrokerSideCard(
    title: String,
    rows: List<BrokerSymbolFlow>,
    buy: Boolean,
    modifier: Modifier = Modifier,
    onSymbol: (String) -> Unit,
) {
    Column(modifier.clip(RoundedCornerShape(11.dp)).background(CardWhite).padding(10.dp)) {
        Text(title, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (buy) Green else Red)
        Spacer(Modifier.height(7.dp))
        if (rows.isEmpty()) Text("No contracts", fontSize = 10.sp, color = GrayText)
        rows.forEach { row ->
            Row(
                Modifier.fillMaxWidth().clickable { onSymbol(row.symbol) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    row.symbol,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = DarkText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    Fmt.compactMoney(if (buy) row.buyAmount else row.sellAmount),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (buy) Green else Red,
                )
            }
        }
    }
}

@Composable
private fun BrokerSymbolBar(app: AppData, row: BrokerSymbolFlow, onClick: () -> Unit) {
    val net = row.buyAmount - row.sellAmount
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(CardWhite).clickable(onClick = onClick).padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.symbol, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Spacer(Modifier.width(6.dp))
            Text(
                app.stock(row.symbol)?.name ?: "Listed security",
                fontSize = 9.sp,
                color = GrayText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                (if (net >= 0) "+" else "−") + Fmt.compactMoney(abs(net)),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (net >= 0) Green else Red,
            )
        }
        Spacer(Modifier.height(5.dp))
        val total = max(1.0, row.buyAmount + row.sellAmount)
        Row(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFF0F2F3))) {
            if (row.buyAmount > 0) Box(Modifier.weight((row.buyAmount / total).toFloat().coerceAtLeast(0.01f)).fillMaxSize().background(Green))
            if (row.sellAmount > 0) Box(Modifier.weight((row.sellAmount / total).toFloat().coerceAtLeast(0.01f)).fillMaxSize().background(Red))
        }
        Spacer(Modifier.height(4.dp))
        Row {
            Text("Bought ${Fmt.compactMoney(row.buyAmount)} · ${Fmt.compactShares(row.buyQty.toDouble())}", fontSize = 8.sp, color = Green, modifier = Modifier.weight(1f))
            Text("Sold ${Fmt.compactMoney(row.sellAmount)} · ${Fmt.compactShares(row.sellQty.toDouble())}", fontSize = 8.sp, color = Red)
        }
    }
}

@Composable
fun BrokerFavouritesScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val sheets = remember(app.tools) { app.tools.allFloorsheets() }
    val flows = remember(sheets) {
        brokerFlows(sheets.flatMap { it.second.trades }).sortedByDescending { it.buyAmount + it.sellAmount }
    }
    var broker by rememberSaveable { mutableStateOf("") }
    val selectedId = broker.takeIf { id -> flows.any { it.id == id } } ?: flows.firstOrNull()?.id ?: ""
    val perSymbol = remember(sheets, selectedId) {
        if (selectedId.isBlank()) emptyList()
        else sheets.mapNotNull { (symbol, sheet) ->
            val trades = sheet.trades.filter { it.buyerBrokerId == selectedId || it.sellerBrokerId == selectedId }
            if (trades.isEmpty()) null
            else BrokerSymbolFlow(
                symbol,
                trades.filter { it.buyerBrokerId == selectedId }.sumOf { it.quantity },
                trades.filter { it.sellerBrokerId == selectedId }.sumOf { it.quantity },
                trades.filter { it.buyerBrokerId == selectedId }.sumOf { it.amount },
                trades.filter { it.sellerBrokerId == selectedId }.sumOf { it.amount },
                trades.size,
            )
        }
    }
    val bought = perSymbol.filter { it.buyAmount > 0 }.sortedByDescending { it.buyAmount }
    val sold = perSymbol.filter { it.sellAmount > 0 }.sortedByDescending { it.sellAmount }
    val favourite = bought.firstOrNull()
    ToolScaffold("Broker Favourites", back, "The symbols each broker bought and sold most") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { BrokerSelector(app, flows, selectedId) { broker = it } }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(HeaderBg).padding(14.dp)) {
                    Text("Favourite stock", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                    Spacer(Modifier.height(3.dp))
                    Text(favourite?.symbol ?: "—", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(
                        favourite?.let { app.stock(it.symbol)?.name ?: "Bought value leader" } ?: "No purchases in this sample",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 11.sp,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        if (favourite != null) "Bought ${Fmt.compactMoney(favourite.buyAmount)} across ${favourite.contracts} contracts" else "",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 10.sp,
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SummaryTile("Symbols", perSymbol.size.toString(), Modifier.weight(1f))
                    SummaryTile("Bought", Fmt.compactMoney(perSymbol.sumOf { it.buyAmount }), Modifier.weight(1f))
                    SummaryTile("Sold", Fmt.compactMoney(perSymbol.sumOf { it.sellAmount }), Modifier.weight(1f))
                }
            }
            item { ToolSectionTitle("Most bought", "Ranked by executed buy value") }
            items(bought, key = { "b" + it.symbol }) { row -> BrokerSymbolBar(app, row) { open(Route.StockDetail(row.symbol)) } }
            if (bought.isEmpty()) item { EmptyState("No purchases", "This broker did not buy any bundled symbol.") }
            item { ToolSectionTitle("Most sold", "Ranked by executed sell value") }
            items(sold, key = { "s" + it.symbol }) { row -> BrokerSymbolBar(app, row) { open(Route.StockDetail(row.symbol)) } }
            if (sold.isEmpty()) item { EmptyState("No sales", "This broker did not sell any bundled symbol.") }
            item { ToolInfoNote("Favourites are computed from the broker's own executed contracts in the bundled floorsheet for ${app.tools.floorsheetSymbols.size} symbols. They are not the broker's full order book.") }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
