package com.anepse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// ---------------------------------------------------------------------------
// Share News
// ---------------------------------------------------------------------------

@Composable
fun NewsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(tab) {
                when (tab) {
                    3 -> runCatching {
                        val items = PublicData.fetchGoogleNews()
                        if (items.isNotEmpty()) {
                            app.news = (items + app.news).distinctBy { it.title }.sortedByDescending { it.createdDate }
                        }
                    }
                    4 -> runCatching {
                        val items = PublicData.fetchMerolagani()
                        if (items.isNotEmpty()) {
                            app.news = (items + app.news).distinctBy { it.title }.sortedByDescending { it.createdDate }
                        }
                    }
                    5 -> runCatching {
                        val company = PublicData.fetchNepseCompanyNews()
                        val alerts = PublicData.fetchNepseAlerts()
                        val items = company + alerts
                        if (items.isNotEmpty()) {
                            app.news = (items + app.news).distinctBy { it.title }.sortedByDescending { it.createdDate }
                        }
                    }
                }
            }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        Column(Modifier.fillMaxWidth().background(HeaderBg).statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(54.dp)) {
                IconButton(onClick = back, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    "Share News",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            DarkTabs(listOf("Latest News", "Artha Kendra", "Artha Sansar", "Google", "Merolagani", "NEPSE"), tab, weights = listOf(1.2f, 1f, 1f, 0.8f, 0.95f, 0.85f), fontSize = 13) { tab = it }
            Spacer(Modifier.height(6.dp))
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val filtered = when (tab) {
                1 -> app.news.filter { it.vendor == "artha-kendra" }
                2 -> app.news.filter { it.vendor == "artha-sansar" }
                3 -> app.news.filter { it.vendor == "google-news" }
                4 -> app.news.filter { it.vendor == "merolagani" }
                5 -> app.news.filter { it.vendor == "nepse" }
                else -> app.news
            }
            itemsIndexed(filtered) { index, item ->
                NewsCard(item, hero = index == 0, open = open)
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

internal fun shareNewsItem(context: android.content.Context, item: NewsItem) {
    val text = buildString {
        append(item.title)
        if (item.description.isNotBlank()) { append("\n\n"); append(item.description) }
        if (item.launchUrl.isNotBlank()) { append("\n\n"); append(item.launchUrl) }
    }
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, text)
        putExtra(android.content.Intent.EXTRA_SUBJECT, item.title)
    }
    runCatching { context.startActivity(android.content.Intent.createChooser(intent, "Share")) }
}

@Composable
private fun NewsCard(item: NewsItem, hero: Boolean, open: (Route) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .clickable {
                open(
                    Route.Article(
                        url = item.launchUrl,
                        title = item.title,
                        source = item.sourceLabel,
                        date = item.createdDate,
                        fallback = item.description,
                    ),
                )
            }
    ) {
        if (hero) {
            Box {
                NewsImage(item.imageUrl, Modifier.fillMaxWidth().height(218.dp))
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(RedChip)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("PREMIUM", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
            }
            Column(Modifier.padding(12.dp)) {
                Text(
                    item.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = DarkText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    item.description,
                    fontSize = 13.sp,
                    color = GrayText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                NewsMeta(item)
            }
        } else {
            Row(Modifier.padding(10.dp)) {
                NewsImage(
                    item.imageUrl,
                    Modifier
                        .size(width = 118.dp, height = 96.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = DarkText,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.description,
                        fontSize = 11.sp,
                        color = GrayText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    NewsMeta(item, compact = true)
                }
            }
        }
        NewsEngageRow(item, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp))
    }
}

@Composable
private fun NewsImage(url: String, modifier: Modifier) {
    SubcomposeAsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.background(Color(0xFFEDEFF0)),
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Newspaper, null, tint = Color(0xFFB6BEC2), modifier = Modifier.size(36.dp))
            }
        },
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Image, null, tint = Color(0xFFD6DCDE), modifier = Modifier.size(36.dp))
            }
        },
    )
}

