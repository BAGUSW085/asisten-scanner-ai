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
import com.smartscanning.efi.ui.theme.LocalSkeuoPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * FR-60 & §8.2: Gauge Analog Skor Kesehatan Mesin (0–100) dengan bingkai logam, kaca cembung,
 * dan jarum bergerak dengan sedikit overshoot (fisika pegas).
 */
@Composable
fun AnalogHealthGauge(
    score: Int,
    size: Dp = 158.dp,
    modifier: Modifier = Modifier
) {
    val animLevel = LocalAnimationLevel.current
    var target by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(score) { target = score.coerceIn(0, 100).toFloat() }

    val animatedScore by animateFloatAsState(
        targetValue = target,
        animationSpec = if (animLevel == AnimationLevel.PENUH) {
            spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessLow)
        } else {
            spring(dampingRatio = 1f, stiffness = Spring.StiffnessHigh)
        },
        label = "gaugeNeedle"
    )

    val scoreColor = when {
        score < 50 -> Color(0xFFFF4D4D)
        score < 75 -> Color(0xFFFFB42B)
        else -> Color(0xFF3DDC84)
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Canvas(modifier = Modifier.size(size)) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val r = this.size.minDimension / 2f

            // Bezel logam luar & dalam
            drawCircle(
                brush = Brush.linearGradient(
                    listOf(Color(0xFFF3F3F0), Color(0xFFB5B7B5), Color(0xFF6B6E72), Color(0xFFDADCDC))
                ),
                radius = r
            )
            drawCircle(
                brush = Brush.linearGradient(
                    listOf(Color(0xFF3E4145), Color(0xFF939698), Color(0xFFE6E6E3))
                ),
                radius = r * 0.91f
            )
            // Muka dial gelap
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF143530), Color(0xFF05100F)),
                    center = Offset(cx, cy * 0.85f),
                    radius = r * 0.9f
                ),
                radius = r * 0.84f
            )

            // Busur zona warna (-210° s.d. +30° -> total 240° sweep)
            val arcR = r * 0.74f
            val arcTopLeft = Offset(cx - arcR, cy - arcR)
            val arcSize = Size(arcR * 2f, arcR * 2f)
            val stroke = Stroke(width = r * 0.065f, cap = StrokeCap.Butt)

            drawArc(Color(0xFFFF4D4D), startAngle = 150f, sweepAngle = 118f, useCenter = false, topLeft = arcTopLeft, size = arcSize, style = stroke)
            drawArc(Color(0xFFFFB42B), startAngle = 268f, sweepAngle = 60f, useCenter = false, topLeft = arcTopLeft, size = arcSize, style = stroke)
            drawArc(Color(0xFF3DDC84), startAngle = 328f, sweepAngle = 62f, useCenter = false, topLeft = arcTopLeft, size = arcSize, style = stroke)

            // Garis skala tick 0..100
            for (i in 0..20) {
                val deg = 150.0 + i * 12.0
                val rad = deg * PI / 180.0
                val major = i % 2 == 0
                val rIn = r * (if (major) 0.59f else 0.64f)
                val rOut = r * 0.71f
                drawLine(
                    color = Color(0xFFDDF5F0),
                    start = Offset(cx + (cos(rad) * rIn).toFloat(), cy + (sin(rad) * rIn).toFloat()),
                    end = Offset(cx + (cos(rad) * rOut).toFloat(), cy + (sin(rad) * rOut).toFloat()),
                    strokeWidth = if (major) 2.6f else 1.3f,
                    cap = StrokeCap.Round
                )
            }

            // Jarum penunjuk (-120° = 0, +120° = 100 relatif ke atas)
            val needleAngle = -120f + (animatedScore / 100f) * 240f
            rotate(degrees = needleAngle, pivot = Offset(cx, cy)) {
                val needlePath = Path().apply {
                    moveTo(cx, cy - r * 0.66f)
                    lineTo(cx + r * 0.036f, cy + r * 0.12f)
                    lineTo(cx - r * 0.036f, cy + r * 0.12f)
                    close()
                }
                drawPath(needlePath, Color(0xFFFF5A3C))
            }

            // Poros tengah logam
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFFEFEFEF), Color(0xFF55585C))),
                radius = r * 0.10f,
                center = Offset(cx, cy)
            )

            // Kilau kaca cembung
            val glassPath = Path().apply {
                moveTo(cx - r * 0.65f, cy - r * 0.25f)
                quadraticTo(cx - r * 0.2f, cy - r * 0.75f, cx + r * 0.55f, cy - r * 0.45f)
                lineTo(cx, cy)
                close()
            }
            drawPath(glassPath, Color.White.copy(alpha = 0.14f))
        }

        // Angka skor digital di bagian bawah dial
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = size * 0.46f)
        ) {
            Text(
                text = "$score",
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                color = scoreColor
            )
            Text(
                text = "SKOR MESIN",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = Color(0xFF9FCFC6)
            )
        }
    }
}

