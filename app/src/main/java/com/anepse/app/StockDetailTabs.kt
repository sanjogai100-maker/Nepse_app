package com.anepse.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private val DetailTabNames = listOf(
    "Stock Information",
    "Market Depth",
    "Floorsheet",
    "Broker Analysis",
    "Price History",
    "Fundamentals",
    "Compare Stocks",
    "Dividends",
    "Right Share",
    "Seasonality",
    "Financial Reports",
    "Company News",
    "Announcements",
)

private val DetailSurface = Color(0xFFF8FAFA)
private val DetailLine = Color(0xFFDDE5E5)
private val DetailPill = Color(0xFF1E4E49)

// ---------------------------------------------------------------------------
// Header and tab strip
// ---------------------------------------------------------------------------

@Composable
fun StockDetailTopBar(
    stock: Stock,
    onBack: () -> Unit,
    onWatchlist: () -> Unit,
    inWatchlist: Boolean,
) {
    val up = stock.change >= 0
    val tone = if (up) Color(0xFF8ED98F) else Color(0xFFFF8B87)
    Row(
        Modifier
            .fillMaxWidth()
            .background(HeaderBg)
            .statusBarsPadding()
            .padding(start = 2.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        Spacer(Modifier.weight(0.25f))
        Row(
            Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(DetailPill)
                .padding(start = 10.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stock.symbol, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(7.dp))
            Icon(
                if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(2.dp))
            Text(plain(stock.ltp, 1), color = tone, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.clip(RoundedCornerShape(4.dp))
                    .background(if (up) Color(0xFF1F7A43) else Color(0xFFC73635))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    (if (stock.change > 0) "+" else "") + plain(stock.change, 1),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.clip(RoundedCornerShape(4.dp))
                    .background(if (up) Color(0xFF1F7A43) else Color(0xFFC73635))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    (if (stock.changePercent > 0) "+" else "") + plain(stock.changePercent, 2) + "%",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onWatchlist) {
            Icon(
                if (inWatchlist) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = "Watchlist",
                tint = if (inWatchlist) Gold else Color.White,
            )
        }
    }
}

@Composable
fun StockDetailTabBar(selected: Int, onSelect: (Int) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(selected) {
        if (selected >= 3) {
            runCatching { state.animateScrollToItem(selected) }
        }
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp),
    ) {
        itemsIndexed(DetailTabNames) { i, label ->
            Column(
                Modifier
                    .width(IntrinsicSize.Max)
                    .clickable { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    color = if (i == selected) Color.White else Color.White.copy(alpha = 0.52f),
                    fontSize = 15.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(if (i == selected) Color.White else Color.Transparent)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 1. Stock Information
// ---------------------------------------------------------------------------

@Composable
fun StockInfoTab(app: AppData, stock: Stock, open: (Route) -> Unit) {
    val info = remember(stock.symbol) { app.stockDetails.general(stock.symbol) }
    val dividends = remember(stock.symbol, app.tools.dividends) {
        app.tools.dividends.filter { it.symbol == stock.symbol }.sortedByDescending { it.fiscalYear }
    }
    val signals = remember(stock.symbol) { app.stockDetails.signals(stock.symbol) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(5.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { StockInfoCard(stock) }
        item { PriceChartCard(app, stock, open) }
        if (info != null) item { GeneralInfoCard(stock, info) }
        item { LastDividendCard(dividends.firstOrNull()) }
        if (signals != null && (signals.events.isNotEmpty() || signals.bullish + signals.bearish > 0)) {
            item { SignalsCard(signals) }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun GeneralInfoCard(stock: Stock, info: GeneralInfo) {
    var showMore by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(vertical = 4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.ShowChart, contentDescription = null, tint = Color(0xFF6E66B8), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("General Information", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
        }
        InfoRow("Market Cap", "Rs " + Fmt.indian(info.marketCap), Icons.Outlined.ShowChart, Color(0xFFECE8FA), Color(0xFF6E66B8))
        InfoRow("Float Market Cap", "Rs " + Fmt.indian(info.floatCap), Icons.Outlined.TrendingUp, Color(0xFFE4F4EE), Color(0xFF2E7D7B))
        InfoRow("Paid Up Cap", "Rs " + Fmt.indian(info.paidUpCapital), Icons.Outlined.Description, Color(0xFFFFF0DC), Color(0xFFB97922))
        InfoRow("Face Value", "Rs " + plain(info.faceValue, 0), Icons.Outlined.Description, Color(0xFFE8F0FE), Color(0xFF3468B5))
        InfoRow(
            "52W H/L",
            "Rs " + fixed(info.high52, 1) + " / " + fixed(info.low52, 1),
            Icons.Outlined.ShowChart,
            Color(0xFFE4F4EE),
            Color(0xFF2E7D7B),
        )
        InfoRow(
            "52W H/L (ADJ)",
            "Rs " + fixed(info.high52Adj, 1) + " / " + fixed(info.low52Adj, 1),
            Icons.Outlined.ShowChart,
            Color(0xFFE4F4EE),
            Color(0xFF2E7D7B),
        )
        InfoRow("Avg 120D", "Rs " + fixed(info.avg120, 2), Icons.Outlined.TrendingUp, Color(0xFFECE8FA), Color(0xFF6E66B8))
        InfoRow("Avg 120D (ADJ)", "Rs " + fixed(info.avg120Adj, 2), Icons.Outlined.TrendingUp, Color(0xFFECE8FA), Color(0xFF6E66B8))
        InfoRow("Avg 180D", "Rs " + fixed(info.avg180, 2), Icons.Outlined.TrendingUp, Color(0xFFECE8FA), Color(0xFF6E66B8))
        InfoRow("Avg 180D (ADJ)", "Rs " + fixed(info.avg180Adj, 2), Icons.Outlined.TrendingUp, Color(0xFFECE8FA), Color(0xFF6E66B8))
        InfoRow(
            "All Time High",
            "Rs " + fixed(info.allTimeHigh, 1),
            Icons.Filled.ArrowUpward,
            Color(0xFFFFF0DC),
            Color(0xFFB97922),
            subtitle = info.allTimeHighDate,
        )
        InfoRow(
            "All Time High (ADJ)",
            "Rs " + fixed(info.allTimeHighAdj, 2),
            Icons.Filled.ArrowUpward,
            Color(0xFFF0EFEA),
            Color(0xFF8A8172),
        )
        InfoRow(
            "All Time Low",
            "Rs " + fixed(info.allTimeLow, 1),
            Icons.Filled.ArrowDownward,
            Color(0xFFE8F0FE),
            Color(0xFF3468B5),
            subtitle = info.allTimeLowDate,
        )
        InfoRow(
            "All Time Low (ADJ)",
            "Rs " + fixed(info.allTimeLowAdj, 2),
            Icons.Filled.ArrowDownward,
            Color(0xFFE8F0FE),
            Color(0xFF3468B5),
        )
        InfoRow("Listed On", info.listingDate.ifBlank { "No Data" }, Icons.Outlined.CalendarMonth, Color(0xFFE8F0FE), Color(0xFF3468B5))
        InfoRow(
            "Unlock Date",
            info.unlockingDate.ifBlank { "No Data" },
            Icons.Outlined.Lock,
            Color(0xFFFBE3E1),
            Color(0xFFC7514A),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF2E7D7B))
                .clickable { showMore = true }
                .padding(horizontal = 28.dp, vertical = 11.dp)
        ) {
            Text("View More", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
    }
    if (showMore) {
        AlertDialog(
            onDismissRequest = { showMore = false },
            title = { Text("About ${stock.symbol}", fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    Text("Share structure", fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(5.dp))
                    Text("Listed shares: ${Fmt.indian(stock.listedShares.toDouble())}", fontSize = 13.sp, color = DarkText)
                    Text("Public shares: ${Fmt.indian(stock.publicShares.toDouble())}", fontSize = 13.sp, color = DarkText)
                    Text("Promoter shares: ${Fmt.indian(stock.promoterShares.toDouble())}", fontSize = 13.sp, color = DarkText)
                    Spacer(Modifier.height(12.dp))
                    Text("Company profile", fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        stripHtml(info.description).ifBlank { "No company description is bundled for this symbol." },
                        fontSize = 13.sp,
                        color = GrayText,
                        lineHeight = 19.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showMore = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconBg: Color,
    iconTint: Color,
    subtitle: String = "",
) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(17.dp))
            }
            Spacer(Modifier.width(11.dp))
            Text(label, fontSize = 14.sp, color = Color(0xFF37474B), modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText, textAlign = TextAlign.End)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, fontSize = 11.sp, color = GrayText)
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(start = 55.dp, end = 14.dp).height(1.dp).background(DetailLine))
    }
}

@Composable
private fun LastDividendCard(item: DividendItem?) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.TrendingUp, contentDescription = null, tint = Color(0xFF2E9E67), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(7.dp))
            Text("Last Dividend", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E9E67), modifier = Modifier.weight(1f))
            Text(item?.fiscalYear ?: "—", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
        }
        if (item == null) {
            Spacer(Modifier.height(8.dp))
            Text("No dividend history is bundled for this symbol.", fontSize = 12.sp, color = GrayText)
            return@Column
        }
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth()) {
            DividendDate("Announced Date", Fmt.dividendDate(item.announcementDate), Modifier.weight(1f))
            DividendDate("Book Closure Date", Fmt.dividendDate(item.bookClosureDate), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE3F4E8)).padding(10.dp)
            ) {
                Text("Cash Dividend", fontSize = 13.sp, color = Color(0xFF37474B))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xFF2E9E67)).padding(horizontal = 7.dp, vertical = 4.dp)) {
                    Text(plain(item.cash, 2) + "%", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE7EDF9)).padding(10.dp)
            ) {
                Text("Bonus Shares", fontSize = 13.sp, color = Color(0xFF37474B))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xFF4E7FD1)).padding(horizontal = 7.dp, vertical = 4.dp)) {
                    Text(plain(item.bonus, 2) + "%", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFFE3F4E8)).padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Total", fontSize = 14.sp, color = DarkText, modifier = Modifier.weight(1f))
            Text(plain(item.total, 2) + "%", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E9E67))
        }
    }
}

