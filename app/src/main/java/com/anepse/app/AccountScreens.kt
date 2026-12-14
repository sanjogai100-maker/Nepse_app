package com.anepse.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// Portfolios
// ---------------------------------------------------------------------------

@Composable
fun PortfolioScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var showDialog by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var symbol by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var buyPrice by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(
            title = "Portfolios",
            onBack = back,
            trailing = {
                IconButton(onClick = { open(Route.Search) }) {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = Color.White)
                }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("New portfolio") },
                            onClick = { menu = false; showDialog = true },
                        )
                        if (PortfolioStore.items.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Clear all portfolios") },
                                onClick = { menu = false; PortfolioStore.clear() },
                            )
                        }
                    }
                }
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (PortfolioStore.items.isEmpty()) {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    NoDataArt()
                    Spacer(Modifier.height(22.dp))
                    Text("No Portfolio Added", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DarkText)
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(PortfolioStore.items.toList()) { portfolio ->
                        val stock = app.stock(portfolio.symbol)
                        val ltp = stock?.ltp ?: portfolio.buyPrice
                        val current = ltp * portfolio.quantity
                        val cost = portfolio.buyPrice * portfolio.quantity
                        val profit = current - cost
                        val profitPct = if (cost > 0) profit / cost * 100.0 else 0.0
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardWhite)
                                .clickable { open(Route.StockDetail(portfolio.symbol)) }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(portfolio.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "${portfolio.symbol} · ${Fmt.num(portfolio.quantity, 0)} shares @ Rs ${Fmt.num(portfolio.buyPrice)}",
                                    fontSize = 12.sp,
                                    color = GrayText,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "${if (profit >= 0) "+" else ""}Rs ${Fmt.num(profit)} (${Fmt.percent(profitPct)}%)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (profit >= 0) Green else Red,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Rs ${Fmt.num(current)}", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText)
                                Text("Current Value", fontSize = 11.sp, color = GrayText)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(86.dp)) }
                }
            }
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(18.dp)
                    .shadow(10.dp, RoundedCornerShape(28.dp))
                    .clip(RoundedCornerShape(28.dp))
                    .background(HeaderBg)
                    .clickable { showDialog = true }
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(10.dp))
                Text("ADD PORTFOLIO", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showDialog) {
        AnepseDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("New Portfolio") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("Portfolio name") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = symbol,
                        onValueChange = { symbol = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(12) },
                        singleLine = true,
                        label = { Text("Stock symbol (e.g. NABIL)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it.filter { c -> c.isDigit() }.take(9) },
                        singleLine = true,
                        label = { Text("Quantity") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = buyPrice,
                        onValueChange = { buyPrice = it.filter { c -> c.isDigit() || c == '.' }.take(10) },
                        singleLine = true,
                        label = { Text("Buy price (Rs)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val valid = name.isNotBlank() && app.stock(symbol) != null &&
                        (quantity.toDoubleOrNull() ?: 0.0) > 0 &&
                        (buyPrice.toDoubleOrNull() ?: 0.0) > 0
                    if (symbol.isNotBlank() && app.stock(symbol) == null) {
                        Text("Unknown symbol in the bundled market", fontSize = 11.sp, color = Red)
                    } else if (!valid) {
                        Text("Enter a name, a listed symbol, quantity and buy price.", fontSize = 11.sp, color = GrayText)
                    }
                }
            },
            confirmButton = {
                val valid = name.isNotBlank() && app.stock(symbol) != null &&
                    (quantity.toDoubleOrNull() ?: 0.0) > 0 &&
                    (buyPrice.toDoubleOrNull() ?: 0.0) > 0
                TextButton(onClick = {
                    if (valid) {
                        PortfolioStore.add(
                            Portfolio(
                                name.trim(),
                                symbol.trim().uppercase(),
                                quantity.toDouble(),
                                buyPrice.toDouble(),
                            )
                        )
                        name = ""
                        symbol = ""
                        quantity = ""
                        buyPrice = ""
                        showDialog = false
                    }
                }) { Text("Add", color = if (valid) HeaderBg else GrayText, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel", color = GrayText) }
            },
        )
    }
}

@Composable
private fun NoDataArt() {
    AssetImage(
        "no_data.png",
        Modifier
            .width(250.dp)
            .height(196.dp),
    )
}

// ---------------------------------------------------------------------------
// Watchlist
// ---------------------------------------------------------------------------

@Composable
fun WatchlistScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(
            title = "Watchlist",
            onBack = back,
            trailing = {
                IconButton(onClick = { open(Route.Search) }) {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = Color.White)
                }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Add stocks") },
                            onClick = { menu = false; open(Route.Search) },
                        )
                        if (WatchlistStore.symbols.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Clear watchlist") },
                                onClick = { menu = false; WatchlistStore.clear() },
                            )
                        }
                    }
                }
            },
        )
        if (WatchlistStore.symbols.isEmpty()) {
            EmptyState(
                title = "No stocks in watchlist",
                subtitle = "Search for a stock and tap the star to add it",
                action = "ADD STOCKS",
                onAction = { open(Route.Search) },
            )
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("My Watchlist", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Spacer(Modifier.weight(1f))
                        Text("${WatchlistStore.symbols.size} ${if (WatchlistStore.symbols.size == 1) "stock" else "stocks"}", fontSize = 12.sp, color = GrayText)
                    }
                }
                items(WatchlistStore.symbols.toList(), key = { it }) { symbol ->
                    val stock = app.stock(symbol)
                    if (stock != null) {
                        StockRow(
                            stock,
                            onClick = { open(Route.StockDetail(symbol)) },
                            trailing = {
                                Text(
                                    Fmt.num(stock.ltp, 1),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DarkText,
                                )
                                IconButton(onClick = { WatchlistStore.toggle(symbol) }) {
                                    Icon(Icons.Outlined.Star, contentDescription = "Remove", tint = Gold, modifier = Modifier.size(21.dp))
                                }
                            },
                        )
                        Box(Modifier.fillMaxWidth().height(2.dp).background(CardWhite))
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Profile
// ---------------------------------------------------------------------------

@Composable
fun ProfileScreen(app: AppData, back: () -> Unit, open: (Route) -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(AppBg)) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(HeaderBg)
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().height(54.dp)) {
                IconButton(onClick = back, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    "Profile",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(112.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF12494B)),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.anepse_logo),
                        contentDescription = null,
                        modifier = Modifier.size(92.dp).clip(CircleShape),
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(Color(0xFFE8C86B))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("ALL ACCESS", color = Color(0xFF2B2100), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("Anepse Trader", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Premium + Traders Zone unlocked",
                color = Color.White.copy(alpha = 0.75f),
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    "No login required",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(26.dp))
        }

        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                GroupCard {
                    ProfileRow(
                        icon = Icons.Outlined.WorkspacePremium,
                        title = "All Features Unlocked",
                        subtitle = "Premium Zone and Traders Zone included",
                        tint = Color(0xFF8B5CF6),
                        background = Color(0xFFF1EAFE),
                        onClick = { open(Route.PremiumZone) },
                    )
                    ProfileDivider()
                    ProfileRow(
                        icon = Icons.Outlined.StickyNote2,
                        title = "My Notes",
                        subtitle = "Your research, saved in one place",
                        tint = Color(0xFF3B82F6),
                        background = Color(0xFFE8F0FE),
                        onClick = { open(Route.MyNotes) },
                    )
                    ProfileDivider()
                    ProfileRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = "Stock Alerts",
                        subtitle = "Price alerts for your watchlist",
                        tint = Color(0xFFF59E0B),
                        background = Color(0xFFFEF3C7),
                        onClick = { open(Route.StockAlerts) },
                    )
                    ProfileDivider()
                    ProfileRow(
                        icon = Icons.Outlined.Visibility,
                        title = "Watchlist",
                        subtitle = "${WatchlistStore.symbols.size} ${if (WatchlistStore.symbols.size == 1) "stock" else "stocks"} tracked",
                        tint = Color(0xFF0EA5E9),
                        background = Color(0xFFE0F2FE),
                        onClick = { open(Route.Watchlist) },
                    )
                }
            }
            item {
                GroupCard {
                    ProfileRow(
                        icon = Icons.Outlined.Chat,
                        title = "Contact Us",
                        subtitle = "Get help via WhatsApp",
                        tint = Color(0xFF22A45D),
                        background = Color(0xFFE9F8EF),
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://sharehubnepal.com/"))
                                )
                            }
                        },
                    )
                    ProfileDivider()
                    ProfileRow(
                        icon = Icons.Outlined.Settings,
                        title = "Settings",
                        subtitle = "App preferences",
                        tint = Color(0xFF6B7280),
                        background = Color(0xFFF0F1F2),
                        onClick = { open(Route.Settings) },
                    )
                    ProfileDivider()
                    ProfileRow(
                        icon = Icons.Filled.DeleteOutline,
                        title = "Clear App Data",
                        subtitle = "Reset notes, alerts and watchlist",
                        tint = Color(0xFFEF4444),
                        background = Color(0xFFFEE9E7),
                        onClick = { confirmClear = true },
                    )
                }
            }
            item {
                Text(
                    "Anepse 10.2.8 • native build",
                    fontSize = 11.sp,
                    color = GrayText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (confirmClear) {
        AnepseDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear app data?") },
            text = { Text("This removes your local notes, alerts and watchlist. Market data stays intact.") },
            confirmButton = {
                TextButton(onClick = {
                    NotesStore.clear()
                    AlertStore.clear()
                    WatchlistStore.clear()
                    PortfolioStore.clear()
                    confirmClear = false
                }) { Text("Clear", color = Red, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel", color = GrayText) }
            },
        )
    }
}

@Composable
private fun GroupCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CardWhite),
        content = content,
    )
}

