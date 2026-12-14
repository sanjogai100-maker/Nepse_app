package com.anepse.app

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.WorkspacePremium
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import androidx.compose.ui.layout.ContentScale

private fun openWeb(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

// ---------------------------------------------------------------------------
// Dividends
// ---------------------------------------------------------------------------

@Composable
fun DividendsScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var onlyLatest by rememberSaveable { mutableStateOf(true) }
    val all = app.tools.dividends
    val rows = remember(all, query, sort, onlyLatest) {
        val q = query.trim().lowercase()
        var base = all.filter { q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q) }
        if (onlyLatest) {
            base = base.groupBy { it.symbol }.mapNotNull { (_, list) -> list.maxByOrNull { it.fiscalYear } }
        }
        when (sort) {
            1 -> base.sortedByDescending { it.total }
            2 -> base.sortedByDescending { it.cash }
            3 -> base.sortedByDescending { it.bonus }
            4 -> base.sortedBy { it.symbol }
            else -> base.sortedByDescending { it.total }
        }
    }
    ToolScaffold("Dividend Kings", back, "Announced dividends from ${all.size} disclosures · ${if (onlyLatest) "latest fiscal year per company" else "all fiscal years"}") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search company or symbol")
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf("Latest FY", "All FY").forEachIndexed { index, label ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if ((index == 0) == onlyLatest) HeaderBg else CardWhite)
                                .clickable { onlyLatest = index == 0 }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(label, color = if ((index == 0) == onlyLatest) Color.White else Color(0xFF526266), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.width(2.dp))
                    listOf("Total", "Cash", "Bonus", "A-Z").forEachIndexed { index, label ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (sort == index) Color(0xFFE8C86B) else CardWhite)
                                .clickable { sort = index }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(label, color = if (sort == index) Color(0xFF2B2100) else Color(0xFF526266), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Text(
                "${rows.size} companies",
                Modifier.padding(horizontal = 14.dp),
                fontSize = 11.sp,
                color = GrayText,
            )
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rows, key = { it.symbol + it.fiscalYear }) { item ->
                    DividendRow(item) { open(Route.StockDetail(item.symbol)) }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
private fun DividendRow(item: DividendItem, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(CardWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StockLogo(item.iconUrl, 42.dp)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text("(${item.symbol}) ${item.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(
                "FY ${item.fiscalYear.ifBlank { "—" }} · ${item.status.ifBlank { "Announced" }}" +
                    if (item.bookClosureDate.isNotBlank()) " · book closure ${item.bookClosureDate}" else "",
                fontSize = 10.sp,
                color = GrayText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Chip("Cash ${Fmt.trim(item.cash)}%", bg = Color(0xFF2E7D7B), fontSize = 9, horizontal = 5.dp, vertical = 2.dp)
                Chip("Bonus ${Fmt.trim(item.bonus)}%", bg = Color(0xFF6E66B8), fontSize = 9, horizontal = 5.dp, vertical = 2.dp)
                if (item.total >= 20) Chip("King", bg = Color(0xFFD5B44B), fg = Color(0xFF2B2100), fontSize = 9, horizontal = 5.dp, vertical = 2.dp)
            }
        }
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.trim(item.total) + "%", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = HeaderBg)
            Text("total", fontSize = 10.sp, color = GrayText)
        }
    }
}

// ---------------------------------------------------------------------------
// IPO pipeline and result helper
// ---------------------------------------------------------------------------