@Composable
private fun DividendDate(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.CalendarMonth,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Color(0xFF37474B), modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 13.sp, color = Color(0xFF37474B))
        }
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
    }
}

@Composable
private fun SignalsCard(signals: StockSignals) {
    var expanded by remember { mutableStateOf(true) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Signals", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.weight(1f))
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Minimize signals" else "Expand signals",
                    tint = GrayText,
                )
            }
        }
        if (!expanded) return@Column
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${signals.bullish} bullish", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF2E9E67))
            Spacer(Modifier.width(20.dp))
            Text("${signals.bearish} bearish", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFC7514A))
            Spacer(Modifier.weight(1f))
            Text("this session", fontSize = 12.sp, color = GrayText)
        }
        Spacer(Modifier.height(7.dp))
        signals.events.take(6).forEachIndexed { index, event ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFF0F2F2)))
            SignalRow(event)
        }
    }
}

@Composable
private fun SignalRow(event: SignalEvent) {
    val positive = event.badgeType.equals("Positive", true) || event.badgeType.equals("Bullish", true)
    val tone = if (positive) Color(0xFF2E9E67) else Color(0xFFC7514A)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(tone.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (positive) Icons.Outlined.TrendingUp else Icons.Outlined.TrendingDown,
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            if (event.severity.equals("Notable", true) || event.severity.equals("Major", true)) {
                Text(
                    event.severity.uppercase(Locale.US),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFB97922),
                    letterSpacing = 1.sp,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(event.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
            if (event.description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(event.description, fontSize = 11.sp, color = GrayText, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            Fmt.signalTime(event.createdDate),
            fontSize = 9.sp,
            color = GrayText,
            textAlign = TextAlign.End,
            modifier = Modifier.width(78.dp),
        )
    }
}

// ---------------------------------------------------------------------------
// 2. Market Depth (NEPSE does not expose an order book; the original shows
// only the red contract header for symbols without depth data)
// ---------------------------------------------------------------------------

@Composable
fun MarketDepthTab(app: AppData, stock: Stock, onOpenBrokerAnalysis: () -> Unit) {
    val sheet = remember(stock.symbol, app.tools.floorsheetOverrides[stock.symbol]) { app.tools.floorsheet(stock.symbol) }
    var depthLevels by androidx.compose.runtime.remember(stock.symbol) {
        androidx.compose.runtime.mutableStateOf<Pair<List<Pair<Double, Long>>, List<Pair<Double, Long>>>?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(stock.symbol) {
        runCatching {
            val db = LocalDb.get()
            val secId = db.securityId(stock.symbol) ?: NepseClient().fetchSecurityIDs()[stock.symbol]
            if (secId != null) {
                NepseClient().fetchMarketDepth(secId)?.let { raw ->
                    parseOfficialDepthLevels(raw)?.let { depthLevels = it }
                }
            }
        }
    }
    val flows = remember(sheet) { brokerFlows(sheet?.trades.orEmpty()) }
    val buyers = flows.filter { it.buyAmount > 0 }.sortedByDescending { it.buyAmount }.take(10)
    val sellers = flows.filter { it.sellAmount > 0 }.sortedByDescending { it.sellAmount }.take(10)
    LazyColumn(
        Modifier.fillMaxSize().padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFD9534F))
                    .padding(13.dp)
            ) {
                Text(
                    "(${stock.symbol}) ${stock.name}",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(9.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.7f)))
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    DepthCell("Change", (if (stock.change > 0) "+" else "") + plain(stock.change, 1) + " ( " + plain(stock.changePercent, 2) + "% )", Modifier.weight(1f))
                    DepthCell("LTP", plain(stock.ltp, 1), Modifier.weight(1f))
                    DepthCell("Pr. Close", plain(stock.previousClose, 1), Modifier.weight(1f))
                }
            }
        }
        if (sheet == null || buyers.isEmpty()) {
            item {
                TabEmpty(
                    "No depth data for ${stock.symbol}",
                    "No bundled floorsheet contracts are available for this symbol in the current snapshot.",
                )
            }
        } else {
            item {
                Text(
                    "Derived from the latest bundled floorsheet (${sheet.totalTrades} contracts). " +
                        "NEPSE publishes no order book, so this shows executed broker flow, not queued bids/asks.",
                    fontSize = 11.sp,
                    color = GrayText,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (depthLevels != null) {
                item {
                    Text(
                        "Live order-book depth from NEPSE (official marketdepth).",
                        fontSize = 11.sp,
                        color = GrayText,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DepthLevelsCard("BUY", depthLevels!!.first, true, Modifier.weight(1f))
                        DepthLevelsCard("SELL", depthLevels!!.second, false, Modifier.weight(1f))
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DepthSideCard("TOP BUYERS", buyers.map { Triple(it.id, it.name, it.buyQty to it.buyAmount) }, true, Modifier.weight(1f))
                    DepthSideCard("TOP SELLERS", sellers.map { Triple(it.id, it.name, it.sellQty to it.sellAmount) }, false, Modifier.weight(1f))
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(HeaderBg)
                        .clickable(onClick = onOpenBrokerAnalysis)
                        .padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Broker Analysis", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("›", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun DepthSideCard(title: String, rows: List<Triple<String, String, Pair<Long, Double>>>, buy: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(10.dp)) {
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (buy) Green else Red)
        Spacer(Modifier.height(6.dp))
        rows.forEach { (id, name, qtyAmt) ->
            Column(Modifier.padding(vertical = 3.dp)) {
                Text(name.ifBlank { "Broker $id" }, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${Fmt.indian(qtyAmt.first.toDouble(), 0)} qty · ${Fmt.compactMoney(qtyAmt.second)}",
                    fontSize = 10.sp,
                    color = GrayText,
                )
            }
        }
        if (rows.isEmpty()) Text("—", fontSize = 12.sp, color = GrayText)
    }
}

private fun parseOfficialDepthLevels(raw: String): Pair<List<Pair<Double, Long>>, List<Pair<Double, Long>>>? {
    fun levels(arr: org.json.JSONArray, qtyKey: String): List<Pair<Double, Long>> =
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val price = if (o.has("price")) o.optDouble("price", 0.0) else o.optDouble("rate", 0.0)
            val qty = o.optLong(qtyKey, if (o.has("qty")) o.optLong("qty", 0L) else o.optLong("quantity", o.optLong("volume", 0L)))
            if (price > 0) price to qty else null
        }
    val trimmed = raw.trim()
    if (trimmed.startsWith("{")) {
        val obj = runCatching { org.json.JSONObject(trimmed) }.getOrNull() ?: return null
        val buy = obj.optJSONArray("buy")?.let { levels(it, "qty") } ?: emptyList()
        val sell = obj.optJSONArray("sell")?.let { levels(it, "qty") } ?: emptyList()
        if (buy.isEmpty() && sell.isEmpty()) return null
        return buy.sortedByDescending { it.first } to sell.sortedBy { it.first }
    }
    if (trimmed.startsWith("[")) {
        val arr = runCatching { org.json.JSONArray(trimmed) }.getOrNull() ?: return null
        val buy = ArrayList<Pair<Double, Long>>()
        val sell = ArrayList<Pair<Double, Long>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val price = if (o.has("price")) o.optDouble("price", 0.0) else o.optDouble("rate", 0.0)
            val bq = o.optLong("buyQty", 0L)
            val sq = o.optLong("sellQty", 0L)
            if (price > 0 && bq > 0) buy.add(price to bq)
            if (price > 0 && sq > 0) sell.add(price to sq)
        }
        if (buy.isEmpty() && sell.isEmpty()) return null
        return buy.sortedByDescending { it.first } to sell.sortedBy { it.first }
    }
    return null
}

@Composable
private fun DepthLevelsCard(title: String, rows: List<Pair<Double, Long>>, buy: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(10.dp)) {
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (buy) Green else Red)
        Spacer(Modifier.height(6.dp))
        rows.take(10).forEach { (price, qty) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(plainNum(price, 2), fontSize = 11.sp, color = DarkText, modifier = Modifier.weight(1f))
                Text(Fmt.indian(qty.toDouble(), 0), fontSize = 11.sp, color = GrayText)
            }
        }
        if (rows.isEmpty()) Text("—", fontSize = 12.sp, color = GrayText)
    }
}

