package com.smartscanning.efi.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.EngineSystem
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.SystemHealthDetail
import com.smartscanning.efi.ui.theme.LocalAnimationLevel
import com.smartscanning.efi.ui.theme.LocalNeuPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Gauge Neumorphism Skor Kesehatan Mesin (0–100) dengan ring timbul lembut,
 * sumur dial cekung, busur warna kontras, dan jarum berpegas.
 */
@Composable
fun AnalogHealthGauge(
    score: Int,
    size: Dp = 166.dp,
    label: String = "SKOR MESIN",
    modifier: Modifier = Modifier
) {
    val p = LocalNeuPalette.current
    val animLevel = LocalAnimationLevel.current
    var target by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(score) { target = score.coerceIn(0, 100).toFloat() }

    val animatedScore by animateFloatAsState(
        targetValue = target,
        animationSpec = if (animLevel == AnimationLevel.PENUH) {
            spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow)
        } else {
            spring(dampingRatio = 1f, stiffness = Spring.StiffnessHigh)
        },
        label = "neuHealthNeedle"
    )

    val scoreColor = when {
        score < 50 -> p.danger
        score < 75 -> p.warning
        else -> p.success
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .neuShadow(p.lightShadow, p.darkShadow, cornerRadius = size / 2, offset = 6.dp, blurRadius = 12.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(p.surfaceElevated, p.surface)))
            .border(1.5.dp, p.subtleBorder, CircleShape)
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val r = this.size.minDimension / 2f

            // Sumur dial cekung
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(p.gaugeFaceBottom, p.gaugeFaceTop),
                    center = Offset(cx, cy),
                    radius = r * 0.86f
                ),
                radius = r * 0.84f
            )

            // Track busur latar belakang
            val arcR = r * 0.72f
            val arcTopLeft = Offset(cx - arcR, cy - arcR)
            val arcSize = Size(arcR * 2f, arcR * 2f)
            val trackStroke = Stroke(width = r * 0.085f, cap = StrokeCap.Round)
            drawArc(
                color = p.chartGrid.copy(alpha = 0.25f),
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = trackStroke
            )

            // Busur progres aktif
            val sweep = (animatedScore / 100f) * 240f
            drawArc(
                brush = Brush.sweepGradient(listOf(p.danger, p.warning, p.success, p.accent)),
                startAngle = 150f,
                sweepAngle = sweep.coerceAtLeast(4f),
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = trackStroke
            )

            // Jarum penunjuk (-120° = 0, +120° = 100)
            val needleAngle = -120f + (animatedScore / 100f) * 240f
            rotate(degrees = needleAngle, pivot = Offset(cx, cy)) {
                val needlePath = Path().apply {
                    moveTo(cx, cy - r * 0.62f)
                    lineTo(cx + r * 0.042f, cy + r * 0.12f)
                    lineTo(cx - r * 0.042f, cy + r * 0.12f)
                    close()
                }
                drawPath(needlePath, scoreColor)
            }

            // Poros tengah
            drawCircle(
                brush = Brush.radialGradient(listOf(p.surfaceElevated, p.darkShadow)),
                radius = r * 0.11f,
                center = Offset(cx, cy)
            )
            drawCircle(scoreColor, radius = r * 0.05f, center = Offset(cx, cy))
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = size * 0.48f)
        ) {
            Text(
                text = "$score",
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                color = scoreColor
            )
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
                color = p.textSecondary
            )
        }
    }
}

/**
 * Gauge Neumorphism Live Telemetri (untuk RPM & Efisiensi Volumetrik VE% di Live Monitor).
 */
@Composable
fun NeuLiveDial(
    title: String,
    value: Double,
    maxValue: Double,
    unit: String,
    accentColor: Color,
    size: Dp = 148.dp,
    modifier: Modifier = Modifier
) {
    val p = LocalNeuPalette.current
    val ratio = (value / maxValue.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    val animRatio by animateFloatAsState(
        targetValue = ratio,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        label = "liveDial"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .neuShadow(p.lightShadow, p.darkShadow, cornerRadius = size / 2, offset = 5.dp, blurRadius = 10.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(p.surfaceElevated, p.surface)))
            .border(1.2.dp, p.subtleBorder, CircleShape)
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val r = this.size.minDimension / 2f
            drawCircle(p.insetSurface, radius = r * 0.83f)

            val arcR = r * 0.72f
            val topLeft = Offset(cx - arcR, cy - arcR)
            val arcSize = Size(arcR * 2f, arcR * 2f)
            val stroke = Stroke(width = r * 0.09f, cap = StrokeCap.Round)

            drawArc(p.chartGrid.copy(alpha = 0.22f), 145f, 250f, false, topLeft, arcSize, style = stroke)
            drawArc(accentColor, 145f, (animRatio * 250f).coerceAtLeast(3f), false, topLeft, arcSize, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = p.textSecondary)
            Text(
                text = if (maxValue >= 1000) "${value.toInt()}" else "%.1f".format(value),
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                color = p.textPrimary
            )
            Text(unit, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
        }
    }
}

