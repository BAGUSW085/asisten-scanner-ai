package com.smartscanning.efi.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FormalReport
import com.smartscanning.efi.core.model.HealthScoreResult
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.model.SessionRole
import com.smartscanning.efi.core.model.VerificationRecord
import com.smartscanning.efi.core.model.VerificationStatus

@Entity(tableName = "diagnostic_sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val vehicleBrand: String,
    val vehicleModel: String,
    val vehicleYear: Int,
    val complaintCategory: String,
    val complaintSummary: String,
    val totalScore: Int,
    val verificationStatus: String,
    val sessionRole: String = SessionRole.GENERAL.name,
    val pairedBeforeSessionId: Long? = null,
    val basketJson: String,
    val evaluationJson: String,
    val healthScoreJson: String,
    val reportJson: String,
    val verificationJson: String
)

data class FullDiagnosticSession(
    val id: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val basket: EvidenceBasket,
    val evaluation: RuleEvaluationResult,
    val healthScore: HealthScoreResult,
    val report: FormalReport,
    val verification: VerificationRecord,
    val sessionRole: SessionRole = basket.sessionRole,
    val pairedBeforeSessionId: Long? = basket.pairedBeforeSessionId
) {
    val vehicleLabel: String
        get() = "${basket.vehicle.brand} ${basket.vehicle.model.ifBlank { "EFI" }} (${basket.vehicle.year})"

    val primarySeverityLabel: String
        get() = evaluation.findings.firstOrNull()?.severity?.label ?: "NORMAL"
}

data class SimilarCaseMemory(
    val vehicleLabel: String,
    val actualDamage: String,
    val matchReason: String,
    val count: Int
)

data class CategoryAccuracyStat(
    val category: ComplaintCategory,
    val totalVerified: Int,
    val matchedCount: Int,
    val partialCount: Int
) {
    val accuracyPct: Int
        get() = if (totalVerified == 0) 0 else ((matchedCount + partialCount * 0.5) / totalVerified * 100.0).toInt()
}

data class WorkshopAccuracySummary(
    val totalSessions: Int,
    val totalVerified: Int,
    val matchedCount: Int,
    val partialCount: Int,
    val mismatchCount: Int,
    val byCategory: List<CategoryAccuracyStat>
) {
    val overallAccuracyPct: Int
        get() = if (totalVerified == 0) 0 else ((matchedCount + partialCount * 0.5) / totalVerified * 100.0).toInt()

    val exactMatchCount: Int get() = matchedCount
}