@Composable
private fun DepthCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.White, fontSize = 14.sp)
        Spacer(Modifier.height(3.dp))
        Text(value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

private fun plain(v: Double, decimals: Int): String =
    String.format(Locale.US, "%,.${decimals}f", v).let {
        if (decimals == 0) it else it.trimEnd('0').trimEnd('.')
    }

private fun plainNoGroup(v: Double, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", v).let {
        if (decimals == 0) it else it.trimEnd('0').trimEnd('.')
    }

private fun fixed(v: Double, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", v)

private fun openWeb(context: Context, url: String) {
    if (url.isBlank()) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

private fun stripHtml(raw: String): String = raw
    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
    .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
    .replace(Regex("<[^>]+>"), "")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace(Regex("\\n{3,}"), "\n\n")
    .trim()

private fun shortValue(v: Long): String = when {
    v >= 1_000_000 -> String.format(Locale.US, "%.2fM", v / 1_000_000.0)
    v >= 10_000 -> String.format(Locale.US, "%.1fK", v / 1_000.0)
    v >= 1_000 -> String.format(Locale.US, "%.2f", v / 1_000.0).trimEnd('0').trimEnd('.') + "K"
    else -> v.toString()
}

private fun shortMoney(v: Double): String = when {
    kotlin.math.abs(v) >= 10_000_000 -> String.format(Locale.US, "%.2f Cr", v / 10_000_000.0)
    kotlin.math.abs(v) >= 100_000 -> String.format(Locale.US, "%.2f L", v / 100_000.0)
    else -> Fmt.num(v, 0)
}

// ---------------------------------------------------------------------------
// 3. Floorsheet
// ---------------------------------------------------------------------------

private const val FLOOR_PAGE_SIZE = 100

@Composable
fun FloorsheetTab(app: AppData, stock: Stock, open: (Route) -> Unit) {
    val sheet = remember(stock.symbol, app.tools.floorsheetOverrides[stock.symbol]) { app.tools.floorsheet(stock.symbol) }
    val trades = sheet?.trades.orEmpty()
    val snapshotDate = remember(trades) { trades.firstOrNull()?.time?.take(10).orEmpty() }
    var buyer by rememberSaveable(stock.symbol) { mutableStateOf("") }
    var seller by rememberSaveable(stock.symbol) { mutableStateOf("") }
    var appliedBuyer by rememberSaveable(stock.symbol) { mutableStateOf("") }
    var appliedSeller by rememberSaveable(stock.symbol) { mutableStateOf("") }
    var dateFilter by rememberSaveable(stock.symbol) { mutableStateOf("") }
    var page by rememberSaveable(stock.symbol) { mutableIntStateOf(1) }
    var showDate by remember { mutableStateOf(false) }

    val filtered = remember(trades, appliedBuyer, appliedSeller, dateFilter, snapshotDate) {
        if (dateFilter.isNotBlank() && dateFilter != snapshotDate) {
            emptyList()
        } else {
            val b = appliedBuyer.trim().lowercase(Locale.US)
            val s = appliedSeller.trim().lowercase(Locale.US)
            trades.filter { t ->
                (b.isBlank() || t.buyerBrokerId.lowercase(Locale.US).contains(b) ||
                    t.buyerBrokerName.lowercase(Locale.US).contains(b)) &&
                    (s.isBlank() || t.sellerBrokerId.lowercase(Locale.US).contains(s) ||
                        t.sellerBrokerName.lowercase(Locale.US).contains(s))
            }
        }
    }
    val pages = max(1, (filtered.size + FLOOR_PAGE_SIZE - 1) / FLOOR_PAGE_SIZE)
    LaunchedEffect(appliedBuyer, appliedSeller, dateFilter) { page = 1 }
    LaunchedEffect(pages) { if (page > pages) page = pages }
    val rows = filtered.drop((page - 1) * FLOOR_PAGE_SIZE).take(FLOOR_PAGE_SIZE)
    val amount = filtered.sumOf { it.amount }
    val qty = filtered.sumOf { it.quantity }

    Column(Modifier.fillMaxSize().background(HeaderBg)) {
        if (sheet == null) {
            TabEmpty(
                "No floorsheet data for ${stock.symbol}",
                "The bundled contract feed does not cover this symbol yet. The Floorsheet tool lists every symbol in the feed.",
                action = "Open Floorsheet tool",
                onAction = { open(Route.Tool("Floorsheet|${stock.symbol}")) },
            )
            return@Column
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFFC9D4D4))
                    .clickable { showDate = true }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = Color(0xFF1E4E49), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (dateFilter.isBlank()) "Select Date" else dateFilter,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1E2A2A),
                    modifier = Modifier.weight(1f),
                )
                if (dateFilter.isNotBlank()) {
                    Text("CLEAR", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E4E49),
                        modifier = Modifier.clickable { dateFilter = "" })
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactFilterField(buyer, { buyer = it }, "Buyer B...", Modifier.weight(1f))
                CompactFilterField(seller, { seller = it }, "Seller B...", Modifier.weight(1f))
                Box(
                    Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xFFC9D4D4))
                        .clickable {
                            appliedBuyer = buyer
                            appliedSeller = seller
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("FILTER", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E2A2A))
                }
                IconButton(
                    onClick = {
                        buyer = ""
                        seller = ""
                        appliedBuyer = ""
                        appliedSeller = ""
                        dateFilter = ""
                    },
                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFFC9D4D4)),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Reset filters", tint = Color(0xFF1E4E49), modifier = Modifier.size(18.dp))
                }
            }
        }
        if (rows.isEmpty()) {
            Text(
                if (filtered.isEmpty()) "No contracts match these filters or date." else "",
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                fontSize = 13.sp,
                color = GrayText,
                textAlign = TextAlign.Center,
            )
        } else {
            LazyColumn(Modifier.weight(1f)) {
                item { FloorTableHeader() }
                itemsIndexed(rows, key = { _, trade -> trade.contractId }) { index, trade ->
                    FloorRow(stock.symbol, trade, index)
                }
                item {
                    FloorFooter(
                        amount = amount,
                        qty = qty,
                        page = page,
                        pages = pages,
                        onPrev = { if (page > 1) page-- },
                        onNext = { if (page < pages) page++ },
                    )
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FloorSubPill("Floorsheet", true) {}
                        FloorSubPill("Bulk Txns", false) { open(Route.Tool("Bulk Transactions")) }
                        FloorSubPill("Bulk MKT Txns", false) { open(Route.Tool("Bulk Transactions")) }
                        FloorSubPill("Price v...", false) { open(Route.Tool("Price Volume Actions")) }
                    }
                }
                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    }

    if (showDate) {
        DetailDateDialog(
            title = "Select Date",
            initial = dateFilter.ifBlank { snapshotDate },
            hint = snapshotDate,
            onDismiss = { showDate = false },
            onApply = {
                dateFilter = it
                showDate = false
            },
        )
    }
}