/**
 * Radar 5 Sistem Mesin (Udara, BBM, Pengapian, Pendingin, Listrik).
 */
@Composable
fun SystemRadarChart(
    details: List<SystemHealthDetail>,
    modifier: Modifier = Modifier
) {
    val p = LocalNeuPalette.current
    val ordered = EngineSystem.entries.map { sys ->
        details.firstOrNull { it.system == sys }
            ?: SystemHealthDetail(sys, null, false, "Tidak dinilai")
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .size(192.dp)
                .padding(8.dp)
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val maxR = size.minDimension * 0.39f
            val angleAt = { i: Int -> (-90.0 + i * 72.0) * PI / 180.0 }
            val pointAt = { i: Int, ratio: Float ->
                val a = angleAt(i)
                Offset(cx + (cos(a) * maxR * ratio).toFloat(), cy + (sin(a) * maxR * ratio).toFloat())
            }

            listOf(0.33f, 0.66f, 1f).forEach { ring ->
                val gridPath = Path().apply {
                    for (i in 0 until 5) {
                        val pt = pointAt(i, ring)
                        if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                    }
                    close()
                }
                drawPath(gridPath, p.chartGrid.copy(alpha = 0.35f), style = Stroke(1.3f))
            }

            for (i in 0 until 5) {
                drawLine(p.chartGrid.copy(alpha = 0.25f), Offset(cx, cy), pointAt(i, 1f), strokeWidth = 1.2f)
            }

            val dataPath = Path().apply {
                ordered.forEachIndexed { i, d ->
                    val ratio = if (d.assessed && d.score != null) (d.score / 100f).coerceIn(0.14f, 1f) else 0.14f
                    val pt = pointAt(i, ratio)
                    if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
                close()
            }
            drawPath(dataPath, p.chartLine.copy(alpha = 0.22f))
            drawPath(dataPath, p.chartLine, style = Stroke(2.8f))

            ordered.forEachIndexed { i, d ->
                val ratio = if (d.assessed && d.score != null) (d.score / 100f).coerceIn(0.14f, 1f) else 0.14f
                val pt = pointAt(i, ratio)
                val dotColor = when {
                    !d.assessed -> p.chartGrid
                    (d.score ?: 0) < 50 -> p.danger
                    (d.score ?: 0) < 75 -> p.warning
                    else -> p.success
                }
                drawCircle(dotColor, radius = 6f, center = pt)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ordered.forEach { d ->
                val textColor = when {
                    !d.assessed -> p.textSecondary
                    (d.score ?: 0) < 50 -> p.danger
                    (d.score ?: 0) < 75 -> p.warning
                    else -> p.success
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.system.label, fontSize = 10.5.sp, color = p.textSecondary, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (d.assessed && d.score != null) "${d.score}" else "N/A",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = textColor
                    )
                }
            }
        }
    }
}

/**
 * Diagram Jalur Mesin Interaktif Neumorphism (Udara → BBM → Api → Buang).
 */
