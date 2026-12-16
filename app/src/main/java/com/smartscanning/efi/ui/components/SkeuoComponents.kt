package com.smartscanning.efi.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.ui.theme.LocalAnimationLevel
import com.smartscanning.efi.ui.theme.LocalSkeuoPalette

/**
 * Latar belakang bertekstur halus (kertas rekam medis pada mode terang, kulit/logam gelap pada mode gelap).
 * Dibangun 100% dengan vektor/gradien tanpa bitmap besar agar ≥ 55 fps di Samsung A32 (§8.4).
 */
@Composable
fun SkeuoScreenBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val p = LocalSkeuoPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(p.bgTop, p.bgBottom)))
            .drawBehind {
                // Garis serat halus (sangat ringan di GPU)
                val step = 12.dp.toPx()
                val lineColor = if (p.isDark) Color(0x06FFFFFF) else Color(0x0A785F32)
                var y = 0f
                while (y < size.height) {
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }
    ) {
        content()
    }
}

/**
 * Ikon vektor stetoskop bermuara ke siluet blok mesin (identitas §8.6).
 */
@Composable
fun StethoscopeMedallion(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val p = LocalSkeuoPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .shadow(4.dp, CircleShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(p.metalLight, p.metalMid, p.metalDark)))
            .border(1.5.dp, p.innerHighlight, CircleShape)
    ) {
        Canvas(modifier = Modifier.size(size * 0.62f)) {
            val w = this.size.width
            val h = this.size.height
            val strokeColor = if (p.isDark) p.accent else p.accentDark
            val sw = w * 0.10f

            // Lengkungan earpiece stetoskop
            val earPath = Path().apply {
                moveTo(w * 0.22f, h * 0.14f)
                lineTo(w * 0.22f, h * 0.42f)
                cubicTo(w * 0.22f, h * 0.60f, w * 0.58f, h * 0.60f, w * 0.58f, h * 0.42f)
                lineTo(w * 0.58f, h * 0.14f)
            }
            drawPath(earPath, strokeColor, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(strokeColor, radius = sw * 0.7f, center = Offset(w * 0.22f, h * 0.14f))
            drawCircle(strokeColor, radius = sw * 0.7f, center = Offset(w * 0.58f, h * 0.14f))

            // Selang ke diafragma
            val tubePath = Path().apply {
                moveTo(w * 0.40f, h * 0.56f)
                lineTo(w * 0.40f, h * 0.74f)
                cubicTo(w * 0.40f, h * 0.90f, w * 0.78f, h * 0.90f, w * 0.78f, h * 0.72f)
                lineTo(w * 0.78f, h * 0.62f)
            }
            drawPath(tubePath, strokeColor, style = Stroke(sw, cap = StrokeCap.Round))

            // Diafragma + titik blok mesin
            drawCircle(strokeColor, radius = w * 0.14f, center = Offset(w * 0.78f, h * 0.50f), style = Stroke(sw * 0.85f))
            drawRect(
                color = strokeColor,
                topLeft = Offset(w * 0.72f, h * 0.46f),
                size = Size(w * 0.12f, h * 0.08f)
            )
        }
    }
}

enum class LedColor { GREEN, AMBER, RED, OFF }

/**
 * Lampu LED status berbingkai logam (§8.2).
 */
@Composable
fun StatusLed(
    ledColor: LedColor,
    size: Dp = 12.dp,
    blink: Boolean = false,
    modifier: Modifier = Modifier
) {
    val animLevel = LocalAnimationLevel.current
    val alpha = if (blink && animLevel == AnimationLevel.PENUH) {
        val inf = rememberInfiniteTransition(label = "ledBlink")
        val a by inf.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "ledAlpha"
        )
        a
    } else 1f

    val coreColor = when (ledColor) {
        LedColor.GREEN -> Color(0xFF35E06A)
        LedColor.AMBER -> Color(0xFFFFBE1A)
        LedColor.RED -> Color(0xFFFF3B3B)
        LedColor.OFF -> Color(0xFF5A5E66)
    }

    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension / 2f
        // Bezel logam luar
        drawCircle(Color(0xFF1F2227), radius = r)
        // Lensa LED
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.85f * alpha), coreColor.copy(alpha = alpha), coreColor.copy(alpha = 0.45f * alpha)),
                center = Offset(r * 0.72f, r * 0.68f),
                radius = r * 0.9f
            ),
            radius = r * 0.80f
        )
    }
}

/**
 * Kartu bergaya Map Rekam Medis dengan tab label & garis jahitan tipis (§8.2).
 */