@Composable
private fun NewsMeta(item: NewsItem, compact: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            Fmt.ago(item.createdDate),
            fontSize = if (compact) 10.sp else 12.sp,
            color = Color(0xFF98A2A6),
        )
        Text("  |  ", fontSize = if (compact) 10.sp else 12.sp, color = Color(0xFFC2C9CC))
        Box(
            Modifier
                .size(if (compact) 14.dp else 18.dp)
                .clip(CircleShape)
                .background(Color(0xFFD93025)),
            contentAlignment = Alignment.Center,
        ) {
            Text(item.sourceLabel.take(1).uppercase(), color = Color.White, fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(4.dp))
        Text(
            item.sourceLabel,
            fontSize = if (compact) 10.sp else 12.sp,
            color = DarkText.copy(alpha = 0.75f),
            maxLines = 1,
        )
    }
}

@Composable
private fun NewsEngageRow(item: NewsItem, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var liked by androidx.compose.runtime.remember(item.id) { androidx.compose.runtime.mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EngageButton(
            Icons.Outlined.ThumbUp,
            (item.reactionCount + if (liked) 1 else 0).toString(),
            Modifier.weight(1f),
        ) { liked = !liked }
        EngageButton(Icons.Outlined.ChatBubbleOutline, item.commentCount.toString(), Modifier.weight(1f)) {
            if (item.launchUrl.isNotBlank()) openWebUrl(context, item.launchUrl)
        }
        EngageButton(Icons.Outlined.Share, "", Modifier.weight(1f)) { shareNewsItem(context, item) }
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(0xFF1D9BF0))
                .clickable { shareNewsItem(context, item) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Send, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun EngageButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    Row(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(Color(0xFFF0F2F3))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFF9AA6AA), modifier = Modifier.size(18.dp))
        if (label.isNotEmpty() && label != "0") {
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText)
        }
    }
}

// ---------------------------------------------------------------------------
// Stock search
// ---------------------------------------------------------------------------

@Composable
fun SearchScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val query = SearchState.query
    val results = remember(query) {
        if (query.isBlank()) {
            app.stocks.sortedBy { it.symbol }
        } else {
            app.stocks.filter {
                it.symbol.contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true)
            }
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        Column(Modifier.fillMaxWidth().background(HeaderBg).statusBarsPadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = back) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { SearchState.query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 19.sp, fontFamily = Outfit),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {}),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus)
                        .padding(horizontal = 10.dp),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) {
                                Text("Search Stock", color = Color.White.copy(alpha = 0.45f), fontSize = 19.sp)
                            }
                            inner()
                        }
                    },
                )
                IconButton(onClick = { SearchState.query = "" }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear", tint = Color.White)
                }
            }
        }
        LazyColumn(Modifier.weight(1f).background(AppBg)) {
            items(results, key = { it.symbol }) { stock ->
                StockRow(stock, onClick = { open(Route.StockDetail(stock.symbol)) })
                Box(Modifier.fillMaxWidth().height(1.5.dp).background(CardWhite))
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Stock detail
// ---------------------------------------------------------------------------

@Composable
fun StockDetailScreen(app: AppData, symbol: String, back: () -> Unit, open: (Route) -> Unit, initialTab: Int = 0) {
    val stock = app.stock(symbol)
    if (stock == null) {
        Column(Modifier.fillMaxSize().background(AppBg)) {
            AnepseTopBar("Stock", onBack = back)
            EmptyState("Stock not found", "Return to search and try again")
        }
        return
    }
    var tab by rememberSaveable(symbol, initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 12)) }
    androidx.compose.runtime.LaunchedEffect(symbol) {
        NepseSync.refreshSymbol(app, symbol)
    }
    val inWatchlist = WatchlistStore.contains(stock.symbol)

    Column(Modifier.fillMaxSize().background(AppBg)) {
        StockDetailTopBar(
            stock = stock,
            onBack = back,
            onWatchlist = { WatchlistStore.toggle(stock.symbol) },
            inWatchlist = inWatchlist,
        )
        Column(Modifier.fillMaxWidth().background(HeaderBg)) {
            StockDetailTabBar(tab) { tab = it }
        }
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> StockInfoTab(app, stock, open)
                1 -> MarketDepthTab(app, stock) { tab = 3 }
                2 -> FloorsheetTab(app, stock, open)
                3 -> BrokerAnalysisTab(app, stock, open)
                4 -> PriceHistoryTab(app, stock)
                5 -> FundamentalsTab(app, stock)
                6 -> CompareStocksTab(app, stock)
                7 -> DividendsTab(app, stock)
                8 -> RightShareTab(stock)
                9 -> SeasonalityTab(app, stock, open)
                10 -> FinancialReportsTab(app, stock, open)
                11 -> CompanyNewsTab(app, stock, open)
                else -> AnnouncementsTab(app, stock, open)
            }
        }
    }
}