@Composable
fun EngineFlowDiagram(
    suspectSystems: Set<EngineSystem>,
    onNodeClicked: (EngineSystem) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalNeuPalette.current
    val nodes = listOf(
        Triple("UDARA", "MAF/MAP/VE", EngineSystem.UDARA),
        Triple("BBM", "Trim/Pump", EngineSystem.BBM),
        Triple("API", "Koil/Busi", EngineSystem.PENGAPIAN),
        Triple("BUANG", "O2/Katalis", EngineSystem.PENDINGIN)
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            nodes.forEachIndexed { idx, (title, sub, sys) ->
                val isSuspect = sys in suspectSystems || (idx == 3 && EngineSystem.BBM in suspectSystems)
                val accent = if (isSuspect) p.danger else p.success
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .neuShadow(p.lightShadow, p.darkShadow, cornerRadius = 14.dp, offset = 3.dp, blurRadius = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSuspect) p.danger.copy(alpha = 0.14f) else p.surfaceElevated)
                        .border(1.3.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable { onNodeClicked(sys) }
                        .padding(vertical = 10.dp, horizontal = 4.dp)
                ) {
                    StatusLed(
                        ledColor = if (isSuspect) LedColor.RED else LedColor.GREEN,
                        size = 11.dp,
                        blink = isSuspect
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(title, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                    Text(sub, fontSize = 9.sp, color = p.textSecondary, maxLines = 1)
                }
                if (idx < nodes.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(3.dp)
                            .background(p.chartGrid.copy(alpha = 0.45f))
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Sentuh blok jalur untuk melihat penjelasan & glosarium sensor terkait.",
            fontSize = 11.sp,
            color = p.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Grafik RPM vs MAF/MAP/STFT berstempel waktu pada hasil Pantau Gerak.
 */
@Composable
fun RpmVsSecondaryChart(
    dynamicSamples: List<PidSample>,
    secondaryPid: CanonicalPid,
    hasAnomaly: Boolean,
    modifier: Modifier = Modifier
) {
    val p = LocalNeuPalette.current
    val rpmPts = dynamicSamples.filter { it.pid == CanonicalPid.RPM }.sortedBy { it.timestampMs }
    val secPts = dynamicSamples.filter { it.pid == secondaryPid }.sortedBy { it.timestampMs }

    if (rpmPts.size < 2 && secPts.size < 2) {
        Text(
            text = "Jalankan Mode Dokter Memeriksa (Tahap 4) untuk merekam grafik RPM vs ${secondaryPid.name}.",
            fontSize = 12.sp,
            color = p.textSecondary
        )
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("━━ RPM", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.accent)
            Text(
                "- - ${secondaryPid.name}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (hasAnomaly) p.danger else p.warning
            )
            if (hasAnomaly) {
                Text("■ Zona Anomali", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.danger)
            }
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
        ) {
            val padX = 12f
            val padY = 12f
            val w = size.width - padX * 2
            val h = size.height - padY * 2

            val allTimes = (rpmPts + secPts).map { it.timestampMs }
            val minT = allTimes.minOrNull() ?: 0L
            val maxT = (allTimes.maxOrNull() ?: 1L).coerceAtLeast(minT + 1L)

            if (hasAnomaly) {
                drawRect(
                    color = p.danger.copy(alpha = 0.14f),
                    topLeft = Offset(padX + w * 0.42f, padY),
                    size = Size(w * 0.56f, h)
                )
            }

            fun drawSeries(pts: List<PidSample>, color: Color, dashed: Boolean, minFloor: Double, maxCeil: Double) {
                if (pts.size < 2) return
                val minV = minOf(minFloor, pts.minOf { it.value })
                val maxV = maxOf(maxCeil, pts.maxOf { it.value }).coerceAtLeast(minV + 1.0)
                val path = Path()
                pts.forEachIndexed { idx, s ->
                    val x = padX + ((s.timestampMs - minT).toFloat() / (maxT - minT).toFloat()) * w
                    val normY = ((s.value - minV) / (maxV - minV)).toFloat().coerceIn(0f, 1f)
                    val y = padY + h - normY * h
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(
                        width = 3.4f,
                        cap = StrokeCap.Round,
                        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) else null
                    )
                )
            }

            drawSeries(rpmPts, p.accent, dashed = false, minFloor = 0.0, maxCeil = 3500.0)
            val secMax = when (secondaryPid) {
                CanonicalPid.MAF -> 18.0
                CanonicalPid.MAP -> 105.0
                CanonicalPid.STFT, CanonicalPid.LTFT -> 25.0
                else -> 100.0
            }
            val secMin = if (secondaryPid == CanonicalPid.STFT || secondaryPid == CanonicalPid.LTFT) -25.0 else 0.0
            drawSeries(
                secPts,
                if (hasAnomaly) p.danger else p.warning,
                dashed = true,
                minFloor = secMin,
                maxCeil = secMax
            )
        }
    }
}

@Composable
fun MiniEkgLine(modifier: Modifier = Modifier) {
    val p = LocalNeuPalette.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
    ) {
        val midY = size.height / 2f
        val w = size.width
        val path = Path().apply {
            moveTo(0f, midY)
            lineTo(w * 0.20f, midY)
            lineTo(w * 0.24f, midY - 6f)
            lineTo(w * 0.27f, midY + 5f)
            lineTo(w * 0.31f, midY)
            lineTo(w * 0.44f, midY)
            lineTo(w * 0.48f, midY - 13f)
            lineTo(w * 0.52f, midY + 11f)
            lineTo(w * 0.56f, midY - 4f)
            lineTo(w * 0.61f, midY)
            lineTo(w * 0.80f, midY)
            lineTo(w * 0.84f, midY - 5f)
            lineTo(w * 0.88f, midY + 4f)
            lineTo(w * 0.92f, midY)
            lineTo(w, midY)
        }
        drawPath(path, p.accent, style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
