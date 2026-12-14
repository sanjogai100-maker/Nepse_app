package com.anepse.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import coil.compose.SubcomposeAsyncImage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(app: AppData, open: (Route) -> Unit) {
    val home = app.home
    val index = home.indices.firstOrNull() ?: home.indices.first()
    Column(Modifier.fillMaxSize()) {
        AnepseTopBar(
            title = "ANEPSE",
            leading = {
                IconButton(onClick = { open(Route.News) }) {
                    Icon(Icons.Outlined.Newspaper, contentDescription = "News", tint = Color.White)
                }
            },
            trailing = {
                Box {
                    IconButton(onClick = { open(Route.Notifications) }) {
                        Icon(Icons.Filled.NotificationsNone, contentDescription = "Notifications", tint = Color.White)
                    }
                    if (NewsAlerts.unreadCount > 0) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 6.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(RedChip),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (NewsAlerts.unreadCount > 9) "9+" else NewsAlerts.unreadCount.toString(),
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                IconButton(onClick = { open(Route.Search) }) {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = Color.White)
                }
            },
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 4.dp)
        ) {
            AllAccessBanner()
            Spacer(Modifier.height(8.dp))
            NepseCard(home, index) { open(Route.MarketIndices) }
            Spacer(Modifier.height(8.dp))
            SummaryStrip(home)
            Spacer(Modifier.height(8.dp))
            ChartCard(app, index)
            Spacer(Modifier.height(10.dp))
            NewsCarousel(app.news, open)
            Spacer(Modifier.height(10.dp))
            MoversCard(home, open)
            Spacer(Modifier.height(10.dp))
            WhatsNewCard()
            Spacer(Modifier.height(100.dp))
        }
    }
}

@Composable
private fun AllAccessBanner() {
    Column(
        Modifier
            .fillMaxWidth()
            .height(93.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF62072A))
            .padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "Anepse Premium र Traders Zone unlocked! 📈🔥",
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "NEPSE का advanced tools, stock analysis, breakout signals र portfolio tracking सबैको फाइदा लिनुहोस् — कुनै subscription आवश्यक छैन।",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun NepseCard(home: HomeData, index: IndexItem, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(index.name.ifBlank { "NEPSE" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = DarkText, modifier = Modifier.size(22.dp))
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Outlined.ArrowForward,
                contentDescription = "Market indices",
                tint = DarkText,
                modifier = Modifier
                    .size(24.dp)
                    .clickable(onClick = onOpen),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tint = changeBg(index.change)
            Chip(Fmt.num(index.value, 1), bg = tint, fontSize = 16, horizontal = 11.dp, vertical = 6.dp)
            Chip(if (index.change > 0) "+" + Fmt.num(index.change) else Fmt.num(index.change), bg = tint, fontSize = 16, horizontal = 11.dp, vertical = 6.dp)
            Chip((if (index.changePercent > 0) "+" else "") + Fmt.num(index.changePercent) + "%", bg = tint, fontSize = 16, horizontal = 11.dp, vertical = 6.dp)
            Spacer(Modifier.weight(1f))
            Chip(home.status, bg = tint, fontSize = 16, horizontal = 11.dp, vertical = 6.dp)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Fmt.indexTime(home.statusTime), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
            Spacer(Modifier.weight(1f))
            Text("T.Over: " + Fmt.compactMoney(home.totalTurnover), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
        }
    }
}

@Composable
private fun SummaryStrip(home: HomeData) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(4.dp))
    ) {
        StripCell("ADVANCED", home.advanced.toString(), Green)
        StripCell("DECLINED", home.declined.toString(), Red)
        StripCell("UNCHANGED", home.unchanged.toString(), Blue)
        StripCell("+ve CIRCUIT", home.posCircuit.toString(), Green)
        StripCell("-ve CIRCUIT", home.negCircuit.toString(), Red)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StripCell(label: String, value: String, bg: Color) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(bg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Text(value, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ChartCard(app: AppData, index: IndexItem) {
    var candle by remember { mutableStateOf(false) }
    var timeframe by remember { mutableIntStateOf(0) }
    val frames = listOf("1D", "1W", "1M", "3M", "6M", "1Y", "All")
    val up = index.change >= 0
    val lineColor = if (up) Green else ChartLine
    val fillColor = if (up) Color(0x4D6DBC70) else ChartFill
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
            .padding(top = 10.dp, bottom = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(end = 12.dp), horizontalArrangement = Arrangement.End) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFFEAF0F1))
                    .padding(3.dp)
            ) {
                SegmentText("Line", !candle, selectedBg = HeaderBg) { candle = false }
                SegmentText("Candle", candle, selectedBg = HeaderBg) { candle = true }
            }
        }
        Spacer(Modifier.height(6.dp))
        val sliceDays = listOf(0L, 7L, 30L, 90L, 180L, 365L, 0L)[timeframe]
        val chartData = if (sliceDays <= 0L || timeframe == 0 || timeframe == 6) {
            app.chartPoints
        } else {
            val lastTs = app.chartPoints.lastOrNull()?.first ?: 0L
            val cutoff = lastTs - sliceDays * 86400L
            app.chartPoints.filter { it.first >= cutoff }.ifEmpty { app.chartPoints }
        }
        NepseChart(
            chartData,
            candle,
            Modifier.fillMaxWidth().height(200.dp).padding(start = 6.dp),
            lineColor = lineColor,
            fillColor = fillColor,
            labelDecimals = 0,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            frames.forEachIndexed { i, f ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(37.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (i == timeframe) HeaderBg else Color(0xFFE8EFF0))
                        .clickable { timeframe = i },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(f, color = if (i == timeframe) Color.White else Color(0xFF5A6C6E), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Icon(
                Icons.Outlined.CandlestickChart,
                contentDescription = "Toggle candle chart",
                tint = if (candle) HeaderBg else Color(0xFF9DB3B1),
                modifier = Modifier.size(24.dp).clickable { candle = !candle },
            )
        }
    }
}

