package com.anepse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Moving
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.ScatterPlot
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StackedLineChart
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Grass
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.outlined.MonetizationOn
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Upcoming
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage

// ---------------------------------------------------------------------------
// Services hub
// ---------------------------------------------------------------------------

private data class InfoTool(
    val label: String,
    val icon: ImageVector,
    val route: Route,
    val badge: String? = null,
)

private val infoTools = listOf(
    InfoTool("Portfolio", Icons.Outlined.Work, Route.Portfolio),
    InfoTool("Watchlist", Icons.Outlined.Visibility, Route.Watchlist),
    InfoTool("My Notes", Icons.Outlined.StickyNote2, Route.MyNotes),
    InfoTool("Odd Lot Buy/Sell", Icons.Outlined.ReceiptLong, Route.Tool("Odd Lot Buy/Sell")),
    InfoTool("Stock Alerts", Icons.Outlined.NotificationsActive, Route.StockAlerts),
    InfoTool("IPO Result", Icons.Outlined.EmojiEmotions, Route.Tool("IPO Result")),
    InfoTool("My Brokers", Icons.Outlined.Handshake, Route.Tool("My Brokers")),
    InfoTool("Competition", Icons.Outlined.EmojiEvents, Route.Tool("Competition"), "NEW"),
    InfoTool("Live Training", Icons.Outlined.Monitor, Route.Tool("Live Training")),
    InfoTool("Video Courses", Icons.Outlined.Videocam, Route.Tool("Video Courses"), "NEW"),
)

private data class GridTool(val label: String, val icon: ImageVector)

private val nepseTools = listOf(
    GridTool("Market Depth", Icons.Outlined.Groups),
    GridTool("Live Nepse", Icons.Outlined.Work),
    GridTool("Floorsheet", Icons.Outlined.ReceiptLong),
    GridTool("Stock Price", Icons.Outlined.CalendarMonth),
    GridTool("Top Traders", Icons.Outlined.FormatListBulleted),
    GridTool("Top Gainers", Icons.Filled.KeyboardArrowUp),
    GridTool("Top Losers", Icons.Filled.KeyboardArrowDown),
    GridTool("Market Indices", Icons.Outlined.PieChart),
    GridTool("Index Contribution", Icons.Outlined.PieChart),
    GridTool("Sectorwise Summary", Icons.Outlined.Hub),
    GridTool("Datewise Indices", Icons.Outlined.CalendarMonth),
    GridTool("Datewise Market Cap.", Icons.Outlined.CalendarMonth),
    GridTool("Datewise Summary", Icons.Outlined.DateRange),
    GridTool("52 Week High/Low", Icons.Outlined.ShowChart),
    GridTool("Price/Volume Analysis", Icons.Outlined.Insights),
    GridTool("Mutual Funds", Icons.Outlined.Insights),
    GridTool("Bulk Transactions", Icons.Outlined.NotificationsActive),
    GridTool("Listed Stocks", Icons.Outlined.FormatListBulleted),
    GridTool("Gdp vs Nepse", Icons.Outlined.ShowChart),
    GridTool("Top Brokers", Icons.Outlined.Storefront),
    GridTool("Heat Map", Icons.Outlined.GridView),
    GridTool("Price Volume Actions", Icons.Outlined.Bolt),
    GridTool("Technical Analysis", Icons.Outlined.CandlestickChart),
    GridTool("Chart Patterns", Icons.Outlined.QueryStats),
    GridTool("Sector Performance", Icons.Outlined.Analytics),
    GridTool("Market Summary", Icons.Outlined.Assessment),
    GridTool("Broker Rankings", Icons.Outlined.Storefront),
    GridTool("Advanced Screener", Icons.Outlined.Radar),
    GridTool("Top Turnover", Icons.Outlined.ShowChart),
    GridTool("Top Transactions", Icons.Outlined.SwapVert),
)

