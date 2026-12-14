package com.anepse.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.time.Instant
import java.util.zip.ZipInputStream

// ---------------------------------------------------------------------------
// Anepse Exclusive: Discussion Forum (local community board — the
// original's Khula Manch is account-backed; this clone has no accounts, so
// posts/reactions/comments persist on-device) and Group Chat (external
// Telegram/Facebook groups, as in the original).
// ---------------------------------------------------------------------------

@Composable
fun DiscussionForumScreen(back: () -> Unit) {
    var showComposer by rememberSaveable { mutableStateOf(false) }
    var expandedId by rememberSaveable { mutableStateOf(0L) }
    ToolScaffold("Discussion Forum", back, "Local board · posts stay on this device") { modifier ->
        Column(modifier.fillMaxSize()) {
            if (showComposer) {
                var title by rememberSaveable { mutableStateOf("") }
                var body by rememberSaveable { mutableStateOf("") }
                var author by rememberSaveable { mutableStateOf("") }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(14.dp)
                        .padding(11.dp),
                ) {
                    Text("New post", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                    Spacer(Modifier.height(8.dp))
                    CommunityField(title, { title = it }, "Title")
                    Spacer(Modifier.height(7.dp))
                    CommunityField(body, { body = it }, "Write something…")
                    Spacer(Modifier.height(7.dp))
                    CommunityField(author, { author = it }, "Your name (optional)")
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "POST",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(HeaderBg)
                                .clickable(enabled = title.isNotBlank()) {
                                    CommunityStore.addPost(title, body, author)
                                    title = ""
                                    body = ""
                                    showComposer = false
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                        Text(
                            "CANCEL",
                            color = HeaderBg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(0xFFEAF0F1))
                                .clickable { showComposer = false }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${CommunityStore.posts.size} posts",
                            fontSize = 12.sp,
                            color = GrayText,
                            modifier = Modifier.weight(1f),
                        )
                        if (!showComposer) {
                            Row(
                                Modifier.clip(RoundedCornerShape(18.dp)).background(HeaderBg)
                                    .clickable { showComposer = true }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("NEW POST", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                items(CommunityStore.posts, key = { it.id }) { post ->
                    ForumPostCard(
                        post = post,
                        expanded = expandedId == post.id,
                        onToggle = { expandedId = if (expandedId == post.id) 0L else post.id },
                    )
                }
                if (CommunityStore.posts.isEmpty()) {
                    item {
                        EmptyState(
                            "No posts yet",
                            "Start the conversation — posts are stored locally on this device.",
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun CommunityField(value: String, onChange: (String) -> Unit, placeholder: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(placeholder, color = GrayText, fontSize = 13.sp) },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = HeaderBg,
            unfocusedBorderColor = Color(0xFFC9D2D4),
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White,
        ),
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = DarkText),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ForumPostCard(post: ForumPost, expanded: Boolean, onToggle: () -> Unit) {
    var commentText by rememberSaveable(post.id) { mutableStateOf("") }
    var commentAuthor by rememberSaveable(post.id) { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(post.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
                Text(
                    "${post.author} · ${Fmt.ago(Instant.ofEpochMilli(post.createdAt).toString())}",
                    fontSize = 11.sp,
                    color = GrayText,
                )
            }
            Text(
                "✕",
                fontSize = 13.sp,
                color = GrayText,
                modifier = Modifier.clickable { CommunityStore.removePost(post.id) }.padding(6.dp),
            )
        }
        if (post.body.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(post.body, fontSize = 13.sp, color = DarkText)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFFF0F2F3))
                    .clickable { CommunityStore.react(post.id) }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.ThumbUp, contentDescription = null, tint = Color(0xFF9AA6AA), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(post.reactions.toString(), fontSize = 12.sp, color = DarkText)
            }
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFFF0F2F3))
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, tint = Color(0xFF9AA6AA), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("${post.comments.size}", fontSize = 12.sp, color = DarkText)
            }
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            post.comments.forEach { comment ->
                Column(Modifier.padding(start = 8.dp, bottom = 6.dp)) {
                    Text(
                        "${comment.author} · ${Fmt.ago(Instant.ofEpochMilli(comment.createdAt).toString())}",
                        fontSize = 11.sp,
                        color = GrayText,
                    )
                    Text(comment.body, fontSize = 13.sp, color = DarkText)
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CommunityField(commentText, { commentText = it }, "Write a comment...")
                // width handled by parent row weight via Box wrapper below
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Outlined.Send,
                    contentDescription = "Send comment",
                    tint = HeaderBg,
                    modifier = Modifier.size(20.dp).clickable(enabled = commentText.isNotBlank()) {
                        CommunityStore.addComment(post.id, commentAuthor, commentText)
                        commentText = ""
                    }.padding(2.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            CommunityField(commentAuthor, { commentAuthor = it }, "Your name (optional)")
        }
    }
}

@Composable
fun GroupChatScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    ToolScaffold("Group Chat", back, "Official Anepse community groups") { modifier ->
        Column(modifier.padding(14.dp)) {
            Text(
                "Chat with other investors in the official Anepse groups. These open in your Telegram / Facebook app — like the original.",
                fontSize = 13.sp,
                color = GrayText,
            )
            Spacer(Modifier.height(14.dp))
            GroupLinkCard("Telegram Group", "t.me/joinchat/hEMKiGs0MQM4YmU1") {
                openWebUrl(ctx, "https://t.me/joinchat/hEMKiGs0MQM4YmU1")
            }
            Spacer(Modifier.height(10.dp))
            GroupLinkCard("Facebook Group", "facebook.com/groups/arthakendra.sharehub") {
                openWebUrl(ctx, "https://www.facebook.com/groups/arthakendra.sharehub/")
            }
        }
    }
}

@Composable
private fun GroupLinkCard(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Text(subtitle, fontSize = 11.sp, color = GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = HeaderBg, modifier = Modifier.size(19.dp))
    }
}

// ---------------------------------------------------------------------------
// Meroshare import wizard (Services > Market Tools > Meroshare)
// Mirrors the original: two-step My Shares & WACC CSV import, and
// Transaction History CSV + TMS Trade Book (.xlsx) import, validated
// against known symbols, landing in the local portfolio.
// ---------------------------------------------------------------------------

private data class ParsedHolding(val symbol: String, val qty: Double, val price: Double)

private fun splitCsvLine(line: String): List<String> {
    val out = ArrayList<String>()
    val sb = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val c = line[i]
        when {
            c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                sb.append('"'); i++
            }
            c == '"' -> inQuotes = !inQuotes
            c == ',' && !inQuotes -> {
                out.add(sb.toString().trim()); sb.clear()
            }
            else -> sb.append(c)
        }
        i++
    }
    out.add(sb.toString().trim())
    return out
}

private fun parseNumber(s: String): Double =
    s.replace(",", "").replace("%", "").trim().toDoubleOrNull() ?: 0.0

/** Flexible CSV parse for MeroShare exports: header-aware with positional fallback. */
private fun parseHoldingsCsv(text: String, validSymbols: Set<String>): List<ParsedHolding> {
    val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    if (lines.size < 2) return emptyList()
    val header = splitCsvLine(lines[0]).map { it.lowercase().trim() }
    fun colIndex(vararg tokens: String): Int =
        header.indexOfFirst { h -> tokens.any { h.contains(it) } }
    var symIdx = colIndex("symbol", "scrip")
    var qtyIdx = colIndex("quantity", "qty", "balance", "units", "shares")
    var priceIdx = colIndex("wacc", "average", "rate", "price")
    val rows = lines.drop(1).map { splitCsvLine(it) }
    if (symIdx < 0 || qtyIdx < 0) {
        // Positional fallback against the official export layouts: first
        // text column is the scrip, then the first integral columns are
        // quantity and price.
        val first = rows.firstOrNull() ?: return emptyList()
        symIdx = first.indexOfFirst { it.any { ch -> ch.isLetter() } && parseNumber(it) == 0.0 }
        if (symIdx < 0) return emptyList()
        val numericCols = first.indices.filter { idx ->
            idx != symIdx && parseNumber(first[idx]) > 0
        }
        if (qtyIdx < 0) qtyIdx = numericCols.getOrNull(0) ?: -1
        if (priceIdx < 0) priceIdx = numericCols.getOrNull(1) ?: -1
    }
    if (symIdx < 0 || qtyIdx < 0) return emptyList()
    return rows.mapNotNull { cols ->
        val symbol = cols.getOrNull(symIdx)?.uppercase()?.trim() ?: return@mapNotNull null
        if (symbol !in validSymbols) return@mapNotNull null
        val qty = cols.getOrNull(qtyIdx)?.let { parseNumber(it) } ?: 0.0
        if (qty <= 0) return@mapNotNull null
        val price = if (priceIdx >= 0) cols.getOrNull(priceIdx)?.let { parseNumber(it) } ?: 0.0 else 0.0
        ParsedHolding(symbol, qty, price)
    }
}

private fun parseHoldingsXlsx(bytes: ByteArray, validSymbols: Set<String>): List<ParsedHolding> {
    val sharedStrings = ArrayList<String>()
    var sheetXml: String? = null
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            val bytesEntry = zip.readBytes()
            when {
                entry.name.endsWith("sharedStrings.xml") -> {
                    val parser = android.util.Xml.newPullParser()
                    parser.setInput(ByteArrayInputStream(bytesEntry), "UTF-8")
                    var evt = parser.eventType
                    var inT = false
                    val sb = StringBuilder()
                    while (evt != XmlPullParser.END_DOCUMENT) {
                        when (evt) {
                            XmlPullParser.START_TAG -> if (parser.name == "si") {
                                sb.clear(); inT = true
                            } else if (parser.name == "t") inT = true
                            XmlPullParser.TEXT -> if (inT) sb.append(parser.text)
                            XmlPullParser.END_TAG -> if (parser.name == "si") {
                                sharedStrings.add(sb.toString()); inT = false
                            }
                        }
                        evt = parser.next()
                    }
                }
                entry.name.contains("worksheets/sheet") && entry.name.endsWith(".xml") && sheetXml == null -> {
                    sheetXml = bytesEntry.toString(Charsets.UTF_8)
                }
            }
            entry = zip.nextEntry
        }
    }
    val xml = sheetXml ?: return emptyList()
    val rows = ArrayList<List<String>>()
    val parser = android.util.Xml.newPullParser()
    parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")
    var evt = parser.eventType
    var inRow = false
    var inCell = false
    var cellIsShared = false
    var cellText = ""
    val rowCells = ArrayList<String>()
    while (evt != XmlPullParser.END_DOCUMENT) {
        when (evt) {
            XmlPullParser.START_TAG -> when (parser.name) {
                "row" -> {
                    inRow = true; rowCells.clear()
                }
                "c" -> {
                    inCell = true
                    cellText = ""
                    cellIsShared = (0 until parser.attributeCount).any {
                        parser.getAttributeName(it) == "t" && parser.getAttributeValue(it) == "s"
                    }
                }
                "v", "t" -> Unit
            }
            XmlPullParser.TEXT -> if (inCell) cellText += parser.text
            XmlPullParser.END_TAG -> when (parser.name) {
                "c" -> {
                    if (inCell) {
                        val value = if (cellIsShared) {
                            cellText.trim().toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
                        } else cellText.trim()
                        rowCells.add(value)
                        inCell = false
                    }
                }
                "row" -> {
                    if (inRow) {
                        rows.add(ArrayList(rowCells)); inRow = false
                    }
                }
            }
        }
        evt = parser.next()
    }
    if (rows.size < 2) return emptyList()
    val csvText = rows.joinToString("\n") { row ->
        row.joinToString(",") { cell ->
            if (cell.contains(",")) "\"${cell.replace("\"", "\"\"")}\"" else cell
        }
    }
    return parseHoldingsCsv(csvText, validSymbols)
}

