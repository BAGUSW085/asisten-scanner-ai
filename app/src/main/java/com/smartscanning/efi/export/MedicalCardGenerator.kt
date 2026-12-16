package com.smartscanning.efi.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.smartscanning.efi.core.model.InspectionVerdictLevel
import com.smartscanning.efi.core.model.SessionRole
import com.smartscanning.efi.core.model.WorkshopProfile
import com.smartscanning.efi.data.db.FullDiagnosticSession
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * FR-40..FR-42 & FR-22: Generator Kartu "Rekam Medis Mobil" (Single, Before-After Servis,
 * dan Sertifikat Inspeksi Mobil Bekas) dalam format PNG & PDF 100% offline — siap kirim 1-klik ke WhatsApp!
 */
object MedicalCardGenerator {

    fun generatePngCard(
        context: Context,
        session: FullDiagnosticSession,
        workshop: WorkshopProfile,
        beforeSession: FullDiagnosticSession? = null
    ): File {
        val bitmap = renderCardBitmap(session, workshop, beforeSession)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val prefix = when {
            beforeSession != null -> "agos_before_after"
            session.basket.sessionRole == SessionRole.USED_CAR_INSPECTION -> "agos_inspeksi"
            else -> "agos_rekam_medis"
        }
        val file = File(dir, "${prefix}_$stamp.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        bitmap.recycle()
        return file
    }

    fun generatePdfCard(
        context: Context,
        session: FullDiagnosticSession,
        workshop: WorkshopProfile,
        beforeSession: FullDiagnosticSession? = null
    ): File {
        val bitmap = renderCardBitmap(session, workshop, beforeSession)
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, 1).create()
        val page = doc.startPage(pageInfo)
        page.canvas.drawBitmap(bitmap, 0f, 0f, null)
        doc.finishPage(page)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "agos_rekam_medis_$stamp.pdf")
        FileOutputStream(file).use { out ->
            doc.writeTo(out)
        }
        doc.close()
        bitmap.recycle()
        return file
    }

    private fun renderCardBitmap(
        session: FullDiagnosticSession,
        workshop: WorkshopProfile,
        beforeSession: FullDiagnosticSession?
    ): Bitmap {
        val w = 1080
        val h = 1640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Latar Soft Pearl Neumorphism
        canvas.drawColor(Color.parseColor("#E6ECF4"))

        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EDF2F8") }
        val shadowDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#24A3B1C6") }
        val shadowLight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CCFFFFFF") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#D0DCEB")
        }

        fun drawNeuBox(left: Float, top: Float, right: Float, bottom: Float, radius: Float = 28f) {
            canvas.drawRoundRect(RectF(left + 8f, top + 8f, right + 8f, bottom + 8f), radius, radius, shadowDark)
            canvas.drawRoundRect(RectF(left - 6f, top - 6f, right - 6f, bottom - 6f), radius, radius, shadowLight)
            canvas.drawRoundRect(RectF(left, top, right, bottom), radius, radius, cardBg)
            canvas.drawRoundRect(RectF(left, top, right, bottom), radius, radius, borderPaint)
        }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D2939")
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475467")
            textSize = 26f
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F766E")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#344054")
            textSize = 26f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D2939")
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // 1. Header Kop Bengkel & AGOS SCANNING
        drawNeuBox(48f, 48f, w - 48f, 230f, 34f)
        canvas.drawText("AGOS SCANNING • REKAM MEDIS MESIN", 84f, 108f, accentPaint)
        canvas.drawText(workshop.workshopName.ifBlank { "Bengkel AGOS EFI" }, 84f, 158f, titlePaint)
        val dateStr = SimpleDateFormat("dd MMM yyyy • HH:mm", Locale("id", "ID")).format(Date(session.createdAtMs))
        val wsSub = buildString {
            append(workshop.mechanicName.ifBlank { "Teknisi EFI" })
            if (workshop.phoneWhatsapp.isNotBlank()) append(" • WA: ${workshop.phoneWhatsapp}")
            append(" • $dateStr")
        }
        canvas.drawText(wsSub.take(64), 84f, 200f, subtitlePaint)

        // 2. Identitas Mobil & Skor Utama (atau Before vs After!)
        drawNeuBox(48f, 260f, w - 48f, 520f, 34f)
        val vehTitle = "${session.basket.vehicle.brand} ${session.basket.vehicle.model} (${session.basket.vehicle.year})"
        canvas.drawText(vehTitle.take(40), 84f, 318f, titlePaint.apply { textSize = 36f })
        canvas.drawText(
            "${session.basket.vehicle.displacementCc} cc • ${session.basket.vehicle.transmission} • ${session.basket.sessionRole.label}",
            84f,
            358f,
            subtitlePaint
        )

        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 78f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        if (beforeSession != null) {
            val delta = session.healthScore.totalScore - beforeSession.healthScore.totalScore
            scorePaint.color = if (delta >= 0) Color.parseColor("#0F766E") else Color.parseColor("#DC2626")
            canvas.drawText(
                "${beforeSession.healthScore.totalScore}  →  ${session.healthScore.totalScore}",
                84f,
                460f,
                scorePaint
            )
            val deltaSign = if (delta >= 0) "+$delta poin MEMBAIK" else "$delta poin"
            canvas.drawText("PERBANDINGAN BEFORE vs AFTER SERVIS ($deltaSign)", 84f, 498f, accentPaint)
        } else {
            val sc = session.healthScore.totalScore
            scorePaint.color = when {
                sc < 50 -> Color.parseColor("#DC2626")
                sc < 75 -> Color.parseColor("#D97706")
                else -> Color.parseColor("#0F766E")
            }
            canvas.drawText("$sc / 100", 84f, 462f, scorePaint)
            val inspect = session.evaluation.inspectionReport
            val badgeText = if (inspect != null) {
                "INSPEKSI: ${inspect.verdict.label}"
            } else {
                "RISIKO: ${session.report.risikoBerkendara.shortLabel} • ${session.basket.dtcs.size} DTC"
            }
            canvas.drawText(badgeText.take(54), 410f, 446f, accentPaint.apply {
                color = if (inspect?.verdict == InspectionVerdictLevel.WASPADA_MANIPULASI || sc < 50)
                    Color.parseColor("#DC2626") else Color.parseColor("#0F766E")
            })
            session.basket.peakVePercent?.let { ve ->
                canvas.drawText("Peak Efisiensi Volumetrik (VE%): %.1f%%".format(ve), 410f, 486f, subtitlePaint)
            }
        }

        // 3. Skor 5 Sistem Mesin
        drawNeuBox(48f, 550f, w - 48f, 740f, 32f)
        canvas.drawText("PEMETAAN 5 SISTEM MESIN", 84f, 602f, accentPaint.apply { color = Color.parseColor("#0F766E") })
        val sysCount = session.healthScore.systemDetails.size.coerceAtLeast(1)
        val colW = (w - 140f) / sysCount
        session.healthScore.systemDetails.forEachIndexed { idx, detail ->
            val x = 84f + idx * colW
            canvas.drawText(detail.system.label, x, 650f, boldBodyPaint)
            val scText = detail.score?.toString() ?: "N/A"
            val beforeSc = beforeSession?.healthScore?.systemDetails?.firstOrNull { it.system == detail.system }?.score
            val valStr = if (beforeSc != null && detail.score != null) "$beforeSc→${detail.score}" else scText
            val vPaint = Paint(boldBodyPaint).apply {
                textSize = 34f
                color = when {
                    !detail.assessed -> Color.parseColor("#667085")
                    (detail.score ?: 0) < 50 -> Color.parseColor("#DC2626")
                    (detail.score ?: 0) < 75 -> Color.parseColor("#D97706")
                    else -> Color.parseColor("#0F766E")
                }
            }
            canvas.drawText(valStr, x, 702f, vPaint)
        }

        // 4. Ringkasan Pelanggan & Temuan / Anti-Tipu
        drawNeuBox(48f, 770f, w - 48f, 1140f, 32f)
        canvas.drawText("RINGKASAN HASIL PEMERIKSAAN", 84f, 822f, accentPaint)
        var y = 868f
        val summaryText = session.report.ringkasanPelanggan.ifBlank { session.report.kesimpulan }
        y = drawWrappedText(canvas, summaryText, 84f, y, w - 168f, bodyPaint, 36f, maxLines = 4)

        y += 16f
        val inspect = session.evaluation.inspectionReport
        if (inspect != null && inspect.redFlags.isNotEmpty()) {
            canvas.drawText("CATATAN PENTING INSPEKSI:", 84f, y, boldBodyPaint)
            y += 38f
            inspect.redFlags.take(3).forEach { flag ->
                y = drawWrappedText(canvas, "• $flag", 84f, y, w - 168f, bodyPaint, 34f, maxLines = 2)
            }
        } else {
            canvas.drawText("TEMUAN UTAMA:", 84f, y, boldBodyPaint)
            y += 38f
            val items = session.evaluation.findings.take(3).map { "[${it.ruleCode}] ${it.title}" }
                .ifEmpty { listOf("Tidak ditemukan anomali kritis pada 10 aturan EFI.") }
            items.forEach { item ->
                y = drawWrappedText(canvas, "• $item", 84f, y, w - 168f, bodyPaint, 34f, maxLines = 2)
            }
        }

        // 5. Urutan Pengecekan Hemat Biaya (Rp 0 -> Mahal)
        drawNeuBox(48f, 1170f, w - 48f, 1510f, 32f)
        canvas.drawText("REKOMENDASI TINDAKAN (URUTAN HEMAT BIAYA)", 84f, 1222f, accentPaint)
        var cy = 1268f
        session.report.checklistBiaya.take(4).forEach { chk ->
            cy = drawWrappedText(
                canvas,
                "[${chk.tier.badge}] ${chk.step}",
                84f,
                cy,
                w - 168f,
                bodyPaint,
                34f,
                maxLines = 2
            )
            cy += 8f
        }

        // Footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#667085")
            textSize = 22f
        }
        canvas.drawText(
            "Dihasilkan oleh AGOS SCANNING (Otak Diagnosa EFI v2.0) • Alat bantu teknis bengkel, bukan pengganti uji fisik.",
            54f,
            1580f,
            footerPaint
        )
        return bmp
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float,
        maxLines: Int
    ): Float {
        val words = text.split(Regex("""\s+"""))
        var line = StringBuilder()
        var y = startY
        var lines = 0
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= maxWidth) {
                line = StringBuilder(candidate)
            } else {
                canvas.drawText(line.toString(), x, y, paint)
                y += lineHeight
                lines++
                if (lines >= maxLines) return y
                line = StringBuilder(word)
            }
        }
        if (line.isNotEmpty() && lines < maxLines) {
            canvas.drawText(line.toString(), x, y, paint)
            y += lineHeight
        }
        return y
    }
}
