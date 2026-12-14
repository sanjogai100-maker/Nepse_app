package com.anepse.app

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app article reader: fetches the article page (following redirects,
 * e.g. Google News links), extracts readable paragraphs + hero image with
 * a generic `<p>`-block extractor, caches the parsed result in LocalDb
 * fixtures, and renders it natively. Falls back to the description we
 * already carry (RSS/vendor previews, NEPSE exchange messages) when the
 * page can't be fetched or parsed (PDF attachments, paywalls, JS shells).
 */
object ArticleFetcher {

    data class ParsedArticle(
        val title: String,
        val imageUrl: String,
        val paragraphs: List<String>,
        val isPdf: Boolean = false,
    )

    private fun db() = runCatching { LocalDb.get() }.getOrNull()

    /** Unwrap aggregator redirect wrappers (arthakendra third-party?url=...). */
    fun unwrapTarget(url: String): String {
        if (!url.contains("third-party")) return url
        val idx = url.indexOf("url=")
        if (idx < 0) return url
        val encoded = url.substring(idx + 4).substringBefore("&")
        return runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(url)
    }

    suspend fun fetch(url: String): ParsedArticle? {
        if (url.isBlank()) return null
        val targetUrl = unwrapTarget(url)
        val store = db()
        val cacheKey = "article-v3-${url.hashCode()}"
        val cached = store?.getFixture(cacheKey)
        if (cached != null && store != null &&
            System.currentTimeMillis() - store.fixtureTime(cacheKey) < 24 * 3600_000L
        ) {
            runCatching {
                val o = JSONObject(cached)
                val arr = o.optJSONArray("paragraphs") ?: JSONArray()
                val ps = (0 until arr.length()).map { arr.optString(it) }
                if (ps.isNotEmpty()) {
                    return ParsedArticle(o.optString("title"), o.optString("imageUrl"), ps, o.optBoolean("isPdf"))
                }
            }
        }
        val bytes = withContext(Dispatchers.IO) {
            try {
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 25_000
                    requestMethod = "GET"
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 Chrome/120 Safari/537.36",
                    )
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*")
                }
                val code = conn.responseCode
                val bytes = if (code in 200..399) {
                    val all = conn.inputStream.readBytes()
                    if (all.size > 1_500_000) all.copyOf(1_500_000) else all
                } else null
                conn.disconnect()
                bytes
            } catch (_: Exception) {
                null
            }
        } ?: return null

        if (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()
        ) {
            val pdf = ParsedArticle("", "", emptyList(), isPdf = true)
            store?.putFixture(cacheKey, JSONObject().put("title", "").put("imageUrl", "").put("paragraphs", JSONArray()).put("isPdf", true).toString())
            return pdf
        }
        var text = bytes.toString(Charsets.UTF_8)
        // Follow one meta-refresh hop (redirector wrapper pages).
        Regex("""http-equiv="refresh"[^>]*url=([^">\s]+)""", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val next = unescape(m.groupValues[1].trim())
                if (next.isNotBlank() && next != targetUrl) {
                    val again = runCatching {
                        val c2 = (URL(next).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 10_000; readTimeout = 25_000
                            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 Chrome/120 Safari/537.36")
                        }
                        val code2 = c2.responseCode
                        val body = if (code2 in 200..399) c2.inputStream.readBytes() else null
                        c2.disconnect()
                        body?.toString(Charsets.UTF_8)
                    }.getOrNull()
                    if (!again.isNullOrBlank()) text = again
                }
            }
        val parsed = parseHtml(text) ?: return null
        if (parsed.paragraphs.isEmpty()) return null
        val stored = JSONObject()
            .put("title", parsed.title)
            .put("imageUrl", parsed.imageUrl)
            .put("paragraphs", JSONArray(parsed.paragraphs))
            .put("isPdf", false)
        store?.putFixture(cacheKey, stored.toString())
        return parsed
    }

    fun parseHtml(html: String): ParsedArticle? {
        fun meta(property: String): String {
            val patterns = listOf(
                Regex("""property="""" + Regex.escape(property) + """"\s+content="([^"]{0,400})"""", RegexOption.IGNORE_CASE),
                Regex("""content="([^"]{0,400})"\s+property="""" + Regex.escape(property) + """""", RegexOption.IGNORE_CASE),
            )
            for (p in patterns) {
                p.find(html)?.let { return unescape(it.groupValues[1].trim()) }
            }
            return ""
        }
        val title = meta("og:title")
        var image = meta("og:image").ifBlank { meta("twitter:image") }
        if (image.isBlank()) {
            // First plausible content image (skip 1x1/sprite-ish assets).
            val candidate = Regex("""<img[^>]+(?:src|data-original)="([^"]+\.(?:jpg|jpeg|png|webp)[^"]*)"""", RegexOption.IGNORE_CASE)
                .findAll(html)
                .map { it.groupValues[1] }
                .firstOrNull { it.length > 24 && !it.contains("sprite") && !it.contains("pixel") }
            if (!candidate.isNullOrBlank()) image = candidate
        }
        val paragraphs = ArrayList<String>()
        val seen = HashSet<String>()
        for (m in Regex("""<p[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).findAll(html)) {
            val raw = m.groupValues[1]
            val text = unescape(raw.replace(Regex("<[^>]+>"), " ")).trim()
            if (text.length < 40) continue
            val lower = text.lowercase()
            if (lower.contains("all rights reserved") || text.startsWith("©")) continue
            if (lower.contains("subscribe") && text.length < 120) continue
            if (!seen.add(text)) continue
            paragraphs.add(text)
            if (paragraphs.size >= 60) break
        }
        if (paragraphs.isEmpty()) return null
        // Drop nav/menu soup paragraphs (dense separator-heavy blocks),
        // keep the lead and body in document order.
        val navHits = listOf("होमपेज", "अर्थतन्त्र", "शेयर बजार", "Live Market", "बीमा", "बैंकिङ", "कृषि", "अन्तर्राष्ट्रिय", "शिक्षा", "राजनीति")
        val body = paragraphs.filter { para ->
            val pipes = para.count { it == '|' }
            val hits = navHits.count { para.contains(it) }
            !(hits >= 3 || pipes >= 3 || (para.contains("होमपेज") && para.length > 60))
        }
        // Strip "| SiteName, ..." suffixes from og:titles.
        val cleanTitle = run {
            val pipe = title.lastIndexOf(" | ")
            if (pipe > 10) {
                val suffix = title.substring(pipe + 3).lowercase()
                val siteHints = listOf("arthasansar", "merolagani", "online khabar", "ratopati", "setopati", "karobar", "baahrakhari", "news portal")
                if (siteHints.any { suffix.contains(it) }) title.substring(0, pipe).trim() else title
            } else title
        }
        return ParsedArticle(title = cleanTitle, imageUrl = image, paragraphs = body)
    }

    fun unescape(s: String): String {
        var out = s
        val named = mapOf(
            "&ndash;" to "–", "&mdash;" to "—", "&lsquo;" to "‘", "&rsquo;" to "’",
            "&ldquo;" to "“", "&rdquo;" to "”", "&hellip;" to "…", "&nbsp;" to " ",
            "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'",
        )
        for ((k, v) in named) out = out.replace(k, v)
        out = Regex("""&#(\d+);""").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.let { runCatching { Character.toString(it) }.getOrDefault("") } ?: ""
        }
        out = Regex("""&#x([0-9a-fA-F]+);""").replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { runCatching { Character.toString(it) }.getOrDefault("") } ?: ""
        }
        return out.replace(Regex("\\s+"), " ").trim()
    }
}

