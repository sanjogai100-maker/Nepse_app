package com.anepse.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage

@Composable
fun AnepseTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(HeaderBg)
            .statusBarsPadding()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            } else if (leading != null) {
                Box(Modifier.align(Alignment.CenterStart).padding(start = 6.dp)) { leading() }
            }
            Text(
                title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                modifier = Modifier.align(Alignment.Center),
            )
            Row(
                Modifier.align(Alignment.CenterEnd).padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing
            )
        }
    }
}

@Composable
fun Chip(
    text: String,
    bg: Color,
    modifier: Modifier = Modifier,
    fg: Color = Color.White,
    fontSize: Int = 15,
    horizontal: Dp = 10.dp,
    vertical: Dp = 5.dp,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = horizontal, vertical = vertical)
    ) {
        Text(
            text,
            color = fg,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun StockLogo(url: String?, size: Dp = 44.dp) {
    SubcomposeAsyncImage(
        model = Fmt.iconUrl(url),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFFF1F3F4)),
        error = { FallbackLogo(size) },
        loading = { FallbackLogo(size) },
    )
}

@Composable
fun FallbackLogo(size: Dp = 44.dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(R.drawable.anepse_logo),
            contentDescription = null,
            modifier = Modifier.size(size),
            contentScale = ContentScale.Fit,
        )
    }
}

/** Loads one of the original app's PNG assets from assets/images. */
@Composable
fun AssetImage(name: String, modifier: Modifier = Modifier) {
    SubcomposeAsyncImage(
        model = "file:///android_asset/images/$name",
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier,
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.Image,
                    contentDescription = null,
                    tint = Color(0xFFB9C1C4),
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            }
        },
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.Image,
                    contentDescription = null,
                    tint = Color(0xFFE0E5E7),
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            }
        },
    )
}

data class NavItem(val label: String, val icon: ImageVector, val index: Int)

@Composable
fun BottomNavBar(selected: Int = -1, onTab: (Int) -> Unit) {
    val items = listOf(
        NavItem("Portfolio", Icons.Filled.Work, 0),
        NavItem("Watchlist", Icons.Filled.Visibility, 1),
        NavItem("Services", Icons.Filled.FormatListBulleted, 2),
        NavItem("Learn", Icons.Filled.Lightbulb, 3),
        NavItem("Profile", Icons.Outlined.PersonOutline, 4),
    )
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .shadow(12.dp, RoundedCornerShape(42.dp))
                .clip(RoundedCornerShape(42.dp))
                .background(Color(0xFFF7F8F9))
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onTab(item.index) }
                        .padding(vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.label,
                        tint = if (selected == item.index) Blue else DarkText,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        item.label,
                        color = if (selected == item.index) Blue else DarkText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun StockRow(
    stock: Stock,
    onClick: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(AppBg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StockLogo(stock.iconUrl, 46.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "(${stock.symbol}) ${stock.name}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = DarkText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(stock.sector, fontSize = 12.sp, color = GrayText, maxLines = 1)
            Spacer(Modifier.height(5.dp))
            ChangeChips(stock.change, stock.changePercent, small = true)
        }
        if (trailing != null) {
            Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
        } else {
            Text(
                Fmt.num(stock.ltp, 1),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = DarkText,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
fun DarkTabs(
    tabs: List<String>,
    selected: Int,
    weights: List<Float>? = null,
    fontSize: Int = 15,
    onSelect: (Int) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, tab ->
            Column(
                Modifier
                    .weight(weights?.getOrNull(i) ?: 1f)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    tab,
                    color = if (i == selected) Color.White else Color.White.copy(alpha = 0.58f),
                    fontSize = fontSize.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(7.dp))
                Box(
                    Modifier
                        .fillMaxWidth(if (i == selected) 0.85f else 0f)
                        .height(3.dp)
                        .background(Color.White)
                )
            }
        }
    }
}

/**
 * Tabs laid out edge-to-edge with space between labels, matching the stock
 * detail header where "Stock Information" must render in full. The selected
 * underline spans exactly the label width.
 */
@Composable
fun DarkTabsSpaced(
    tabs: List<String>,
    selected: Int,
    fontSize: Int = 15,
    onSelect: (Int) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, tab ->
            Column(
                Modifier
                    .width(IntrinsicSize.Max)
                    .clickable { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    tab,
                    color = if (i == selected) Color.White else Color.White.copy(alpha = 0.52f),
                    fontSize = fontSize.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(if (i == selected) Color.White else Color.Transparent)
                )
            }
        }
    }
}

@Composable
fun DarkTabsScrollable(
    tabs: List<String>,
    selected: Int,
    fontSize: Int = 16,
    onSelect: (Int) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, tab ->
            Column(
                Modifier
                    .width(IntrinsicSize.Max)
                    .fillMaxHeight()
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                Text(
                    tab,
                    color = if (i == selected) Color.White else Color.White.copy(alpha = 0.55f),
                    fontSize = fontSize.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(if (i == selected) Color.White else Color.Transparent)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
fun SegmentPill(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFFEAF0F1))
            .padding(3.dp)
    ) {
        options.forEachIndexed { i, option ->
            Box(
                Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (i == selected) HeaderBg else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 18.dp, vertical = 7.dp)
            ) {
                Text(
                    option,
                    color = if (i == selected) Color.White else Color(0xFF4A5A5C),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
fun SectionBand(title: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(64.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(5.dp)
                .background(Color.White)
        )
        Box(
            Modifier
                .width(251.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFE0E0E0)),
            contentAlignment = Alignment.Center,
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DarkText, maxLines = 1)
        }
    }
}

@Composable
fun YellowBand(title: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(5.dp)
                .background(Color.White)
        )
        Box(
            Modifier
                .width(251.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFFFFB206), Color(0xFFFFE088))
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E1E1E), maxLines = 1)
        }
    }
}

@Composable
fun UnlockedBanner(subtitle: String = "Premium Zone + Traders Zone included") {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp, vertical = 8.dp)
            .height(78.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.WorkspacePremium,
            contentDescription = null,
            tint = GoldIcon,
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("All features unlocked", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = GrayText, maxLines = 2)
        }
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = Green,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
fun EmptyState(
    title: String,
    subtitle: String? = null,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AssetImage(
            "no_data.png",
            Modifier
                .width(250.dp)
                .height(196.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DarkText)
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, fontSize = 13.sp, color = GrayText)
        }
        if (action != null) {
            Spacer(Modifier.height(22.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(26.dp))
                    .background(HeaderBg)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 26.dp, vertical = 14.dp)
            ) {
                Text("+  $action", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

fun changeBg(v: Double): Color = if (v < 0) RedChip else BlueChip

@Composable
fun ChangeChips(change: Double, percent: Double, small: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip(
            if (change > 0) "+" + Fmt.num(change) else Fmt.num(change),
            bg = changeBg(change),
            fontSize = if (small) 11 else 14,
            horizontal = if (small) 7.dp else 10.dp,
            vertical = if (small) 3.dp else 5.dp,
        )
        Chip(
            (if (percent > 0) "+" else "") + Fmt.num(percent) + " %",
            bg = changeBg(change),
            fontSize = if (small) 11 else 14,
            horizontal = if (small) 7.dp else 10.dp,
            vertical = if (small) 3.dp else 5.dp,
        )
    }
}


/** Material3 dialog with the original app's colours instead of default purple. */
@Composable
fun AnepseDialog(
    onDismissRequest: () -> Unit,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        containerColor = CardWhite,
        titleContentColor = DarkText,
        textContentColor = DarkText,
        shape = RoundedCornerShape(18.dp),
    )
}
