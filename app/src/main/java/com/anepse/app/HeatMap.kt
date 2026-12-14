package com.anepse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// Heat Map — clone of the original's Services > Heat Map (and indices
// detail Heat Map tab): All / Sectorwise tabs, metric dropdown
// (Volume default), %-change legend buckets, squarified treemap tiles
// labelled symbol / LTP / change %.
// ---------------------------------------------------------------------------

private data class HeatItem(val stock: Stock, val value: Double)
private data class HeatRect(val item: HeatItem, val x: Float, val y: Float, val w: Float, val h: Float)

private fun heatColor(pct: Double): Color = when {
    pct <= -2.0 -> Color(0xFFC62828)
    pct <= -1.0 -> Color(0xFFE57373)
    pct < 0.0 -> Color(0xFFF3B1B1)
    pct == 0.0 -> Color(0xFFBDBDBD)
    pct <= 1.0 -> Color(0xFFA5D6A7)
    pct < 2.0 -> Color(0xFF66BB6A)
    else -> Color(0xFF2E9E4F)
}

private val heatLegend = listOf(
    "≤ -2%" to Color(0xFFC62828),
    "-1% to -2%" to Color(0xFFE57373),
    "0% to -1%" to Color(0xFFF3B1B1),
    "0%" to Color(0xFFBDBDBD),
    "0% to 1%" to Color(0xFFA5D6A7),
    "1% to 2%" to Color(0xFF66BB6A),
    "≥ 2%" to Color(0xFF2E9E4F),
)

/** Squarified treemap layout (Bruls-Huizing-van Wijk) in dp units. */
private fun squarify(items: List<HeatItem>, width: Float, height: Float): List<HeatRect> {
    if (items.isEmpty() || width <= 0f || height <= 0f) return emptyList()
    val total = items.sumOf { it.value }
    if (total <= 0.0) return emptyList()
    val scale = (width * height) / total.toFloat()
    val areas = items.map { (it.value * scale).toFloat() }
    val out = ArrayList<HeatRect>(items.size)

    fun worst(row: List<Int>, side: Float): Float {
        val s = row.sumOf { areas[it].toDouble() }.toFloat()
        if (s == 0f) return Float.MAX_VALUE
        var mx = 0f
        var mn = Float.MAX_VALUE
        for (i in row) {
            mx = max(mx, areas[i])
            mn = minOf(mn, areas[i])
        }
        val s2 = s * s
        return max(side * side * mx / s2, s2 / (side * side * mn))
    }

    fun layoutRow(row: List<Int>, x: Float, y: Float, w: Float, h: Float) {
        val s = row.sumOf { areas[it].toDouble() }.toFloat()
        // Tall strip (h > w): stack items vertically in a left vertical strip.
        // Wide strip: place items side by side in a top horizontal strip.
        if (h > w) {
            val stripW = s / h
            var cy = y
            for (i in row) {
                val cellH = if (s > 0) areas[i] / stripW else 0f
                out.add(HeatRect(items[i], x, cy, stripW, cellH))
                cy += cellH
            }
        } else {
            val stripH = s / w
            var cx = x
            for (i in row) {
                val cellW = if (s > 0) areas[i] / stripH else 0f
                out.add(HeatRect(items[i], cx, y, cellW, stripH))
                cx += cellW
            }
        }
    }

    var x = 0f
    var y = 0f
    var w = width
    var h = height
    var row = mutableListOf<Int>()
    for (i in items.indices) {
        val side = minOf(w, h)
        if (row.isEmpty() || worst(row, side) >= worst(row + i, side)) {
            row.add(i)
        } else {
            // finalize row
            val s = row.sumOf { areas[it].toDouble() }.toFloat()
            if (w >= h) {
                layoutRow(row, x, y, s / h, h)
                x += s / h
                w -= s / h
            } else {
                layoutRow(row, x, y, w, s / w)
                y += s / w
                h -= s / w
            }
            row = mutableListOf(i)
        }
    }
    if (row.isNotEmpty()) layoutRow(row, x, y, w, h)
    return out
}