@Composable
fun ArticleReaderScreen(
    url: String,
    title: String,
    source: String,
    date: String,
    fallback: String,
    back: () -> Unit,
) {
    val context = LocalContext.current
    var article by remember(url) { mutableStateOf<ArticleFetcher.ParsedArticle?>(null) }
    var loading by remember(url) { mutableStateOf(url.isNotBlank()) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        if (url.isBlank()) {
            loading = false
            return@LaunchedEffect
        }
        val parsed = runCatching { ArticleFetcher.fetch(url) }.getOrNull()
        article = parsed
        failed = parsed == null || parsed.isPdf
        loading = false
    }
    Column(Modifier.fillMaxSize().background(AppBg)) {
        AnepseTopBar(
            title = source.ifBlank { "Article" },
            onBack = back,
            trailing = {
                if (url.isNotBlank()) {
                    IconButton(onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "$title\n$url")
                            putExtra(Intent.EXTRA_SUBJECT, title)
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, "Share")) }
                    }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share", tint = Color.White)
                    }
                }
            },
        )
        when {
            loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = HeaderBg, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Loading article…", fontSize = 13.sp, color = GrayText)
                    }
                }
            }
            else -> {
                val parsed = article
                val showFallback = parsed == null || parsed.isPdf || parsed.paragraphs.isEmpty()
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            parsed?.title?.ifBlank { title } ?: title,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText,
                            lineHeight = 28.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        val meta = listOfNotNull(
                            source.takeIf { it.isNotBlank() },
                            Fmt.ago(date).takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(meta, fontSize = 12.sp, color = GrayText)
                        }
                    }
                    val heroImage = parsed?.imageUrl.orEmpty()
                    if (!showFallback && heroImage.isNotBlank()) {
                        item {
                            SubcomposeAsyncImage(
                                model = heroImage,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(12.dp)),
                                error = {
                                    Box(
                                        Modifier.fillMaxSize().background(Color(0xFFEDEFF0)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Outlined.Image, null, tint = Color(0xFFB6BEC2), modifier = Modifier.size(36.dp))
                                    }
                                },
                                loading = {
                                    Box(Modifier.fillMaxSize().background(Color(0xFFEDEFF0)), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = HeaderBg, modifier = Modifier.size(24.dp))
                                    }
                                },
                            )
                        }
                    }
                    if (showFallback) {
                        if (parsed?.isPdf == true) {
                            item {
                                Text(
                                    "This is an attached PDF document on the publisher's site. The preview below shows the summary we have; open the original to read the file.",
                                    fontSize = 13.sp,
                                    color = GrayText,
                                )
                            }
                        }
                        val bodyText = fallback.ifBlank {
                            if (failed) "We couldn't load this article in-app (the publisher may block automated reads). Try opening it in your browser."
                            else ""
                        }
                        if (bodyText.isNotBlank()) {
                            items(bodyText.split(Regex("\\n{2,}")).filter { it.isNotBlank() }) { para ->
                                Text(para.trim(), fontSize = 15.sp, color = DarkText, lineHeight = 24.sp)
                            }
                        }
                        if (url.isNotBlank()) {
                            item {
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    Modifier.clip(RoundedCornerShape(10.dp)).background(HeaderBg)
                                        .clickable { openWebUrl(context, url) }
                                        .padding(horizontal = 16.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text("OPEN IN BROWSER", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        items(parsed!!.paragraphs) { para ->
                            Text(para, fontSize = 15.sp, color = DarkText, lineHeight = 24.sp)
                        }
                        if (url.isNotBlank()) {
                            item {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Source: $source",
                                    fontSize = 11.sp,
                                    color = GrayText,
                                    modifier = Modifier.clickable { openWebUrl(context, url) },
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}