@Composable
fun MeroshareScreen(app: AppData, back: () -> Unit) {
    val ctx = LocalContext.current
    val validSymbols = remember(app.stocks) { app.stocks.map { it.symbol }.toSet() }
    var mode by rememberSaveable { mutableStateOf("shares") } // shares | transactions
    var boid by rememberSaveable { mutableStateOf("") }
    var sharesFile by remember { mutableStateOf<String?>(null) }
    var waccFile by remember { mutableStateOf<String?>(null) }
    var sharesHoldings by remember { mutableStateOf<List<ParsedHolding>>(emptyList()) }
    var waccHoldings by remember { mutableStateOf<List<ParsedHolding>>(emptyList()) }
    var txnFile by remember { mutableStateOf<String?>(null) }
    var tmsFile by remember { mutableStateOf<String?>(null) }
    var txnHoldings by remember { mutableStateOf<List<ParsedHolding>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }

    fun readUriText(uri: Uri): String? = runCatching {
        ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }.getOrNull()
    fun readUriBytes(uri: Uri): ByteArray? = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()
    fun displayName(uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
        } ?: uri.lastPathSegment ?: "file"
    }.getOrNull() ?: "file"

    val sharesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = readUriText(uri)
            sharesFile = displayName(uri)
            sharesHoldings = text?.let { parseHoldingsCsv(it, validSymbols) } ?: emptyList()
            message = if (sharesHoldings.isEmpty()) "Please select valid Meroshare csv file" else "My Shares Imported (${sharesHoldings.size} symbols)"
        }
    }
    val waccLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = readUriText(uri)
            waccFile = displayName(uri)
            waccHoldings = text?.let { parseHoldingsCsv(it, validSymbols) } ?: emptyList()
            message = if (waccHoldings.isEmpty()) "Please select valid Meroshare csv file" else "My WACC Imported (${waccHoldings.size} symbols)"
        }
    }
    val txnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = displayName(uri)
            txnFile = name
            val holdings = if (name.endsWith(".xlsx", true)) {
                readUriBytes(uri)?.let { parseHoldingsXlsx(it, validSymbols) } ?: emptyList()
            } else {
                readUriText(uri)?.let { parseHoldingsCsv(it, validSymbols) } ?: emptyList()
            }
            txnHoldings = holdings
            message = if (holdings.isEmpty()) "Please select valid Meroshare csv file" else "Meroshare Imported (${holdings.size} symbols)"
        }
    }
    val tmsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = displayName(uri)
            tmsFile = name
            val holdings = if (name.endsWith(".xlsx", true)) {
                readUriBytes(uri)?.let { parseHoldingsXlsx(it, validSymbols) } ?: emptyList()
            } else {
                readUriText(uri)?.let { parseHoldingsCsv(it, validSymbols) } ?: emptyList()
            }
            if (holdings.isNotEmpty()) txnHoldings = holdings
            message = if (holdings.isEmpty()) "Please select valid TMS excel (xlsx) file" else "TMS Imported (${holdings.size} symbols)"
        }
    }

    ToolScaffold("Import Meroshare Data", back, "Import your holdings from Meroshare or TMS to get started.") { modifier ->
        LazyColumn(
            modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip("My Shares & WACC", mode == "shares") { mode = "shares" }
                    ModeChip("Meroshare & TMS", mode == "txns") { mode = "txns" }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = boid,
                    onValueChange = { boid = it.filter { c -> c.isDigit() }.take(16) },
                    label = { Text("BOID (16 digits)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HeaderBg, unfocusedBorderColor = Color(0xFFC9D2D4),
                        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                    ),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = DarkText),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (boid.isNotEmpty() && boid.length != 16) {
                    Text("BOID must be of 16 digits", fontSize = 11.sp, color = Red)
                }
            }
            if (mode == "shares") {
                item { ImportStepCard(1, "In Meroshare, open My Shares and download the CSV.", sharesFile ?: "Upload the My Shares CSV file from Meroshare", sharesFile != null) { sharesLauncher.launch(arrayOf("*/*")) } }
                item { ImportStepCard(2, "In Meroshare, open My WACC and download the CSV.", waccFile ?: "Upload the My WACC CSV file from Meroshare", waccFile != null) { waccLauncher.launch(arrayOf("*/*")) } }
                item {
                    Text("Import your portfolio data in sequence. Please select both files.", fontSize = 12.sp, color = GrayText)
                    Spacer(Modifier.height(8.dp))
                    ImportButton(enabled = sharesFile != null && waccFile != null) {
                        val waccBySymbol = waccHoldings.associateBy { it.symbol }
                        var added = 0
                        sharesHoldings.forEach { h ->
                            val price = waccBySymbol[h.symbol]?.price ?: h.price
                            val stock = app.stock(h.symbol)
                            PortfolioStore.add(
                                Portfolio(stock?.name ?: h.symbol, h.symbol, h.qty, price),
                            )
                            added++
                        }
                        if (boid.length == 16) LocalStores.save("meroshare_boid", boid)
                        message = "Transactions Imported Successfully ($added holdings added to Portfolio)"
                    }
                }
            } else {
                item { ImportStepCard(1, "In Meroshare, open My Transaction History and download the CSV.", txnFile ?: "Upload the Transaction History CSV file from Meroshare", txnFile != null) { txnLauncher.launch(arrayOf("*/*")) } }
                item { ImportStepCard(2, "In TMS, open Trade Book Details and export the Excel (.xlsx) file.", tmsFile ?: "Upload the TMS Export Excel file", tmsFile != null) { tmsLauncher.launch(arrayOf("*/*")) } }
                item {
                    Text(
                        "Open TMS in your browser to export the Trade Book, or open Meroshare below.",
                        fontSize = 12.sp,
                        color = GrayText,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "OPEN MEROSHARE",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(HeaderBg)
                                .clickable { openWebUrl(ctx, "https://meroshare.cdsc.com.np/") }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    ImportButton(enabled = txnHoldings.isNotEmpty()) {
                        var added = 0
                        txnHoldings.forEach { h ->
                            val stock = app.stock(h.symbol)
                            PortfolioStore.add(Portfolio(stock?.name ?: h.symbol, h.symbol, h.qty, h.price))
                            added++
                        }
                        if (boid.length == 16) LocalStores.save("meroshare_boid", boid)
                        message = "Transactions Imported Successfully ($added holdings added to Portfolio)"
                    }
                }
            }
            message?.let { msg ->
                item {
                    Text(
                        msg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (msg.startsWith("Please")) Red else Green,
                    )
                }
            }
            item {
                Text(
                    "Shares dematerialized from certificate are treated as IPO. Rows whose symbol is not a known listed scrip are skipped. Imported holdings land in Portfolio.",
                    fontSize = 11.sp,
                    color = GrayText,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        color = if (active) Color.White else HeaderBg,
        modifier = Modifier.clip(RoundedCornerShape(18.dp))
            .background(if (active) HeaderBg else Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
private fun ImportStepCard(step: Int, instruction: String, fileLabel: String, done: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardWhite).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(26.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (done) Green else HeaderBg),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (done) "✓" else step.toString(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Text(instruction, fontSize = 13.sp, color = DarkText, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            fileLabel,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = HeaderBg,
            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(0xFFEAF0F1))
                .clickable(onClick = onClick)
                .padding(horizontal = 13.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun ImportButton(enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(12.dp))
            .background(if (enabled) HeaderBg else Color(0xFFB9C4C6))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("IMPORT PORTFOLIO", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