@Composable
private fun CompactFilterField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0xFFC9D4D4))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 11.sp, color = Color(0xFF7B8989), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 11.sp, color = Color(0xFF1E2A2A)),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun FloorTableHeader() {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFA9B7B7)).padding(horizontal = 7.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("SYM", Modifier.weight(0.9f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16221F))
        Text("BB", Modifier.weight(0.5f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16221F))
        Text("SB", Modifier.weight(0.5f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16221F))
        Text("QTY", Modifier.weight(0.8f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16221F))
        Text("RATE", Modifier.weight(0.8f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16221F))
        Text("AMOUNT", Modifier.weight(1.25f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16221F), textAlign = TextAlign.End)
    }
}

@Composable
private fun FloorRow(symbol: String, trade: FloorsheetTrade, index: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (index % 2 == 0) Color(0xFFE8EEEE) else Color(0xFFF7F9F9))
            .padding(horizontal = 7.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(symbol, Modifier.weight(0.9f), fontSize = 11.sp, color = DarkText)
        Text(trade.buyerBrokerId, Modifier.weight(0.5f), fontSize = 11.sp, color = DarkText)
        Text(trade.sellerBrokerId, Modifier.weight(0.5f), fontSize = 11.sp, color = DarkText)
        Text(Fmt.num(trade.quantity.toDouble(), 0), Modifier.weight(0.8f), fontSize = 11.sp, color = DarkText)
        Text(Fmt.trim(trade.rate), Modifier.weight(0.8f), fontSize = 11.sp, color = DarkText)
        Text(Fmt.indianTrim(trade.amount), Modifier.weight(1.25f), fontSize = 11.sp, color = DarkText, textAlign = TextAlign.End)
    }
}

@Composable
private fun FloorFooter(
    amount: Double,
    qty: Long,
    page: Int,
    pages: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFA9B7B7)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Total Amount: Rs ${Fmt.indian(amount)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16221F))
            Text("Total Quantity: ${Fmt.indian(qty.toDouble())}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16221F))
        }
        IconButton(onClick = onPrev, enabled = page > 1, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Outlined.ArrowBack, contentDescription = "Previous page", tint = if (page > 1) Color(0xFF16221F) else Color(0xFF16221F).copy(alpha = 0.3f))
        }
        Text("($page/$pages)", fontSize = 11.sp, color = Color(0xFF16221F))
        IconButton(onClick = onNext, enabled = page < pages, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Outlined.ArrowForward, contentDescription = "Next page", tint = if (page < pages) Color(0xFF16221F) else Color(0xFF16221F).copy(alpha = 0.3f))
        }
    }
}

@Composable
private fun FloorSubPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color(0xFFB7C9C7) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(label, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) Color(0xFF1E2A2A) else Color(0xFF55696B))
    }
}

// ---------------------------------------------------------------------------
// 4. Broker Analysis
// ---------------------------------------------------------------------------

private data class BrokerAgg(
    val id: String,
    val name: String,
    val buyQty: Long = 0,
    val sellQty: Long = 0,
    val buyAmount: Double = 0.0,
    val sellAmount: Double = 0.0,
) {
    val holdQty: Long get() = buyQty - sellQty
    val holdAmount: Double get() = buyAmount - sellAmount
    val matched: Long get() = min(buyQty, sellQty)
}

private fun aggregateBrokers(trades: List<FloorsheetTrade>): List<BrokerAgg> {
    val map = LinkedHashMap<String, BrokerAgg>()
    for (t in trades) {
        val bid = t.buyerBrokerId.ifBlank { t.buyerBrokerName }
        val sid = t.sellerBrokerId.ifBlank { t.sellerBrokerName }
        val b = map[bid] ?: BrokerAgg(bid, t.buyerBrokerName.ifBlank { "Broker $bid" })
        map[bid] = b.copy(buyQty = b.buyQty + t.quantity, buyAmount = b.buyAmount + t.amount)
        val s = map[sid] ?: BrokerAgg(sid, t.sellerBrokerName.ifBlank { "Broker $sid" })
        map[sid] = s.copy(sellQty = s.sellQty + t.quantity, sellAmount = s.sellAmount + t.amount)
    }
    return map.values.toList()
}

@Composable
fun BrokerAnalysisTab(app: AppData, stock: Stock, open: (Route) -> Unit) {
    val sheet = remember(stock.symbol) { app.tools.floorsheet(stock.symbol) }
    val snapshotDate = remember(sheet) { sheet?.trades?.firstOrNull()?.time?.take(10).orEmpty() }
    val brokers = remember(sheet) { aggregateBrokers(sheet?.trades.orEmpty()) }
    var mode by rememberSaveable(stock.symbol) { mutableIntStateOf(0) }
    var viewMode by rememberSaveable(stock.symbol) { mutableIntStateOf(0) }
    var search by rememberSaveable(stock.symbol) { mutableStateOf("") }
    var period by rememberSaveable(stock.symbol) { mutableStateOf("1 Day") }
    var showPeriod by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var dateFilter by rememberSaveable(stock.symbol) { mutableStateOf("") }

    val q = search.trim().lowercase(Locale.US)
    val visible = brokers.filter { q.isBlank() || it.id.lowercase(Locale.US).contains(q) || it.name.lowercase(Locale.US).contains(q) }
    val chartRows = when (mode) {
        1 -> visible.sortedByDescending { it.buyQty }
        2 -> visible.sortedByDescending { it.sellQty }
        else -> visible.filter { it.holdQty > 0 }.sortedByDescending { it.holdQty }
    }.take(9)
    val detailRows = when (mode) {
        1 -> visible.filter { it.buyQty > 0 }.sortedByDescending { it.buyQty }
        2 -> visible.filter { it.sellQty > 0 }.sortedByDescending { it.sellQty }
        else -> visible.filter { it.holdQty > 0 }.sortedByDescending { it.holdQty }
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        if (sheet == null) {
            TabEmpty(
                "No broker analysis for ${stock.symbol}",
                "The bundled floorsheet feed does not cover this symbol. The Broker Analysis tool works across every bundled contract.",
                action = "Open Broker Analysis",
                onAction = { open(Route.Tool("Broker Analysis")) },
            )
            return@Column
        }
        Column(Modifier.fillMaxWidth().background(HeaderBg)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.weight(0.9f)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(39.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(CardWhite)
                        .clickable { showPeriod = true }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Alarm, contentDescription = null, tint = Color(0xFF1E4E49), modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(period, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = GrayText, modifier = Modifier.size(17.dp))
                }
                DropdownMenu(expanded = showPeriod, onDismissRequest = { showPeriod = false }) {
                    listOf("1 Day", "1 Week", "1 Month").forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option, fontSize = 13.sp) },
                            onClick = {
                                period = option
                                showPeriod = false
                            },
                        )
                    }
                }
            }
            Row(
                Modifier
                    .weight(1.25f)
                    .height(39.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(CardWhite)
                    .clickable { showDate = true }
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = Color(0xFF1E4E49), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (dateFilter.isBlank()) "Select Date Range" else dateFilter,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DarkText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, tint = Gold, modifier = Modifier.size(16.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("TOP HOLDINGS", "TOP BUYERS", "TOP SELLERS").forEachIndexed { i, label ->
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (mode == i) Color(0xFF0A3D3C) else CardWhite)
                        .clickable { mode = i }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (mode == i) Color.White else Color(0xFF1E2A2A),
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(7.dp))
        if (dateFilter.isNotBlank() && dateFilter != snapshotDate) {
            TabEmpty(
                "No broker analysis for $dateFilter",
                "Only the latest session ($snapshotDate) is bundled in this offline build.",
                action = "Use latest session",
                onAction = { dateFilter = "" },
            )
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 7.dp, end = 7.dp, bottom = 18.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(CardWhite).padding(10.dp)) {
                        Text(snapshotDate, fontSize = 12.sp, color = DarkText, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                        Spacer(Modifier.height(4.dp))
                        BrokerBarChart(
                            rows = chartRows.map {
                                it.id to when (mode) {
                                    1 -> it.buyQty
                                    2 -> it.sellQty
                                    else -> it.holdQty
                                }
                            },
                        )
                    }
                }
                item { Spacer(Modifier.height(7.dp)) }
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(CardWhite).padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrokerTotal("Total Amount", "Rs " + shortMoney(sheet.totalAmount), Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(34.dp).background(DetailLine))
                        BrokerTotal("Total Quantity", Fmt.indian(sheet.totalQty.toDouble()), Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(34.dp).background(DetailLine))
                        BrokerTotal("Transactions", Fmt.indian(sheet.totalTrades.toDouble()), Modifier.weight(1f))
                    }
                }
                item { Spacer(Modifier.height(7.dp)) }
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            Modifier
                                .weight(1.55f)
                                .clip(RoundedCornerShape(22.dp))
                                .background(CardWhite)
                                .padding(start = 12.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = null, tint = Color(0xFF8B9999), modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(7.dp))
                            Box(Modifier.weight(1f)) {
                                if (search.isBlank()) {
                                    Text("Search Broker", fontSize = 14.sp, color = Color(0xFF9AA7A7))
                                }
                                BasicTextField(
                                    value = search,
                                    onValueChange = { search = it },
                                    singleLine = true,
                                    textStyle = TextStyle(fontSize = 14.sp, color = DarkText),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        Row(
                            Modifier.clip(RoundedCornerShape(22.dp)).background(CardWhite).padding(5.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ViewIcon(Icons.Outlined.ViewAgenda, viewMode == 0) { viewMode = 0 }
                            Spacer(Modifier.width(4.dp))
                            ViewIcon(Icons.Outlined.List, viewMode == 1) { viewMode = 1 }
                            Spacer(Modifier.width(4.dp))
                            ViewIcon(Icons.Outlined.TableChart, viewMode == 2) { viewMode = 2 }
                        }
                    }
                }
                item { Spacer(Modifier.height(7.dp)) }
                if (detailRows.isEmpty()) {
                    item {
                        Text(
                            "No brokers match this search.",
                            Modifier.fillMaxWidth().padding(20.dp),
                            fontSize = 13.sp,
                            color = GrayText,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                if (viewMode == 2) {
                    item { BrokerTableHeader() }
                    items(detailRows, key = { "table-" + it.id }) { row ->
                        BrokerTableRow(row, sheet.totalQty)
                    }
                } else {
                    items(detailRows, key = { it.id }) { row ->
                        if (viewMode == 0) {
                            BrokerCard(row, sheet.totalQty, mode)
                        } else {
                            BrokerCompactRow(row, sheet.totalQty, mode)
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 7.dp, bottom = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FloorSubPill("Brokers Anlaysis", true) {}
                        FloorSubPill("Acc. & Dist.", false) { open(Route.Tool("Accumulation Distribution")) }
                        FloorSubPill("Zero Sum Floorsheet", false) { open(Route.Tool("Zero Sum Floorsheet|${stock.symbol}")) }
                        FloorSubPill("Broker Favourites", false) { open(Route.Tool("Broker Favourites")) }
                    }
                }
            }
        }
    }

    if (showDate) {
        DetailDateDialog(
            title = "Select Date Range",
            initial = dateFilter.ifBlank { snapshotDate },
            hint = snapshotDate,
            onDismiss = { showDate = false },
            onApply = {
                dateFilter = it
                showDate = false
            },
        )
    }
}

@Composable
private fun BrokerBarChart(rows: List<Pair<String, Long>>) {
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
            Text("No broker rows", fontSize = 12.sp, color = GrayText)
        }
        return
    }
    val maxValue = max(1L, rows.maxOf { it.second })
    Row(
        Modifier.fillMaxWidth().height(190.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        rows.forEach { (id, value) ->
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Box(
                    Modifier.clip(RoundedCornerShape(3.dp)).background(Color(0xFF64757A)).padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(shortValue(value), color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .width(22.dp)
                        .height((135f * value / maxValue).coerceAtLeast(7f).dp)
                        .background(Color(0xFF1E88E5))
                )
                Spacer(Modifier.height(5.dp))
                Text(id, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = DarkText)
            }
        }
    }
}

