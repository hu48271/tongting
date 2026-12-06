package com.tongting.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TongTingColors {
    val Background = Color(0xFF101622)
    val Surface = Color(0xFF1A2334)
    val SurfaceElevated = Color(0xFF233047)
    val WarmAmber = Color(0xFFF59E0B)
    val WarmAmberSoft = Color(0xFF423115)
    val AudioTeal = Color(0xFF2DD4BF)
    val AudioTealSoft = Color(0xFF123635)
    val ReviewIndigo = Color(0xFF818CF8)
    val ReviewIndigoSoft = Color(0xFF252850)
    val DangerRed = Color(0xFFF87171)
    val SuccessGreen = Color(0xFF4ADE80)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val Divider = Color(0xFF2C3A52)
}

private val TongTingColorScheme = darkColorScheme(
    primary = TongTingColors.WarmAmber,
    onPrimary = Color(0xFF1A1200),
    secondary = TongTingColors.AudioTeal,
    onSecondary = Color(0xFF002420),
    background = TongTingColors.Background,
    onBackground = TongTingColors.TextPrimary,
    surface = TongTingColors.Surface,
    onSurface = TongTingColors.TextPrimary,
    surfaceVariant = TongTingColors.SurfaceElevated,
    onSurfaceVariant = TongTingColors.TextSecondary,
    error = TongTingColors.DangerRed
)

@Composable
fun TongTingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TongTingColorScheme,
        content = content
    )
}
