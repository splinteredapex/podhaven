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

/** Accent colour choices (Settings > Appearance). */
enum class Accent(val label: String, val color: Color) {
    TEAL("Teal", Color(0xFF3DDBB4)), BLUE("Blue", Color(0xFF5AA9FF)), PURPLE("Purple", Color(0xFFB18CFF)),
    PINK("Pink", Color(0xFFFF7AB6)), RED("Red", Color(0xFFFF6B6B)), ORANGE("Orange", Color(0xFFFF9F43)),
    AMBER("Amber", Color(0xFFFFC94A)), LIME("Lime", Color(0xFFA6E35A)),
}

private fun mix(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

private fun withAccent(base: androidx.compose.material3.ColorScheme, accent: Accent, dark: Boolean) =
    if (dark) base.copy(
        primary = accent.color, onPrimary = mix(accent.color, Color.Black, 0.85f),
        primaryContainer = mix(Carbon.Black, accent.color, 0.22f), onPrimaryContainer = accent.color,
        secondary = if (accent == Accent.AMBER || accent == Accent.ORANGE) Carbon.Teal else Carbon.Amber,
    ) else base.copy(
        primary = mix(accent.color, Color.Black, 0.4f), onPrimary = Color.White,
        primaryContainer = mix(Color.White, accent.color, 0.25f), onPrimaryContainer = mix(accent.color, Color.Black, 0.7f),
    )

/** Night palette: near-black, warm low-contrast text, accent muted towards grey. Always dark. */
private fun nightScheme(accent: Accent): androidx.compose.material3.ColorScheme {
    val a = mix(mix(accent.color, Color(0xFF8A7F72), 0.5f), Color.Black, 0.3f)
    val text = Color(0xFFBDB3A6); val dim = Color(0xFF7D756B)
    return DarkCarbon.copy(
        primary = a, onPrimary = Color(0xFF0A0908), primaryContainer = mix(Color.Black, a, 0.25f), onPrimaryContainer = a,
        secondary = mix(Carbon.Amber, Color.Black, 0.4f), onSecondary = Color(0xFF0A0908),
        background = Color(0xFF050404), surface = Color(0xFF050404), onBackground = text, onSurface = text,
        surfaceVariant = Color(0xFF161311), onSurfaceVariant = dim,
        surfaceContainerLowest = Color(0xFF050404), surfaceContainerLow = Color(0xFF0D0B0A), surfaceContainer = Color(0xFF0D0B0A),
        surfaceContainerHigh = Color(0xFF161311), surfaceContainerHighest = Color(0xFF1E1A17),
        outline = Color(0xFF27221E), outlineVariant = Color(0xFF27221E), error = mix(Carbon.Red, Color.Black, 0.3f),
    )
}

@Composable
fun PodhavenTheme(mode: ThemeMode, accent: Accent = Accent.TEAL, night: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (night) nightScheme(accent) else withAccent(if (dark) DarkCarbon else Light, accent, dark),
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
