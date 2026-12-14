package com.anepse.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------------------
// Economy / Other Information screens. Data comes from bundled snapshots of
// the same public economy endpoints the original app uses (mirrored by the
// Go backend at GET /api/v1/economy/{item}); assets/data/economy/*.json.
// ---------------------------------------------------------------------------

internal fun economyRoot(ctx: Context, item: String): JSONObject? {
    // Direct-from-API fixture cache first (PublicData), bundled asset fallback.
    val cached = runCatching { LocalDb.get().getFixture("economy-$item") }.getOrNull()
    if (!cached.isNullOrBlank()) {
        val root = runCatching { JSONObject(cached) }.getOrNull()
        if (root != null) return root
    }
    val text = runCatching {
        ctx.assets.open("data/economy/$item.json").bufferedReader().use { it.readText() }
    }.getOrNull() ?: return null
    return runCatching { JSONObject(text) }.getOrNull()
}

internal fun economyDataArray(ctx: Context, item: String): JSONArray {
    val root = economyRoot(ctx, item) ?: return JSONArray()
    return root.optJSONArray("data") ?: JSONArray()
}

@Composable
private fun EconomyListScaffold(title: String, back: () -> Unit, subtitle: String, content: @Composable (Modifier) -> Unit) {
    ToolScaffold(title, back, subtitle) { modifier -> content(modifier) }
}