/**
 * FR-61: Radar 5 Sistem Mesin (Udara, BBM, Pengapian, Pendingin, Listrik).
 * Sistem yang tidak dinilai digambar abu-abu (bukan 100) sesuai §7.4.
 */
@Composable
fun SystemRadarChart(
    details: List<SystemHealthDetail>,
    modifier: Modifier = Modifier
) {
    val p = LocalSkeuoPalette.current
    val ordered = EngineSystem.entries.map { sys ->
        details.firstOrNull { it.system == sys }
            ?: SystemHealthDetail(sys, null, false, "Tidak dinilai")
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .size(195.dp)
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

            // Grid poligon 33%, 66%, 100%
            listOf(0.33f, 0.66f, 1f).forEach { ring ->
                val gridPath = Path().apply {
                    for (i in 0 until 5) {
                        val pt = pointAt(i, ring)
                        if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                    }
                    close()
                }
                drawPath(gridPath, p.monitorLine.copy(alpha = 0.32f), style = Stroke(1.3f))
            }

            // Sumbu radial
            for (i in 0 until 5) {
                val end = pointAt(i, 1f)
                drawLine(p.monitorLine.copy(alpha = 0.25f), Offset(cx, cy), end, strokeWidth = 1.2f)
            }

            // Poligon data
            val dataPath = Path().apply {
                ordered.forEachIndexed { i, d ->
                    val ratio = if (d.assessed && d.score != null) (d.score / 100f).coerceIn(0.12f, 1f) else 0.15f
                    val pt = pointAt(i, ratio)
                    if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
                close()
            }
            drawPath(dataPath, p.monitorLine.copy(alpha = 0.24f))
            drawPath(dataPath, p.monitorLine, style = Stroke(2.6f))

            // Titik tiap sistem
            ordered.forEachIndexed { i, d ->
                val ratio = if (d.assessed && d.score != null) (d.score / 100f).coerceIn(0.12f, 1f) else 0.15f
                val pt = pointAt(i, ratio)
                val dotColor = when {
                    !d.assessed -> Color(0xFF7D8590)
                    (d.score ?: 0) < 50 -> Color(0xFFFF4D4D)
                    (d.score ?: 0) < 75 -> Color(0xFFFFB42B)
                    else -> p.monitorLine
                }
                drawCircle(dotColor, radius = 5.5f, center = pt)
            }
        }

        // Legenda nilai tiap sistem di bawah radar (terbaca jelas & tidak hanya bergantung warna)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ordered.forEach { d ->
                val textColor = when {
                    !d.assessed -> Color(0xFF8C969E)
                    (d.score ?: 0) < 50 -> Color(0xFFFF6B6B)
                    (d.score ?: 0) < 75 -> Color(0xFFFFC145)
                    else -> p.monitorLine
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.system.label, fontSize = 10.sp, color = p.monitorText, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (d.assessed && d.score != null) "${d.score}" else "N/A",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = textColor
                    )
                }
            }
        }
    }
}

/**
 * FR-62: Diagram Jalur Mesin (Udara → BBM → Api → Buang) dengan LED titik curiga berkedip
 * dan dapat disentuh untuk membuka penjelasan "Kenapa?".
 */
