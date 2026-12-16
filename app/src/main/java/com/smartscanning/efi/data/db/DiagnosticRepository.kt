package com.smartscanning.efi.data.db

import android.content.Context
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FormalReport
import com.smartscanning.efi.core.model.HealthScoreResult
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.model.VerificationRecord
import com.smartscanning.efi.core.model.VerificationStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DiagnosticRepository(private val dao: DiagnosticDao) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun observeSessions(): Flow<List<FullDiagnosticSession>> =
        dao.observeAllSessions().map { list -> list.mapNotNull { it.toDomain() } }

    suspend fun getSession(id: Long): FullDiagnosticSession? =
        dao.getSessionById(id)?.toDomain()

    suspend fun saveSession(
        existingId: Long = 0,
        basket: EvidenceBasket,
        evaluation: RuleEvaluationResult,
        healthScore: HealthScoreResult,
        report: FormalReport,
        verification: VerificationRecord = VerificationRecord()
    ): Long {
        val now = System.currentTimeMillis()
        val created = if (existingId > 0) {
            dao.getSessionById(existingId)?.createdAtMs ?: now
        } else now

        val entity = SessionEntity(
            id = existingId,
            createdAtMs = created,
            updatedAtMs = now,
            vehicleBrand = basket.vehicle.brand,
            vehicleModel = basket.vehicle.model,
            vehicleYear = basket.vehicle.year,
            complaintCategory = basket.complaintCategory.name,
            complaintSummary = basket.complaintText.ifBlank { basket.complaintCategory.label },
            totalScore = healthScore.totalScore,
            verificationStatus = verification.status.name,
            basketJson = json.encodeToString(basket),
            evaluationJson = json.encodeToString(evaluation),
            healthScoreJson = json.encodeToString(healthScore),
            reportJson = json.encodeToString(report),
            verificationJson = json.encodeToString(verification)
        )
        return dao.insertSession(entity)
    }

    suspend fun updateVerification(sessionId: Long, verification: VerificationRecord): Boolean {
        val existing = dao.getSessionById(sessionId) ?: return false
        val updated = existing.copy(
            updatedAtMs = System.currentTimeMillis(),
            verificationStatus = verification.status.name,
            verificationJson = json.encodeToString(verification)
        )
        dao.updateSession(updated)
        return true
    }

    suspend fun deleteSession(sessionId: Long) {
        dao.deleteSession(sessionId)
    }

    fun computeWorkshopAccuracy(sessions: List<FullDiagnosticSession>): WorkshopAccuracySummary {
        val verified = sessions.filter { it.verification.status != VerificationStatus.BELUM }
        val matched = verified.count { it.verification.status == VerificationStatus.SESUAI }
        val partial = verified.count { it.verification.status == VerificationStatus.SEBAGIAN }
        val mismatch = verified.count { it.verification.status == VerificationStatus.TIDAK_SESUAI }

        val byCat = ComplaintCategory.entries.map { cat ->
            val catVer = verified.filter { it.basket.complaintCategory == cat }
            CategoryAccuracyStat(
                category = cat,
                totalVerified = catVer.size,
                matchedCount = catVer.count { it.verification.status == VerificationStatus.SESUAI },
                partialCount = catVer.count { it.verification.status == VerificationStatus.SEBAGIAN }
            )
        }.filter { it.totalVerified > 0 }

        return WorkshopAccuracySummary(
            totalSessions = sessions.size,
            totalVerified = verified.size,
            matchedCount = matched,
            partialCount = partial,
            mismatchCount = mismatch,
            byCategory = byCat
        )
    }

    /**
     * FR-73: Ekspor seluruh riwayat bengkel ke CSV dan JSON untuk arsip & riset.
     */
    suspend fun exportSessionsToCsv(context: Context): File {
        val sessions = dao.getAllSessionsOnce().mapNotNull { it.toDomain() }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "rekam_medis_efi_$stamp.csv")
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        val sb = StringBuilder()
        sb.appendLine("id,tanggal,merek,model,tahun,keluhan_kategori,keluhan_detail,dtc,skor_mesin,temuan_utama,sumber_laporan,status_verifikasi,kerusakan_aktual,versi_aturan")
        sessions.forEach { s ->
            val dtcs = s.basket.dtcs.joinToString(";") { it.code }.ifBlank { "0 DTC" }
            val topFinding = s.evaluation.findings.firstOrNull()?.title ?: "Tidak ada anomali kritis"
            sb.appendLine(
                listOf(
                    s.id.toString(),
                    dateFmt.format(Date(s.createdAtMs)),
                    s.basket.vehicle.brand,
                    s.basket.vehicle.model,
                    s.basket.vehicle.year.toString(),
                    s.basket.complaintCategory.label,
                    s.basket.complaintText,
                    dtcs,
                    s.healthScore.totalScore.toString(),
                    topFinding,
                    s.report.source,
                    s.verification.status.label,
                    s.verification.actualDamage,
                    s.evaluation.ruleEngineVersion
                ).joinToString(",") { csvEscape(it) }
            )
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    suspend fun exportSessionsToJson(context: Context): File {
        val sessions = dao.getAllSessionsOnce()
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "dataset_efi_$stamp.json")
        val pretty = sessions.joinToString(prefix = "[\n", postfix = "\n]", separator = ",\n") { e ->
            """{"id":${e.id},"createdAtMs":${e.createdAtMs},"basket":${e.basketJson},"evaluation":${e.evaluationJson},"healthScore":${e.healthScoreJson},"report":${e.reportJson},"verification":${e.verificationJson}}"""
        }
        file.writeText(pretty, Charsets.UTF_8)
        return file
    }

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ")
        return "\"$escaped\""
    }

    private fun SessionEntity.toDomain(): FullDiagnosticSession? {
        return try {
            FullDiagnosticSession(
                id = id,
                createdAtMs = createdAtMs,
                updatedAtMs = updatedAtMs,
                basket = json.decodeFromString(basketJson),
                evaluation = json.decodeFromString(evaluationJson),
                healthScore = json.decodeFromString(healthScoreJson),
                report = json.decodeFromString(reportJson),
                verification = json.decodeFromString(verificationJson)
            )
        } catch (_: Exception) {
            null
        }
    }
}