@Composable
private fun BrokerTotal(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 12.sp, color = Color(0xFF37474B))
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
    }
}

@Composable
private fun ViewIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (selected) HeaderBg else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) Color.White else Color(0xFF1E2A2A), modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun BrokerCard(row: BrokerAgg, totalQty: Long, mode: Int) {
    val buyPct = if (row.buyQty > 0) (row.holdQty.coerceAtLeast(0) * 100.0 / row.buyQty).toInt() else 0
    val qty = when (mode) {
        1 -> row.buyQty
        2 -> row.sellQty
        else -> row.holdQty
    }
    val pct = if (totalQty > 0) qty * 100.0 / totalQty else 0.0
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(CardWhite).padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ShowChart, contentDescription = null, tint = Color(0xFF1E88E5), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text(
                "${row.name} (Broker No: ${row.id})",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = DarkText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(7.dp))
        Box(
            Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFFE3E9E9)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth((buyPct.coerceIn(0, 100) / 100f))
                    .fillMaxHeight()
                    .background(Color(0xFF2E9E67))
            )
            Text(
                if (mode == 1) "Buy ${shortValue(row.buyQty)}" else "Buy & Hold $buyPct%",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth()) {
            BrokerMetric("Hold Volume", Fmt.indian(row.holdQty.toDouble()), Modifier.weight(1f))
            BrokerMetric("Hold Amount", "Rs " + shortMoney(row.holdAmount), Modifier.weight(1f))
            BrokerMetric("Matched", Fmt.indian(row.matched.toDouble()), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            BrokerMetric("Buy Volume", "${Fmt.indian(row.buyQty.toDouble())} (${String.format(Locale.US, "%.2f", if (totalQty > 0) row.buyQty * 100.0 / totalQty else 0.0)}%)", Modifier.weight(1f), Green)
            BrokerMetric("Sell Volume", "${Fmt.indian(row.sellQty.toDouble())} (${String.format(Locale.US, "%.2f", if (totalQty > 0) row.sellQty * 100.0 / totalQty else 0.0)}%)", Modifier.weight(1f), Red)
        }
    }
}

@Composable
private fun BrokerMetric(label: String, value: String, modifier: Modifier = Modifier, tone: Color = DarkText) {
    Column(modifier) {
        Text(label, fontSize = 10.sp, color = Color(0xFF526266))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tone, maxLines = 1)
    }
}

@Composable
private fun BrokerCompactRow(row: BrokerAgg, totalQty: Long, mode: Int) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(CardWhite).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("${row.id} · ${row.name}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Buy ${Fmt.indian(row.buyQty.toDouble())} · Sell ${Fmt.indian(row.sellQty.toDouble())}",
                fontSize = 10.sp,
                color = GrayText,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                when (mode) {
                    1 -> Fmt.indian(row.buyQty.toDouble())
                    2 -> Fmt.indian(row.sellQty.toDouble())
                    else -> Fmt.indian(row.holdQty.toDouble())
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = DarkText,
            )
            Text("Rs " + shortMoney(if (mode == 2) row.sellAmount else row.holdAmount), fontSize = 10.sp, color = GrayText)
        }
    }
}

@Composable
private fun BrokerTableHeader() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).background(HeaderBg).padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Text("BROKER", Modifier.weight(1.5f), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("HOLD QTY", Modifier.weight(0.8f), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.End)
        Text("HOLD AMT", Modifier.weight(0.9f), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.End)
        Text("BUY", Modifier.weight(0.7f), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.End)
        Text("SELL", Modifier.weight(0.7f), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.End)
    }
}

@Composable
private fun BrokerTableRow(row: BrokerAgg, totalQty: Long) {
    Row(
        Modifier.fillMaxWidth().background(CardWhite).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${row.id} ${row.name}", Modifier.weight(1.5f), fontSize = 9.sp, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(Fmt.indian(row.holdQty.toDouble()), Modifier.weight(0.8f), fontSize = 9.sp, color = DarkText, textAlign = TextAlign.End)
        Text(shortMoney(row.holdAmount), Modifier.weight(0.9f), fontSize = 9.sp, color = DarkText, textAlign = TextAlign.End)
        Text(Fmt.indian(row.buyQty.toDouble()), Modifier.weight(0.7f), fontSize = 9.sp, color = Green, textAlign = TextAlign.End)
        Text(Fmt.indian(row.sellQty.toDouble()), Modifier.weight(0.7f), fontSize = 9.sp, color = Red, textAlign = TextAlign.End)
    }
}

// ---------------------------------------------------------------------------
// 5. Price History
// ---------------------------------------------------------------------------

