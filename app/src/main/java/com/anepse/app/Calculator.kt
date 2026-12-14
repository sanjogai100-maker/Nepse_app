package com.anepse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// Calculator — exact clone of the original's 6-tab calculator
// (Buy / Sell / Adjustment / SIP / Graham / Averaging), including the
// result summaries verified against the original on-device.
// Broker commission slabs verified at Rs 50k/60k/100k/500k/1M/2.5M trade
// values; SEBON levy 0.015%; DP fee Rs 25 per transaction.
// ---------------------------------------------------------------------------

internal fun brokerCommission(amount: Double): Double {
    val rate = when {
        amount <= 50_000 -> 0.0036
        amount <= 500_000 -> 0.0033
        amount <= 2_000_000 -> 0.0031
        amount <= 5_000_000 -> 0.0027
        else -> 0.0025
    }
    return amount * rate
}

internal fun sebonCommission(amount: Double): Double = amount * 0.00015

internal fun rsMoney(v: Double): String = "Rs ${Fmt.indianTrim(v, 2)}"

@Composable
fun CalculatorScreen(back: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar("Calculator", onBack = back)
        Column(Modifier.background(HeaderBg)) {
            DarkTabsScrollable(listOf("Buy", "Sell", "Adjustment", "SIP", "Graham", "Averaging"), tab) { tab = it }
            Spacer(Modifier.height(6.dp))
        }
        when (tab) {
            0 -> CalcBuy()
            1 -> CalcSell()
            2 -> CalcAdjustment()
            3 -> CalcSip()
            4 -> CalcGraham()
            else -> CalcAveraging()
        }
    }
}

@Composable
private fun CalcField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = { onValueChange(it) },
            placeholder = { Text(placeholder, color = GrayText, fontSize = 14.sp) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = HeaderBg,
                unfocusedBorderColor = Color(0xFFC9D2D4),
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
            ),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, color = DarkText),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CalcButton(onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(HeaderBg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("CALCULATE", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CalcResult(title: String, rows: List<Pair<String, String>>, highlightLast: Boolean = true) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, Color(0xFF9DB3B1), RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = DarkText,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFF2F5F5))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        rows.forEachIndexed { i, (label, value) ->
            val lastHighlight = highlightLast && i == rows.lastIndex
            Row(
                Modifier.fillMaxWidth()
                    .then(if (lastHighlight) Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFF2F5F5)) else Modifier)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, fontSize = 14.sp, color = DarkText, modifier = Modifier.weight(1f))
                Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = DarkText)
            }
            if (i < rows.lastIndex) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE8EDED)))
            }
        }
    }
}

private fun parseDouble(s: String): Double = s.replace(",", "").trim().toDoubleOrNull() ?: 0.0