@Composable
fun MedicalFolderCard(
    modifier: Modifier = Modifier,
    tabTitle: String? = null,
    stitched: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalSkeuoPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(modifier = modifier.fillMaxWidth()) {
        if (tabTitle != null) {
            Box(
                modifier = Modifier
                    .padding(start = 14.dp)
                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .background(Brush.verticalGradient(listOf(p.paperTop, p.paperBottom)))
                    .border(1.dp, p.edge, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Text(
                    text = tabTitle.uppercase(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp,
                    color = p.muted
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(4.dp, shape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(p.paperTop, p.paperBottom)))
                .border(1.dp, p.edge, shape)
                .drawBehind {
                    // Sorotan tepi atas
                    drawLine(
                        color = p.innerHighlight,
                        start = Offset(12.dp.toPx(), 1.5f),
                        end = Offset(size.width - 12.dp.toPx(), 1.5f),
                        strokeWidth = 2f
                    )
                    if (stitched) {
                        val inset = 6.dp.toPx()
                        drawRoundRect(
                            color = p.stitch,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - inset * 2, size.height - inset * 2),
                            cornerRadius = CornerRadius(10.dp.toPx()),
                            style = Stroke(
                                width = 1.5f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                            )
                        )
                    }
                }
                .padding(14.dp),
            content = content
        )
    }
}

/**
 * Tombol fisik 3D dengan gradien cembung yang secara visual tenggelam saat ditekan + haptic (§8.2).
 */
@Composable
fun SkeuoPhysicalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: String? = null,
    secondary: Boolean = false,
    enabled: Boolean = true
) {
    val p = LocalSkeuoPalette.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressOffset by animateDpAsState(targetValue = if (pressed) 3.dp else 0.dp, label = "btnDepress")

    val shape = RoundedCornerShape(14.dp)
    val baseColor = if (secondary) p.edge else p.accentDark
    val gradient = if (secondary) {
        Brush.verticalGradient(listOf(p.paperTop, p.paperBottom))
    } else {
        Brush.verticalGradient(listOf(p.accent.copy(alpha = 0.92f), p.accent, p.accentDark))
    }
    val textColor = if (secondary) p.foreground else p.onAccent

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
    ) {
        // Sisi bawah 3D (depth ledge)
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(y = 4.dp)
                .clip(shape)
                .background(baseColor.copy(alpha = if (enabled) 0.9f else 0.4f))
        )
        // Permukaan tombol utama
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 50.dp)
                .offset(y = pressOffset)
                .clip(shape)
                .background(gradient)
                .border(1.dp, if (secondary) p.edge else p.innerHighlight, shape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                }
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (leadingIcon != null) {
                Text(text = leadingIcon, fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text.uppercase(),
                color = if (enabled) textColor else textColor.copy(alpha = 0.5f),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp,
                letterSpacing = 0.7.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Kartu tombol keluhan cepat taktil (NFR-06 target sentuh ≥ 48dp).
 */
@Composable
fun SkeuoKeyTile(
    icon: String,
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalSkeuoPalette.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 76.dp)
            .shadow(if (selected) 1.dp else 4.dp, shape, ambientColor = p.shadowColor)
            .clip(shape)
            .background(
                if (selected) Brush.verticalGradient(listOf(p.accent.copy(alpha = 0.22f), p.accent.copy(alpha = 0.10f)))
                else Brush.verticalGradient(listOf(p.paperTop, p.paperBottom))
            )
            .border(if (selected) 2.dp else 1.dp, if (selected) p.accent else p.edge, shape)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Text(icon, fontSize = 22.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) p.accent else p.foreground,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

/**
 * Layar monitor pasien / osiloskop bergaya EKG berbingkai logam (§8.2).
 */
@Composable
fun EkgMonitorPanel(
    title: String,
    rightTag: String = "",
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalSkeuoPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(5.dp, shape, ambientColor = p.shadowColor)
            .clip(shape)
            .border(3.dp, Brush.linearGradient(listOf(p.metalLight, p.metalDark)), shape)
            .background(Brush.verticalGradient(listOf(p.monitorBgTop, p.monitorBgBottom)))
            .drawBehind {
                // Grid halus monitor EKG
                val step = 16.dp.toPx()
                val gridColor = p.monitorLine.copy(alpha = 0.09f)
                var x = 0f
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
                    y += step
                }
                // Kilau kaca diagonal halus
                val sheen = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width * 0.55f, 0f)
                    lineTo(0f, size.height * 0.45f)
                    close()
                }
                drawPath(sheen, Color.White.copy(alpha = 0.05f))
            }
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title.uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.9.sp,
                color = p.monitorLine
            )
            if (rightTag.isNotBlank()) {
                Text(
                    text = rightTag,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.monitorText
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/**
 * Memo kuning bergaya catatan bengkel ditempel selotip (Tips Hari Ini).
 */
@Composable
fun StickyTipNote(
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    val p = LocalSkeuoPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .rotate(-0.6f)
                .shadow(4.dp, RoundedCornerShape(4.dp), ambientColor = p.shadowColor)
                .background(Brush.verticalGradient(listOf(p.noteTop, p.noteBottom)), RoundedCornerShape(4.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text(
                text = "📌 $title",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.noteText
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = body,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = p.noteText
            )
        }
        // Selotip transparan di tengah atas
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-6).dp)
                .width(56.dp)
                .height(14.dp)
                .background(Color.White.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
        )
    }
}

/**
 * Stempel miring KRITIS / PERINGATAN / NORMAL pada map Rekam Medis Hasil Analisa.
 */
@Composable
fun SeverityStamp(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .rotate(-8f)
            .border(2.dp, color, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = label.uppercase(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.6.sp,
            color = color
        )
    }
}

data class BottomNavItem(val route: String, val icon: String, val label: String)

/**
 * Panel navigasi bawah bertekstur logam dengan tombol aktif tampak tertekan (§8.2).
 */
@Composable
fun MetalBottomNavBar(
    items: List<BottomNavItem>,
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    val p = LocalSkeuoPalette.current
    Row(
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp)
            .background(Brush.verticalGradient(listOf(p.metalLight, p.metalMid, p.metalDark)))
            .border(1.dp, p.innerHighlight)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        items.forEach { item ->
            val selected = currentRoute == item.route
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) Color.Black.copy(alpha = if (p.isDark) 0.42f else 0.16f)
                        else Color.Transparent
                    )
                    .clickable { onNavigate(item.route) }
                    .padding(vertical = 4.dp)
            ) {
                Text(item.icon, fontSize = 18.sp)
                Text(
                    text = item.label,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = if (selected) p.accent else if (p.isDark) Color(0xFFD5D9E0) else Color(0xFF2B2A26)
                )
            }
        }
    }
}
