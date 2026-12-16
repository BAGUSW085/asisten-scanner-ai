package com.smartscanning.efi.core.report

import com.smartscanning.efi.core.model.CostOrderedCheck
import com.smartscanning.efi.core.model.CostTier
import com.smartscanning.efi.core.model.DrivingRiskLevel
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FormalReport
import com.smartscanning.efi.core.model.HealthScoreResult
import com.smartscanning.efi.core.model.ProbableCause
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.model.Severity
import kotlin.math.roundToInt

/**
 * FR-32: Pembangun laporan formal offline langsung dari EfiRuleEngine v2.0 (R1–R10),
 * lengkap dengan Checklist Biaya (Rp 0 → Mahal), Ringkasan Pelanggan, dan Status Risiko Berkendara.
 */
object OfflineTemplateReportBuilder {

    fun build(
        basket: EvidenceBasket,
        eval: RuleEvaluationResult,
        score: HealthScoreResult
    ): FormalReport {
        val topFindings = eval.findings.filter { it.severity != Severity.INFO }.ifEmpty { eval.findings }

        val riskLevel = when {
            eval.findings.any { it.findingCode in setOf("OVERHEAT_RISK", "CHARGING_FAULT", "NO_CKP_CRANKING_RPM") && it.severity == Severity.KRITIS } ->
                DrivingRiskLevel.JANGAN_DIPAKAI
            eval.findings.any { it.severity == Severity.KRITIS } ->
                DrivingRiskLevel.SEGERA_PERIKSA
            eval.findings.any { it.severity == Severity.PERINGATAN } ->
                DrivingRiskLevel.SEGERA_PERIKSA
            else -> DrivingRiskLevel.AMAN_SEMENTARA
        }

        val vehicleTitle = "${basket.vehicle.brand} ${basket.vehicle.model.ifBlank { "EFI" }} (${basket.vehicle.year})"

        val kesimpulan = if (topFindings.isEmpty()) {
            if (eval.assessedSystems.isEmpty()) {
                "Bukti pemeriksaan belum mencukupi untuk menyimpulkan kondisi mesin $vehicleTitle. Silakan jalankan Mode Dokter Memeriksa atau Live Scan terlebih dahulu."
            } else {
                "Hasil pemeriksaan 10 aturan EFI pada $vehicleTitle tidak menunjukkan penyimpangan kritis (Skor Kesehatan Mesin: ${score.totalScore}/100). " +
                    "Parameter utama yang terbaca masih berada dalam rentang kerja wajar."
            }
        } else {
            val primary = topFindings.first()
            "Hasil analisis AGOS SCANNING pada $vehicleTitle menunjukkan temuan utama: ${primary.title} (${primary.severity.label}). " +
                "${primary.evidence} Indeks kesehatan mesin tercatat ${score.totalScore}/100."
        }

        val ringkasanPelanggan = if (topFindings.isEmpty()) {
            "Mesin $vehicleTitle secara umum berada dalam kondisi sehat (Skor ${score.totalScore}/100) tanpa kode kerusakan kritis."
        } else {
            val primary = topFindings.first()
            "Skor kesehatan mesin $vehicleTitle saat ini ${score.totalScore}/100. Perhatian utama ada pada sistem ${primary.system.label} (${primary.title}). Disarankan mengikuti langkah pemeriksaan bertahap dari pengecekan termurah terlebih dahulu."
        }

        val anomali = eval.findings.map { "[${it.ruleCode} • ${it.severity.label}] ${it.evidence}" }
            .ifEmpty { listOf("Tidak ditemukan anomali parameter yang melampaui ambang batas aturan R1–R10.") }

        val causes = topFindings.take(3).map { f ->
            ProbableCause(
                penyebab = f.title,
                alasan = f.evidence,
                tingkatKeyakinan = "${(f.confidence * 100).roundToInt()}% (Aturan ${f.ruleCode})"
            )
        }.ifEmpty {
            listOf(
                ProbableCause(
                    penyebab = "Kondisi EFI dalam batas normal atau gangguan mekanis di luar sensor OBD-II",
                    alasan = "Seluruh parameter EFI yang terbaca berada di dalam ambang kerja standar.",
                    tingkatKeyakinan = "Tinggi"
                )
            )
        }

        val costChecks = topFindings
            .flatMap { it.costOrderedChecks }
            .distinctBy { it.step }
            .sortedBy { it.tier.ordinal }
            .ifEmpty {
                listOf(
                    CostOrderedCheck(CostTier.RP_0_VISUAL, "Lakukan pemeriksaan visual filter udara, ketinggian cairan pendingin, dan kekencangan terminal aki."),
                    CostOrderedCheck(CostTier.MURAH, "Lakukan servis berkala (bersihkan throttle body & cek celah busi) sesuai jadwal perawatan.")
                )
            }

        val procedures = topFindings.flatMap { it.physicalChecks }.distinct().take(6).ifEmpty {
            costChecks.map { "[${it.tier.badge}] ${it.step}" }
        }

        val dasarLogika = topFindings.joinToString("\n\n") { f ->
            "• [${f.ruleCode}] ${f.title}: ${f.logicBasis}"
        }.ifBlank {
            "Evaluasi deterministik offline menggunakan ${eval.ruleEngineVersion} (${eval.thresholdVersion}) • Sensor Udara: ${eval.detectedAirSensor.label}, Sensor O2/AF: ${eval.detectedO2Sensor.label}."
        }

        val keterbatasan = buildList {
            addAll(eval.missingPrerequisites)
            addAll(eval.partialEvidenceNotes)
            add("Laporan disusun 100% offline oleh Otak Diagnosa EFI lokal AGOS SCANNING (tanpa ketergantungan internet).")
        }

        return FormalReport(
            kesimpulan = kesimpulan,
            ringkasanPelanggan = ringkasanPelanggan,
            anomali = anomali,
            kemungkinanPenyebab = causes,
            prosedurPemeriksaan = procedures,
            checklistBiaya = costChecks,
            risikoBerkendara = riskLevel,
            dasarLogika = dasarLogika,
            keterbatasan = keterbatasan,
            source = "TEMPLATE_OFFLINE",
            ruleEngineVersion = eval.ruleEngineVersion,
            scoreFormulaVersion = score.formulaVersion,
            thresholdVersion = eval.thresholdVersion
        )
    }
}
