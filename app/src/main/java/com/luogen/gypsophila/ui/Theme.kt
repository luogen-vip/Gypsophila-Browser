package com.luogen.gypsophila.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography

object Ink {
    val Night = Color(0xFF071014)
    val Deep = Color(0xFF0C1B1F)
    val Panel = Color(0xFF12262A)
    val Line = Color(0xFF214247)
    val Mint = Color(0xFF37E0B0)
    val MintDim = Color(0xFF1B7F6A)
    val Amber = Color(0xFFFFC46B)
    val Paper = Color(0xFFE6F4EF)
    val Muted = Color(0xFF86A8A2)
    val Danger = Color(0xFFFF7A72)
}

private val scheme = darkColorScheme(
    primary = Ink.Mint,
    onPrimary = Ink.Night,
    secondary = Ink.Amber,
    onSecondary = Ink.Night,
    background = Ink.Night,
    onBackground = Ink.Paper,
    surface = Ink.Deep,
    onSurface = Ink.Paper,
    surfaceVariant = Ink.Panel,
    onSurfaceVariant = Ink.Muted,
    outline = Ink.Line,
    error = Ink.Danger,
)

private val type = Typography(
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
)

@Composable
fun GypsophilaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}

