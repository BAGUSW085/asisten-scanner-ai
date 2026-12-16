package com.smartscanning.efi.ui.components

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.ui.theme.LocalAnimationLevel
import com.smartscanning.efi.ui.theme.LocalNeuPalette

/**
 * Modifier inti Neumorphism (Soft UI) sejati dengan bayangan ganda lembut (top-left bright highlight
 * + bottom-right soft cast shadow) menggunakan BlurMaskFilter di atas Canvas.
 */
fun Modifier.neuShadow(
    lightColor: Color,
    darkColor: Color,
    cornerRadius: Dp = 20.dp,
    offset: Dp = 5.dp,
    blurRadius: Dp = 10.dp
): Modifier = this.drawBehind {
    val radiusPx = cornerRadius.toPx()
    val offsetPx = offset.toPx()
    val blurPx = blurRadius.toPx().coerceAtLeast(1f)

    drawIntoCanvas { canvas ->
        val darkPaint = Paint().asFrameworkPaint().apply {
            isAntiAlias = true
            color = darkColor.toArgb()
            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.nativeCanvas.drawRoundRect(
            offsetPx,
            offsetPx,
            size.width + offsetPx,
            size.height + offsetPx,
            radiusPx,
            radiusPx,
            darkPaint
        )

        val lightPaint = Paint().asFrameworkPaint().apply {
            isAntiAlias = true
            color = lightColor.toArgb()
            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.nativeCanvas.drawRoundRect(
            -offsetPx,
            -offsetPx,
            size.width - offsetPx,
            size.height - offsetPx,
            radiusPx,
            radiusPx,
            lightPaint
        )
    }
}

@Composable
fun NeuScreenBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val p = LocalNeuPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(p.background, p.surface, p.background)
                )
            )
    ) {
        content()
    }
}

/**
 * Kartu timbul (extruded) khas Neumorphism dengan kontras tinggi untuk bengkel.
 */
@Composable
fun NeuCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalNeuPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val baseMod = modifier
        .neuShadow(p.lightShadow, p.darkShadow, cornerRadius = cornerRadius, offset = 5.dp, blurRadius = 11.dp)
        .clip(shape)
        .background(
            Brush.linearGradient(listOf(p.surfaceElevated, p.surface))
        )
        .border(1.dp, p.subtleBorder, shape)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }

    Column(
        modifier = baseMod.padding(contentPadding),
        content = content
    )
}

/**
 * Panel cekung (recessed / concave well) khas Neumorphism untuk monitor angka, gauge, dan form.
 */
@Composable
fun NeuInsetPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalNeuPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(p.darkShadow.copy(alpha = if (p.isDark) 0.55f else 0.28f), p.insetSurface, p.surface)
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(listOf(p.darkShadow.copy(alpha = 0.5f), p.lightShadow.copy(alpha = 0.7f))),
                shape = shape
            )
            .padding(contentPadding),
        content = content
    )
}

/**
 * Tombol taktil Neumorphism besar (minimal 52dp — ramah tangan bengkel).
 */
@Composable
fun NeuButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true
) {
    val p = LocalNeuPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(18.dp)

    val bgBrush = when {
        !enabled -> Brush.horizontalGradient(listOf(p.insetSurface, p.insetSurface))
        danger -> Brush.horizontalGradient(listOf(p.danger, p.danger.copy(alpha = 0.82f)))
        primary -> Brush.horizontalGradient(listOf(p.accent, p.accentSecondary))
        pressed -> Brush.linearGradient(listOf(p.insetSurface, p.surface))
        else -> Brush.linearGradient(listOf(p.surfaceElevated, p.surface))
    }

    val textColor = when {
        !enabled -> p.textSecondary.copy(alpha = 0.5f)
        primary || danger -> if (p.isDark && primary) Color(0xFF06201E) else Color.White
        else -> p.textPrimary
    }

    val shadowMod = if (!pressed && enabled) {
        modifier.neuShadow(p.lightShadow, p.darkShadow, cornerRadius = 18.dp, offset = 4.dp, blurRadius = 9.dp)
    } else modifier

    Box(
        contentAlignment = Alignment.Center,
        modifier = shadowMod
            .height(52.dp)
            .clip(shape)
            .background(bgBrush)
            .border(
                width = 1.dp,
                color = if (primary || danger) Color.White.copy(alpha = 0.25f) else p.subtleBorder,
                shape = shape
            )
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Text(icon, fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = textColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Chip / Pill Neumorphic yang beralih dari timbul ke cekung-bercahaya saat dipilih.
 */
@Composable
fun NeuChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalNeuPalette.current
    val shape = RoundedCornerShape(14.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .let {
                if (!selected) it.neuShadow(p.lightShadow, p.darkShadow, cornerRadius = 14.dp, offset = 3.dp, blurRadius = 6.dp)
                else it
            }
            .clip(shape)
            .background(if (selected) p.accentContainer else p.surfaceElevated)
            .border(
                width = if (selected) 1.4.dp else 1.dp,
                color = if (selected) p.accent else p.subtleBorder,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (selected) p.accent else p.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun NeuBadge(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.45f), shape)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = tint,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

enum class LedColor { GREEN, AMBER, RED, BLUE }

@Composable
fun StatusLed(
    ledColor: LedColor,
    size: Dp = 11.dp,
    blink: Boolean = false
) {
    val animLevel = LocalAnimationLevel.current
    val alpha = if (blink && animLevel == AnimationLevel.PENUH) {
        val transition = rememberInfiniteTransition(label = "neuLed")
        val a by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.30f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "ledAlpha"
        )
        a
    } else 1f

    val core = when (ledColor) {
        LedColor.GREEN -> Color(0xFF10B981)
        LedColor.AMBER -> Color(0xFFF59E0B)
        LedColor.RED -> Color(0xFFEF4444)
        LedColor.BLUE -> Color(0xFF3B82F6)
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.85f * alpha), core.copy(alpha = alpha), core.copy(alpha = 0.45f * alpha))
                )
            )
            .border(1.dp, core.copy(alpha = 0.6f), CircleShape)
    )
}

data class BottomNavItem(
    val route: String,
    val icon: String,
    val label: String
)

/**
 * Floating Neumorphic Bottom Navigation Bar (4 tab utama AGOS SCANNING).
 */
@Composable
fun NeuBottomNavBar(
    items: List<BottomNavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    val p = LocalNeuPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .neuShadow(p.lightShadow, p.darkShadow, cornerRadius = 26.dp, offset = 5.dp, blurRadius = 12.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(p.surfaceElevated)
                .border(1.dp, p.subtleBorder, RoundedCornerShape(26.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val selected = currentRoute == item.route
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) p.accentContainer else Color.Transparent)
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) p.accent.copy(alpha = 0.45f) else Color.Transparent,
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable { onNavigate(item.route) }
                        .padding(vertical = 8.dp)
                ) {
                    Text(item.icon, fontSize = 18.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                        color = if (selected) p.accent else p.textSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
