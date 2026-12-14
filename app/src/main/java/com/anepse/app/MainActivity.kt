package com.anepse.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocalStores.init(applicationContext)
        LocalDb.init(applicationContext)
        NewsAlerts.init(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = HeaderBg,
                    background = AppBg,
                    surface = CardWhite,
                ),
                typography = AnepseTypography,
            ) {
                Root()
            }
        }
    }
}

sealed class Route {
    data object Home : Route()
    data object News : Route()
    data object Search : Route()
    data class StockDetail(val symbol: String, val tab: Int = 0) : Route()
    data object CompareStocks : Route()
    data class IndexDetail(val symbol: String, val name: String) : Route()
    data object MarketIndices : Route()
    data object Portfolio : Route()
    data object Watchlist : Route()
    data object Services : Route()
    data object Learn : Route()
    data object Profile : Route()
    data object Settings : Route()
    data object Notifications : Route()
    data object PremiumZone : Route()
    data object TradersZone : Route()
    data object MyNotes : Route()
    data object StockAlerts : Route()
    data class Tool(val name: String) : Route()
    data class Chart(val symbol: String) : Route()
    data class Article(
        val url: String,
        val title: String,
        val source: String,
        val date: String,
        val fallback: String,
    ) : Route()
}

@Composable
fun Root() {
    val ctx = LocalContext.current
    var data by remember { mutableStateOf<AppData?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(reloadKey) {
        val loaded = withContext(Dispatchers.IO) { runCatching { DataLoader.load(ctx) }.getOrNull() }
        data = loaded
        loadFailed = loaded == null
        if (loaded != null) {
            // Direct-from-NEPSE sync into the on-device DB + local engines.
            // Best-effort: without connectivity the bundled snapshot and
            // already-imported DB keep serving every screen.
            runCatching { NepseSync.sync(loaded, ctx) }
        }
    }
    // No splash screen: Home opens directly as soon as the bundled data is
    // ready. While it loads, show only the plain home background (matching
    // the window background in themes.xml); a failed load gets a minimal
    // retry prompt with no branding.
    val app = data ?: run {
        if (loadFailed) {
            Box(Modifier.fillMaxSize().background(AppBg), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Could not load bundled market data.",
                        color = GrayText,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(
                        "TAP TO RETRY",
                        color = HeaderBg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(LightGray)
                            .clickable(onClick = { loadFailed = false; reloadKey++ })
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
            }
        } else {
            Box(Modifier.fillMaxSize().background(AppBg))
        }
        return
    }

    val stack = remember { mutableStateListOf<Route>(Route.Home) }
    val current = stack.last()
    val keyboard = LocalSoftwareKeyboardController.current
    val open: (Route) -> Unit = {
        if (stack.last() != it) {
            keyboard?.hide()
            stack.add(it)
        }
    }
    val back: () -> Unit = {
        keyboard?.hide()
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
    BackHandler(enabled = stack.size > 1) { back() }

    // Live prices: poll NEPSE directly every 15s during market hours
    // (60s otherwise). Each poll refreshes the snapshot + incremental
    // floorsheet into LocalDb and recomputes quotes/candles on-device.
    LaunchedEffect(app) {
        while (true) {
            val open = NepseSync.isMarketOpen()
            kotlinx.coroutines.delay(if (open) 15_000L else 60_000L)
            if (NepseSync.isMarketOpen()) {
                runCatching { NepseSync.poll(app) }
                val currentRoute = stack.lastOrNull()
                if (currentRoute is Route.StockDetail) {
                    runCatching { NepseSync.refreshSymbol(app, currentRoute.symbol) }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(AppBg)) {
        when (current) {
            is Route.Home -> HomeScreen(app, open)
            is Route.News -> NewsScreen(app, back, open)
            is Route.Search -> SearchScreen(app, back, open)
            is Route.StockDetail -> StockDetailScreen(app, current.symbol, back, open, current.tab)
            is Route.CompareStocks -> CompareStocksScreen(app, back, open)
            is Route.IndexDetail -> IndexDetailScreen(app, current.symbol, current.name, back)
            is Route.MarketIndices -> MarketIndicesScreen(app, back, open)
            is Route.Portfolio -> PortfolioScreen(app, back, open)
            is Route.Watchlist -> WatchlistScreen(app, back, open)
            is Route.Services -> ServicesScreen(app, back, open)
            is Route.Learn -> LearnScreen(back, open)
            is Route.Profile -> ProfileScreen(app, back, open)
            is Route.Settings -> SettingsScreen(app, back)
            is Route.Notifications -> NotificationsScreen(back, open)
            is Route.PremiumZone -> PremiumZoneScreen(back, open)
            is Route.TradersZone -> TradersZoneScreen(back, open)
            is Route.MyNotes -> MyNotesScreen(back)
            is Route.StockAlerts -> StockAlertsScreen(app, back)
            is Route.Tool -> ToolScreen(app, current.name, back, open)
            is Route.Chart -> AdvancedChartScreen(app, current.symbol, back)
            is Route.Article -> ArticleReaderScreen(
                url = current.url, title = current.title, source = current.source,
                date = current.date, fallback = current.fallback, back = back,
            )
        }
        if (current is Route.Home) {
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                BottomNavBar { idx ->
                    open(
                        when (idx) {
                            0 -> Route.Portfolio
                            1 -> Route.Watchlist
                            2 -> Route.Services
                            3 -> Route.Learn
                            else -> Route.Profile
                        }
                    )
                }
            }
        }
    }
}