@Composable
fun EngineFlowDiagram(
    suspectSystems: Set<EngineSystem>,
    onNodeClicked: (EngineSystem) -> Unit,
    modifier: Modifier = Modifier
) {
    val nodes = listOf(
        Triple("UDARA", "MAF/MAP", EngineSystem.UDARA),
        Triple("BBM", "Trim/Inj", EngineSystem.BBM),
        Triple("API", "Koil/Busi", EngineSystem.PENGAPIAN),
        Triple("BUANG", "O2/AF", EngineSystem.PENDINGIN)
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            nodes.forEachIndexed { idx, (title, sub, sys) ->
                val isSuspect = sys in suspectSystems || (idx == 3 && EngineSystem.BBM in suspectSystems)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.verticalGradient(
                                if (isSuspect) listOf(Color(0xFF4A1F24), Color(0xFF2B1014))
                                else listOf(Color(0xFF234743), Color(0xFF122C29))
                            )
                        )
                        .border(
                            width = if (isSuspect) 1.5.dp else 1.dp,
                            color = if (isSuspect) Color(0xFFFF5252) else Color(0xFF3A6A64),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onNodeClicked(sys) }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    StatusLed(
                        ledColor = if (isSuspect) LedColor.RED else LedColor.GREEN,
                        size = 11.dp,
                        blink = isSuspect
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(title, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFD6FAF2))
                    Text(sub, fontSize = 9.5.sp, color = Color(0xFF8CD9CB))
                }
                if (idx < nodes.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(5.dp)
                            .background(Brush.verticalGradient(listOf(Color(0xFFA0A8AD), Color(0xFF535B60))))
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Sentuh blok jalur untuk membuka penjelasan logika sistem terkait.",
            fontSize = 11.sp,
            color = Color(0xFF8FE9D6),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * FR-63: Grafik RPM vs MAF (atau MAP/STFT) berstempel waktu pada Pantau Gerak dengan arsiran zona anomali.
 */
@Composable
fun RpmVsSecondaryChart(
    dynamicSamples: List<PidSample>,
    secondaryPid: CanonicalPid,
    hasAnomaly: Boolean,
    modifier: Modifier = Modifier
) {
    val p = LocalSkeuoPalette.current
    val rpmPts = dynamicSamples.filter { it.pid == CanonicalPid.RPM }.sortedBy { it.timestampMs }
    val secPts = dynamicSamples.filter { it.pid == secondaryPid }.sortedBy { it.timestampMs }

    if (rpmPts.size < 2 && secPts.size < 2) {
        Text(
            text = "Data Pantau Gerak belum tersedia (lakukan rekam gerak 10 detik untuk melihat grafik).",
            fontSize = 12.sp,
            color = p.monitorText
        )
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("━━ RPM", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.monitorLine)
            Text(
                "- - ${secondaryPid.name}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (hasAnomaly) Color(0xFFFF6B6B) else Color(0xFFFFC145)
            )
            if (hasAnomaly) {
                Text("■ Zona Anomali", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF8F8F))
            }
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(125.dp)
        ) {
            val padX = 12f
            val padY = 12f
            val w = size.width - padX * 2
            val h = size.height - padY * 2

            val allTimes = (rpmPts + secPts).map { it.timestampMs }
            val minT = allTimes.minOrNull() ?: 0L
            val maxT = (allTimes.maxOrNull() ?: 1L).coerceAtLeast(minT + 1L)

            // Arsiran zona anomali (bagian tengah-akhir saat RPM tinggi)
            if (hasAnomaly) {
                drawRect(
                    color = Color(0x2EFF4D4D),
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
                        width = 3.2f,
                        cap = StrokeCap.Round,
                        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) else null
                    )
                )
            }

            drawSeries(rpmPts, p.monitorLine, dashed = false, minFloor = 0.0, maxCeil = 3000.0)
            val secMax = when (secondaryPid) {
                CanonicalPid.MAF -> 12.0
                CanonicalPid.MAP -> 105.0
                CanonicalPid.STFT, CanonicalPid.LTFT -> 25.0
                else -> 10.0
            }
            val secMin = if (secondaryPid == CanonicalPid.STFT || secondaryPid == CanonicalPid.LTFT) -25.0 else 0.0
            drawSeries(
                secPts,
                if (hasAnomaly) Color(0xFFFF5A5A) else Color(0xFFFFC145),
                dashed = true,
                minFloor = secMin,
                maxCeil = secMax
            )
        }
    }
}

/**
 * Garis EKG pendek animasi ringan untuk monitor Akurasi Bengkel & status Analisa.
 */
@Composable
fun MiniEkgLine(modifier: Modifier = Modifier) {
    val p = LocalSkeuoPalette.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        val midY = size.height / 2f
        val w = size.width
        val path = Path().apply {
            moveTo(0f, midY)
            lineTo(w * 0.18f, midY)
            lineTo(w * 0.22f, midY - 6f)
            lineTo(w * 0.25f, midY + 5f)
            lineTo(w * 0.29f, midY)
            lineTo(w * 0.42f, midY)
            lineTo(w * 0.46f, midY - 15f)
            lineTo(w * 0.50f, midY + 13f)
            lineTo(w * 0.54f, midY - 4f)
            lineTo(w * 0.59f, midY)
            lineTo(w * 0.78f, midY)
            lineTo(w * 0.82f, midY - 6f)
            lineTo(w * 0.86f, midY + 5f)
            lineTo(w * 0.90f, midY)
            lineTo(w, midY)
        }
        drawPath(path, p.monitorLine, style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
