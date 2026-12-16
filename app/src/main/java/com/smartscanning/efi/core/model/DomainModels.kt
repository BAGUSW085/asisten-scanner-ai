package com.smartscanning.efi.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class EngineSystem(val label: String) {
    UDARA("Udara"),
    BBM("BBM"),
    PENGAPIAN("Pengapian"),
    PENDINGIN("Pendingin"),
    LISTRIK("Listrik")
}

@Serializable
enum class Severity(val label: String, val penaltyBase: Double) {
    KRITIS("KRITIS", 50.0),
    PERINGATAN("PERINGATAN", 25.0),
    INFO("INFO", 10.0)
}

@Serializable
enum class AirSensorType(val label: String) {
    MAF("MAF (Mass Air Flow)"),
    MAP("MAP (Speed-Density)"),
    BOTH("MAF + MAP"),
    UNKNOWN("Belum Terdeteksi")
}

@Serializable
enum class O2SensorType(val label: String) {
    NARROWBAND("O2 Narrowband (0,1–0,9 V)"),
    WIDEBAND_AF_TOYOTA("Wideband A/F Sensor (~3,3 V)"),
    UNKNOWN("Belum Terdeteksi")
}

@Serializable
enum class ComplaintCategory(val label: String, val shortLabel: String) {
    MATI_MENDADAK("Mesin mati mendadak / susah hidup", "Mati Mendadak"),
    BREBET_PINCANG("Mesin brebet / pincang", "Brebet / Pincang"),
    BOROS_BBM("Konsumsi bahan bakar boros", "Boros BBM"),
    IDLE_TIDAK_STABIL("Putaran idle tidak stabil", "Idle Tidak Stabil"),
    TENAGA_LOYO("Tenaga mesin lemah / loyo", "Tenaga Loyo"),
    LAMPU_CEL("Lampu Check Engine (MIL) menyala", "Lampu CEL")
}

@Serializable
enum class EngineCondition(val label: String) {
    DINGIN_KOEO("Mesin Dingin / KOEO"),
    IDLE_PANAS("Suhu Kerja (Idle / Digas)"),
    CAMPURAN("Dingin & Suhu Kerja")
}

@Serializable
enum class CanonicalPid(val displayName: String, val standardUnit: String, val system: EngineSystem) {
    RPM("Engine Speed (RPM)", "rpm", EngineSystem.PENGAPIAN),
    MAF("Mass Air Flow (MAF)", "g/s", EngineSystem.UDARA),
    MAP("Intake Manifold Pressure (MAP)", "kPa", EngineSystem.UDARA),
    STFT("Short Term Fuel Trim (STFT)", "%", EngineSystem.BBM),
    LTFT("Long Term Fuel Trim (LTFT)", "%", EngineSystem.BBM),
    O2_B1S1("O2 Sensor B1S1", "V", EngineSystem.BBM),
    AF_B1S1("A/F Sensor B1S1 (Wideband)", "V", EngineSystem.BBM),
    O2_B1S2("O2 Sensor B1S2 (Hilir)", "V", EngineSystem.BBM),
    ECT("Engine Coolant Temp (ECT)", "°C", EngineSystem.PENDINGIN),
    IAT("Intake Air Temp (IAT)", "°C", EngineSystem.UDARA),
    TPS("Throttle Position (TPS)", "%", EngineSystem.UDARA),
    IGNITION_ADVANCE("Ignition Timing Advance", "°BTDC", EngineSystem.PENGAPIAN),
    CALC_LOAD("Calculated Engine Load", "%", EngineSystem.UDARA),
    BATTERY_VOLTAGE("Battery / IG Voltage", "V", EngineSystem.LISTRIK),
    INJECTOR_PW("Injector Pulse Width", "ms", EngineSystem.BBM),
    MISFIRE_COUNT("Misfire Counter", "cnt", EngineSystem.PENGAPIAN),
    ISC_DUTY("ISC / Idle Air Duty", "%", EngineSystem.UDARA),
    VEHICLE_SPEED("Vehicle Speed", "km/h", EngineSystem.PENGAPIAN)
}

@Serializable
enum class DtcStatus(val label: String) {
    CURRENT("Current"),
    PENDING("Pending"),
    HISTORY("History")
}

@Serializable
enum class CaptureMode {
    SCROLL,
    DYNAMIC,
    MANUAL
}

@Serializable
enum class VerificationStatus(val label: String) {
    BELUM("Menunggu Bongkar"),
    SESUAI("Terbukti Sesuai"),
    SEBAGIAN("Sesuai Sebagian"),
    TIDAK_SESUAI("Tidak Sesuai")
}

@Serializable
enum class ThemeMode(val label: String) {
    TERANG("Terang (Rekam Medis)"),
    GELAP("Gelap (Kulit & Logam)"),
    SISTEM("Ikuti Sistem")
}

@Serializable
enum class AnimationLevel(val label: String) {
    PENUH("Penuh"),
    HEMAT("Hemat")
}

@Serializable
data class VehicleProfile(
    val brand: String = "Toyota",
    val model: String = "",
    val year: Int = 2015,
    val transmission: String = "Manual",
    val engineCondition: EngineCondition = EngineCondition.IDLE_PANAS,
    val odometerKm: Int? = null,
    val airSensorType: AirSensorType = AirSensorType.UNKNOWN,
    val o2SensorType: O2SensorType = O2SensorType.UNKNOWN
)