// Services sections after NEPSE (original order), as InfoTool rows.
private val newsInvestmentTools = listOf(
    InfoTool("News", Icons.Outlined.Newspaper, Route.News),
    InfoTool("Proposed Dividends", Icons.Outlined.Payments, Route.Tool("Proposed Dividends")),
    InfoTool("Upcoming Issues", Icons.Outlined.Upcoming, Route.Tool("Upcoming Issues")),
    InfoTool("Auction", Icons.Outlined.Gavel, Route.Tool("Auction")),
    InfoTool("Current Issues", Icons.Outlined.Layers, Route.Tool("Current Issues")),
    InfoTool("Events", Icons.Outlined.Event, Route.Tool("Events")),
    InfoTool("Prospectus", Icons.Outlined.Description, Route.Tool("Prospectus")),
    InfoTool("IPO Pipeline", Icons.Outlined.FilterList, Route.Tool("IPO Pipeline")),
    InfoTool("Broker List", Icons.Outlined.Handshake, Route.Tool("Broker List")),
    InfoTool("Dividend Analysis", Icons.Outlined.Analytics, Route.Tool("Dividend Analysis"), "NEW"),
)

private val stockInfoTools = listOf(
    InfoTool("Fundamentals", Icons.Outlined.Calculate, Route.Tool("Fundamentals")),
    InfoTool("Dividends", Icons.Outlined.Payments, Route.Tool("Dividends")),
    InfoTool("Stock News", Icons.Outlined.Article, Route.Tool("Stock News")),
    InfoTool("Financial Reports", Icons.Outlined.Assessment, Route.Tool("Financial Reports")),
    InfoTool("Announcements", Icons.Outlined.Campaign, Route.Tool("Announcements")),
)

private val marketTools = listOf(
    InfoTool("Calculator", Icons.Outlined.Calculate, Route.Tool("Calculator")),
    InfoTool("Compare Stocks", Icons.Outlined.CompareArrows, Route.CompareStocks),
    InfoTool("Meroshare", Icons.Outlined.AccountBalanceWallet, Route.Tool("Meroshare")),
)

private val otherInfoTools = listOf(
    InfoTool("Inflation", Icons.Outlined.TrendingUp, Route.Tool("Inflation")),
    InfoTool("NRB Indicators", Icons.Outlined.AccountBalance, Route.Tool("NRB Indicators")),
    InfoTool("Merger and Acquisition", Icons.Outlined.Handshake, Route.Tool("Merger and Acquisition")),
    InfoTool("Gold/Silver Rates", Icons.Outlined.MonetizationOn, Route.Tool("Gold/Silver Rates")),
    InfoTool("Forex", Icons.Outlined.CurrencyExchange, Route.Tool("Forex")),
    InfoTool("Global Markets", Icons.Outlined.Language, Route.Tool("Global Markets")),
    InfoTool("Fuel Prices", Icons.Outlined.LocalGasStation, Route.Tool("Fuel Prices")),
    InfoTool("Vegetable Price", Icons.Outlined.Grass, Route.Tool("Vegetable Price")),
)

private val exclusiveTools = listOf(
    InfoTool("Group Chat", Icons.Outlined.Groups, Route.Tool("Group Chat")),
    InfoTool("Educational Videos", Icons.Outlined.PlayCircleOutline, Route.Tool("Educational Videos")),
    InfoTool("Discussion Forum", Icons.Outlined.Forum, Route.Tool("Discussion Forum")),
)

private val fundamentalsTools = listOf(
    InfoTool("YoY Growth Lens", Icons.Outlined.ShowChart, Route.Tool("YoY Growth Lens"), "NEW"),
)

