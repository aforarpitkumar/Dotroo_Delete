package com.dotroo.delete.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.dotroo.delete.data.ThemeMode

@Immutable
data class DotrooColors(
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val keep: Color,
    val delete: Color,
    val maybe: Color,
    /** Soft purple used for highlights, rings and the selected tab. */
    val brand: Color,
    val brandEnd: Color,
    val isDark: Boolean,
)

private val DarkPalette = DotrooColors(
    bg = Color(0xFF0D0D10), surface = Color(0xFF17171C), surfaceHigh = Color(0xFF222229), outline = Color(0xFF2B2B33),
    text = Color(0xFFF4F4F6), muted = Color(0xFF8E8E9A), accent = Color(0xFFF4F4F6), onAccent = Color(0xFF111114),
    keep = Color(0xFF34D17A), delete = Color(0xFFFF6B6B), maybe = Color(0xFFFFB02E),
    brand = Color(0xFF8F80FF), brandEnd = Color(0xFF6F5CF2), isDark = true,
)

private val LightPalette = DotrooColors(
    bg = Color(0xFFF3F3F6), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFEDEDF2), outline = Color(0xFFE4E4EA),
    text = Color(0xFF111114), muted = Color(0xFF8A8A96), accent = Color(0xFF111114), onAccent = Color(0xFFFFFFFF),
    keep = Color(0xFF22B573), delete = Color(0xFFFF5A5F), maybe = Color(0xFFF59E0B),
    brand = Color(0xFF8B7BFF), brandEnd = Color(0xFF6A58F0), isDark = false,
)

val LocalDotroo = staticCompositionLocalOf { DarkPalette }

object Dotroo {
    val colors: DotrooColors @Composable get() = LocalDotroo.current
}

private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 52.sp, letterSpacing = (-1).sp),
    displayMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.1.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(24.dp), large = RoundedCornerShape(32.dp),
)

@Composable
fun DotrooTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(
            primary = p.brand, onPrimary = Color.White, background = p.bg, onBackground = p.text, surface = p.surface,
            onSurface = p.text, surfaceVariant = p.surfaceHigh, onSurfaceVariant = p.muted, outline = p.outline,
            error = p.delete, secondary = p.keep, tertiary = p.maybe,
        )
    } else {
        lightColorScheme(
            primary = p.brand, onPrimary = Color.White, background = p.bg, onBackground = p.text, surface = p.surface,
            onSurface = p.text, surfaceVariant = p.surfaceHigh, onSurfaceVariant = p.muted, outline = p.outline,
            error = p.delete, secondary = p.keep, tertiary = p.maybe,
        )
    }
    CompositionLocalProvider(LocalDotroo provides p) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