@Composable
private fun CalcBuy() {
    var units by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf<List<Pair<String, String>>?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            CalcField("Units", units, { units = it }, "Eg: 500")
            CalcField("Buying Price (Per Unit)", price, { price = it }, "Eg: 500")
        }
        item {
            CalcButton {
                val u = parseDouble(units)
                val p = parseDouble(price)
                result = if (u > 0 && p > 0) {
                    val total = u * p
                    val sebon = sebonCommission(total)
                    val broker = brokerCommission(total)
                    val paying = total + sebon + broker + 25.0
                    listOf(
                        "Total Share Amount" to rsMoney(total),
                        "SEBON Commission" to rsMoney(sebon),
                        "Broker Commission" to rsMoney(broker),
                        "DP Fee" to rsMoney(25.0),
                        "Cost Per Share" to rsMoney(paying / u),
                        "Total Paying Amount" to rsMoney(paying),
                    )
                } else null
            }
        }
        result?.let { rows ->
            item { CalcResult("Buy Calculation Summary", rows) }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun CalcSegment(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFFEAF0F1))
            .padding(3.dp),
    ) {
        options.forEachIndexed { i, label ->
            val active = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(21.dp))
                    .background(if (active) HeaderBg else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active) Color.White else Color(0xFF4A5A5C),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CalcSell() {
    var buyType by rememberSaveable { mutableStateOf(0) } // 0 Secondary, 1 IPO/Primary
    var units by rememberSaveable { mutableStateOf("") }
    var purchased by rememberSaveable { mutableStateOf("") }
    var selling by rememberSaveable { mutableStateOf("") }
    var sellerType by rememberSaveable { mutableStateOf(0) } // 0 Individual, 1 Institutional
    var cgtIndex by rememberSaveable { mutableStateOf(0) }
    var waccOn by rememberSaveable { mutableStateOf(true) }
    var result by rememberSaveable { mutableStateOf<List<Pair<String, String>>?>(null) }
    val cgtRates = listOf(5.0, 3.75, 10.0, 7.5)
    val cgtLabels = listOf("5%", "3.75%", "10%", "7.5%")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) {
                Text("Buy Type", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                Spacer(Modifier.height(6.dp))
                CalcSegment(listOf("Secondary Buy", "Primary (IPO) Buy"), buyType, { buyType = it }, Modifier.fillMaxWidth())
            }
            CalcField("Units", units, { units = it }, "Eg: 500")
            CalcField(
                "Purchased Price (Per Unit)", purchased, { purchased = it }, "Eg: 500",
                trailing = {
                    Row(
                        Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF5CB85C))
                            .clickable { waccOn = !waccOn }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Toggle", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Outlined.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                },
            )
            CalcField("Selling Price (Per Unit)", selling, { selling = it }, "Eg: 500")
            Column(Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) {
                Text("Seller Type", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                Spacer(Modifier.height(6.dp))
                CalcSegment(listOf("Individual", "Institutional"), sellerType, {
                    sellerType = it
                    cgtIndex = if (it == 0) 0 else 2
                }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Text("Capital Gain Tax", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                Spacer(Modifier.height(6.dp))
                CalcSegment(cgtLabels, cgtIndex, { cgtIndex = it }, Modifier.fillMaxWidth())
            }
        }
        item {
            CalcButton {
                val u = parseDouble(units)
                val purch = parseDouble(purchased)
                val sell = parseDouble(selling)
                result = if (u > 0 && purch > 0 && sell > 0) {
                    val buyAmt = u * purch
                    val buyFees = if (buyType == 1) {
                        25.0 // primary allotment: DP fee only
                    } else {
                        sebonCommission(buyAmt) + brokerCommission(buyAmt) + 25.0
                    }
                    val wacc = if (waccOn) purch + buyFees / u else purch
                    val purchaseCost = wacc * u
                    val sellAmt = u * sell
                    val sebon = sebonCommission(sellAmt)
                    val broker = brokerCommission(sellAmt)
                    val sellFees = sebon + broker + 25.0
                    val gain = sellAmt - purchaseCost - sellFees
                    val rate = cgtRates[cgtIndex]
                    val cgt = if (gain > 0) gain * rate / 100.0 else 0.0
                    val recv = sellAmt - sellFees - cgt
                    listOf(
                        "Total Share Amount" to rsMoney(sellAmt),
                        "Purchased Price (WACC)" to rsMoney(wacc),
                        "SEBON Commission" to rsMoney(sebon),
                        "Broker Commission" to rsMoney(broker),
                        "DP Fee" to rsMoney(25.0),
                        "Capital Gain Tax (${plainNum(rate)})" to rsMoney(cgt),
                        "Recv. Amount" to rsMoney(recv),
                        "Profit:" to rsMoney(recv - purchaseCost),
                    )
                } else null
            }
        }
        result?.let { rows -> item { CalcResult("Sell Calculation Summary", rows) } }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun CalcAdjustment() {
    var kind by rememberSaveable { mutableStateOf(1) } // 0 Right, 1 Bonus, 2 Cash
    var marketPrice by rememberSaveable { mutableStateOf("") }
    var pct by rememberSaveable { mutableStateOf("") }
    var paidUp by rememberSaveable { mutableStateOf("100") }
    var result by rememberSaveable { mutableStateOf<List<Pair<String, String>>?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
        item { Spacer(Modifier.height(10.dp)) }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                listOf("Right Share", "Bonus Share", "Cash Dividend").forEachIndexed { i, label ->
                    Row(
                        Modifier.clickable { kind = i; result = null },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(22.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .border(2.dp, HeaderBg, androidx.compose.foundation.shape.CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (kind == i) {
                                Box(Modifier.size(11.dp).clip(androidx.compose.foundation.shape.CircleShape).background(HeaderBg))
                            }
                        }
                        Spacer(Modifier.width(7.dp))
                        Text(label, fontSize = 14.sp, color = DarkText)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            CalcField("Market Price (Before Book Closure)", marketPrice, { marketPrice = it }, "Eg: 500")
            when (kind) {
                0 -> {
                    CalcField("Right Share Percentage", pct, { pct = it }, "Eg: 10%")
                    CalcField("Paid-up Value per Share", paidUp, { paidUp = it }, "Eg: 100")
                }
                2 -> {
                    CalcField("Cash Dividend Percentage", pct, { pct = it }, "Eg: 10%")
                    CalcField("Paid-up Value per Share", paidUp, { paidUp = it }, "Eg: 100")
                }
                else -> CalcField("Bonus Share Percentage", pct, { pct = it }, "Eg: 10%")
            }
        }
        item {
            CalcButton {
                val mp = parseDouble(marketPrice)
                val p = parseDouble(pct)
                val fv = parseDouble(paidUp).takeIf { it > 0 } ?: 100.0
                result = if (mp > 0 && p >= 0) {
                    val (adj, label, detail) = when (kind) {
                        0 -> Triple(
                            (mp + (p / 100.0) * fv) / (1 + p / 100.0),
                            "Adjusted Price (After Right Share)",
                            "Right ${plainNum(p)}% at paid-up Rs ${plainNum(fv, 0)}",
                        )
                        2 -> {
                            val div = p / 100.0 * fv
                            Triple(mp - div, "Adjusted Price (After Cash Dividend)", "Cash dividend Rs ${plainNum(div, 2)} per share")
                        }
                        else -> Triple(mp / (1 + p / 100.0), "Adjusted Price (After Bonus Share)", "Bonus ${plainNum(p)}%")
                    }
                    listOf(
                        label to rsMoney(adj),
                        "Calculation" to detail,
                        "Market Price (Before Book Closure)" to rsMoney(mp),
                    )
                } else null
            }
        }
        result?.let { rows -> item { CalcResult("Adjustment Summary", rows) } }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun CalcSip() {
    var period by rememberSaveable { mutableStateOf(0) } // 0 Monthly, 1 Yearly
    var amount by rememberSaveable { mutableStateOf("") }
    var ret by rememberSaveable { mutableStateOf("") }
    var years by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf<List<Pair<String, String>>?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) {
                Text("Investment Period", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DarkText)
                Spacer(Modifier.height(6.dp))
                CalcSegment(listOf("Monthly", "Yearly"), period, { period = it }, Modifier.fillMaxWidth())
            }
            CalcField(
                if (period == 0) "Investment Amount (monthly)" else "Investment Amount (yearly)",
                amount, { amount = it }, "Eg: 10000",
            )
            CalcField("Expected Annual Return (%)", ret, { ret = it }, "Eg: 12%")
            CalcField("Investment Period (Years)", years, { years = it }, "Eg: 10")
        }
        item {
            CalcButton {
                val pmt = parseDouble(amount)
                val annual = parseDouble(ret) / 100.0
                val yrs = parseDouble(years)
                result = if (pmt > 0 && yrs > 0) {
                    val (fv, invested, label) = if (period == 0) {
                        val r = annual / 12.0
                        val n = (yrs * 12).toInt()
                        val fv = if (r == 0.0) pmt * n else pmt * (((Math.pow(1 + r, n.toDouble()) - 1) / r) * (1 + r))
                        Triple(fv, pmt * n, "Monthly SIP")
                    } else {
                        val n = yrs.toInt()
                        val fv = if (annual == 0.0) pmt * n else pmt * (((Math.pow(1 + annual, n.toDouble()) - 1) / annual) * (1 + annual))
                        Triple(fv, pmt * n, "Yearly SIP")
                    }
                    listOf(
                        "Investment Type" to label,
                        "Total Invested" to rsMoney(invested),
                        "Estimated Gains" to rsMoney(fv - invested),
                        "Maturity Value" to rsMoney(fv),
                    )
                } else null
            }
        }
        result?.let { rows -> item { CalcResult("SIP Summary", rows) } }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun CalcGraham() {
    var eps by rememberSaveable { mutableStateOf("") }
    var book by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf<List<Pair<String, String>>?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            CalcField("Earning Per Share (EPS)", eps, { eps = it }, "Eg: 30")
            CalcField("Book Value Per Share", book, { book = it }, "Eg: 250")
        }
        item {
            CalcButton {
                val e = parseDouble(eps)
                val b = parseDouble(book)
                result = if (e > 0 && b > 0) {
                    val value = sqrt(22.5 * e * b)
                    listOf(
                        "EPS" to plainNum(e),
                        "Book Value Per Share" to plainNum(b),
                        "Graham Number" to rsMoney(value),
                    )
                } else null
            }
        }
        result?.let { rows -> item { CalcResult("Graham Summary", rows) } }
        item {
            Text(
                "Graham Number = √(22.5 × EPS × Book Value). Benjamin Graham's classic intrinsic-value yardstick — a pricing reference, not advice.",
                fontSize = 12.sp,
                color = GrayText,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CalcAveraging() {
    val rows = remember { mutableStateListOf("" to "", "" to "") } // units to price
    var result by rememberSaveable { mutableStateOf<List<Pair<String, String>>?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            Text(
                "Units | Price (Per Unit)",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = DarkText,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
            )
        }
        items(rows.size, key = { it }) { idx ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = rows[idx].first,
                    onValueChange = { rows[idx] = it to rows[idx].second },
                    placeholder = { Text("Units", color = GrayText, fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HeaderBg, unfocusedBorderColor = Color(0xFFC9D2D4),
                        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                    ),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = DarkText),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = rows[idx].second,
                    onValueChange = { rows[idx] = rows[idx].first to it },
                    placeholder = { Text("Price", color = GrayText, fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HeaderBg, unfocusedBorderColor = Color(0xFFC9D2D4),
                        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                    ),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = DarkText),
                    modifier = Modifier.weight(1f),
                )
                if (rows.size > 1) {
                    IconButton(onClick = { rows.removeAt(idx) }) {
                        Text("✕", color = Red, fontSize = 16.sp)
                    }
                }
            }
        }
        item {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp)).background(Color.White)
                    .border(1.dp, HeaderBg, RoundedCornerShape(10.dp))
                    .clickable { rows.add("" to "") }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add More", color = HeaderBg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            CalcButton {
                var totalUnits = 0.0
                var totalAmt = 0.0
                rows.forEach { (u, p) ->
                    val uu = parseDouble(u)
                    val pp = parseDouble(p)
                    if (uu > 0 && pp > 0) {
                        totalUnits += uu
                        totalAmt += uu * pp
                    }
                }
                result = if (totalUnits > 0) {
                    listOf(
                        "Total Units" to plainNum(totalUnits, 0),
                        "Total Amount" to rsMoney(totalAmt),
                        "Average Price" to rsMoney(totalAmt / totalUnits),
                    )
                } else null
            }
        }
        result?.let { r -> item { CalcResult("Averaging Summary", r) } }
        item { Spacer(Modifier.height(8.dp)) }
    }
}