@Composable
fun ServicesScreen(
    app: AppData,
    back: () -> Unit,
    open: (Route) -> Unit,
    initialTab: Int = 0,
) {
    var tab by remember { mutableIntStateOf(if (initialTab != 0) initialTab else ServicesState.tab) }
    LaunchedEffect(tab) { ServicesState.tab = tab }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(
            title = when (tab) {
                1 -> "Premium Zone"
                2 -> "Traders Zone"
                else -> "Services"
            },
            onBack = back,
            trailing = {
                if (tab == 0) {
                    IconButton(onClick = { open(Route.Tool("All Tools")) }) {
                        Icon(Icons.Outlined.FormatListBulleted, contentDescription = "All tools", tint = Color.White)
                    }
                    IconButton(onClick = { open(Route.Search) }) {
                        Icon(Icons.Filled.Search, contentDescription = "Search", tint = Color.White)
                    }
                }
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            ) {
                when (tab) {
                    0 -> {
                        item { SectionBand("Your Info Section") }
                        item { InfoGrid(open) }
                        item { YellowBand("Premium Section") }
                        item { PremiumCards(open) }
                        item { SectionBand("NEPSE Section") }
                        item { NepseGrid(open) }
                        item { SectionBand("News And Investment Section") }
                        item { InfoGrid(open, newsInvestmentTools) }
                        item { SectionBand("Stock Information Section") }
                        item { InfoGrid(open, stockInfoTools) }
                        item { SectionBand("Market Tools Section") }
                        item { InfoGrid(open, marketTools) }
                        item { SectionBand("Other Information Section") }
                        item { InfoGrid(open, otherInfoTools) }
                        item { SectionBand("Anepse Exclusive Section") }
                        item { InfoGrid(open, exclusiveTools) }
                        item { SectionBand("Fundamentals") }
                        item { InfoGrid(open, fundamentalsTools) }
                    }
                    1 -> {
                        item { UnlockedBanner("All 16 Premium Zone features are on") }
                        item { PremiumGrid(open) }
                    }
                    else -> {
                        item { UnlockedBanner("All Traders Zone tools are on") }
                        item { TradersContent(open) }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
            ServicePill(
                selected = tab,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                onSelect = {
                    tab = it
                    ServicesState.tab = it
                },
            )
        }
    }
}

@Composable
private fun InfoGrid(open: (Route) -> Unit, tools: List<InfoTool> = infoTools) {
    Column(Modifier.padding(horizontal = 15.dp, vertical = 5.dp)) {
        tools.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                row.forEach { tool ->
                    InfoCell(tool, Modifier.weight(1f)) { open(tool.route) }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun InfoCell(tool: InfoTool, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(92.dp)) {
        Column(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(CardWhite)
                .clickable(onClick = onClick)
                .padding(horizontal = 3.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(tool.icon, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(25.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                tool.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = DarkText,
                textAlign = TextAlign.Center,
                maxLines = 2,
                lineHeight = 15.sp,
            )
        }
        if (tool.badge != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(RedChip)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(tool.badge, color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PremiumCards(open: (Route) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PremiumCard(
            title = "Premium Zone",
            features = "16 Features",
            description = "Broker Analysis, Acc./Dist. and more",
            badge = null,
            icon = Icons.Outlined.WorkspacePremium,
            modifier = Modifier.weight(1f),
            colors = listOf(Color(0xFFEFE6CE), Color(0xFFE7DAB6)),
            borderColor = Color(0xFFCBBC8B),
        ) { open(Route.PremiumZone) }
        PremiumCard(
            title = "Traders Zone",
            features = "27 Features",
            description = "Trading Tools, Indicators and more",
            badge = "12 New",
            icon = Icons.Outlined.CandlestickChart,
            modifier = Modifier.weight(1f),
            colors = listOf(Color(0xFFEBDDE2), Color(0xFFE1CFD8)),
            borderColor = Color(0xFFC7AAB8),
        ) { open(Route.TradersZone) }
    }
}

@Composable
private fun PremiumCard(
    title: String,
    features: String,
    description: String,
    badge: String?,
    icon: ImageVector,
    modifier: Modifier,
    colors: List<Color>,
    borderColor: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .height(158.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(colors))
            .border(1.dp, borderColor.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                if (title.startsWith("Premium")) {
                    AssetImage("crown_dark.png", Modifier.size(22.dp))
                } else {
                    Icon(icon, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (title.startsWith("Premium")) Color(0xFFD5B44B) else Color(0xFF6E1C3F))
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Text(features, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text(
            description,
            fontSize = 12.sp,
            color = DarkText.copy(alpha = 0.8f),
            maxLines = 2,
            lineHeight = 15.sp,
        )
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (badge != null) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF17C79))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(badge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.weight(1f))
            Text("View All", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = DarkText, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun NepseGrid(open: (Route) -> Unit) {
    Column(Modifier.padding(horizontal = 11.dp, vertical = 5.dp)) {
        nepseTools.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { tool ->
                    Column(
                        Modifier
                            .weight(1f)
                            .height(92.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardWhite)
                            .clickable { open(Route.Tool(tool.label)) }
                            .padding(horizontal = 3.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(tool.icon, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(25.dp))
                        Spacer(Modifier.height(7.dp))
                        Text(
                            tool.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            lineHeight = 14.sp,
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(7.dp))
        }
    }
}

@Composable
private fun TraderPreview(open: (Route) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            TraderTool("Candlestick Patterns", "candlestick.png", null),
            TraderTool("Breakout Stocks", "breakout-stocks.png", "NEW"),
            TraderTool("Technical Indicators", "technical-ratings.png", null),
            TraderTool("Volume Scan", "volume-scan.png", null),
        ).forEach { tool ->
            TraderCell(tool, Modifier.weight(1f)) { open(Route.Tool(tool.name)) }
        }
    }
}

@Composable
private fun ServicePill(selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .shadow(18.dp, RoundedCornerShape(40.dp))
            .clip(RoundedCornerShape(40.dp))
            .background(Color(0xF23B3F41))
            .padding(6.dp),
    ) {
        PillItem("All", Icons.Outlined.FormatListBulleted, selected == 0, Modifier.weight(1f), Color(0xFF1E7FD8)) {
            onSelect(0)
        }
        PillItem("Premium", Icons.Outlined.WorkspacePremium, selected == 1, Modifier.weight(1f), Color(0xFFD0AF45)) {
            onSelect(1)
        }
        PillItem("Traders Zone", Icons.Outlined.CandlestickChart, selected == 2, Modifier.weight(1f), Color(0xFF6E1C3F)) {
            onSelect(2)
        }
    }
}

@Composable
private fun PillItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier,
    selectedBg: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(if (selected) selectedBg else Color.Transparent)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) Color.White else Color.White.copy(alpha = 0.75f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.75f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Premium Zone (all unlocked)
// ---------------------------------------------------------------------------

private data class PremiumFeature(val name: String, val icon: ImageVector)

private val premiumFeatures = listOf(
    PremiumFeature("Accumulation Distribution", Icons.Outlined.BarChart),
    PremiumFeature("Broker Analysis", Icons.Outlined.ShowChart),
    PremiumFeature("Broker Favourites", Icons.Outlined.Star),
    PremiumFeature("Stockwise Analysis", Icons.Outlined.QueryStats),
    PremiumFeature("Price vs Volume", Icons.Outlined.Insights),
    PremiumFeature("Zero Sum Floorsheet", Icons.Outlined.TableChart),
    PremiumFeature("Aggressive Holdings", Icons.Outlined.TrendingUp),
    PremiumFeature("Broker Stock Trading Chart", Icons.Outlined.Timeline),
    PremiumFeature("Stocks By M. Cap", Icons.Outlined.BarChart),
    PremiumFeature("Hot/Trending Stocks", Icons.Outlined.Whatshot),
    PremiumFeature("Promoter Shares Unlock", Icons.Outlined.LockOpen),
    PremiumFeature("Mutual Fund Unlock", Icons.Outlined.LockOpen),
    PremiumFeature("Dividend Kings", Icons.Outlined.WorkspacePremium),
    PremiumFeature("Investment Time Machine", Icons.Outlined.History),
    PremiumFeature("Advanced Charts", Icons.Outlined.CandlestickChart),
    PremiumFeature("Fundamentals Pro", Icons.Outlined.Analytics),
)

@Composable
fun PremiumZoneScreen(back: () -> Unit, open: (Route) -> Unit) {
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar("Premium Zone", onBack = back)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            item { UnlockedBanner("All 16 Premium Zone features are on") }
            item { PremiumGrid(open) }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun PremiumGrid(open: (Route) -> Unit) {
    Column(Modifier.padding(horizontal = 11.dp, vertical = 6.dp)) {
        premiumFeatures.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { feature ->
                    Column(
                        Modifier
                            .weight(1f)
                            .height(132.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(CardWhite)
                            .clickable { open(Route.Tool(feature.name)) }
                            .padding(horizontal = 5.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (feature.name == "Dividend Kings") {
                            AssetImage("crown_gold.png", Modifier.size(42.dp))
                        } else {
                            Icon(feature.icon, contentDescription = null, tint = GoldIcon, modifier = Modifier.size(40.dp))
                        }
                        Spacer(Modifier.height(9.dp))
                        Text(
                            feature.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            lineHeight = 18.sp,
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Traders Zone (all unlocked)
// ---------------------------------------------------------------------------

private data class TraderTool(val name: String, val asset: String, val badge: String? = null, val label: String = "")

private data class TraderCategory(
    val title: String,
    val icon: ImageVector,
    val tools: List<TraderTool>,
)

private val traderCategories = listOf(
    TraderCategory(
        "Chart Patterns & Price Action",
        Icons.Outlined.CandlestickChart,
        listOf(
            TraderTool("Candlestick Patterns", "candlestick.png"),
            TraderTool("Consolidating Stocks", "consolidating.png"),
            TraderTool("Breakout Stocks", "breakout-stocks.png", "NEW"),
            TraderTool("Breakdown Stocks", "breakdown-stocks.png"),
            TraderTool("Support Resistance", "support-resistance.png"),
        ),
    ),
    TraderCategory(
        "Indicators & Signals",
        Icons.Outlined.Insights,
        listOf(
            TraderTool("Fresh Indicator Signals", "fresh-indicators.png", "UPDATED"),
            TraderTool("Technical Indicators", "technical-ratings.png"),
            TraderTool("Trend Signals", "trend-signals.png"),
            TraderTool("Divergence Signals", "relative-strength.png", "NEW"),
        ),
    ),
    TraderCategory(
        "Volume & Volatility",
        Icons.Outlined.BarChart,
        listOf(
            TraderTool("Volume Shockers", "volume-shocker.png"),
            TraderTool("Volatile Stocks", "volatile-stocks.png"),
            TraderTool("Volume Scan", "volume-scan.png"),
        ),
    ),
    TraderCategory(
        "Market Activity & Smart Money",
        Icons.Outlined.ScatterPlot,
        listOf(
            TraderTool("Bulk Transactions", "bulk-transactions-mkt.png", label = "Bulk (MKT) Transactions"),
            TraderTool("Player Choices", "player-choices.png"),
            TraderTool("Circuit Setup", "circuit-setup.png"),
            TraderTool("Unusual Trades", "unusual-trades.png"),
        ),
    ),
    TraderCategory(
        "Strength & Seasonality",
        Icons.Outlined.ShowChart,
        listOf(
            TraderTool("Seasonality", "seasonality.png"),
            TraderTool("Relative Strength", "relative-strength.png"),
        ),
    ),
    TraderCategory(
        "Technical Screener",
        Icons.Outlined.Radar,
        listOf(
            TraderTool("Technical Screener", "technical-ratings.png", "NEW"),
            TraderTool("RSI Scanner", "technical-ratings.png", "NEW"),
            TraderTool("Strong Trends", "trend-signals.png", "NEW"),
            TraderTool("Stage 2 Leaders", "breakout-stocks.png", "NEW"),
            TraderTool("Buy the Dip", "fresh-indicators.png", "NEW"),
            TraderTool("Momentum Confirmation", "volume-scan.png", "NEW"),
            TraderTool("Turnarounds & Warnings", "breakdown-stocks.png", "NEW"),
            TraderTool("Steady Compounders", "consolidating.png", "NEW"),
        ),
    ),
    TraderCategory(
        "More Tools",
        Icons.Outlined.Science,
        listOf(
            TraderTool("Backtesting", "backtesting.png", "new"),
        ),
    ),
)

@Composable
fun TradersZoneScreen(back: () -> Unit, open: (Route) -> Unit) {
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar("Traders Zone", onBack = back)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            item { UnlockedBanner("All 27 Traders Zone tools are on") }
            item { TradersContent(open) }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun TradersContent(open: (Route) -> Unit) {
    Column {
        traderCategories.forEach { category ->
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(category.icon, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(category.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
            }
            Column(Modifier.padding(horizontal = 12.dp)) {
                category.tools.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { tool ->
                            TraderCell(tool, Modifier.weight(1f)) { open(Route.Tool(tool.name)) }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun TraderCell(tool: TraderTool, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(106.dp)) {
        Column(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(13.dp))
                .background(CardWhite)
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AssetImage(tool.asset, Modifier.size(40.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                tool.label.ifBlank { tool.name },
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = DarkText,
                textAlign = TextAlign.Center,
                maxLines = 3,
                lineHeight = 14.sp,
            )
        }
        if (tool.badge != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (tool.badge == "UPDATED") Color(0xFF4CAF50) else Green)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(tool.badge, color = Color.White, fontSize = 6.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Education
// ---------------------------------------------------------------------------

data class Course(
    val title: String,
    val asset: String,
    val series: String,
    val episode: String,
    val orientation: String = "Horizontal",
)

val courses = listOf(
    Course(
        "Net Worth भनेको के हो? कम्पनी भित्रबाट कति बलियो छ? | Fundamental Series Ep. 6",
        "gdp-vs-nepse.png",
        "Fundamental Series",
        "Episode 6",
    ),
    Course(
        "P/B Ratio ले कहिले धोका दिन्छ? | Fundamental Series Ep. 5",
        "backtesting.png",
        "Fundamental Series",
        "Episode 5",
    ),
    Course(
        "EPS कसरी पढ्ने? कम्पनीको नाफा बुझ्ने सजिलो तरिका | Ep. 4",
        "technical-ratings.png",
        "Fundamental Series",
        "Episode 4",
    ),
    Course(
        "Dividend Yield: कति सुरक्षित? | Fundamental Series Ep. 3",
        "seasonality.png",
        "Fundamental Series",
        "Episode 3",
    ),
    Course(
        "Support & Resistance को सही प्रयोग | Technical Analysis",
        "support-resistance.png",
        "Technical Series",
        "Episode 2",
    ),
    Course(
        "Volume Shockers कसरी पहिचान गर्ने? | Traders Zone",
        "volume-shocker.png",
        "",
        "",
        orientation = "Vertical",
    ),
)

@Composable
fun LearnScreen(back: () -> Unit, open: (Route) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var source by rememberSaveable { mutableStateOf("All sources") }
    var playlist by rememberSaveable { mutableStateOf("All") }
    var vertical by rememberSaveable { mutableStateOf("All") }
    val sources = listOf("All sources", "Fundamental Series", "Technical Series", "Traders Series")
    val filtered = courses.filter { course ->
        (source == "All sources" || course.series == source) &&
            (playlist == "All" || (playlist == "Playlist" && course.series.isNotBlank()) || (playlist == "Single video" && course.series.isBlank())) &&
            (vertical == "All" || vertical == course.orientation)
    }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        Column(Modifier.fillMaxWidth().background(HeaderBg).statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(56.dp)) {
                IconButton(onClick = back, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    "Education",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            DarkTabsScrollable(listOf("Educational Videos", "Video Courses", "Live Training"), tab) { tab = it }
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 17.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (tab != 2) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterBox("Select Source", sources, source, { source = it }, Modifier.weight(1f))
                        FilterBox(
                            "Is Playlist?",
                            listOf("All", "Playlist", "Single video"),
                            playlist,
                            { playlist = it },
                            Modifier.weight(1f),
                        )
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterBox(
                            "Is Vertical Video?",
                            listOf("All", "Horizontal", "Vertical"),
                            vertical,
                            { vertical = it },
                            Modifier.weight(1f),
                        )
                        Row(
                            Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF2E7D7B))
                                .clickable {
                                    source = "All sources"
                                    playlist = "All"
                                    vertical = "All"
                                }
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reset", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                item {
                    Text(
                        "${filtered.size} of ${courses.size} videos · ${if (tab == 1) "video courses" else "educational videos"}",
                        fontSize = 11.sp,
                        color = GrayText,
                    )
                }
                items(filtered) { course ->
                    CourseCard(course, tab == 1) { open(Route.Tool("Video Lesson|${course.title}")) }
                }
                if (filtered.isEmpty()) {
                    item {
                        EmptyState(
                            "No videos match these filters",
                            "Tap Reset or choose All sources, All playlists and All orientations.",
                        )
                    }
                }
            } else {
                item {
                    LiveCard(
                        "Live Market Training",
                        "Every trading day • 3:00 PM NPT",
                        "Join",
                    ) { open(Route.Tool("Live Training")) }
                }
                item {
                    LiveCard(
                        "NEPSE Weekly Outlook",
                        "Sundays • 7:00 PM NPT",
                        "Remind me",
                    ) { open(Route.Tool("Live Training")) }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun FilterBox(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(CardWhite)
                .clickable { expanded = true }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (selected == options.first()) label else selected,
                fontSize = 16.sp,
                color = Color(0xFF6B7377),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = Color(0xFF6B7377))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            option,
                            fontSize = 14.sp,
                            color = if (option == selected) HeaderBg else DarkText,
                            fontWeight = if (option == selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun CourseCard(course: Course, courseMode: Boolean, onWatch: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
    ) {
        AssetImage(
            course.asset,
            Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(Color(0xFFF7F3E9)),
        )
        Column(Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFFE9F5EC))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(course.series, color = Color(0xFF2F7D4E), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (courseMode) Color(0xFF6E1C3F) else Color(0xFFE04747))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        if (courseMode) "Course" else course.episode,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                course.title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = DarkText,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0xFFE04747))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("▶  Youtube", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(0.6.dp).background(Color(0xFFE9ECEE)))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CalendarToday, contentDescription = null, tint = GrayText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("1 week ago", fontSize = 12.sp, color = GrayText)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0xFFE1E5E7), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share", tint = Color(0xFF6B7377), modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF2E7D7B))
                        .clickable(onClick = onWatch)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Watch Now", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun LiveCard(title: String, subtitle: String, action: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFE04747))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.Outlined.Monitor, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, fontSize = 13.sp, color = GrayText)
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(HeaderBg)
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(action, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Generic tool screen — used by every premium and NEPSE tool
// ---------------------------------------------------------------------------

@Composable
fun ToolScreen(app: AppData, name: String, back: () -> Unit, open: (Route) -> Unit) {
    val base = name.substringBefore('|').trim()
    val arg = name.substringAfter('|', "").trim()
    when (base) {
        // Information section
        "Odd Lot Buy/Sell" -> OddLotScreen(app, back, open)
        "IPO Result" -> IpoResultScreen(app, back, open)
        "My Brokers" -> BrokerDirectoryScreen(app, back)
        "Competition" -> CompetitionScreen(app, back)
        "Live Training" -> LiveTrainingScreen(app, back)
        "Video Courses" -> CoursesScreen(open, back)
        "Video Lesson" -> CourseDetailScreen(arg, back)
        "All Tools" -> AllToolsScreen(back, open)

        // NEPSE section
        "Market Depth" -> MarketDepthScreen(app, back, open, arg.ifBlank { null })
        "Live Nepse" -> LiveNepseScreen(app, back, open)
        "Floorsheet" -> FloorsheetScreen(app, back, open, arg.ifBlank { null })
        "Stock Price" -> StockPriceScreen(app, back, open)
        "Market Indices" -> MarketIndicesScreen(app, back, open)
        "Index Contribution" -> ContributionScreen(app, back, open)
        "Sectorwise Summary" -> SectorScreen(app, back, open, performance = false)
        "Datewise Indices" -> DatewiseIndexScreen(app, back)
        "Datewise Market Cap.", "Datewise Market Cap" -> DatewiseMarketCapScreen(app, back)
        "Technical Analysis" -> TechnicalListScreen(app, back)
        "Chart Patterns" -> ChartPatternsScreen(app, back, open)
        "Sector Performance" -> SectorScreen(app, back, open, performance = true)
        "Market Summary" -> MarketSummaryScreen(app, back, open)
        "Broker Rankings" -> BrokerRankingsScreen(app, back, open)
        "Advanced Screener" -> ScreenerToolScreen(app, back, open)

        // Premium Zone
        "Accumulation Distribution" -> AccumulationScreen(app, back, open)
        "Broker Analysis" -> BrokerAnalysisScreen(app, back, open)
        "Broker Favourites" -> BrokerFavouritesScreen(app, back, open)
        "Stockwise Analysis" -> StockAnalysisScreen(app, back, open)
        "Price vs Volume" -> PriceVolumeScreen(app, back)
        "Zero Sum Floorsheet" -> ZeroSumFloorsheetScreen(app, back, open)
        "Broker Stock Trading Chart" -> BrokerTradingScreen(app, back, open, arg.ifBlank { null })
        "Mutual Fund Unlock" -> MutualFundScreen(app, back, open)
        "Dividend Kings" -> DividendsScreen(app, back, open)
        "Investment Time Machine" -> InvestmentTimeMachineScreen(app, back)
        "Advanced Charts" -> AdvancedChartScreen(app, arg.ifBlank { null }, back)
        "Backtesting" -> BacktestScreen(app, back)

        // Traders Zone
        "Candlestick Patterns" -> ChartPatternsScreen(app, back, open)
        "Consolidating Stocks" -> ConsolidatingScreen(app, back, open)
        "Breakout Stocks" -> BreakoutScreen(app, breakdown = false, back, open)
        "Breakdown Stocks" -> BreakoutScreen(app, breakdown = true, back, open)
        "Support Resistance" -> SupportResistanceScreen(app, back, open)
        "Fresh Indicator Signals" -> FreshSignalsScreen(app, back, open)
        "Technical Indicators" -> TechnicalListScreen(app, back)
        "Trend Signals" -> TrendSignalsScreen(app, back, open)
        "Divergence Signals" -> DivergenceScreen(app, back, open)
        "Volume Shockers" -> VolumeShockersScreen(app, back, open)
        "Unusual Trades" -> UnusualTradesScreen(app, back, open)
        "Bulk Transactions" -> BulkTransactionsScreen(app, back, open)
        "Circuit Setup" -> CircuitSetupScreen(app, back, open)
        "Seasonality" -> SeasonalityScreen(app, back)

        // Services sections (News & Investment / Stock Info / Market Tools /
        // Other Information / Exclusive / Fundamentals)
        "Calculator" -> CalculatorScreen(back)
        "Compare Stocks" -> CompareStocksScreen(app, back, open)
        "Meroshare" -> MeroshareScreen(app, back)
        "Group Chat" -> GroupChatScreen(back)
        "Discussion Forum" -> DiscussionForumScreen(back)
        "Educational Videos" -> LearnScreen(back, open)
        "Fundamentals Pro" -> FundamentalsProScreen(app, back, open)
        "YoY Growth Lens" -> YoYScreen(app, back, open)
        "Proposed Dividends" -> ProposedDividendsScreen(app, back, open)
        "Dividend Analysis" -> DividendAnalysisScreen(app, back, open)
        "Upcoming Issues" -> UpcomingIssuesScreen(app, back, open)
        "Current Issues" -> CurrentIssuesScreen(back)
        "Auction" -> AuctionScreen(app, back, open)
        "IPO Pipeline" -> IpoScreen(app, back, open)
        "Prospectus" -> ProspectusScreen(app, back, open)
        "Broker List" -> BrokerDirectoryScreen(app, back)
        "Events" -> EventsScreen(back)
        "Inflation" -> InflationScreen(back)
        "Forex" -> ForexScreen(back)
        "Gold/Silver Rates" -> GoldSilverScreen(back)
        "Fuel Prices" -> FuelScreen(back)
        "Global Markets" -> GlobalMarketsScreen(back)
        "Vegetable Price" -> VegetablePriceScreen(back)
        "NRB Indicators" -> NrbIndicatorsScreen(back, open)
        "NRB Category" -> {
            val parts = arg.split("|")
            NrbCategoryScreen(parts.getOrNull(0) ?: "", parts.getOrNull(1) ?: "NRB", back)
        }
        "Merger and Acquisition" -> MergerScreen(app, back)
        "Gdp vs Nepse" -> GdpVsNepseScreen(back)
        "Heat Map" -> HeatMapScreen(app, back, open)
        "Price Volume Actions" -> PriceVolumeActionsScreen(app, back, open)
        "Datewise Summary" -> DatewiseSummaryScreen(app, back, open)
        "Price/Volume Analysis" -> PriceVolumeScreen(app, back)
        "Mutual Funds" -> MutualFundScreen(app, back, open)
        "Top Brokers" -> BrokerRankingsScreen(app, back, open)
        "Fundamentals", "Dividends", "Stock News", "Financial Reports", "Announcements" ->
            StockInfoToolScreen(app, base, back, open)
        "Player Choices" -> PlayerChoicesScreen(app, back, open)
        "Relative Strength" -> RelativeStrengthScreen(app, back, open)
        "Technical Screener" -> ScreenerToolScreen(app, back, open)
        "RSI Scanner" -> ScanPresetScreen(app, "rsi-scanner", back, open)
        "Strong Trends" -> ScanPresetScreen(app, "strong-trends", back, open)
        "Stage 2 Leaders" -> ScanPresetScreen(app, "stage-2-leaders", back, open)
        "Buy the Dip" -> ScanPresetScreen(app, "buy-the-dip", back, open)
        "Momentum Confirmation" -> ScanPresetScreen(app, "momentum-confirmation", back, open)
        "Turnarounds & Warnings" -> ScanPresetScreen(app, "turnarounds-warnings", back, open)
        "Steady Compounders" -> ScanPresetScreen(app, "steady-compounders", back, open)

        // Ranked stock-list tools with real bundled quote fields
        "Top Traders", "Top Gainers", "Top Losers", "Top Turnover", "Top Transactions",
        "Top Traded", "Stocks By M. Cap", "Stocks By M. Cap.", "Promoter Shares Unlock",
        "Hot/Trending Stocks", "Aggressive Holdings", "Volume Scan", "Volatile Stocks",
        "52 Week High/Low" -> StockListToolScreen(app, base, back, open)

        else -> StockListToolScreen(app, name, back, open)
    }
}