@Composable
private fun SegmentText(text: String, selected: Boolean, selectedBg: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) selectedBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text(text, color = if (selected) Color.White else Color(0xFF4A5A5C), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun NepseChart(
    points: List<Pair<Long, Double>>,
    candle: Boolean,
    modifier: Modifier = Modifier,
    lineColor: Color = ChartLine,
    fillColor: Color = ChartFill,
    labelDecimals: Int? = null,
    xLabels: Int = 5,
) {
    val density = LocalDensity.current
    val labelSize = with(density) { 10.sp.toPx() }
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val padL = 44.dp.toPx()
        val padR = 12.dp.toPx()
        val padT = 8.dp.toPx()
        val padB = 26.dp.toPx()
        val w = size.width - padL - padR
        val h = size.height - padT - padB
        val minY = points.minOf { it.second }
        val maxY = points.maxOf { it.second }
        val span = (maxY - minY).coerceAtLeast(0.0001)
        fun yOf(v: Double) = padT + (h * (1f - ((v - minY) / span).toFloat()))

        val grid = Color(0xFFDDE2E4)
        val paint = android.graphics.Paint().apply {
            color = 0xFF7C8388.toInt()
            textSize = labelSize
            isAntiAlias = true
        }
        for (i in 0..4) {
            val gy = padT + h * i / 4f
            drawLine(grid, Offset(padL, gy), Offset(size.width - padR, gy), 1f)
            val v = maxY - span * i / 4
            val decimals = labelDecimals ?: when {
                span < 1 -> 2
                span < 100 -> 1
                else -> 0
            }
            val label = String.format(Locale.US, "%.${decimals}f", v)
            drawContext.canvas.nativeCanvas.drawText(label, 2.dp.toPx(), gy + 3.dp.toPx(), paint)
        }
        for (i in 0..4) {
            val gx = padL + w * i / 4f
            drawLine(grid, Offset(gx, padT), Offset(gx, padT + h), 1f)
        }

        if (!candle) {
            val line = Path()
            val area = Path()
            val t0 = points.first().first
            val tSpan = (points.last().first - t0).coerceAtLeast(1)
            points.forEachIndexed { i, p ->
                val x = padL + w * ((p.first - t0).toFloat() / tSpan)
                val y = yOf(p.second)
                if (i == 0) {
                    line.moveTo(x, y)
                    area.moveTo(x, padT + h)
                    area.lineTo(x, y)
                } else {
                    line.lineTo(x, y)
                    area.lineTo(x, y)
                }
            }
            area.lineTo(padL + w, padT + h)
            area.close()
            drawPath(area, fillColor)
            drawPath(line, lineColor, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        } else {
            val buckets = 90
            val t0 = points.first().first
            val tSpan = (points.last().first - t0).coerceAtLeast(1)
            val bucketWidth = w / buckets
            for (b in 0 until buckets) {
                val from = points.first().first + tSpan * b / buckets
                val to = points.first().first + tSpan * (b + 1) / buckets
                val slice = points.filter { it.first in from..to }
                if (slice.isEmpty()) continue
                val open = slice.first().second
                val close = slice.last().second
                val high = slice.maxOf { it.second }
                val low = slice.minOf { it.second }
                val x = padL + w * ((from - t0).toFloat() / tSpan) + bucketWidth / 2
                val col = if (close >= open) Green else Red
                drawLine(col, Offset(x, yOf(high)), Offset(x, yOf(low)), 1f)
                val top = yOf(maxOf(open, close))
                val bottom = yOf(minOf(open, close))
                drawRect(
                    col,
                    topLeft = Offset(x - bucketWidth * 0.34f, top),
                    size = Size(bucketWidth * 0.68f, (bottom - top).coerceAtLeast(1f)),
                )
            }
        }

        val fmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        for (i in 0 until xLabels) {
            val idx = (points.size - 1) * i / (xLabels - 1)
            val txt = Instant.ofEpochSecond(points[idx].first).atZone(ZoneId.systemDefault()).format(fmt)
            val tw = paint.measureText(txt)
            val x = when (i) {
                0 -> padL
                xLabels - 1 -> size.width - padR - tw
                else -> padL + w * i / (xLabels - 1f) - tw / 2f
            }
            drawContext.canvas.nativeCanvas.drawText(txt, x, size.height - 6.dp.toPx(), paint)
        }
    }
}

@Composable
private fun NewsCarousel(news: List<NewsItem>, open: (Route) -> Unit) {
    if (news.isEmpty()) return
    val pager = rememberPagerState(pageCount = { news.size })
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
            .padding(vertical = 10.dp)
    ) {
        HorizontalPager(state = pager) { page ->
            Column(Modifier.padding(horizontal = 12.dp)) {
                NewsCardItem(news[page], open)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(news.size.coerceAtMost(6)) { i ->
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (i == pager.currentPage) 7.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (i == pager.currentPage) HeaderBg else Color(0xFFC9D1D4))
                )
            }
        }
    }
}

