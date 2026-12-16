package com.smartscanning.efi.core.scoring

import com.smartscanning.efi.core.model.EngineSystem
import com.smartscanning.efi.core.model.HealthScoreResult
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.model.Severity
import com.smartscanning.efi.core.model.SystemHealthDetail
import kotlin.math.roundToInt

/**
 * Penghitung Indeks Kesehatan Mesin (PRD v0.2 §7.3 & §7.4).
 *
 * - Tiap sistem yang dinilai dimulai dari 100, dikurangi penalti per temuan:
 *   Kritis -50, Peringatan -25, Info -10 (dikali confidence).
 * - Sistem tanpa data cukup diberi status "Tidak dinilai" (score = null), bukan 100.
 * - Skor total = rata-rata berbobot sistem yang dinilai, lalu dibatasi (cap) maksimum 59
 *   apabila terdapat minimal satu temuan KRITIS.
 */
object HealthScoreCalculator {

    const val FORMULA_VERSION = "score-v1.0"

    private val systemWeights: Map<EngineSystem, Double> = mapOf(
        EngineSystem.UDARA to 1.2,
        EngineSystem.BBM to 1.2,
        EngineSystem.PENGAPIAN to 1.1,
        EngineSystem.PENDINGIN to 1.0,
        EngineSystem.LISTRIK to 0.8
    )

    fun calculate(evaluation: RuleEvaluationResult): HealthScoreResult {
        val details = EngineSystem.entries.map { system ->
            val systemFindings = evaluation.findings.filter { it.system == system }
            val isAssessed = system in evaluation.assessedSystems || systemFindings.isNotEmpty()
            if (!isAssessed) {
                SystemHealthDetail(
                    system = system,
                    score = null,
                    assessed = false,
                    statusText = "Tidak dinilai"
                )
            } else {
                val totalPenalty = systemFindings.sumOf { it.severity.penaltyBase * it.confidence }
                val rawScore = (100.0 - totalPenalty).coerceIn(0.0, 100.0).roundToInt()
                val label = when {
                    rawScore >= 75 -> "Normal"
                    rawScore >= 50 -> "Perlu Cek"
                    else -> "Kritis"
                }
                SystemHealthDetail(
                    system = system,
                    score = rawScore,
                    assessed = true,
                    statusText = label
                )
            }
        }

        val assessedDetails = details.filter { it.assessed && it.score != null }
        val weightedAvg = if (assessedDetails.isEmpty()) {
            0
        } else {
            var num = 0.0
            var den = 0.0
            for (d in assessedDetails) {
                val w = systemWeights[d.system] ?: 1.0
                num += (d.score ?: 0) * w
                den += w
            }
            (num / den).roundToInt().coerceIn(0, 100)
        }

        val hasCritical = evaluation.findings.any { it.severity == Severity.KRITIS }
        val finalScore = if (hasCritical && weightedAvg > 59) 59 else weightedAvg

        return HealthScoreResult(
            totalScore = finalScore,
            systemDetails = details,
            cappedByCritical = hasCritical && weightedAvg > 59,
            formulaVersion = FORMULA_VERSION
        )
    }
}
