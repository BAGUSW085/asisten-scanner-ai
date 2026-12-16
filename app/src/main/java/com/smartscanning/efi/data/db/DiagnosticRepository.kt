package com.smartscanning.efi.data.db

import android.content.Context
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FormalReport
import com.smartscanning.efi.core.model.HealthScoreResult
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.model.SessionRole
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
            sessionRole = basket.sessionRole.name,
            pairedBeforeSessionId = basket.pairedBeforeSessionId,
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

    /**
     * FR-51: Memori Bengkel Lokal — mencocokkan kasus serupa yang sudah pernah diverifikasi bongkarnya.
     */
    fun findSimilarVerifiedCases(
        current: FullDiagnosticSession,
        allSessions: List<FullDiagnosticSession>
    ): List<SimilarCaseMemory> {
        val curCodes = current.basket.dtcs.map { it.code }.toSet()
        val curBrand = current.basket.vehicle.brand.lowercase(Locale.ROOT)
        val matched = allSessions.filter { other ->
            other.id != current.id &&
                other.verification.status in setOf(VerificationStatus.SESUAI, VerificationStatus.SEBAGIAN) &&
                other.verification.actualDamage.isNotBlank() &&
                (other.basket.vehicle.brand.equals(curBrand, ignoreCase = true) ||
                    other.basket.dtcs.any { it.code in curCodes } ||
                    other.basket.complaintCategory == current.basket.complaintCategory)
        }
        return matched.groupBy { it.verification.actualDamage.trim() }.map { (damage, list) ->
            val sample = list.first()
            val sharedDtcs = sample.basket.dtcs.map { it.code }.intersect(curCodes)
            val reason = when {
                sharedDtcs.isNotEmpty() -> "DTC sama (${sharedDtcs.joinToString()})"
                sample.basket.vehicle.brand.equals(curBrand, ignoreCase = true) -> "Merek & keluhan serupa"
                else -> "Kategori keluhan sama"
            }
            SimilarCaseMemory(
                vehicleLabel = sample.vehicleLabel,
                actualDamage = damage,
                matchReason = reason,
                count = list.size
            )
        }.sortedByDescending { it.count }.take(3)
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

    suspend fun exportSessionsToCsv(context: Context): File {
        val sessions = dao.getAllSessionsOnce().mapNotNull { it.toDomain() }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "agos_scanning_rekam_medis_$stamp.csv")
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        val sb = StringBuilder()
        sb.appendLine("id,tanggal,peran_sesi,merek,model,tahun,cc,keluhan,dtc,skor_mesin,peak_ve,temuan_utama,sumber,status_verifikasi,kerusakan_aktual")
        sessions.forEach { s ->
            val dtcs = s.basket.dtcs.joinToString(";") { it.code }.ifBlank { "0 DTC" }
            val topFinding = s.evaluation.findings.firstOrNull()?.title ?: "Normal"
            sb.appendLine(
                listOf(
                    s.id.toString(),
                    dateFmt.format(Date(s.createdAtMs)),
                    s.sessionRole.label,
                    s.basket.vehicle.brand,
                    s.basket.vehicle.model,
                    s.basket.vehicle.year.toString(),
                    s.basket.vehicle.displacementCc.toString(),
                    s.basket.complaintText.ifBlank { s.basket.complaintCategory.label },
                    dtcs,
                    s.healthScore.totalScore.toString(),
                    s.basket.peakVePercent?.toString() ?: "-",
                    topFinding,
                    s.report.source,
                    s.verification.status.label,
                    s.verification.actualDamage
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
        val file = File(dir, "agos_scanning_dataset_$stamp.json")
        val pretty = sessions.joinToString(prefix = "[\n", postfix = "\n]", separator = ",\n") { e ->
            """{"id":${e.id},"createdAtMs":${e.createdAtMs},"sessionRole":"${e.sessionRole}","pairedBeforeSessionId":${e.pairedBeforeSessionId},"basket":${e.basketJson},"evaluation":${e.evaluationJson},"healthScore":${e.healthScoreJson},"report":${e.reportJson},"verification":${e.verificationJson}}"""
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
            val basketObj: EvidenceBasket = json.decodeFromString(basketJson)
            FullDiagnosticSession(
                id = id,
                createdAtMs = createdAtMs,
                updatedAtMs = updatedAtMs,
                basket = basketObj,
                evaluation = json.decodeFromString(evaluationJson),
                healthScore = json.decodeFromString(healthScoreJson),
                report = json.decodeFromString(reportJson),
                verification = json.decodeFromString(verificationJson),
                sessionRole = runCatching { SessionRole.valueOf(sessionRole) }.getOrDefault(basketObj.sessionRole),
                pairedBeforeSessionId = pairedBeforeSessionId ?: basketObj.pairedBeforeSessionId
            )
        } catch (_: Exception) {
            null
        }
    }
}