@Composable
fun ForexScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val rows = remember {
        val arr = economyDataArray(ctx, "forex")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = rows.filter {
        query.isBlank() ||
            it.optString("currencyCode").contains(query, true) ||
            it.optString("currencyName").contains(query, true)
    }
    EconomyListScaffold("Forex", back, "${rows.size} currencies · NRB reference rates") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search currency")
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(filtered, key = { it.optString("currencyCode") }) { o ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${o.optString("currencyName")} (${o.optString("currencyCode")})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DarkText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Unit ${o.optInt("unit", 1)} · ${o.optString("date").take(10)}",
                                fontSize = 11.sp,
                                color = GrayText,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Buy ${plainNum(o.optDouble("buyRate"), 2)}", fontSize = 12.sp, color = Green, fontWeight = FontWeight.SemiBold)
                            Text("Sell ${plainNum(o.optDouble("sellRate"), 2)}", fontSize = 12.sp, color = Red, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item { EmptyState("No currencies", "No forex rows match in the bundled snapshot.") }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
fun GoldSilverScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val rows = remember {
        val arr = economyDataArray(ctx, "gold-silver")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    EconomyListScaffold("Gold/Silver Rates", back, "Bundled snapshot · per tola unless stated") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            items(rows, key = { it.optString("symbol") }) { o ->
                val history = o.optJSONArray("priceHistory")
                val firstPrice = history?.optJSONObject(0)?.optDouble("price", 0.0) ?: 0.0
                val lastPrice = if (history != null && history.length() > 0) {
                    history.optJSONObject(history.length() - 1)?.optDouble("price", 0.0) ?: 0.0
                } else 0.0
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(o.optString("name"), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                            Text("${o.optString("symbol")} · ${o.optString("unit")}", fontSize = 11.sp, color = GrayText)
                        }
                        Text(
                            "Rs ${Fmt.indian(o.optDouble("price"), 0)}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            "${if (o.optDouble("change") > 0) "+" else ""}${plainNum(o.optDouble("change"), 2)} (${plainNum(o.optDouble("changePercent"), 2)}%)",
                            fontSize = 12.sp,
                            color = if (o.optDouble("changePercent") < 0) Red else Green,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text("Updated ${o.optString("lastUpdated").take(10)}", fontSize = 11.sp, color = GrayText)
                    }
                    if (history != null && history.length() > 1) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "History range: Rs ${Fmt.indian(lastPrice, 0)} – Rs ${Fmt.indian(firstPrice, 0)} (${history.length()} days)",
                            fontSize = 11.sp,
                            color = GrayText,
                        )
                    }
                }
            }
            if (rows.isEmpty()) {
                item { EmptyState("No gold/silver rates", "The bundled snapshot has no rows for this series.") }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun FuelScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val rows = remember {
        val arr = economyDataArray(ctx, "fuel")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    EconomyListScaffold("Fuel Prices", back, "Petroleum prices (NOC)") { modifier ->
        if (rows.isEmpty()) {
            Column(modifier.fillMaxSize()) {
                EmptyState(
                    "No fuel prices in snapshot",
                    "The upstream feed returned no rows when this snapshot was taken. Prices refresh from the backend when Go service syncs.",
                )
            }
        } else {
            LazyColumn(
                modifier,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows, key = { it.optString("name") + it.optString("symbol") }) { o ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                    ) {
                        Text(o.optString("name"), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                        Text("Rs ${plainNum(o.optDouble("price"), 2)} / ${o.optString("unit")}", fontSize = 13.sp, color = DarkText)
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
fun InflationScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val root = remember { economyRoot(ctx, "inflation") }
    val data = root?.optJSONObject("data")
    val years = remember {
        val arr = data?.optJSONArray("availableFiscalYears")
        if (arr == null) emptyList() else (0 until arr.length()).map { arr.optString(it) }
    }
    var selectedYear by rememberSaveable { mutableStateOf(data?.optString("fiscalYear", "") ?: "") }
    val rates = remember(selectedYear) {
        if (selectedYear == (data?.optString("fiscalYear", "") ?: "")) {
            val arr = data?.optJSONArray("rates")
            if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        } else emptyList()
    }
    EconomyListScaffold("Inflation", back, "Monthly inflation rate (y-o-y %)") { modifier ->
        Column(modifier.fillMaxSize()) {
            if (years.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                ) {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(years) { year ->
                            val active = year == selectedYear
                            Text(
                                year,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) Color.White else HeaderBg,
                                modifier = Modifier.clip(RoundedCornerShape(16.dp))
                                    .background(if (active) HeaderBg else Color.White)
                                    .clickable { selectedYear = year }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(rates, key = { it.optString("month") }) { o ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(o.optString("month"), fontSize = 14.sp, color = DarkText, modifier = Modifier.weight(1f))
                        Text("${plainNum(o.optDouble("rate"), 2)}%", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    }
                }
                if (rates.isEmpty()) {
                    item {
                        EmptyState(
                            "No rates for $selectedYear",
                            "Only the latest fiscal year's monthly rates are in the bundled snapshot.",
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
fun GlobalMarketsScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val regions = remember {
        val arr = economyDataArray(ctx, "global-markets")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    EconomyListScaffold("Global Markets", back, "World indices snapshot") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            regions.forEach { region ->
                item {
                    Text(
                        region.optString("regionName"),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = DarkText,
                    )
                }
                val indices = region.optJSONArray("globalIndices")
                if (indices != null) {
                    items((0 until indices.length()).mapNotNull { indices.optJSONObject(it) }, key = { it.optString("symbol") }) { o ->
                        val pct = o.optDouble("changePercent")
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(o.optString("name"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText, maxLines = 1)
                                Text("${o.optString("country")} · ${o.optString("status")}", fontSize = 11.sp, color = GrayText, maxLines = 1)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(plainNum(o.optDouble("currentValue"), 2), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DarkText)
                                Text(
                                    "${if (pct > 0) "+" else ""}${plainNum(pct, 2)}%",
                                    fontSize = 12.sp,
                                    color = if (pct < 0) Red else Green,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
            if (regions.isEmpty()) {
                item { EmptyState("No global markets", "The bundled snapshot has no rows for this series.") }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun EventsScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val rows = remember {
        val arr = economyDataArray(ctx, "events")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = rows.filter {
        query.isBlank() || it.optString("eventDetails").contains(query, true)
    }
    EconomyListScaffold("Events", back, "${rows.size} notices · latest first") { modifier ->
        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                ToolSearchField(query, { query = it }, "Search events")
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(filtered, key = { it.optString("eventDate") + it.optString("eventDetails").hashCode() }) { o ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                    ) {
                        Text(o.optString("eventDate").take(10), fontSize = 11.sp, color = GrayText)
                        Spacer(Modifier.height(3.dp))
                        Text(o.optString("eventDetails"), fontSize = 13.sp, color = DarkText)
                    }
                }
                if (filtered.isEmpty()) {
                    item { EmptyState("No events", "No events match in the bundled snapshot.") }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// NRB Indicators hub + per-category lists
// ---------------------------------------------------------------------------

private val nrbCategories = listOf(
    "nrb-annual-reports" to "Annual Reports",
    "nrb-board-members" to "Board Members",
    "nrb-circulars" to "Circulars",
    "nrb-financial-indicators" to "Financial Indicators",
    "nrb-media-releases" to "Media Releases",
    "nrb-monetary-policy" to "Monetary Policy",
    "nrb-monthly-statistics" to "Monthly Statistics",
    "nrb-notices" to "Notices",
)

@Composable
fun NrbIndicatorsScreen(back: () -> Unit, open: (Route) -> Unit) {
    EconomyListScaffold("NRB Indicators", back, "Nepal Rastra Bank publications") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(nrbCategories) { (slug, label) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)
                        .clickable { open(Route.Tool("NRB Category|$slug|$label")) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = GrayText, modifier = Modifier.size(17.dp))
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun NrbCategoryScreen(slug: String, label: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val dataNode = remember(slug) {
        val root = economyRoot(ctx, slug)
        root?.opt("data")
    }
    val rows = remember(slug) {
        when (val node = dataNode) {
            is JSONArray -> (0 until node.length()).mapNotNull { node.optJSONObject(it) }
            is JSONObject -> listOf(node)
            else -> emptyList()
        }
    }
    EconomyListScaffold(label, back, "NRB · bundled snapshot") { modifier ->
        if (rows.isEmpty()) {
            Column(modifier.fillMaxSize()) {
                EmptyState("No data", "This NRB series is not in the bundled snapshot.")
            }
            return@EconomyListScaffold
        }
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Financial indicators arrive as two key/value groups — flatten.
            val flatRows = rows.flatMap { o ->
                if (o.has("financialIndicators") || o.has("otherIndicators")) {
                    val out = mutableListOf<JSONObject>()
                    listOf("financialIndicators", "otherIndicators").forEach { group ->
                        val g = o.optJSONArray(group)
                        if (g != null) {
                            for (i in 0 until g.length()) {
                                val item = g.optJSONObject(i) ?: continue
                                val keys = item.keys()
                                while (keys.hasNext()) {
                                    val k = keys.next()
                                    out.add(JSONObject().put("title", k).put("value", item.opt(k).toString()))
                                }
                            }
                        }
                    }
                    out
                } else listOf(o)
            }
            items(flatRows, key = { it.optString("title") + it.optString("date") + it.optString("name") }) { o ->
                val title = o.optString("title").ifBlank { o.optString("name") }
                val date = o.optString("date").take(10)
                val value = o.opt("value")?.toString()
                val designation = o.optString("designation")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite)
                        .clickable(enabled = o.optString("launchUrl").isNotBlank()) {
                            openWebUrl(ctx, o.optString("launchUrl"))
                        }
                        .padding(12.dp),
                ) {
                    if (title.isNotBlank()) {
                        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                    }
                    if (designation.isNotBlank()) {
                        Text(designation, fontSize = 12.sp, color = GrayText)
                    }
                    if (value != null && title.isNotBlank()) {
                        Text(value, fontSize = 12.sp, color = DarkText)
                    }
                    val meta = listOfNotNull(
                        date.takeIf { it.isNotBlank() },
                        o.optString("appointedDate").take(10).takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(meta, fontSize = 11.sp, color = GrayText)
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun VegetablePriceScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val rows = remember {
        val arr = economyDataArray(ctx, "vegetable-price")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    EconomyListScaffold("Vegetable Price", back, "Daily wholesale vegetable prices") { modifier ->
        if (rows.isEmpty()) {
            Column(modifier.fillMaxSize().padding(16.dp)) {
                EmptyState(
                    "No vegetable prices in snapshot",
                    "This series is not part of the bundled snapshot yet. The screen is wired to the same economy pipeline as the other Other Information tools and will populate when the backend carries the series.",
                )
            }
        } else {
            LazyColumn(
                modifier,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows, key = { it.optString("name") + it.optString("commodity") }) { o ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardWhite).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            o.optString("name").ifBlank { o.optString("commodity") },
                            fontSize = 13.sp,
                            color = DarkText,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            plainNum(o.optDouble("price"), 2),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText,
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}