@Composable
fun PriceHistoryTab(app: AppData, stock: Stock) {
    val fetched = remember(stock.symbol) { app.stockDetails.priceHistory(stock.symbol) }
    val derived = remember(stock.symbol) { deriveHistory(app, stock.symbol) }
    val all = if (fetched.isNotEmpty()) fetched else derived
    var dateFilter by rememberSaveable(stock.symbol) { mutableStateOf("") }
    var showDate by remember { mutableStateOf(false) }
    var newestFirst by rememberSaveable(stock.symbol) { mutableStateOf(true) }
    val rows = remember(all, dateFilter, newestFirst) {
        all.filter { dateFilter.isBlank() || it.date.take(10) == dateFilter }
            .sortedBy { it.date }
            .let { if (newestFirst) it.reversed() else it }
    }
    Column(Modifier.fillMaxSize().background(HeaderBg)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(42.dp)
                    .border(1.dp, Color(0xFF9DB3B3), RoundedCornerShape(6.dp))
                    .clickable { showDate = true }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (dateFilter.isBlank()) "Select Date" else Fmt.historyDate(dateFilter),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Box(
                Modifier
                    .weight(0.75f)
                    .height(42.dp)
                    .border(1.dp, Color(0xFF9DB3B3), RoundedCornerShape(6.dp))
                    .clickable { dateFilter = "" }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Reset", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
            }
            Box(
                Modifier
                    .size(42.dp)
                    .border(1.dp, Color(0xFF9DB3B3), RoundedCornerShape(6.dp))
                    .clickable { newestFirst = !newestFirst },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Tune, contentDescription = "Sort price history", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        if (fetched.isEmpty() && derived.isNotEmpty()) {
            Text(
                "Estimated from bundled candles · exact turnover is not bundled for this symbol",
                Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                fontSize = 10.sp,
                color = GrayText,
            )
        }
        if (rows.isEmpty()) {
            TabEmpty("No price history for ${stock.symbol}", "No daily rows match the selected date.")
            return@Column
        }
        LazyColumn(Modifier.weight(1f)) {
            item { PriceHistoryHeader() }
            items(rows, key = { it.date + it.close }) { row ->
                PriceHistoryRow(row)
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
    if (showDate) {
        DetailDateDialog(
            title = "Select Date",
            initial = dateFilter.ifBlank { all.firstOrNull()?.date?.take(10).orEmpty() },
            hint = all.firstOrNull()?.date?.take(10).orEmpty(),
            onDismiss = { showDate = false },
            onApply = {
                dateFilter = it
                showDate = false
            },
        )
    }
}

private fun deriveHistory(app: AppData, symbol: String): List<DailyPrice> {
    val candles = app.tools.candles(symbol)
    if (candles.isEmpty()) return emptyList()
    val out = ArrayList<DailyPrice>()
    for (i in candles.indices.reversed()) {
        val c = candles[i]
        val prev = candles.getOrNull(i - 1)?.close ?: c.open
        val pct = if (prev > 0) (c.close - prev) / prev * 100.0 else 0.0
        val date = java.time.Instant.ofEpochSecond(c.time).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()
        out.add(
            DailyPrice(
                date = date,
                open = c.open,
                high = c.high,
                low = c.low,
                close = c.close,
                volume = c.volume,
                changePercent = pct,
                turnover = c.close * c.volume,
                transactions = 0,
                averageTradedPrice = c.close,
            )
        )
    }
    return out
}

@Composable
private fun PriceHistoryHeader() {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF7D8E8E)).padding(horizontal = 9.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("DATE", Modifier.weight(1.05f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("VOLUME", Modifier.weight(0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("CH%", Modifier.weight(0.6f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("CLOSE", Modifier.weight(0.8f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("TURNOVER", Modifier.weight(1.05f), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.End)
    }
}

@Composable
private fun PriceHistoryRow(row: DailyPrice) {
    val up = row.changePercent >= 0
    Column {
    Row(
        Modifier.fillMaxWidth().background(if (up) Color(0xFF1B9C43) else Color(0xFFD64545)).padding(horizontal = 9.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            Fmt.historyDate(row.date),
            Modifier.weight(1.05f),
            fontSize = 12.sp,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(Fmt.num(row.volume.toDouble(), 0), Modifier.weight(0.85f), fontSize = 12.sp, color = Color.White)
        Text(plainNoGroup(row.changePercent, 2), Modifier.weight(0.6f), fontSize = 12.sp, color = Color.White)
        Text("Rs " + Fmt.trim(row.close, 2), Modifier.weight(0.8f), fontSize = 12.sp, color = Color.White, maxLines = 1)
        Text(cr(row.turnover), Modifier.weight(1.05f), fontSize = 12.sp, color = Color.White, textAlign = TextAlign.End, maxLines = 1)
    }
        Box(Modifier.fillMaxWidth().height(2.dp).background(HeaderBg))
    }
}

private fun cr(v: Double): String = when {
    kotlin.math.abs(v) >= 10_000_000 -> String.format(Locale.US, "%.2f Cr", v / 10_000_000.0)
    kotlin.math.abs(v) >= 100_000 -> String.format(Locale.US, "%.2f L", v / 100_000.0)
    else -> Fmt.num(v, 0)
}

// ---------------------------------------------------------------------------
// 6. Fundamentals
// ---------------------------------------------------------------------------

private enum class MetricKind { MONEY, NUMBER, PERCENT }

private data class FundamentalMetric(val key: String, val label: String, val kind: MetricKind)

private val PrimaryMetrics = listOf(
    FundamentalMetric("base_rate", "Base Rate", MetricKind.NUMBER),
    FundamentalMetric("capital_fund_to_rwa", "RWA", MetricKind.NUMBER),
    FundamentalMetric("cash", "Cash", MetricKind.MONEY),
    FundamentalMetric("cd_ratio", "CD Ratio", MetricKind.NUMBER),
    FundamentalMetric("cost_of_fund", "Cost of Fund", MetricKind.NUMBER),
    FundamentalMetric("deposit", "Deposit", MetricKind.MONEY),
    FundamentalMetric("distributable_profit", "Distributable Profit", MetricKind.MONEY),
    FundamentalMetric("dps", "Distributable EPS", MetricKind.NUMBER),
    FundamentalMetric("dps_pe", "Distributable Profit PE", MetricKind.NUMBER),
    FundamentalMetric("eps", "EPS (Reported)", MetricKind.NUMBER),
    FundamentalMetric("eps_a", "EPS (Annualized)", MetricKind.NUMBER),
)

private val ExpandedMetrics = PrimaryMetrics + listOf(
    FundamentalMetric("net_worth", "Net Worth", MetricKind.NUMBER),
    FundamentalMetric("roe", "ROE", MetricKind.PERCENT),
    FundamentalMetric("roa", "ROA", MetricKind.PERCENT),
    FundamentalMetric("net_profit", "Net Profit", MetricKind.MONEY),
    FundamentalMetric("operating_profit", "Operating Profit", MetricKind.MONEY),
    FundamentalMetric("net_dps_profit", "Net Distributable Profit", MetricKind.MONEY),
    FundamentalMetric("paidup_capital", "Paid-up Capital", MetricKind.MONEY),
    FundamentalMetric("reserve", "Reserve", MetricKind.MONEY),
    FundamentalMetric("reserve_surplus", "Reserve & Surplus", MetricKind.MONEY),
    FundamentalMetric("retained_earning", "Retained Earnings", MetricKind.MONEY),
    FundamentalMetric("total_equity", "Total Equity", MetricKind.MONEY),
    FundamentalMetric("total_assets", "Total Assets", MetricKind.MONEY),
    FundamentalMetric("total_liabilities", "Total Liabilities", MetricKind.MONEY),
    FundamentalMetric("loan", "Loan", MetricKind.MONEY),
    FundamentalMetric("loan_and_advance_bfi", "Loan & Advance BFI", MetricKind.MONEY),
    FundamentalMetric("npl", "NPL", MetricKind.PERCENT),
    FundamentalMetric("interest_spread", "Interest Spread", MetricKind.NUMBER),
    FundamentalMetric("net_interest_income", "Net Interest Income", MetricKind.MONEY),
    FundamentalMetric("net_fee_commission_income", "Net Fee Commission Income", MetricKind.MONEY),
    FundamentalMetric("share_premium", "Share Premium", MetricKind.MONEY),
)

@Composable
fun FundamentalsTab(app: AppData, stock: Stock) {
    val quarters = remember(stock.symbol) { app.stockDetails.fundamentals(stock.symbol) }
    var selected by rememberSaveable(stock.symbol) { mutableIntStateOf(0) }
    var expanded by rememberSaveable(stock.symbol) { mutableStateOf(false) }
    if (quarters.isEmpty()) {
        TabEmpty(
            "Sorry! No data Available",
            "Fundamental reports are not bundled for ${stock.symbol}.",
        )
        return
    }
    val current = quarters.getOrNull(selected) ?: quarters.first()
    val previous = quarters.getOrNull(selected + 1)
    val metrics = if (expanded) ExpandedMetrics else PrimaryMetrics
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(HeaderBg).padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("METRIC", Modifier.weight(1.45f), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("CURRENT", Modifier.weight(0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.End)
            Text("CHANGE", Modifier.weight(0.95f), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
            Text("PREV", Modifier.weight(0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.End)
        }
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(metrics, key = { _, m -> m.key }) { index, metric ->
                val cur = current.values[metric.key]
                val prev = previous?.values?.get(metric.key)
                FundamentalRow(index, metric, cur, prev)
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        Row(
            Modifier.fillMaxWidth().background(HeaderBg).padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                quarters.forEachIndexed { i, q ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(23.dp))
                            .background(if (i == selected) Color(0xFF2E7D7B) else Color.Transparent)
                            .clickable { selected = i }
                            .padding(horizontal = 17.dp, vertical = 12.dp)
                    ) {
                        Text(
                            q.label,
                            fontSize = 12.sp,
                            fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (i == selected) Color.White else Color.White.copy(alpha = 0.58f),
                        )
                    }
                }
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(23.dp))
                    .background(Color(0xFF2E7D7B))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 13.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (expanded) "View Less" else "View More", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun FundamentalRow(index: Int, metric: FundamentalMetric, cur: Double?, prev: Double?) {
    val change = if (cur != null && prev != null && prev != 0.0) (cur - prev) / kotlin.math.abs(prev) * 100.0 else null
    Row(
        Modifier.fillMaxWidth().background(if (index % 2 == 0) Color(0xFFEDEFEF) else Color(0xFFDDE2E2)).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            metric.label,
            Modifier.weight(1.45f),
            fontSize = 12.sp,
            color = Color(0xFF37474B),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            cur?.let { metricValue(metric.kind, it) } ?: "—",
            Modifier.weight(0.8f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = DarkText,
            textAlign = TextAlign.End,
            maxLines = 2,
        )
        Box(Modifier.weight(0.95f), contentAlignment = Alignment.Center) {
            if (change == null) {
                Text("—", fontSize = 10.sp, color = GrayText)
            } else {
                val up = change >= 0
                Row(
                    Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (up) Color(0xFFD9F0DF) else Color(0xFFFBE0DE))
                        .padding(horizontal = 5.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        contentDescription = null,
                        tint = if (up) Color(0xFF2E9E67) else Color(0xFFC7514A),
                        modifier = Modifier.size(10.dp),
                    )
                    Spacer(Modifier.width(1.dp))
                    Text(
                        String.format(Locale.US, "%+.1f%%", change),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (up) Color(0xFF2E9E67) else Color(0xFFC7514A),
                    )
                }
            }
        }
        Text(
            prev?.let { metricValue(metric.kind, it) } ?: "—",
            Modifier.weight(0.8f),
            fontSize = 12.sp,
            color = DarkText,
            textAlign = TextAlign.End,
            maxLines = 2,
        )
    }
}

private fun metricValue(kind: MetricKind, v: Double): String = when (kind) {
    MetricKind.MONEY -> Fmt.nepaliMoney(v)
    MetricKind.PERCENT, MetricKind.NUMBER -> Fmt.trim(v, 2)
}

// ---------------------------------------------------------------------------
// 7. Compare Stocks — delegates to CompareTable (CompareStocks.kt), the
// same component as the standalone Services > Compare Stocks screen,
// prefilled with this stock on the left like the original.
// ---------------------------------------------------------------------------

@Composable
fun CompareStocksTab(app: AppData, stock: Stock) {
    CompareTable(app, initialLeft = stock.symbol)
}

// ---------------------------------------------------------------------------
// 8. Dividends
// ---------------------------------------------------------------------------

@Composable
fun DividendsTab(app: AppData, stock: Stock) {
    val all = remember(stock.symbol) {
        app.tools.dividends.filter { it.symbol == stock.symbol }.sortedByDescending { it.fiscalYear }
    }
    if (all.isEmpty()) {
        TabEmpty("No dividend history for ${stock.symbol}", "Dividend disclosures will appear here when available.")
        return
    }
    val highest = all.maxOf { it.total }
    val average = all.sumOf { it.total } / all.size
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(CardWhite)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 13.dp)) {
                        DividendStat("Highest", plainNoGroup(highest, 2) + "%", Icons.Outlined.TrendingUp, Modifier.weight(1f), chevron = true)
                        DividerLine()
                        DividendStat("Average", plainNoGroup(average, 2) + "%", Icons.Outlined.BarChart, Modifier.weight(1f))
                        DividerLine()
                        DividendStat("Total payouts", all.size.toString(), Icons.Outlined.History, Modifier.weight(1f))
                    }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(Color(0xFFE9EDED)))
                    Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Dividend history", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.weight(1f))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(DivBonus))
                                Spacer(Modifier.width(5.dp))
                                Text("Bonus", fontSize = 12.sp, color = DarkText)
                                Spacer(Modifier.width(12.dp))
                                Box(Modifier.size(10.dp).clip(CircleShape).background(DivCash))
                                Spacer(Modifier.width(5.dp))
                                Text("Cash", fontSize = 12.sp, color = DarkText)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        DividendBarChart(all.take(6).reversed())
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
            items(all, key = { it.fiscalYear + it.total }) { item ->
                DividendHistoryCard(item)
                Spacer(Modifier.height(7.dp))
            }
            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun DividendStat(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    chevron: Boolean = false,
) {
    Column(modifier.padding(start = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Color(0xFF3D8B92), modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 14.sp, color = Color(0xFF37474B))
            if (chevron) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = Color(0xFF7A8688), modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DarkText)
    }
}

private val DivBonus = Color(0xFF478E94)
private val DivCash = Color(0xFFD08842)

@Composable
private fun DividerLine() {
    Box(Modifier.width(1.dp).height(44.dp).background(Color(0xFFE2E8E8)))
}

@Composable
private fun DividendBarChart(rows: List<DividendItem>) {
    val maxValue = max(1.0, rows.maxOfOrNull { it.total } ?: 1.0)
    BoxWithConstraints(Modifier.fillMaxWidth().height(118.dp).clipToBounds()) {
        val slot = maxWidth / 5.65f
        Row(
            Modifier.offset(x = -slot * 0.15f).height(118.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            rows.forEachIndexed { rowIndex, item ->
                val totalH = (52.0 * item.total / maxValue).coerceAtLeast(6.0)
                val cashH = if (item.total > 0) totalH * item.cash / item.total else 0.0
                val bonusH = (totalH - cashH).coerceAtLeast(0.0)
                Column(
                    Modifier.width(slot),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(plainNoGroup(item.total, 2) + "%", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(3.dp))
                    Column(Modifier.width(34.dp).height(totalH.dp).clip(RoundedCornerShape(5.dp))) {
                        if (bonusH > 0.0) Box(Modifier.fillMaxWidth().height(bonusH.dp).background(DivBonus))
                        if (cashH > 0.0) Box(Modifier.fillMaxWidth().height(cashH.dp).background(DivCash))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (rowIndex == 0 && item.fiscalYear.contains('/')) {
                            "'" + item.fiscalYear.substringAfter('/').takeLast(2)
                        } else shortFiscalYear(item.fiscalYear),
                        fontSize = 12.sp,
                        color = GrayText,
                    )
                }
            }
        }
    }
}

private fun shortFiscalYear(fy: String): String {
    val parts = fy.split('/')
    if (parts.size != 2) return fy
    return parts[0].takeLast(2) + "/" + parts[1].takeLast(2)
}

private fun cardFiscalYear(fy: String): String {
    val parts = fy.split('/')
    if (parts.size != 2) return fy
    return parts[0] + "/" + parts[1].takeLast(2)
}

@Composable
private fun DividendHistoryCard(item: DividendItem) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFE2EDED)).padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text("FY ${cardFiscalYear(item.fiscalYear)}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF2C3E40))
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFE9EDED)).padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    if (item.status.isBlank() || item.status.equals("Closed", true)) "Book Closed" else item.status,
                    fontSize = 13.sp,
                    color = Color(0xFF7A8688),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            DividendFigure("Total", plainNoGroup(item.total, 2) + "%", Icons.Outlined.PieChart, Color(0xFF37474B), Modifier.weight(1f))
            DividendFigure("Bonus", plainNoGroup(item.bonus, 2) + "%", null, Color(0xFF3D8B92), Modifier.weight(1f))
            DividendFigure("Cash", plainNoGroup(item.cash, 2) + "%", null, Color(0xFFE39A45), Modifier.weight(1f))
        }
        Spacer(Modifier.height(11.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE2E8E8)))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            DividendDate("Announced", Fmt.dividendDate(item.announcementDate), Modifier.weight(1f), icon = Icons.Outlined.Campaign)
            DividendDate("Book Close", Fmt.dividendDate(item.bookClosureDate), Modifier.weight(1f), icon = Icons.Outlined.EventAvailable)
            DividendDate("Listing", "—", Modifier.weight(0.8f), icon = Icons.Outlined.FormatListBulleted)
        }
    }
}

@Composable
private fun DividendFigure(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    dot: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = dot, modifier = Modifier.size(14.dp))
            } else {
                Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
            }
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 13.sp, color = Color(0xFF37474B))
        }
        Spacer(Modifier.height(5.dp))
        Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = DarkText)
    }
}

