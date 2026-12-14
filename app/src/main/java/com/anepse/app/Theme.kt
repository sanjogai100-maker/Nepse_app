package com.anepse.app

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Palette sampled from the reference app (1080x2400).
val HeaderBg = Color(0xFF093134)
val AppBg = Color(0xFFEFEFEF)
val CardWhite = Color(0xFFFFFFFF)
val DarkText = Color(0xFF161A1D)
val GrayText = Color(0xFF6B7280)
val LightGray = Color(0xFFE7E9EB)
val Red = Color(0xFFFC5857)
val RedChip = Color(0xFFFF5B5A)
val Green = Color(0xFF6DBC70)
val Blue = Color(0xFF2E7CE4)
val BlueChip = Color(0xFF2E7CE4)
val Gold = Color(0xFFD5B54C)
val GoldIcon = Color(0xFFB99A5B)
val Maroon = Color(0xFF4A0D20)
val MaroonDeep = Color(0xFF42041C)
val PremiumCard = Color(0xFFEDE3CA)
val PremiumTag = Color(0xFFE8C86B)
val TradersCard = Color(0xFFE7D3DD)
val TradersTag = Color(0xFF7A2C55)
val YellowBar = Color(0xFFF7C948)
val PurpleBg = Color(0xFFF3E8FF)
val PurpleIcon = Color(0xFFA855F7)
val CreamCard = Color(0xFFF5EDD6)
val OliveBtn = Color(0xFF8A7B2E)
val NavBg = Color(0xF2F6F6F6)
val ChartFill = Color(0x66FE9898)
val ChartLine = Color(0xFFFB5A5A)

val Outfit = FontFamily(
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
    Font(R.font.outfit_bold, FontWeight.Bold),
    Font(R.font.outfit_extrabold, FontWeight.ExtraBold),
    Font(R.font.outfit_black, FontWeight.Black),
)

val AnepseTypography = Typography(
    bodyLarge = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 16.sp, color = DarkText),
    bodyMedium = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 14.sp, color = DarkText),
    bodySmall = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 12.sp, color = GrayText),
    titleLarge = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = DarkText),
    titleMedium = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = DarkText),
    titleSmall = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = DarkText),
    labelLarge = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = GrayText),
    labelSmall = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 11.sp, color = GrayText),
)