@Composable
internal fun StockInfoCard(stock: Stock) {
    val up = stock.change >= 0
    val tone = if (up) Green else Red
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF8E8E4))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StockLogo(stock.iconUrl, 54.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "${stock.name} (${stock.symbol})",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DarkText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(stock.sector, bg = Color(0xFF6E66B8), fontSize = 12, horizontal = 8.dp, vertical = 3.dp)
                    Chip(
                        when {
                            stock.marketCap >= 100_000_000_000 -> "High Cap"
                            stock.marketCap >= 10_000_000_000 -> "Mid Cap"
                            else -> "Low Cap"
                        },
                        bg = Color(0xFF14B8D8),
                        fontSize = 12,
                        horizontal = 8.dp,
                        vertical = 3.dp,
                    )
                    Chip("Active", bg = Color(0xFF4CAF50), fontSize = 12, horizontal = 8.dp, vertical = 3.dp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1.3f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rs ${Fmt.num(stock.ltp, 1)}", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = tone)
                    if (stock.change != 0.0) {
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                            contentDescription = null,
                            tint = tone,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Text(
                    "${if (up) "+" else ""}${Fmt.trim(stock.change, 2)} (${Fmt.num(stock.changePercent, 2)}%)",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tone,
                )
            }
            Metric("Turnover", Fmt.compactMoney(stock.turnover), Modifier.weight(1f))
            Metric("Open", "${Fmt.num(stock.open, 1)} (${signedPercent(stock.openChange(stock))})", Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            Metric("Last Traded Time", Fmt.stockTime(stock.lastUpdatedTime).ifBlank { "—" }, Modifier.weight(1.25f))
            Metric("Traded QTY.", Fmt.num(stock.volume.toDouble(), 0), Modifier.weight(1f))
            Metric("High", "${Fmt.num(stock.high, 1)} (${signedPercent(highChange(stock))})", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            Metric("P. Close", Fmt.num(stock.previousClose, 1), Modifier.weight(1.25f))
            Metric("Trades", Fmt.num(stock.transactions.toDouble(), 0), Modifier.weight(1f))
            Metric("Low", "${Fmt.num(stock.low, 1)} (${signedPercent(lowChange(stock))})", Modifier.weight(1f))
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 5.dp, horizontal = 2.dp)) {
        Text(label, fontSize = 13.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = DarkText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Stock.openChange(stock: Stock): Double =
    if (stock.previousClose > 0) (stock.open - stock.previousClose) / stock.previousClose * 100.0 else 0.0

private fun highChange(stock: Stock): Double =
    if (stock.previousClose > 0) (stock.high - stock.previousClose) / stock.previousClose * 100.0 else 0.0

private fun lowChange(stock: Stock): Double =
    if (stock.previousClose > 0) (stock.low - stock.previousClose) / stock.previousClose * 100.0 else 0.0

private fun signedPercent(v: Double): String =
    (if (v > 0) "+" else "") + Fmt.num(v, 2) + "%"

@Composable
internal fun PriceChartCard(app: AppData, stock: Stock, open: (Route) -> Unit) {
    var candle by remember { mutableStateOf(false) }
    var timeframe by rememberSaveable { mutableIntStateOf(0) }
    var scrubbed by remember { mutableStateOf<Candle?>(null) }
    val daily = remember(stock.symbol, app.tools.candleOverrides[stock.symbol]) { app.tools.candles(stock.symbol) }
    val intraday = remember(stock.symbol, app.tools.intradayOverrides[stock.symbol]) { app.tools.intraday(stock.symbol) }
    val candles = remember(daily, intraday, timeframe) { rangeCandles(daily, intraday, timeframe) }
    val last = candles.lastOrNull()
    val first = candles.firstOrNull()
    val change = if (last != null && first != null) {
        val base = first.open.takeIf { it > 0 } ?: first.close
        last.close - base
    } else 0.0
    val changePct = if (last != null && first != null) {
        val base = first.open.takeIf { it > 0 } ?: first.close
        if (base != 0.0) (last.close - base) / base * 100.0 else 0.0
    } else 0.0
    val up = change >= 0
    val line = if (up) Green else Red
    val fill = if (up) Color(0x4D6DBC70) else Color(0x59FC5857)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(top = 10.dp, bottom = 12.dp)
    ) {
        Box(Modifier.fillMaxWidth()) {
            if (candles.isNotEmpty()) {
                PriceChart(
                    candles = candles,
                    mode = if (candle) ChartMode.Candle else ChartMode.Line,
                    lineColor = line,
                    fillColor = fill,
                    showVolume = false,
                    modifier = Modifier.fillMaxWidth().height(240.dp).padding(top = 4.dp),
                    onScrub = { scrubbed = it },
                )
            } else {
                Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
                    EmptyState("No chart data", "Bundled daily candles are not available for ${stock.symbol}.")
                }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(end = 10.dp, top = 6.dp)) {
                SegmentPill(listOf("Line", "Candle"), if (candle) 1 else 0, onSelect = { candle = it == 1 })
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            chartRanges.forEachIndexed { i, f ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(37.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (i == timeframe) HeaderBg else Color(0xFFE8EFF0))
                        .clickable { timeframe = i },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        f,
                        color = if (i == timeframe) Color.White else Color(0xFF5A6C6E),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .height(50.dp)
                .clip(RoundedCornerShape(25.dp))
                .background(Color(0xFF2E7D7B))
                .clickable { open(Route.Chart(stock.symbol)) },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.CandlestickChart,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text("View Advanced Chart", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun KeyStatsCard(stock: Stock) {
    val stats = listOf(
        "Market Cap" to Fmt.compactMoney(stock.marketCap),
        "52W High" to Fmt.num(stock.fiftyTwoWeekHigh, 1),
        "52W Low" to Fmt.num(stock.fiftyTwoWeekLow, 1),
        "EPS" to Fmt.num(stock.eps, 2),
        "P/E Ratio" to Fmt.num(stock.peRatio, 2),
        "Book Value" to Fmt.num(stock.bookValue, 2),
        "1Y Yield" to Fmt.num(stock.oneYearYield, 2) + "%",
        "Paid-up Capital" to Fmt.compactMoney(stock.paidUpCapital),
        "Listed Shares" to Fmt.num(stock.listedShares.toDouble(), 0),
        "Face Value" to Fmt.num(stock.faceValue, 0),
        "Instrument" to stock.instrumentType.ifBlank { "Equity" },
        "Fiscal Year" to stock.fiscalYear.ifBlank { "—" },
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(14.dp)
    ) {
        Text("Key Statistics", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(8.dp))
        stats.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(label, fontSize = 12.sp, color = GrayText)
                        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AboutCard(stock: Stock) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(14.dp)
    ) {
        Text("About", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(6.dp))
        Text(stock.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
        Spacer(Modifier.height(4.dp))
        Text(
            "${stock.sector.ifBlank { "Listed company" }} • ${stock.instrumentType.ifBlank { "Equity" }} • ${stock.symbol}",
            fontSize = 12.sp,
            color = GrayText,
        )
    }
}

private data class DetailBrokerFlow(
    val id: String,
    val name: String,
    val buyAmount: Double = 0.0,
    val sellAmount: Double = 0.0,
    val contracts: Int = 0,
)

private fun detailBrokerFlows(trades: List<FloorsheetTrade>): List<DetailBrokerFlow> {
    val map = LinkedHashMap<String, DetailBrokerFlow>()
    for (trade in trades) {
        val buyerId = trade.buyerBrokerId.ifBlank { trade.buyerBrokerName }
        val sellerId = trade.sellerBrokerId.ifBlank { trade.sellerBrokerName }
        val buyer = map[buyerId] ?: DetailBrokerFlow(buyerId, trade.buyerBrokerName.ifBlank { "Broker $buyerId" })
        map[buyerId] = buyer.copy(
            buyAmount = buyer.buyAmount + trade.amount,
            contracts = buyer.contracts + 1,
        )
        val seller = map[sellerId] ?: DetailBrokerFlow(sellerId, trade.sellerBrokerName.ifBlank { "Broker $sellerId" })
        map[sellerId] = seller.copy(
            sellAmount = seller.sellAmount + trade.amount,
            contracts = seller.contracts + 1,
        )
    }
    return map.values.toList()
}

@Composable
private fun MarketDepthCard(app: AppData, stock: Stock, open: (Route) -> Unit) {
    val sheet = remember(stock.symbol) { app.tools.floorsheet(stock.symbol) }
    val flows = remember(sheet) { detailBrokerFlows(sheet?.trades.orEmpty()) }
    val buyers = flows.filter { it.buyAmount > 0 }.sortedByDescending { it.buyAmount }.take(6)
    val sellers = flows.filter { it.sellAmount > 0 }.sortedByDescending { it.sellAmount }.take(6)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(14.dp)
    ) {
        Text("Market Depth • ${stock.symbol}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(4.dp))
        Text("Broker-level executed flow from the bundled floorsheet", fontSize = 12.sp, color = GrayText)
        Spacer(Modifier.height(10.dp))
        if (sheet == null) {
            Text(
                "NEPSE does not publish live order-book depth through a public endpoint, and there is no bundled floorsheet for ${stock.symbol}. " +
                    "Open the Market Depth tool to inspect the 31 symbols with a bundled contract feed.",
                fontSize = 12.sp,
                color = GrayText,
                lineHeight = 18.sp,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailStat("Contracts", sheet.totalTrades.toString(), Modifier.weight(1f))
                DetailStat("Quantity", Fmt.compactShares(sheet.totalQty.toDouble()), Modifier.weight(1f))
                DetailStat("Turnover", Fmt.compactMoney(sheet.totalAmount), Modifier.weight(1f))
            }
            Spacer(Modifier.height(11.dp))
            Row(Modifier.fillMaxWidth()) {
                DetailFlowColumn("TOP BUYERS", buyers, buy = true, Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                DetailFlowColumn("TOP SELLERS", sellers, buy = false, Modifier.weight(1f))
            }
            Spacer(Modifier.height(9.dp))
            Text(
                "Executed broker flow, not unexecuted bids and asks. Derived from the latest bundled floorsheet.",
                fontSize = 10.sp,
                color = GrayText,
                lineHeight = 15.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF2E7D7B))
                .clickable { open(Route.Tool("Market Depth|${stock.symbol}")) }
                .padding(11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Open full market depth", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DetailStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFF3F5F6)).padding(horizontal = 8.dp, vertical = 7.dp)) {
        Text(label, fontSize = 9.sp, color = GrayText)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1)
    }
}

@Composable
private fun DetailFlowColumn(
    label: String,
    rows: List<DetailBrokerFlow>,
    buy: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (buy) Green else Red)
        Spacer(Modifier.height(5.dp))
        if (rows.isEmpty()) Text("No contracts", fontSize = 10.sp, color = GrayText)
        rows.forEach { flow ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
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

@Composable
private fun FloorsheetCard(app: AppData, stock: Stock, open: (Route) -> Unit) {
    val sheet = remember(stock.symbol) { app.tools.floorsheet(stock.symbol) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(12.dp)
    ) {
        Text("Floorsheet • ${stock.symbol}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(4.dp))
        Text(
            if (sheet == null) "No bundled contract feed for this symbol"
            else "${sheet.totalTrades} contracts · ${Fmt.compactShares(sheet.totalQty.toDouble())} shares · ${Fmt.compactMoney(sheet.totalAmount)}",
            fontSize = 12.sp,
            color = GrayText,
        )
        Spacer(Modifier.height(10.dp))
        if (sheet == null || sheet.trades.isEmpty()) {
            Text(
                "Public NEPSE floorsheet data is only bundled for a subset of symbols. Open the Floorsheet tool to search the available contracts.",
                fontSize = 12.sp,
                color = GrayText,
                lineHeight = 18.sp,
            )
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(HeaderBg)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text("CONTRACT", Modifier.weight(1.25f), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                Text("QUANTITY", Modifier.weight(0.55f), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                Text("RATE", Modifier.weight(0.5f), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
            sheet.trades.take(30).forEachIndexed { index, trade ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(if (index % 2 == 0) CardWhite else Color(0xFFF7F8F9))
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tradeClock(trade.time), fontSize = 9.sp, color = GrayText, modifier = Modifier.weight(1.25f))
                        Text(trade.quantity.toString(), fontSize = 9.sp, color = DarkText, modifier = Modifier.weight(0.55f))
                        Text(Fmt.trim(trade.rate), fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = DarkText, modifier = Modifier.weight(0.5f))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "B: ${trade.buyerBrokerName.ifBlank { trade.buyerBrokerId }}  →  S: ${trade.sellerBrokerName.ifBlank { trade.sellerBrokerId }}",
                        fontSize = 8.sp,
                        color = Color(0xFF526266),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF2E7D7B))
                .clickable { open(Route.Tool("Floorsheet|${stock.symbol}")) }
                .padding(11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Open full floorsheet", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------------------------------------------------------------------
// Market indices
// ---------------------------------------------------------------------------

@Composable
fun MarketIndicesScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit = {}) {
    var tab by remember { mutableIntStateOf(0) }
    val home = app.home
    Column(Modifier.fillMaxSize().background(AppBg)) {
        Column(Modifier.fillMaxWidth().background(HeaderBg).statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(52.dp)) {
                IconButton(onClick = back, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    "Market Indices",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Text(
                Fmt.indexTime(home.statusTime),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
            )
            DarkTabs(listOf("OVERVIEW", "DETAILED VIEW", "HEAT MAP"), tab, weights = listOf(1f, 1.2f, 1.05f), fontSize = 14) { tab = it }
            Spacer(Modifier.height(6.dp))
        }
        when (tab) {
            0 -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { IndexTable("INDEX", home.indices, open) }
                item { IndexTable("SUB INDEX", home.subIndices, open) }
                item { Spacer(Modifier.height(14.dp)) }
            }
            1 -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                items(home.indices + home.subIndices) { index ->
                    IndexDetailCard(index)
                }
                item { Spacer(Modifier.height(14.dp)) }
            }
            else -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { HeatLegend() }
                items(home.subIndices.chunked(3)) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { index ->
                            HeatTile(index, Modifier.weight(1f))
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    }
}

@Composable
private fun IndexTable(header: String, rows: List<IndexItem>, open: (Route) -> Unit = {}) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF0B3B3E))
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Text(header, Modifier.weight(1.4f), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("CH", Modifier.weight(0.8f), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("CH %", Modifier.weight(0.9f), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("VALUE", Modifier.weight(1f), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
        }
        rows.forEach { index ->
            val bg = if (index.change < 0) Color(0xFFFC5857) else if (index.change > 0) Color(0xFF6DBC70) else Color(0xFF9CA3AF)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(bg)
                    .clickable { open(Route.IndexDetail(index.symbol, index.name)) }
                    .padding(horizontal = 10.dp, vertical = 11.dp)
            ) {
                Text(index.symbol, Modifier.weight(1.4f), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(Fmt.trim(index.change), Modifier.weight(0.8f), color = Color.White, fontSize = 14.sp, maxLines = 1)
                Text(Fmt.trim(index.changePercent), Modifier.weight(0.9f), color = Color.White, fontSize = 14.sp, maxLines = 1)
                Text(Fmt.trim(index.value), Modifier.weight(1f), color = Color.White, fontSize = 14.sp, textAlign = TextAlign.End, maxLines = 1)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.45f)))
        }
    }
}

@Composable
private fun IndexDetailCard(index: IndexItem) {
    val positive = index.change >= 0
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(index.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Text(index.symbol, fontSize = 11.sp, color = GrayText)
            }
            Text(
                Fmt.num(index.value, 2),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = if (positive) Green else Red,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(Fmt.trim(index.change), bg = if (positive) Green else Red, fontSize = 12, horizontal = 8.dp, vertical = 3.dp)
            Chip(Fmt.trim(index.changePercent) + " %", bg = if (positive) Green else Red, fontSize = 12, horizontal = 8.dp, vertical = 3.dp)
        }
    }
}

@Composable
private fun HeatTile(index: IndexItem, modifier: Modifier) {
    val positive = index.change >= 0
    val base = if (positive) Color(0xFF2E9E54) else Color(0xFFE04747)
    val alpha = (0.35f + (kotlin.math.abs(index.changePercent) / 2.0).toFloat().coerceIn(0f, 0.55f))
    Column(
        modifier
            .height(92.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(base.copy(alpha = alpha))
            .padding(9.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(index.symbol, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Column {
            Text(Fmt.trim(index.value), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(
                (if (positive) "+" else "") + Fmt.num(index.changePercent, 2) + "%",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun HeatLegend() {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardWhite)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(Green))
        Spacer(Modifier.width(5.dp))
        Text("Gainers", fontSize = 12.sp, color = GrayText)
        Spacer(Modifier.weight(1f))
        Text("Sector heat map", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
        Spacer(Modifier.weight(1f))
        Text("Losers", fontSize = 12.sp, color = GrayText)
        Spacer(Modifier.width(5.dp))
        Box(Modifier.size(10.dp).clip(CircleShape).background(Red))
    }
}