@Composable
private fun DividendMini(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, fontSize = 10.sp, color = GrayText)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
    }
}

// ---------------------------------------------------------------------------
// 9-13. Right Share, Seasonality, reports, news and announcements
// ---------------------------------------------------------------------------

@Composable
fun RightShareTab(stock: Stock) {
    TabEmpty(
        "Sorry! No data Available",
        "No right share history is bundled for ${stock.symbol}.",
    )
}

@Composable
fun SeasonalityTab(app: AppData, stock: Stock, open: (Route) -> Unit) {
    val candles = remember(stock.symbol) { app.tools.candles(stock.symbol) }
    val months = remember(candles) { monthReturns(candles) }
    val usable = months.filter { it.years > 0 }
    if (usable.isEmpty()) {
        TabEmpty(
            "Sorry! No data Available",
            "No candle history is bundled for ${stock.symbol}, so its calendar-month profile cannot be derived.",
            action = "Open Seasonality tool",
            onAction = { open(Route.Tool("Seasonality")) },
        )
        return
    }
    val best = usable.maxByOrNull { it.average }
    val worst = usable.minByOrNull { it.average }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        item {
            Text(
                "Average calendar-month returns for ${stock.symbol} derived from bundled daily candles. " +
                    "'Win rate' is the share of months that closed higher — historical, not a forecast.",
                fontSize = 11.sp,
                color = GrayText,
                lineHeight = 15.sp,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SeasonalityTile(
                    "Best month",
                    best?.let { "${monthName(it.month)} ${Fmt.percent(it.average)}%" } ?: "—",
                    Modifier.weight(1f),
                )
                SeasonalityTile(
                    "Worst month",
                    worst?.let { "${monthName(it.month)} ${Fmt.percent(it.average)}%" } ?: "—",
                    Modifier.weight(1f),
                )
            }
        }
        item {
            Column {
                Text("Monthly profile", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${candles.size} candles · ${usable.sumOf { it.years }} monthly observations",
                    fontSize = 11.sp,
                    color = GrayText,
                )
            }
        }
        items(months, key = { it.month }) { row ->
            val positive = row.average >= 0
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(CardWhite)
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(monthName(row.month), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.width(40.dp))
                Box(
                    Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFF0F2F3))
                ) {
                    val fraction = (kotlin.math.abs(row.average) / 12.0).coerceIn(0.0, 1.0).toFloat()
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

@Composable
private fun SeasonalityTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(9.dp)).background(CardWhite).padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, fontSize = 11.sp, color = GrayText)
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
    }
}

