package com.podhaven.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.podhaven.app.data.prefs.ThemeMode

object Carbon {
    val Black = Color(0xFF0B0C0E)
    val Surface = Color(0xFF131518)
    val SurfaceHigh = Color(0xFF1C1F23)
    val SurfaceHighest = Color(0xFF262A2F)
    val Outline = Color(0xFF2F343A)
    val Text = Color(0xFFE6E8EB)
    val TextDim = Color(0xFF9AA0A6)
    val Teal = Color(0xFF3DDBB4)
    val TealDeep = Color(0xFF0F3D33)
    val Amber = Color(0xFFFFB547)
    val Red = Color(0xFFFF6B6B)
}

private val DarkCarbon = darkColorScheme(
    primary = Carbon.Teal,
    onPrimary = Color(0xFF00201A),
    primaryContainer = Carbon.TealDeep,
    onPrimaryContainer = Carbon.Teal,
    secondary = Carbon.Amber,
    onSecondary = Color(0xFF2A1800),
    background = Carbon.Black,
    onBackground = Carbon.Text,
    surface = Carbon.Black,
    onSurface = Carbon.Text,
    surfaceVariant = Carbon.SurfaceHigh,
    onSurfaceVariant = Carbon.TextDim,
    surfaceContainerLowest = Carbon.Black,
    surfaceContainerLow = Carbon.Surface,
    surfaceContainer = Carbon.Surface,
    surfaceContainerHigh = Carbon.SurfaceHigh,
    surfaceContainerHighest = Carbon.SurfaceHighest,
    outline = Carbon.Outline,
    outlineVariant = Carbon.Outline,
    error = Carbon.Red,
)

private val Light = lightColorScheme(
    primary = Color(0xFF00876A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC6F5E8),
    onPrimaryContainer = Color(0xFF00382B),
    secondary = Color(0xFFB36B00),
    background = Color(0xFFF6F7F8),
    surface = Color(0xFFF6F7F8),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFECEEF0),
    surfaceVariant = Color(0xFFE6E8EB),
    onSurfaceVariant = Color(0xFF5A6066),
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun PodhavenTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkCarbon else Light,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
