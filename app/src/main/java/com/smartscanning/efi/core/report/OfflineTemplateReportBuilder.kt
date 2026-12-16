package com.smartscanning.efi.core.report

import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FormalReport
import com.smartscanning.efi.core.model.HealthScoreResult
import com.smartscanning.efi.core.model.ProbableCause
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.model.Severity
import kotlin.math.roundToInt

/**
 * FR-54: Pembangun laporan formal offline langsung dari Rule Engine EFI ketika tidak ada koneksi internet
 * atau kunci API Gemini belum diisi.
 */
object OfflineTemplateReportBuilder {

    fun build(
        basket: EvidenceBasket,
        eval: RuleEvaluationResult,
        score: HealthScoreResult
    ): FormalReport {
        val topFindings = eval.findings.filter { it.severity != Severity.INFO }.ifEmpty { eval.findings }

        val kesimpulan = if (topFindings.isEmpty()) {
            if (eval.assessedSystems.isEmpty()) {
                "Bukti pemeriksaan belum mencukupi untuk menyimpulkan kondisi mesin ${basket.vehicle.brand} ${basket.vehicle.model}. " +
                    "Silakan lakukan pengambilan data DTC serta Live Data terlebih dahulu."
            } else {
                "Berdasarkan bukti pemeriksaan yang tersedia pada ${basket.vehicle.brand} ${basket.vehicle.model}, " +
                    "tidak terdeteksi penyimpangan kritis pada 7 aturan dasar EFI (Indeks Kesehatan: ${score.totalScore}/100). " +
                    "Apabila keluhan '${basket.complaintText.ifBlank { basket.complaintCategory.label }}' masih dirasakan, lakukan pemeriksaan mekanis atau uji jalan lanjutan."
            }
        } else {
            val primary = topFindings.first()
            "Hasil analisis aturan EFI pada ${basket.vehicle.brand} ${basket.vehicle.model} (${basket.vehicle.year}) " +
                "menunjukkan temuan utama: ${primary.title} (${primary.severity.label}). " +
                "${primary.evidence} Indeks bantu kesehatan mesin tercatat ${score.totalScore}/100."
        }

        val anomali = eval.findings.map { "[${it.ruleCode} • ${it.severity.label}] ${it.evidence}" }
            .ifEmpty { listOf("Tidak ditemukan anomali parameter yang melampaui ambang batas pada data yang tertangkap.") }

        val causes = topFindings.take(3).map { f ->
            ProbableCause(
                penyebab = f.title,
                alasan = f.evidence,
                tingkatKeyakinan = "${(f.confidence * 100).roundToInt()}% (Aturan ${f.ruleCode})"
            )
        }.ifEmpty {
            listOf(
                ProbableCause(
                    penyebab = "Gangguan di luar cakupan 7 aturan dasar EFI atau data belum lengkap",
                    alasan = "Seluruh parameter EFI yang masuk masih berada dalam ambang batas hipotesis awal.",
                    tingkatKeyakinan = "Rendah"
                )
            )
        }

        val procedures = topFindings.flatMap { it.physicalChecks }.distinct().take(6).ifEmpty {
            listOf(
                "Lengkapi pengambilan data Live Data pada kondisi suhu kerja (Idle dan ditahan pada ~2500 RPM selama 10 detik).",
                "Lakukan pemeriksaan fisik dasar pada filter udara, busi, konektor sensor, serta tekanan bahan bakar sesuai keluhan."
            )
        }

        val dasarLogika = topFindings.joinToString("\n\n") { f ->
            "• [${f.ruleCode}] ${f.title}: ${f.logicBasis}"
        }.ifBlank {
            "Analisis dilakukan secara deterministik menggunakan ${eval.ruleEngineVersion} dengan ambang ${eval.thresholdVersion} " +
                "(Sensor udara terdeteksi: ${eval.detectedAirSensor.label}; Sensor O2/AF: ${eval.detectedO2Sensor.label})."
        }

        val keterbatasan = buildList {
            addAll(eval.missingPrerequisites)
            addAll(eval.partialEvidenceNotes)
            if (basket.unknownPids.isNotEmpty()) {
                add("Terdapat ${basket.unknownPids.size} parameter dari layar scanner yang belum masuk kamus alias (${basket.unknownPids.take(4).joinToString { it.rawName }}).")
            }
            add("Laporan disusun menggunakan mode offline (template Rule Engine tanpa narasi AI cloud). Ambang batas merupakan hipotesis awal yang perlu dikalibrasi dengan data bengkel.")
        }

        return FormalReport(
            kesimpulan = kesimpulan,
            anomali = anomali,
            kemungkinanPenyebab = causes,
            prosedurPemeriksaan = procedures,
            dasarLogika = dasarLogika,
            keterbatasan = keterbatasan,
            source = "TEMPLATE_OFFLINE",
            ruleEngineVersion = eval.ruleEngineVersion,
            scoreFormulaVersion = score.formulaVersion,
            thresholdVersion = eval.thresholdVersion
        )
    }
}