@Composable
private fun NewsCardItem(item: NewsItem, open: (Route) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var liked by androidx.compose.runtime.remember(item.id) { androidx.compose.runtime.mutableStateOf(false) }
    Column(
        Modifier.clickable {
            open(
                Route.Article(
                    url = item.launchUrl,
                    title = item.title,
                    source = item.sourceLabel,
                    date = item.createdDate,
                    fallback = item.description,
                ),
            )
        },
    ) {
        Row(verticalAlignment = Alignment.Top) {
            SubcomposeAsyncImage(
                model = item.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(10.dp)),
                error = { FallbackLogo(96.dp) },
                loading = { FallbackLogo(96.dp) },
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(item.description, fontSize = 12.sp, color = GrayText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(Fmt.ago(item.createdDate) + "  •  " + item.sourceLabel, fontSize = 12.sp, color = Color(0xFF98A2A6))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EngageButton(Icons.Outlined.ThumbUp, (item.reactionCount + if (liked) 1 else 0).toString(), Modifier.weight(1f)) { liked = !liked }
            EngageButton(Icons.Outlined.ChatBubbleOutline, item.commentCount.toString(), Modifier.weight(1f)) {
                if (item.launchUrl.isNotBlank()) openWebUrl(context, item.launchUrl)
            }
            EngageButton(Icons.Outlined.Share, "", Modifier.weight(1f)) { shareNewsItem(context, item) }
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1D9BF0))
                    .clickable { shareNewsItem(context, item) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Send, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun EngageButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    Row(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFF0F2F3))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFF9AA6AA), modifier = Modifier.size(19.dp))
        if (label.isNotEmpty() && label != "0") {
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
        }
    }
}

@Composable
private fun MoversCard(home: HomeData, open: (Route) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
            .padding(vertical = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFFEFF2F3))
                    .padding(3.dp)
            ) {
                MoversTab("Top Gainers", tab == 0) { tab = 0 }
                MoversTab("Top Losers", tab == 1) { tab = 1 }
            }
        }
        Spacer(Modifier.height(6.dp))
        val list = if (tab == 0) home.gainers else home.losers
        list.take(10).forEachIndexed { i, m ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { open(Route.StockDetail(m.symbol)) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StockLogo(m.icon, 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.symbol, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1)
                    Text(m.name, fontSize = 11.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    ChangeChips(m.change, m.changePercent, small = true)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(Fmt.num(m.ltp, 1), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open(Route.Tool("Top Gainers")) }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            Text("View All", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HeaderBg)
        }
    }
}

@Composable
private fun MoversTab(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) Green else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 8.dp),
    ) {
        Text(text, color = if (selected) Color.White else Color(0xFF5A6C6E), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WhatsNewCard() {
    val items = listOf(
        "Market Indices Heat Map" to "See every sector's share of the day's turnover, volume and transactions at a glance in the new Heat Map tab of Market Indices.",
        "Divergence Signals (Traders Zone)" to "Identify potential hidden and normal bullish or bearish divergences (For RSI and MACD) with our new Divergence Signals feature.",
        "IPO Result Bulk Check" to "Check the IPO allotment result in bulk without checking each one manually.",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
            .padding(16.dp)
    ) {
        Text("What's New", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(10.dp))
        items.forEachIndexed { i, (title, desc) ->
            Row(Modifier.padding(vertical = 8.dp)) {
                Text("${i + 4}", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.width(34.dp))
                Column {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(3.dp))
                    Text(desc, fontSize = 12.sp, color = GrayText)
                }
            }
            if (i != items.lastIndex) {
                Box(Modifier.fillMaxWidth().height(0.6.dp).background(Color(0xFFE5E9EB)))
            }
        }
    }
}
