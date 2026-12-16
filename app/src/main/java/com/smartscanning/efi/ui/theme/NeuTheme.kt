package com.smartscanning.efi.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.core.model.ThemeMode

/**
 * Palet Neumorphism (Soft UI) AGOS SCANNING:
 * - Mode Terang: Soft Pearl Clay (#E6ECF4) — sejuk, modern, tetap kontras tinggi di bengkel terang.
 * - Mode Gelap: Soft Gunmetal (#1D222B) — elegan, tegas dengan aksen Neon Teal & Cobalt.
 */
data class NeuPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val insetSurface: Color,
    val lightShadow: Color,
    val darkShadow: Color,
    val subtleBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSecondary: Color,
    val accentContainer: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val gaugeFaceTop: Color,
    val gaugeFaceBottom: Color,
    val chartLine: Color,
    val chartGrid: Color
)

val LightNeuPalette = NeuPalette(
    isDark = false,
    background = Color(0xFFE6ECF4),
    surface = Color(0xFFEBF0F7),
    surfaceElevated = Color(0xFFF0F4FA),
    insetSurface = Color(0xFFDCE4F0),
    lightShadow = Color(0xE8FFFFFF),
    darkShadow = Color(0xC2B4C2D6),
    subtleBorder = Color(0x99FFFFFF),
    textPrimary = Color(0xFF172130),
    textSecondary = Color(0xFF516075),
    accent = Color(0xFF0D9488),
    accentSecondary = Color(0xFF2563EB),
    accentContainer = Color(0xFFD6F1ED),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    danger = Color(0xFFDC2626),
    gaugeFaceTop = Color(0xFFEDF2F8),
    gaugeFaceBottom = Color(0xFFDCE4F0),
    chartLine = Color(0xFF0D9488),
    chartGrid = Color(0xFF94A3B8)
)

val DarkNeuPalette = NeuPalette(
    isDark = true,
    background = Color(0xFF1D222B),
    surface = Color(0xFF222833),
    surfaceElevated = Color(0xFF282F3C),
    insetSurface = Color(0xFF171B23),
    lightShadow = Color(0xB8343E50),
    darkShadow = Color(0xE80F1218),
    subtleBorder = Color(0x33FFFFFF),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    accent = Color(0xFF2DD4BF),
    accentSecondary = Color(0xFF60A5FA),
    accentContainer = Color(0xFF183836),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    gaugeFaceTop = Color(0xFF262D3A),
    gaugeFaceBottom = Color(0xFF161A22),
    chartLine = Color(0xFF2DD4BF),
    chartGrid = Color(0xFF475569)
)

val LocalNeuPalette = staticCompositionLocalOf { LightNeuPalette }
val LocalAnimationLevel = staticCompositionLocalOf { AnimationLevel.PENUH }

private val AgosTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.5.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
)

@Composable
fun AgosScanningTheme(
    themeMode: ThemeMode,
    animationLevel: AnimationLevel = AnimationLevel.PENUH,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.TERANG -> false
        ThemeMode.GELAP -> true
        ThemeMode.SISTEM -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkNeuPalette else LightNeuPalette

    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = palette.accent,
            secondary = palette.accentSecondary,
            background = palette.background,
            surface = palette.surface,
            onPrimary = Color(0xFF06201E),
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            error = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            secondary = palette.accentSecondary,
            background = palette.background,
            surface = palette.surface,
            onPrimary = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            error = palette.danger
        )
    }

    CompositionLocalProvider(
        LocalNeuPalette provides palette,
        LocalAnimationLevel provides animationLevel
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AgosTypography,
            content = content
        )
    }
}