@Composable
fun IpoScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }
    val rows = remember(app.tools.ipo, query) {
        val q = query.trim().lowercase()
        app.tools.ipo.filter { q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q) || it.sector.lowercase().contains(q) || it.stage.lowercase().contains(q) }
    }
    ToolScaffold("IPO Pipeline", back, "${app.tools.ipo.size} public offerings tracked · ${Fmt.day(app.home.statusTime)} snapshot") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search IPO, FPO, right share or sector")
            }
            Text("${rows.size} issues", Modifier.padding(horizontal = 14.dp), fontSize = 11.sp, color = GrayText)
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(rows, key = { it.symbol + it.applicationDate + it.name }) { item ->
                    val openCard = expanded == item.symbol + item.applicationDate
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardWhite)
                            .clickable { expanded = if (openCard) null else item.symbol + item.applicationDate }
                            .padding(13.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${item.symbol} · ${item.name}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 2)
                                Spacer(Modifier.height(3.dp))
                                Text(item.sector.ifBlank { "Public offering" }, fontSize = 11.sp, color = GrayText)
                            }
                            Chip(item.stage, bg = if (item.stage == "Pipeline") Color(0xFF6E66B8) else Color(0xFF2E7D7B), fontSize = 9, horizontal = 7.dp, vertical = 3.dp)
                        }
                        Spacer(Modifier.height(9.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            IpoMetric("Price", "Rs ${Fmt.trim(item.price)}")
                            IpoMetric("Units", Fmt.compactShares(item.units.toDouble()))
                            IpoMetric("Amount", Fmt.compactMoney(item.totalAmount))
                            IpoMetric("Applied", item.applicationDate.ifBlank { "—" })
                        }
                        if (openCard) {
                            Spacer(Modifier.height(9.dp))
                            Text(
                                "Issue manager: ${item.issueManager.ifBlank { "—" }}",
                                fontSize = 11.sp,
                                color = GrayText,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(item.remarks.ifBlank { "No remarks published." }, fontSize = 12.sp, color = DarkText)
                        }
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
private fun IpoMetric(label: String, value: String) {
    Column {
        Text(label, fontSize = 9.sp, color = GrayText)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1)
    }
}

@Composable
fun IpoResultScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val context = LocalContext.current
    var boid by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    ToolScaffold("IPO Result", back, "Bulk IPO allotment check without ads or waiting") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(CardWhite)
                        .padding(14.dp)
                ) {
                    Text("Check your allotment", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(4.dp))
                    Text("Results are published by CDSC. Enter your BOID to validate it, then continue to the official result page.", fontSize = 12.sp, color = GrayText)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFFF2F4F5))
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = boid,
                            onValueChange = { boid = it.filter { c -> c.isDigit() }.take(16) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = DarkText),
                            decorationBox = { inner ->
                                if (boid.isEmpty()) Text("16-digit BOID / shareholder number", fontSize = 13.sp, color = GrayText)
                                inner()
                            },
                        )
                    }
                    if (message != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(message!!, fontSize = 11.sp, color = if (boid.length == 16) Green else Red)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(HeaderBg)
                            .clickable {
                                message = if (boid.length == 16) "BOID looks valid. Opening the official CDSC result page…" else "Enter all 16 digits of your BOID."
                                if (boid.length == 16) openWeb(context, "https://iporesult.cdsc.com.np/")
                            }
                            .padding(horizontal = 20.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Continue to CDSC", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
            item { Text("Recently tracked issues", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText) }
            items(app.tools.ipo.take(8), key = { it.symbol + it.applicationDate }) { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardWhite)
                        .clickable { open(Route.StockDetail(item.symbol)) }
                        .padding(11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${item.symbol} · ${item.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${item.stage} · ${item.applicationDate}", fontSize = 10.sp, color = GrayText)
                    }
                    Text("Rs ${Fmt.trim(item.price)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                }
            }
            item { Spacer(Modifier.height(18.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Mergers
// ---------------------------------------------------------------------------

@Composable
fun MergerScreen(app: AppData, back: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var completedOnly by rememberSaveable { mutableStateOf(false) }
    val rows = remember(app.tools.mergers, query, completedOnly) {
        val q = query.trim().lowercase()
        app.tools.mergers.filter {
            (!completedOnly || it.completed) && (q.isEmpty() || listOf(it.one, it.two, it.merged, it.oneSymbol, it.twoSymbol, it.sector).any { v -> v.lowercase().contains(q) })
        }
    }
    ToolScaffold("Merger & Acquisition", back, "${app.tools.mergers.size} merger and acquisition records") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search company, symbol or sector")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf("All records" to false, "Completed" to true).forEach { (label, value) ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (completedOnly == value) HeaderBg else CardWhite)
                                .clickable { completedOnly = value }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(label, color = if (completedOnly == value) Color.White else Color(0xFF526266), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(rows, key = { it.oneSymbol + it.twoSymbol + it.mouDate }) { item ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardWhite)
                            .padding(13.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (item.completed) "COMPLETED" else if (item.isAcquisition) "ACQUISITION" else "MERGER", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (item.completed) Green else Color(0xFF6E66B8)).padding(horizontal = 6.dp, vertical = 2.dp))
                            Spacer(Modifier.weight(1f))
                            Text(item.sector, fontSize = 10.sp, color = GrayText)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(item.one, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(item.oneSymbol, fontSize = 11.sp, color = GrayText)
                        Spacer(Modifier.height(4.dp))
                        Text(if (item.isAcquisition) "acquires" else "merges with", fontSize = 11.sp, color = GoldIcon, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(item.two, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text(item.twoSymbol, fontSize = 11.sp, color = GrayText)
                        if (item.swapRatio.isNotBlank()) {
                            Spacer(Modifier.height(7.dp))
                            Chip("Swap ratio ${item.swapRatio}", bg = Color(0xFF2E7D7B), fontSize = 10, horizontal = 7.dp, vertical = 3.dp)
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            "MoU ${item.mouDate.ifBlank { "—" }} · Approval ${item.approvalDate.ifBlank { "—" }} · Effective ${item.effectiveDate.ifBlank { "—" }}",
                            fontSize = 10.sp,
                            color = GrayText,
                        )
                    }
                }
                if (rows.isEmpty()) item { EmptyState("No matching records") }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Mutual funds
// ---------------------------------------------------------------------------

@Composable
fun MutualFundScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    val rows = remember(app.tools.mutualFunds, query, sort) {
        val q = query.trim().lowercase()
        val base = app.tools.mutualFunds.filter { q.isEmpty() || it.symbol.lowercase().contains(q) || it.name.lowercase().contains(q) }
        when (sort) {
            1 -> base.sortedBy { it.discountPercent ?: 0.0 }
            2 -> base.sortedByDescending { it.weeklyNav ?: 0.0 }
            3 -> base.sortedBy { it.maturityDate }
            else -> base.sortedByDescending { it.ltp }
        }
    }
    ToolScaffold("Mutual Fund Unlock", back, "Closed-end fund NAVs, discounts and maturity dates · ${app.tools.mutualFunds.size} funds") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search mutual fund")
                Spacer(Modifier.height(8.dp))
                SortChips(listOf("Default", "Discount", "NAV", "Maturity"), sort) { sort = it }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(rows, key = { it.symbol }) { fund ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(CardWhite)
                            .clickable { if (app.stock(fund.symbol) != null) open(Route.StockDetail(fund.symbol)) }
                            .padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StockLogo(fund.iconUrl, 42.dp)
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text("(${fund.symbol}) ${fund.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "NAV ${fund.weeklyNav?.let { Fmt.trim(it) } ?: "—"} · ${fund.weeklyDate.ifBlank { "—" }} · matures ${fund.maturityDate.ifBlank { "—" }}",
                                fontSize = 10.sp,
                                color = GrayText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Chip(fund.type.ifBlank { "Closed end" }, bg = Color(0xFF6E66B8), fontSize = 9, horizontal = 5.dp, vertical = 2.dp)
                                Chip("${fund.holdingStocks} holdings", bg = Color(0xFF2E7D7B), fontSize = 9, horizontal = 5.dp, vertical = 2.dp)
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Fmt.trim(fund.ltp), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                            Spacer(Modifier.height(3.dp))
                            val discount = fund.discountPercent
                            if (discount != null) {
                                Chip("${Fmt.percent(discount)}%", bg = changeBg(discount), fontSize = 9, horizontal = 5.dp, vertical = 2.dp)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Brokers
// ---------------------------------------------------------------------------

@Composable
fun BrokerDirectoryScreen(app: AppData, back: () -> Unit) {
    val all = app.tools.brokers.ifEmpty {
        app.brokers.map {
            BrokerInfo(it.id, it.code, it.name, it.imageUrl, it.rating, it.ratings, it.turnover30, 0.0, 0, 0.0, 0.0)
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<BrokerInfo?>(null) }
    val current = selected
    if (current != null) {
        BrokerDetailScreen(current, onBack = { selected = null })
        return
    }
    val rows = remember(all, query, sort) {
        val q = query.trim().lowercase()
        val base = all.filter { q.isEmpty() || it.code.contains(q) || it.name.lowercase().contains(q) }
        when (sort) {
            1 -> base.sortedByDescending { it.rating }
            2 -> base.sortedBy { it.code.toIntOrNull() ?: 999 }
            3 -> base.sortedByDescending { it.branches }
            else -> base.sortedByDescending { it.turnover30 }
        }
    }
    ToolScaffold("Broker Directory", back, "${all.size} licensed brokers · 30-day turnover, ratings and service metrics") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search broker name or code")
                Spacer(Modifier.height(8.dp))
                SortChips(listOf("Turnover", "Rating", "Code", "Branches"), sort) { sort = it }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rows, key = { it.id }) { broker ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(CardWhite)
                            .clickable { selected = broker }
                            .padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(42.dp).clip(CircleShape).background(Color(0xFFEAF0F1)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(broker.code, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = HeaderBg)
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(broker.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text("Broker ${broker.code} · ${broker.branches} branches · transfer ${Fmt.trim(broker.transferDays, 1)}d", fontSize = 10.sp, color = GrayText, maxLines = 1)
                            Spacer(Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFF5B301), modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("${Fmt.trim(broker.rating, 1)} · ${broker.ratings} ratings", fontSize = 10.sp, color = GrayText)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Fmt.compactMoney(broker.turnover30), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = HeaderBg)
                            Text("30d turnover", fontSize = 9.sp, color = GrayText)
                        }
                    }
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
fun BrokerDetailScreen(broker: BrokerInfo, onBack: () -> Unit) {
    ToolScaffold("Broker ${broker.code}", onBack) { modifier ->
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
                        .padding(16.dp)
                ) {
                    Text(broker.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Chip("Broker ${broker.code}", bg = Gold, fg = Color(0xFF2B2100), fontSize = 10)
                        Chip("${Fmt.trim(broker.rating, 1)} ★", bg = Color.White.copy(alpha = 0.15f), fontSize = 10)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        BrokerStat("30d turnover", Fmt.compactMoney(broker.turnover30))
                        BrokerStat("Latest", Fmt.compactMoney(broker.latestTurnover))
                        BrokerStat("Branches", broker.branches.toString())
                    }
                }
            }
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardWhite)
                        .padding(14.dp)
                ) {
                    Text("Service metrics", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(9.dp))
                    MetricLine("Average share transfer", "${Fmt.trim(broker.transferDays, 1)} days")
                    MetricLine("Average cash deposit", "${Fmt.trim(broker.depositDays, 1)} days")
                    MetricLine("Total ratings", broker.ratings.toString())
                    MetricLine("Broker ID", broker.id.toString())
                }
            }
            item { Text("Tap back to return to the broker directory.", fontSize = 12.sp, color = GrayText) }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun BrokerStat(label: String, value: String) {
    Column {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
        Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, fontSize = 12.sp, color = GrayText, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
    }
}

// ---------------------------------------------------------------------------
// Competition & training
// ---------------------------------------------------------------------------

@Composable
fun CompetitionScreen(app: AppData, back: () -> Unit) {
    val context = LocalContext.current
    val c = app.tools.competition
    ToolScaffold("Competition", back, "Paper-trading contest on live NEPSE prices") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(HeaderBg)
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.EmojiEvents, contentDescription = null, tint = Gold, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name.ifBlank { "Anepse Trade Competition" }, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (c.phase.equals("Ended", true)) "${c.phase} · registration closed" else "${c.phase.ifBlank { "Open" }} · you are entered automatically",
                                color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp,
                            )
                        }
                        Chip(
                            when {
                                c.registrationOpen -> "Registration open"
                                c.phase.equals("Ended", true) -> "Ended"
                                else -> "Live"
                            },
                            bg = if (c.registrationOpen) Green else if (c.phase.equals("Ended", true)) Color(0xFF8A9499) else Gold,
                            fg = if (c.registrationOpen) Color.White else Color(0xFF2B2100),
                            fontSize = 9, horizontal = 7.dp, vertical = 3.dp,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        BrokerStat("Wallet", Fmt.compactMoney(c.startingBalance))
                        BrokerStat("Participants", Fmt.num(c.participantCount.toDouble(), 0))
                        BrokerStat("Companies", c.eligibleCompanyCount.toString())
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("${c.startDate} → ${c.endDate}", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                }
            }
            item {
                InfoCard("How it works") { Text(c.description.ifBlank { "A free paper-trading contest with a virtual wallet and live NEPSE prices." }, fontSize = 12.sp, color = DarkText) }
            }
            item {
                InfoCard("Rules") {
                    Text(c.rules.ifBlank { "Standard NEPSE settlement and circuit rules apply." }.take(2200), fontSize = 12.sp, color = DarkText)
                }
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(CardWhite)
                        .clickable { openWeb(context, "https://sharehubnepal.com/market-tool/virtual-trading") }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Groups, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Open the live competition", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text("Leaderboard, orders and profile live on Anepse.", fontSize = 11.sp, color = GrayText)
                    }
                    Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = GrayText, modifier = Modifier.size(18.dp))
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun LiveTrainingScreen(app: AppData, back: () -> Unit) {
    val context = LocalContext.current
    ToolScaffold("Live Training", back, "Cohort-based classes from the Anepse team") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            items(app.tools.training, key = { it.id }) { item ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(CardWhite)
                ) {
                    if (!item.imageUrl.isNullOrBlank()) {
                        SubcomposeAsyncImage(
                            model = Fmt.iconUrl(item.imageUrl),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                        )
                    }
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Chip(if (item.upcoming) "Upcoming" else "Live", bg = if (item.upcoming) Gold else Green, fg = if (item.upcoming) Color(0xFF2B2100) else Color.White, fontSize = 9, horizontal = 7.dp, vertical = 3.dp)
                            Spacer(Modifier.weight(1f))
                            Text(item.mode, fontSize = 10.sp, color = GrayText)
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(item.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Spacer(Modifier.height(4.dp))
                        Text("${item.trainer} · ${item.date} · ${item.enrollments} enrolled", fontSize = 11.sp, color = GrayText)
                        Spacer(Modifier.height(8.dp))
                        Text(item.description.take(420).trim(), fontSize = 12.sp, color = DarkText)
                        Spacer(Modifier.height(11.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Rs ${Fmt.trim(item.price)}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = HeaderBg)
                            if (item.markedPrice > item.price) {
                                Spacer(Modifier.width(7.dp))
                                Text("Rs ${Fmt.trim(item.markedPrice)}", fontSize = 12.sp, color = GrayText, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                            }
                            Spacer(Modifier.weight(1f))
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(HeaderBg)
                                    .clickable { openWeb(context, "https://sharehubnepal.com/marketplace/live-training") }
                                    .padding(horizontal = 15.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Enroll", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Outlined.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardWhite)
            .padding(14.dp)
    ) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
        Spacer(Modifier.height(7.dp))
        content()
    }
}

// ---------------------------------------------------------------------------
// Odd lot opportunities (real small-lot floorsheet trades)
// ---------------------------------------------------------------------------

data class OddLotRow(
    val symbol: String,
    val name: String,
    val iconUrl: String?,
    val lastRate: Double,
    val quantity: Long,
    val trades: Int,
    val buyers: List<String>,
    val sellers: List<String>,
)

@Composable
fun OddLotScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    val rows = remember(app.tools, app.stocks) {
        val out = mutableListOf<OddLotRow>()
        for (stock in app.stocks) {
            val sheet = app.tools.floorsheet(stock.symbol) ?: continue
            val odd = sheet.trades.filter { it.quantity in 1..9 }
            if (odd.isEmpty()) continue
            out.add(
                OddLotRow(
                    stock.symbol, stock.name, stock.iconUrl,
                    odd.maxByOrNull { it.time }?.rate ?: stock.ltp,
                    odd.sumOf { it.quantity },
                    odd.size,
                    odd.map { it.buyerBrokerName }.distinct().take(3),
                    odd.map { it.sellerBrokerName }.distinct().take(3),
                )
            )
        }
        out.sortedByDescending { it.quantity }
    }
    ToolScaffold("Odd Lot Buy/Sell", back, "Small-lot trades captured in the bundled floorsheet · ${rows.size} symbols") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardWhite)
                        .padding(14.dp)
                ) {
                    Text("How odd lots work", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(5.dp))
                    Text("Odd-lot orders are for quantities below one board lot (usually 10 shares). Place them through your broker; this screen shows real small-lot prints from the latest floorsheet so you can see where they traded.", fontSize = 12.sp, color = GrayText)
                }
            }
            items(rows, key = { it.symbol }) { row ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(CardWhite)
                        .clickable { open(Route.StockDetail(row.symbol)) }
                        .padding(11.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StockLogo(row.iconUrl, 40.dp)
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text("(${row.symbol}) ${row.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${row.trades} odd-lot prints · ${row.quantity} shares", fontSize = 10.sp, color = GrayText)
                        }
                        Text("Rs ${Fmt.trim(row.lastRate)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Buyers: ${row.buyers.joinToString(", ").ifBlank { "—" }}", fontSize = 10.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Sellers: ${row.sellers.joinToString(", ").ifBlank { "—" }}", fontSize = 10.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (rows.isEmpty()) item { EmptyState("No odd-lot prints", "The bundled floorsheet has no quantities below 10.") }
            item { Spacer(Modifier.height(18.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Courses
// ---------------------------------------------------------------------------

@Composable
fun CoursesScreen(open: (Route) -> Unit, back: () -> Unit) {
    ToolScaffold("Video Courses", back, "${courses.size} lessons in the offline library") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(courses) { course ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardWhite)
                        .clickable { open(Route.Tool("Video Lesson|${course.title}")) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.width(108.dp).height(66.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE8EFF0)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AssetImage(course.asset, Modifier.fillMaxSize())
                        Icon(Icons.Outlined.PlayCircle, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(course.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text("${course.series} · ${course.episode}", fontSize = 10.sp, color = GrayText)
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun CourseDetailScreen(title: String, back: () -> Unit) {
    val context = LocalContext.current
    val course = courses.firstOrNull { it.title == title } ?: courses.first()
    ToolScaffold("Video Lesson", back) { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(CardWhite)
                ) {
                    Box(Modifier.fillMaxWidth().height(200.dp).background(HeaderBg), contentAlignment = Alignment.Center) {
                        AssetImage(course.asset, Modifier.fillMaxSize())
                        Icon(Icons.Outlined.PlayCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(58.dp))
                    }
                    Column(Modifier.padding(15.dp)) {
                        Text(course.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Spacer(Modifier.height(5.dp))
                        Text("${course.series} · ${course.episode} · Anepse Education", fontSize = 11.sp, color = GrayText)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "This lesson is part of the Anepse education library. The full video is published on the Anepse YouTube channel; the button below opens the matching search so you can continue watching without an account.",
                            fontSize = 12.sp,
                            color = GrayText,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(22.dp))
                                .background(HeaderBg)
                                .clickable {
                                    openWeb(
                                        context,
                                        "https://www.youtube.com/results?search_query=" + Uri.encode("Anepse " + course.title),
                                    )
                                }
                                .padding(horizontal = 18.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.PlayCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Watch on YouTube", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            item { Text("More lessons", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText) }
            items(courses.filter { it.title != course.title }.take(5)) { other ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardWhite)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.School, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(9.dp))
                    Text(other.title, fontSize = 12.sp, color = DarkText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// All tools index
// ---------------------------------------------------------------------------

@Composable
fun AllToolsScreen(back: () -> Unit, open: (Route) -> Unit) {
    val groups = listOf(
        "Your Info" to listOf("Portfolio", "Watchlist", "My Notes", "Odd Lot Buy/Sell", "Stock Alerts", "IPO Result", "My Brokers", "Competition", "Live Training", "Video Courses"),
        "NEPSE" to listOf("Market Depth", "Live Nepse", "Floorsheet", "Stock Price", "Top Traders", "Top Gainers", "Top Losers", "Market Indices", "Index Contribution", "Sectorwise Summary", "Datewise Indices", "Datewise Market Cap.", "Datewise Summary", "52 Week High/Low", "Price/Volume Analysis", "Mutual Funds", "Bulk Transactions", "Listed Stocks", "Gdp vs Nepse", "Top Brokers", "Heat Map", "Price Volume Actions", "Technical Analysis", "Chart Patterns", "Sector Performance", "Market Summary", "Broker Rankings", "Advanced Screener", "Top Turnover", "Top Transactions"),
        "News & Investment" to listOf("News", "Proposed Dividends", "Upcoming Issues", "Auction", "Current Issues", "Events", "Prospectus", "IPO Pipeline", "Broker List", "Dividend Analysis"),
        "Stock Information" to listOf("Fundamentals", "Dividends", "Stock News", "Financial Reports", "Announcements"),
        "Market Tools" to listOf("Calculator", "Compare Stocks", "Meroshare"),
        "Other Information" to listOf("Inflation", "NRB Indicators", "Merger and Acquisition", "Gold/Silver Rates", "Forex", "Global Markets", "Fuel Prices", "Vegetable Price"),
        "Anepse Exclusive" to listOf("Group Chat", "Educational Videos", "Discussion Forum"),
        "Fundamentals" to listOf("YoY Growth Lens"),
        "Premium" to listOf("Accumulation Distribution", "Broker Analysis", "Broker Favourites", "Stockwise Analysis", "Price vs Volume", "Zero Sum Floorsheet", "Aggressive Holdings", "Broker Stock Trading Chart", "Stocks By M. Cap", "Hot/Trending Stocks", "Promoter Shares Unlock", "Mutual Fund Unlock", "Dividend Kings", "Investment Time Machine", "Advanced Charts", "Fundamentals Pro"),
        "Traders" to listOf("Candlestick Patterns", "Consolidating Stocks", "Breakout Stocks", "Breakdown Stocks", "Support Resistance", "Fresh Indicator Signals", "Technical Indicators", "Trend Signals", "Divergence Signals", "Volume Shockers", "Volatile Stocks", "Volume Scan", "Bulk Transactions", "Player Choices", "Circuit Setup", "Unusual Trades", "Seasonality", "Relative Strength", "Technical Screener", "RSI Scanner", "Strong Trends", "Stage 2 Leaders", "Buy the Dip", "Momentum Confirmation", "Turnarounds & Warnings", "Steady Compounders", "Backtesting"),
    )
    ToolScaffold("All Tools", back, "Every Premium and Traders Zone feature is unlocked") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            groups.forEach { (group, names) ->
                item { Text(group, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.padding(top = 6.dp)) }
                items(names.distinct(), key = { group + it }) { name ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(CardWhite)
                            .clickable {
                                when (name) {
                                    "Portfolio" -> open(Route.Portfolio)
                                    "Watchlist" -> open(Route.Watchlist)
                                    "My Notes" -> open(Route.MyNotes)
                                    "Stock Alerts" -> open(Route.StockAlerts)
                                    "Market Indices" -> open(Route.MarketIndices)
                                    "News" -> open(Route.News)
                                    "Compare Stocks" -> open(Route.CompareStocks)
                                    else -> open(Route.Tool(name))
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, modifier = Modifier.weight(1f))
                        Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = GrayText, modifier = Modifier.size(16.dp))
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