@Composable
fun FinancialReportsTab(app: AppData, stock: Stock, open: (Route) -> Unit = {}) {
    ArticleListTab(
        items = app.stockDetails.financialReports(stock.symbol),
        emptyTitle = "No financial reports for ${stock.symbol}",
        emptySubtitle = "Financial report filings will appear here when available.",
        icon = Icons.Outlined.Description,
        showThumbnail = false,
    )
}

@Composable
fun CompanyNewsTab(app: AppData, stock: Stock, open: (Route) -> Unit = {}) {
    var liveItems by androidx.compose.runtime.remember(stock.symbol) {
        androidx.compose.runtime.mutableStateOf<List<ArticleItem>?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(stock.symbol) {
        runCatching {
            val official = PublicData.fetchNepseCompanyNews()
                .filter { it.title.contains("[${stock.symbol}]") || it.title.contains(stock.symbol, true) }
            if (official.isNotEmpty()) {
                liveItems = official.map { n ->
                    ArticleItem(
                        title = n.title, url = n.launchUrl,
                        thumbnailUrl = n.imageUrl, overview = n.description,
                        date = n.createdDate,
                    )
                }
            }
        }
        runCatching {
            val fetched = PublicData.fetchGoogleNews("${stock.symbol} ${stock.name}")
            if (fetched.isNotEmpty()) {
                val googleItems = fetched.map { n ->
                    ArticleItem(
                        title = n.title, url = n.launchUrl,
                        thumbnailUrl = n.imageUrl, overview = n.description,
                        date = n.createdDate,
                    )
                }
                liveItems = ((liveItems ?: emptyList()) + googleItems).distinctBy { it.title }
            }
        }
    }
    ArticleListTab(
        items = liveItems ?: app.stockDetails.companyNews(stock.symbol),
        emptyTitle = "No company news for ${stock.symbol}",
        emptySubtitle = "Company-specific news will appear here when available.",
        icon = Icons.Outlined.Newspaper,
        showThumbnail = true,
    )
}

@Composable
fun AnnouncementsTab(app: AppData, stock: Stock, open: (Route) -> Unit = {}) {
    ArticleListTab(
        items = app.stockDetails.announcements(stock.symbol),
        emptyTitle = "No announcements for ${stock.symbol}",
        emptySubtitle = "Company announcements will appear here when available.",
        icon = Icons.Outlined.Description,
        showThumbnail = true,
        announcementStyle = true,
    )
}

@Composable
private fun ArticleListTab(
    items: List<ArticleItem>,
    emptyTitle: String,
    emptySubtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    showThumbnail: Boolean,
    announcementStyle: Boolean = false,
    open: (Route) -> Unit = {},
) {
    val context = LocalContext.current
    if (items.isEmpty()) {
        TabEmpty(emptyTitle, emptySubtitle)
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items(items, key = { it.url + it.title }) { item ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(CardWhite)
                    .clickable {
                        open(
                            Route.Article(
                                url = item.url,
                                title = item.title,
                                source = if (announcementStyle) "Announcement" else "Company News",
                                date = item.date,
                                fallback = item.overview,
                            ),
                        )
                    }
                    .padding(10.dp),
            ) {
                if (showThumbnail && announcementStyle) {
                    if (item.thumbnailUrl.isNotBlank()) {
                        SubcomposeAsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 56.dp, height = 48.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFEDEFF0)),
                            error = {
                                AssetImage("news_default.jpeg", Modifier.fillMaxSize())
                            },
                        )
                    } else {
                        AssetImage(
                            "news_default.jpeg",
                            Modifier.size(width = 56.dp, height = 48.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                } else if (showThumbnail) {
                    if (item.thumbnailUrl.isNotBlank()) {
                        SubcomposeAsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 86.dp, height = 66.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFEDEFF0)),
                            error = {
                                AssetImage("news_default.jpeg", Modifier.fillMaxSize())
                            },
                        )
                    } else {
                        AssetImage(
                            "news_default.jpeg",
                            Modifier.size(width = 86.dp, height = 66.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (announcementStyle) {
                        Text(item.title, fontSize = 14.sp, color = DarkText, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(3.dp))
                        Text(item.date, fontSize = 12.sp, color = DarkText)
                    } else {
                        Text(item.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (item.overview.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(item.overview, fontSize = 11.sp, color = GrayText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(Fmt.articleDate(item.date), fontSize = 10.sp, color = GrayText)
                    }
                }
                if (!showThumbnail) {
                    Icon(icon, contentDescription = null, tint = Color(0xFF8B9999), modifier = Modifier.size(18.dp))
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

// ---------------------------------------------------------------------------
// Shared small components
// ---------------------------------------------------------------------------

@Composable
private fun TabEmpty(
    title: String,
    subtitle: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().background(AppBg).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AssetImage(
            "no_data.png",
            Modifier.width(230.dp).height(180.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DarkText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, fontSize = 12.sp, color = GrayText, textAlign = TextAlign.Center, lineHeight = 18.sp)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF2E7D7B)).clickable(onClick = onAction)
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(action, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DetailDateDialog(
    title: String,
    initial: String,
    hint: String,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial.take(10)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("Enter a date as YYYY-MM-DD.", fontSize = 12.sp, color = GrayText)
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().height(44.dp).border(1.dp, Color(0xFFB8C6C6), RoundedCornerShape(6.dp)).padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = DarkText),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (hint.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Bundled session: $hint", fontSize = 11.sp, color = GrayText)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(text.trim()) }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