@Composable
fun HeatMapScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar("Heat Map", onBack = back)
        HeatMapBody(app, open)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeatMapBody(app: AppData, open: (Route) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) } // 0 All, 1 Sectorwise
    var metric by rememberSaveable { mutableStateOf("Volume") }
    var menuOpen by remember { mutableStateOf(false) }
    val metrics = listOf("Volume", "Turnover", "Transactions", "Market Cap")
    fun metricValue(stock: Stock): Double = when (metric) {
        "Turnover" -> stock.turnover
        "Transactions" -> stock.transactions.toDouble()
        "Market Cap" -> stock.marketCap
        else -> stock.volume.toDouble()
    }
    val traded = remember(app.stocks, metric) {
        app.stocks.filter { metricValue(it) > 0 }.sortedByDescending { metricValue(it) }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.background(HeaderBg)) {
            DarkTabs(listOf("All", "Sectorwise"), tab, fontSize = 15) { tab = it }
            Spacer(Modifier.height(6.dp))
        }
        // Metric dropdown card
        Box(Modifier.padding(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite)
                    .clickable { menuOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("▂▄▆", fontSize = 13.sp, color = HeaderBg)
                Spacer(Modifier.width(10.dp))
                Text(metric, fontSize = 16.sp, color = DarkText, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = DarkText, modifier = Modifier.size(22.dp))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                metrics.forEach { m ->
                    DropdownMenuItem(text = { Text(m) }, onClick = { metric = m; menuOpen = false })
                }
            }
        }
        // Legend buckets
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            heatLegend.forEach { (label, color) ->
                Text(
                    label,
                    fontSize = 12.sp,
                    color = color,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = 0.18f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val widthDp = maxWidth
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
                if (tab == 0) {
                    val heightDp = widthDp * 3.2f
                    val rects = remember(traded, widthDp) {
                        squarify(traded.map { HeatItem(it, metricValue(it)) }, widthDp.value, heightDp.value)
                    }
                    Box(Modifier.fillMaxWidth().height(heightDp)) {
                        rects.forEach { rect -> HeatTileBox(rect, open) }
                    }
                } else {
                    val bySector = remember(traded) {
                        traded.groupBy { it.sector.ifBlank { "Other" } }
                            .entries
                            .sortedByDescending { (_, v) -> v.sumOf { metricValue(it) } }
                    }
                    bySector.forEach { (sector, stocks) ->
                        val sectorTotal = stocks.sumOf { metricValue(it) }
                        val allTotal = traded.sumOf { metricValue(it) }.coerceAtLeast(1.0)
                        // Height grows with sector share; min one row band.
                        val sectorHeight = max(
                            widthDp.value * 0.55f,
                            widthDp.value * sqrt((sectorTotal / allTotal).toFloat()) * 2.2f,
                        )
                        Text(
                            "$sector · ${stocks.size} scrips",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        )
                        val rects = remember(stocks, widthDp, sectorHeight) {
                            squarify(stocks.map { HeatItem(it, metricValue(it)) }, widthDp.value - 8f, sectorHeight)
                        }
                        Box(Modifier.fillMaxWidth().height(sectorHeight.dp).padding(horizontal = 4.dp)) {
                            rects.forEach { rect -> HeatTileBox(rect, open) }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun HeatTileBox(rect: HeatRect, open: (Route) -> Unit) {
    val stock = rect.item.stock
    val gap = 3f
    val w = (rect.w - gap).coerceAtLeast(0f)
    val h = (rect.h - gap).coerceAtLeast(0f)
    val x = rect.x + gap / 2f
    val y = rect.y + gap / 2f
    Box(
        Modifier
            .offset(x = x.dp, y = y.dp)
            .size(w.dp, h.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(heatColor(stock.changePercent))
            .clickable { open(Route.StockDetail(stock.symbol)) }
            .padding(4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stock.symbol,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = when {
                    w >= 110f && h >= 64f -> 14.sp
                    w >= 64f && h >= 44f -> 12.sp
                    else -> 9.sp
                },
                maxLines = 1,
            )
            if (w >= 70f && h >= 52f) {
                Text(plain1(stock.ltp), color = Color.White, fontSize = 11.sp, maxLines = 1)
                Text(
                    "${if (stock.changePercent > 0) "+" else ""}${plainNum(stock.changePercent)}%",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Index detail (tap target from Market Indices rows)
// ---------------------------------------------------------------------------

@Composable
fun IndexDetailScreen(app: AppData, symbol: String, name: String, back: () -> Unit) {
    val index = (app.home.indices + app.home.subIndices).firstOrNull { it.symbol == symbol }
        ?: app.home.indices.firstOrNull()
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(name.ifBlank { symbol }, onBack = back)
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(16.dp),
                ) {
                    if (index != null) {
                        Text(index.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(index.symbol, fontSize = 12.sp, color = GrayText)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val tint = if (index.change < 0) Red else if (index.change > 0) Green else GrayText
                            Chip(plain1(index.value), bg = tint, fontSize = 15)
                            Chip((if (index.change > 0) "+" else "") + plainNum(index.change, 1), bg = tint, fontSize = 15)
                            Chip("${plainNum(index.changePercent)}%", bg = tint, fontSize = 15)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(Fmt.indexTime(app.home.statusTime), fontSize = 12.sp, color = GrayText)
                        index.sector?.let { sec ->
                            Spacer(Modifier.height(4.dp))
                            Text(sec, fontSize = 12.sp, color = GrayText)
                        }
                    } else {
                        Text("Index", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    }
                }
            }
            if (symbol.equals("NEPSE", ignoreCase = true)) {
                item {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardWhite).padding(12.dp),
                    ) {
                        NepseChart(
                            app.chartPoints,
                            false,
                            Modifier.fillMaxWidth().height(190.dp),
                            lineColor = if ((index?.change ?: 0.0) >= 0) Green else ChartLine,
                            labelDecimals = 0,
                        )
                    }
                }
            }
            val sectorItems = if (index?.sector != null) {
                app.stocks.filter { it.sector == index.sector }.sortedByDescending { it.turnover }.take(20)
            } else {
                app.stocks.sortedByDescending { it.turnover }.take(20)
            }
            item {
                Text(
                    if (index?.sector != null) "Top constituents · ${index.sector}" else "Most active scrips",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = DarkText,
                )
            }
            items(sectorItems.size) { i ->
                val st = sectorItems[i]
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StockLogo(st.iconUrl, 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(st.symbol, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(st.name, fontSize = 11.sp, color = GrayText, maxLines = 1)
                    }
                    Text(plain1(st.ltp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "${plainNum(st.changePercent)}%",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (st.changePercent < 0) Red else if (st.changePercent > 0) Green else GrayText,
                    )
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}