@Serializable
data class DtcEntry(
    val code: String,
    val description: String = "",
    val status: DtcStatus = DtcStatus.CURRENT
)

@Serializable
data class FreezeFrameEntry(
    val rawName: String,
    val pid: CanonicalPid?,
    val value: Double,
    val unit: String
)

@Serializable
data class PidSample(
    val rawName: String,
    val pid: CanonicalPid?,
    val value: Double,
    val unit: String,
    val timestampMs: Long,
    val mode: CaptureMode
)

@Serializable
data class UnknownPidEntry(
    val rawName: String,
    val rawValue: String,
    val unit: String
)

@Serializable
data class EvidenceBasket(
    val vehicle: VehicleProfile = VehicleProfile(),
    val complaintCategory: ComplaintCategory = ComplaintCategory.MATI_MENDADAK,
    val complaintText: String = "",
    val dtcChecked: Boolean = false,
    val dtcs: List<DtcEntry> = emptyList(),
    val freezeFrame: List<FreezeFrameEntry> = emptyList(),
    val scrollSamples: List<PidSample> = emptyList(),
    val dynamicSamples: List<PidSample> = emptyList(),
    val unknownPids: List<UnknownPidEntry> = emptyList()
)

/**
 * Ambang batas aturan EFI yang dapat dikonfigurasi (PRD §5.6 & R2).
 * Seluruh nilai bawaan adalah hipotesis awal yang perlu dikalibrasi dengan data nyata bengkel.
 */
@Serializable
data class RuleThresholds(
    val version: String = "thresh-v1.0",
    // R1: Sensor beku
    val minDynamicDurationSec: Double = 5.0,
    val stuckRpmDeltaMin: Double = 500.0,
    val stuckTpsDeltaMin: Double = 8.0,
    val mafStuckDeltaMax: Double = 0.3,
    val mapStuckDeltaMax: Double = 3.0,
    val o2NarrowbandFlatlineDeltaMax: Double = 0.08,
    // R2 & R3: Fuel Trim
    val operatingTempMinC: Double = 75.0,
    val fuelTrimLeanLimitPct: Double = 10.0,
    val fuelTrimRichLimitPct: Double = -10.0,
    val vacuumLeakDropDeltaPct: Double = 8.0,
    val highRpmThreshold: Double = 2000.0,
    val idleRpmMax: Double = 1100.0,
    // R4: Suhu
    val coldEctIatDiffMaxC: Double = 10.0,
    val overheatMinC: Double = 102.0,
    // R5: Beban & pengapian
    val highCalcLoadIdlePct: Double = 38.0,
    val highMapIdleKpa: Double = 48.0,
    val minNormalTimingIdleDeg: Double = 2.0,
    val maxNormalTimingIdleDeg: Double = 22.0,
    // R6: Aki & pengisian
    val koeoBatteryMinV: Double = 12.0,
    val runningBatteryMinV: Double = 13.0,
    val runningBatteryMaxV: Double = 15.0
)

@Serializable
data class DiagnosticFinding(
    val ruleCode: String,
    val findingCode: String,
    val title: String,
    val severity: Severity,
    val confidence: Double,
    val system: EngineSystem,
    val evidence: String,
    val physicalChecks: List<String>,
    val logicBasis: String,
    val relatedPids: List<CanonicalPid> = emptyList()
)

@Serializable
data class RuleEvaluationResult(
    val ruleEngineVersion: String,
    val thresholdVersion: String,
    val detectedAirSensor: AirSensorType,
    val detectedO2Sensor: O2SensorType,
    val findings: List<DiagnosticFinding>,
    val missingPrerequisites: List<String>,
    val partialEvidenceNotes: List<String>,
    val assessedSystems: Set<EngineSystem>
)

@Serializable
data class SystemHealthDetail(
    val system: EngineSystem,
    val score: Int?,
    val assessed: Boolean,
    val statusText: String
)

@Serializable
data class HealthScoreResult(
    val totalScore: Int,
    val systemDetails: List<SystemHealthDetail>,
    val cappedByCritical: Boolean,
    val formulaVersion: String = "score-v1.0",
    val disclaimer: String = "Indeks bantu — bukan standar resmi"
)

@Serializable
data class ProbableCause(
    val penyebab: String,
    val alasan: String,
    val tingkatKeyakinan: String
)

@Serializable
data class FormalReport(
    val kesimpulan: String,
    val anomali: List<String>,
    val kemungkinanPenyebab: List<ProbableCause>,
    val prosedurPemeriksaan: List<String>,
    val dasarLogika: String,
    val keterbatasan: List<String>,
    val source: String, // "GEMINI_AI" atau "TEMPLATE_OFFLINE"
    val ruleEngineVersion: String,
    val scoreFormulaVersion: String,
    val thresholdVersion: String,
    val disclaimer: String = "Laporan ini merupakan alat bantu analisis teknis dan bukan pengganti keputusan pemeriksaan fisik teknisi."
)

@Serializable
data class VerificationRecord(
    val status: VerificationStatus = VerificationStatus.BELUM,
    val actualDamage: String = "",
    val notes: String = "",
    val photoUri: String? = null,
    val verifiedAtMs: Long? = null
)