@Composable
private fun ProfileDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 74.dp).height(0.6.dp).background(Color(0xFFEDEFF1)))
}

@Composable
private fun ProfileRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    background: Color,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(background),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = Color(0xFFB9C1C4))
    }
}

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

@Composable
fun SettingsScreen(app: AppData, back: () -> Unit) {
    val priceAlerts = SettingsStore.priceAlerts
    val newsAlerts = SettingsStore.newsAlerts
    val marketReminder = SettingsStore.marketReminder
    var aboutOpen by remember { mutableStateOf(false) }
    var privacyOpen by remember { mutableStateOf(false) }
    var showLanguage by remember { mutableStateOf(false) }
    var showTheme by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar("Settings", onBack = back)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { BackendSettingsCard(app) }
            item {
                GroupCard {
                    SettingSwitchRow(
                        icon = Icons.Outlined.Notifications,
                        title = "Price Alerts",
                        subtitle = "Notify when watchlist prices move",
                        checked = priceAlerts,
                        onCheckedChange = { SettingsStore.updatePriceAlerts(it) },
                    )
                    ProfileDivider()
                    SettingSwitchRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = "News Notifications",
                        subtitle = "Market news and announcements",
                        checked = newsAlerts,
                        onCheckedChange = { SettingsStore.updateNewsAlerts(it) },
                    )
                    ProfileDivider()
                    SettingSwitchRow(
                        icon = Icons.Outlined.Info,
                        title = "Market Open Reminder",
                        subtitle = "Remind me before the bell",
                        checked = marketReminder,
                        onCheckedChange = { SettingsStore.updateMarketReminder(it) },
                    )
                }
            }
            item {
                GroupCard {
                    ProfileRow(
                        icon = Icons.Outlined.Language,
                        title = "Language",
                        subtitle = "English / नेपाली",
                        tint = Color(0xFF0EA5E9),
                        background = Color(0xFFE0F2FE),
                        onClick = { showLanguage = true },
                    )
                    ProfileDivider()
                    ProfileRow(
                        icon = Icons.Outlined.Palette,
                        title = "Theme",
                        subtitle = "Light",
                        tint = Color(0xFF8B5CF6),
                        background = Color(0xFFF1EAFE),
                        onClick = { showTheme = true },
                    )
                }
            }
            item {
                GroupCard {
                    ProfileRow(
                        icon = Icons.Outlined.Info,
                        title = "About Anepse",
                        subtitle = "Version 10.2.8 (clone)",
                        tint = Color(0xFF6B7280),
                        background = Color(0xFFF0F1F2),
                        onClick = { aboutOpen = true },
                    )
                    ProfileDivider()
                    ProfileRow(
                        icon = Icons.Outlined.Security,
                        title = "Privacy Policy",
                        subtitle = "How your data is handled",
                        tint = Color(0xFF22A45D),
                        background = Color(0xFFE9F8EF),
                        onClick = { privacyOpen = true },
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (aboutOpen) {
        AnepseDialog(
            onDismissRequest = { aboutOpen = false },
            title = { Text("Anepse") },
            text = { Text("A native Android recreation of the Anepse market app. All premium tools and Traders Zone features are unlocked; no account or subscription is required.") },
            confirmButton = { TextButton(onClick = { aboutOpen = false }) { Text("Close", color = HeaderBg) } },
        )
    }
    if (privacyOpen) {
        AnepseDialog(
            onDismissRequest = { privacyOpen = false },
            title = { Text("Privacy") },
            text = { Text("Market data comes from the bundled snapshot and, when reachable, your own self-hosted backend (Settings → Backend). Notes, alerts, watchlist and portfolio entries stay on your device.") },
            confirmButton = { TextButton(onClick = { privacyOpen = false }) { Text("Close", color = HeaderBg) } },
        )
    }
    if (showLanguage) {
        AnepseDialog(
            onDismissRequest = { showLanguage = false },
            title = { Text("Language") },
            text = { Text("This native offline build ships in English. The Nepali content from the original app is not bundled, so switching locale would only change labels while leaving lessons in English.") },
            confirmButton = {
                TextButton(onClick = { showLanguage = false }) { Text("Keep English", color = HeaderBg, fontWeight = FontWeight.Bold) }
            },
        )
    }
    if (showTheme) {
        AnepseDialog(
            onDismissRequest = { showTheme = false },
            title = { Text("Theme") },
            text = { Text("The clone uses the original app's light theme. A dark theme is not part of the bundled 10.2.8 experience, so it is intentionally not offered here.") },
            confirmButton = {
                TextButton(onClick = { showTheme = false }) { Text("OK", color = HeaderBg, fontWeight = FontWeight.Bold) }
            },
        )
    }
}

@Composable
private fun BackendSettingsCard(app: AppData) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var status by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    var busy by androidx.compose.runtime.remember { mutableStateOf(false) }
    var syncTick by androidx.compose.runtime.remember { mutableIntStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val mo = NepseClient().ping()
        status = if (mo != null) {
            "NEPSE · ${mo.isOpen.ifBlank { "—" }}${if (mo.asOf.isNotBlank()) " · ${mo.asOf.take(16).replace("T", " ")}" else ""}"
        } else {
            "NEPSE unreachable (on-device data in use)"
        }
    }
    val dbCounts = remember(syncTick) {
        runCatching {
            val db = LocalDb.get()
            db.stockCount() to db.tradeCount()
        }.getOrNull()
    }
    GroupCard {
        Column(Modifier.padding(14.dp)) {
            Text("Live data · direct from NEPSE", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Spacer(Modifier.height(4.dp))
            Text(status ?: "Checking NEPSE…", fontSize = 12.sp, color = GrayText)
            Text(
                "Last sync: ${NepseSync.lastSyncAt?.take(19)?.replace("T", " ") ?: "—"}",
                fontSize = 12.sp,
                color = GrayText,
            )
            Text(NepseSync.lastSyncMessage, fontSize = 12.sp, color = GrayText)
            if (dbCounts != null) {
                Text(
                    "On-device DB: ${dbCounts.first} stocks · ${Fmt.indian(dbCounts.second.toDouble(), 0)} trades",
                    fontSize = 12.sp,
                    color = GrayText,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (busy) "WORKING…" else "SYNC NOW",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(HeaderBg)
                        .clickable(enabled = !busy) {
                            busy = true
                            scope.launch {
                                NepseSync.sync(app, ctx)
                                val mo = NepseClient().ping()
                                status = if (mo != null) "NEPSE · ${mo.isOpen.ifBlank { "—" }}" else "NEPSE unreachable (on-device data in use)"
                                syncTick++
                                busy = false
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
                Text(
                    "REFRESH MARKET DATA",
                    color = HeaderBg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(0xFFEAF0F1))
                        .clickable(enabled = !busy) {
                            busy = true
                            scope.launch {
                                NepseSync.sync(app, ctx)
                                syncTick++
                                busy = false
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "The app scrapes nepalstock.com.np directly (snapshot + floorsheet), stores it in its own SQLite database, and computes every tool on-device. No server needed.",
                fontSize = 11.sp,
                color = GrayText,
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF0F1F2)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color(0xFF4B5563), modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Text(subtitle, fontSize = 11.sp, color = GrayText, maxLines = 1)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = HeaderBg,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFFCBD2D5),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

// ---------------------------------------------------------------------------
// Notifications
// ---------------------------------------------------------------------------

@Composable
fun NotificationsScreen(back: () -> Unit, open: (Route) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val items = NewsAlerts.items
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(
            "Notifications",
            onBack = back,
            trailing = {
                if (items.isNotEmpty()) {
                    Text(
                        "Clear all",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { NewsAlerts.clearAll() }.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            },
        )
        if (items.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(CardWhite),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Notifications,
                        contentDescription = null,
                        tint = HeaderBg,
                        modifier = Modifier.size(44.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text("No notifications yet", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Spacer(Modifier.height(6.dp))
                Text(
                    "News mentioning your watchlist and price-alert crossings will appear here.",
                    fontSize = 13.sp,
                    color = GrayText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.id }) { n ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite)
                            .clickable {
                                NewsAlerts.markRead(n.id)
                                if (n.url.isNotBlank()) {
                                    open(
                                        Route.Article(
                                            url = n.url,
                                            title = n.title,
                                            source = n.source,
                                            date = n.timeIso,
                                            fallback = n.title,
                                        ),
                                    )
                                }
                            }
                            .padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!n.read) {
                            Box(
                                Modifier.size(9.dp).clip(CircleShape).background(RedChip),
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                n.title,
                                fontSize = 13.sp,
                                fontWeight = if (n.read) FontWeight.Normal else FontWeight.Bold,
                                color = DarkText,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                listOfNotNull(
                                    n.symbol.takeIf { it.isNotBlank() },
                                    n.source.takeIf { it.isNotBlank() },
                                    Fmt.ago(n.timeIso).takeIf { it.isNotBlank() },
                                ).joinToString(" · "),
                                fontSize = 11.sp,
                                color = GrayText,
                            )
                        }
                        if (n.kind == "price") {
                            Spacer(Modifier.width(8.dp))
                            Chip(n.symbol, bg = HeaderBg, fontSize = 9, horizontal = 7.dp, vertical = 3.dp)
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// My notes
// ---------------------------------------------------------------------------

@Composable
fun MyNotesScreen(back: () -> Unit) {
    var showDialog by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(
            title = "My Notes",
            onBack = back,
            trailing = {
                IconButton(onClick = { showDialog = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "New note", tint = Color.White)
                }
            },
        )
        if (NotesStore.items.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Outlined.StickyNote2, null, tint = Color(0xFFB9C1C4), modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(14.dp))
                Text("No notes yet", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Spacer(Modifier.height(6.dp))
                Text("Tap + to write down an idea.", fontSize = 13.sp, color = GrayText)
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(NotesStore.items.toList(), key = { it.id }) { note ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CardWhite)
                            .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(note.text, fontSize = 14.sp, color = DarkText)
                            Spacer(Modifier.height(6.dp))
                            Text("Saved on this device", fontSize = 11.sp, color = GrayText)
                        }
                        IconButton(onClick = { NotesStore.remove(note) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = GrayText)
                        }
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
    if (showDialog) {
        AnepseDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("New Note") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Write a note") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    NotesStore.add(draft)
                    draft = ""
                    showDialog = false
                }) { Text("Save", color = HeaderBg, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel", color = GrayText) }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Stock alerts
// ---------------------------------------------------------------------------

@Composable
fun StockAlertsScreen(app: AppData, back: () -> Unit) {
    var showDialog by remember { mutableStateOf(false) }
    var symbol by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(
            title = "Stock Alerts",
            onBack = back,
            trailing = {
                IconButton(onClick = { showDialog = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "New alert", tint = Color.White)
                }
            },
        )
        if (AlertStore.items.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Outlined.NotificationsActive, null, tint = Color(0xFFB9C1C4), modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(14.dp))
                Text("No price alerts", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Spacer(Modifier.height(6.dp))
                Text("Tap + to set an alert on any stock.", fontSize = 13.sp, color = GrayText)
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(AlertStore.items.toList()) { alert ->
                    val stock = app.stock(alert.symbol)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CardWhite)
                            .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StockLogo(stock?.iconUrl, 42.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(alert.symbol, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
                            Text(
                                "Alert at Rs ${Fmt.num(alert.price, 2)}",
                                fontSize = 12.sp,
                                color = GrayText,
                            )
                        }
                        if (stock != null) {
                            Text(
                                "Rs ${Fmt.num(stock.ltp, 1)}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (stock.change < 0) Red else Green,
                            )
                        }
                        IconButton(onClick = { AlertStore.remove(alert) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = GrayText)
                        }
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }

    if (showDialog) {
        AnepseDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("New Price Alert") },
            text = {
                Column {
                    OutlinedTextField(
                        value = symbol,
                        onValueChange = { symbol = it.uppercase(); error = "" },
                        singleLine = true,
                        label = { Text("Symbol") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = price,
                        onValueChange = { price = it; error = "" },
                        singleLine = true,
                        label = { Text("Alert price (Rs)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (error.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(error, fontSize = 12.sp, color = Red)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = price.toDoubleOrNull()
                    when {
                        app.stock(symbol) == null -> error = "Unknown symbol. Open Search to check it."
                        value == null || value <= 0 -> error = "Enter a valid price."
                        else -> {
                            AlertStore.add(symbol, value)
                            symbol = ""
                            price = ""
                            showDialog = false
                        }
                    }
                }) { Text("Add", color = HeaderBg, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel", color = GrayText) }
            },
        )
    }
}
