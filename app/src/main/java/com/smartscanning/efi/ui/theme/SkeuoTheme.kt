package com.smartscanning.efi.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.core.model.ThemeMode

@Immutable
data class SkeuoPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val paperTop: Color,
    val paperBottom: Color,
    val edge: Color,
    val stitch: Color,
    val foreground: Color,
    val muted: Color,
    val accent: Color,
    val accentDark: Color,
    val onAccent: Color,
    val danger: Color,
    val warning: Color,
    val ok: Color,
    val metalLight: Color,
    val metalMid: Color,
    val metalDark: Color,
    val monitorBgTop: Color,
    val monitorBgBottom: Color,
    val monitorLine: Color,
    val monitorText: Color,
    val noteTop: Color,
    val noteBottom: Color,
    val noteText: Color,
    val innerHighlight: Color,
    val shadowColor: Color
)

val LightSkeuoPalette = SkeuoPalette(
    isDark = false,
    bgTop = Color(0xFFF1E8D1),
    bgBottom = Color(0xFFE1D4B4),
    paperTop = Color(0xFFFDF8EC),
    paperBottom = Color(0xFFF2E8CF),
    edge = Color(0xFFCBBBA0),
    stitch = Color(0x55785F32),
    foreground = Color(0xFF241C14),
    muted = Color(0xFF6B5E4B),
    accent = Color(0xFF0D9488),
    accentDark = Color(0xFF096960),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFC62828),
    warning = Color(0xFFB86B00),
    ok = Color(0xFF237A32),
    metalLight = Color(0xFFF3F3F0),
    metalMid = Color(0xFFC2C2BC),
    metalDark = Color(0xFF8C8C86),
    monitorBgTop = Color(0xFF0F2C29),
    monitorBgBottom = Color(0xFF061514),
    monitorLine = Color(0xFF2DE0C4),
    monitorText = Color(0xFFB3F5E9),
    noteTop = Color(0xFFFFF3A8),
    noteBottom = Color(0xFFF5E173),
    noteText = Color(0xFF423604),
    innerHighlight = Color(0x99FFFFFF),
    shadowColor = Color(0x444D391C)
)

val DarkSkeuoPalette = SkeuoPalette(
    isDark = true,
    bgTop = Color(0xFF23262C),
    bgBottom = Color(0xFF121418),
    paperTop = Color(0xFF2C3038),
    paperBottom = Color(0xFF22252C),
    edge = Color(0xFF474D59),
    stitch = Color(0x28FFFFFF),
    foreground = Color(0xFFECEEF2),
    muted = Color(0xFFA2A9B5),
    accent = Color(0xFF27E0C7),
    accentDark = Color(0xFF119988),
    onAccent = Color(0xFF00201C),
    danger = Color(0xFFFF5252),
    warning = Color(0xFFFFB42B),
    ok = Color(0xFF3DDC84),
    metalLight = Color(0xFF686D77),
    metalMid = Color(0xFF3E424A),
    metalDark = Color(0xFF1F2126),
    monitorBgTop = Color(0xFF0B2421),
    monitorBgBottom = Color(0xFF030E0D),
    monitorLine = Color(0xFF27E0C7),
    monitorText = Color(0xFFA8F3E5),
    noteTop = Color(0xFFEBD97A),
    noteBottom = Color(0xFFD5C157),
    noteText = Color(0xFF362C03),
    innerHighlight = Color(0x1EFFFFFF),
    shadowColor = Color(0x88000000)
)

val LocalSkeuoPalette = staticCompositionLocalOf { DarkSkeuoPalette }
val LocalAnimationLevel = staticCompositionLocalOf { AnimationLevel.PENUH }

private val SkeuoTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.2.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
)

@Composable
fun AsistenSmartScanningTheme(
    themeMode: ThemeMode,
    animationLevel: AnimationLevel = AnimationLevel.PENUH,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.TERANG -> false
        ThemeMode.GELAP -> true
        ThemeMode.SISTEM -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkSkeuoPalette else LightSkeuoPalette

    val m3Scheme = if (useDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.bgBottom,
            onBackground = palette.foreground,
            surface = palette.paperTop,
            onSurface = palette.foreground,
            error = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.bgTop,
            onBackground = palette.foreground,
            surface = palette.paperTop,
            onSurface = palette.foreground,
            error = palette.danger
        )
    }

    CompositionLocalProvider(
        LocalSkeuoPalette provides palette,
        LocalAnimationLevel provides animationLevel
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = SkeuoTypography,
            content = content
        )
    }
}
