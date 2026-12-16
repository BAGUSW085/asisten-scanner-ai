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
    WIDEBAND_AF_TOYOTA("Wideband A/F Sensor (~3,3 V / λ)"),
    UNKNOWN("Belum Terdeteksi")
}

@Serializable
enum class ComplaintCategory(val label: String, val shortLabel: String) {
    MATI_MENDADAK("Mesin mati mendadak / susah hidup", "Mati Mendadak"),
    BREBET_PINCANG("Mesin brebet / pincang", "Brebet / Pincang"),
    BOROS_BBM("Konsumsi bahan bakar boros", "Boros BBM"),
    IDLE_TIDAK_STABIL("Putaran idle tidak stabil", "Idle Tidak Stabil"),
    TENAGA_LOYO("Tenaga mesin lemah / loyo", "Tenaga Loyo"),
    LAMPU_CEL("Lampu Check Engine (MIL) menyala", "Lampu CEL"),
    INSPEKSI_BEKAS("Inspeksi mesin mobil bekas", "Inspeksi Bekas")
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
    BARO("Barometric Pressure (BARO)", "kPa", EngineSystem.UDARA),
    STFT("Short Term Fuel Trim (STFT)", "%", EngineSystem.BBM),
    LTFT("Long Term Fuel Trim (LTFT)", "%", EngineSystem.BBM),
    O2_B1S1("O2 Sensor B1S1", "V", EngineSystem.BBM),
    AF_B1S1("A/F Sensor B1S1 (Wideband)", "V", EngineSystem.BBM),
    LAMBDA_B1S1("Wideband Lambda (λ)", "λ", EngineSystem.BBM),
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
    VEHICLE_SPEED("Vehicle Speed", "km/h", EngineSystem.PENGAPIAN),
    VOLUMETRIC_EFF("Efisiensi Volumetrik (VE)", "%", EngineSystem.UDARA),
    DIST_SINCE_CLEAR("Jarak Sejak DTC Dihapus", "km", EngineSystem.PENGAPIAN),
    TIME_SINCE_CLEAR("Waktu Sejak DTC Dihapus", "mnt", EngineSystem.PENGAPIAN),
    WARMUPS_SINCE_CLEAR("Warm-up Sejak DTC Dihapus", "x", EngineSystem.PENGAPIAN),
    DIST_WITH_MIL("Jarak Tempuh MIL Menyala", "km", EngineSystem.PENGAPIAN)
}

@Serializable
enum class DtcStatus(val label: String) {
    CURRENT("Aktif (Mode 03)"),
    PENDING("Pending (Mode 07)"),
    PERMANENT("Permanen (Mode 0A)"),
    HISTORY("Riwayat")
}

@Serializable
enum class CaptureMode {
    OBD_LIVE,
    SCROLL,
    DYNAMIC,
    GUIDED_KOEO,
    GUIDED_CRANK,
    GUIDED_IDLE,
    GUIDED_LOAD_AC,
    GUIDED_2500,
    GUIDED_SNAP,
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
    TERANG("Terang (Soft Pearl)"),
    GELAP("Gelap (Soft Gunmetal)"),
    SISTEM("Ikuti Sistem")
}

@Serializable
enum class AnimationLevel(val label: String) {
    PENUH("Penuh"),
    HEMAT("Hemat")
}

@Serializable
enum class DongleTier(val label: String, val badge: String) {
    SIMULATOR("Simulator ECU Virtual (Mode Latihan/Uji)", "SIMULATOR"),
    TIER_A_PRO("Tier A • Pro (STN / vLinker / OBDLink)", "TIER A • PRO"),
    TIER_B_STANDARD("Tier B • Standar Baik (ELM327 v1.5 PIC18F25K80)", "TIER B • BAIK"),
    TIER_C_LIMITED("Tier C • Terbatas (Clone v2.1 / Safe Mode)", "TIER C • SAFE")
}

@Serializable
data class DongleProfile(
    val name: String = "Simulator ECU AGOS",
    val address: String = "SIM-ECU-01",
    val transportType: String = "SIMULATOR",
    val chipIdentity: String = "AGOS-SIM v1.0 (STN-Compatible)",
    val protocolName: String = "ISO 15765-4 CAN (11 bit, 500 kbaud)",
    val tier: DongleTier = DongleTier.SIMULATOR,
    val avgLatencyMs: Long = 28L,
    val supportsMode06: Boolean = true,
    val supportsMultiPid: Boolean = true,
    val supportedPidCount: Int = 24,
    val advisoryNote: String = "Mode Simulator aktif — seluruh 6 skenario kerusakan nyata siap diuji tanpa dongle fisik."
)

@Serializable
data class Mode06TestResult(
    val midHex: String,
    val tidHex: String,
    val label: String,
    val value: Double,
    val minLimit: Double? = null,
    val maxLimit: Double? = null,
    val unit: String = "cnt",
    val passed: Boolean = true,
    val cylinderIndex: Int? = null
)

@Serializable
data class ReadinessMonitor(
    val name: String,
    val supported: Boolean,
    val ready: Boolean
)

@Serializable
data class ReadinessReport(
    val milOn: Boolean = false,
    val dtcCountReported: Int = 0,
    val distanceSinceClearKm: Double? = null,
    val timeSinceClearMin: Double? = null,
    val warmupsSinceClear: Int? = null,
    val distanceWithMilKm: Double? = null,
    val monitors: List<ReadinessMonitor> = emptyList()
) {
    val supportedMonitors: List<ReadinessMonitor> get() = monitors.filter { it.supported }
    val notReadyMonitors: List<ReadinessMonitor> get() = monitors.filter { it.supported && !it.ready }
    val readyCount: Int get() = monitors.count { it.supported && it.ready }
}

@Serializable
enum class InspectionVerdictLevel(val label: String, val shortBadge: String) {
    LAYAK_BERSIH("LAYAK / MESIN BERSIH", "LAYAK"),
    PERLU_PERHATIAN("PERLU PERHATIAN / CEK LANJUT", "CEK LANJUT"),
    WASPADA_MANIPULASI("WASPADA MANIPULASI / BERMASALAH", "WASPADA")
}

@Serializable
data class InspectionReport(
    val verdict: InspectionVerdictLevel,
    val headline: String,
    val redFlags: List<String> = emptyList(),
    val greenFlags: List<String> = emptyList(),
    val vinLocal: String? = null,
    val readiness: ReadinessReport? = null,
    val pendingDtcs: List<DtcEntry> = emptyList(),
    val permanentDtcs: List<DtcEntry> = emptyList(),
    val mode06Issues: List<Mode06TestResult> = emptyList()
)

@Serializable
enum class CostTier(val label: String, val badge: String) {
    RP_0_VISUAL("Rp 0 • Cek Visual, Selang & Soket", "Rp 0"),
    MURAH("Biaya Rendah • Bersihkan Sensor / TB / Busi", "MURAH"),
    MENENGAH("Uji Alat Bengkel • Fuel Pressure / Kompresi", "UJI ALAT"),
    MAHAL("Opsi Terakhir • Penggantian Komponen", "GANTI PART")
}

@Serializable
data class CostOrderedCheck(
    val tier: CostTier,
    val step: String,
    val reason: String = ""
)

@Serializable
enum class DrivingRiskLevel(val label: String, val shortLabel: String) {
    AMAN_SEMENTARA("Aman Dipakai Sementara (Jadwalkan Cek)", "AMAN SEMENTARA"),
    SEGERA_PERIKSA("Segera Periksa di Bengkel", "SEGERA CEK"),
    JANGAN_DIPAKAI("Jangan Dipakai Jalan — Risiko Kerusakan Berat", "STOP / BAHAYA")
}

@Serializable
enum class SessionRole(val label: String, val shortBadge: String) {
    GENERAL("Scan Diagnosa", "DIAGNOSA"),
    BEFORE_SERVICE("Sebelum Servis", "BEFORE"),
    AFTER_SERVICE("Sesudah Servis", "AFTER"),
    USED_CAR_INSPECTION("Inspeksi Mobil Bekas", "INSPEKSI")
}

@Serializable
data class WorkshopProfile(
    val workshopName: String = "Bengkel AGOS EFI",
    val address: String = "Indonesia",
    val phoneWhatsapp: String = "",
    val mechanicName: String = "Teknisi EFI"
)

@Serializable
data class VehicleProfile(
    val brand: String = "Toyota",
    val model: String = "Avanza 1.5",
    val year: Int = 2019,
    val displacementCc: Int = 1496,
    val transmission: String = "Manual",
    val engineCondition: EngineCondition = EngineCondition.IDLE_PANAS,
    val odometerKm: Int? = null,
    val airSensorType: AirSensorType = AirSensorType.UNKNOWN,
    val o2SensorType: O2SensorType = O2SensorType.UNKNOWN,
    val presetId: String? = null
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
    val koeoSamples: List<PidSample> = emptyList(),
    val crankingSamples: List<PidSample> = emptyList(),
    val minCrankingVoltageV: Double? = null,
    val crankingDurationSec: Double? = null,
    val crankingRpmMax: Double? = null,
    val peakVePercent: Double? = null,
    val peakVeTpsPercent: Double? = null,
    val peakVeRpm: Double? = null,
    val o2ResponseLatencyMs: Long? = null,
    val mode06Results: List<Mode06TestResult> = emptyList(),
    val readiness: ReadinessReport? = null,
    val vinLocal: String? = null,
    val dongleProfile: DongleProfile? = null,
    val sessionRole: SessionRole = SessionRole.GENERAL,
    val pairedBeforeSessionId: Long? = null,
    val unknownPids: List<UnknownPidEntry> = emptyList()
)

/**
 * Ambang batas aturan EFI v2.0 (R1–R10) yang dapat dikalibrasi di Pengaturan.
 */
@Serializable
data class RuleThresholds(
    val version: String = "thresh-v2.0",
    // R1: Sensor beku & respons lambat
    val minDynamicDurationSec: Double = 5.0,
    val stuckRpmDeltaMin: Double = 500.0,
    val stuckTpsDeltaMin: Double = 8.0,
    val mafStuckDeltaMax: Double = 0.3,
    val mapStuckDeltaMax: Double = 3.0,
    val o2NarrowbandFlatlineDeltaMax: Double = 0.08,
    val o2LazyLatencyMaxMs: Long = 1200L,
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
    // R5: Beban, pengapian & Mode 06 misfire
    val highCalcLoadIdlePct: Double = 38.0,
    val highMapIdleKpa: Double = 48.0,
    val minNormalTimingIdleDeg: Double = 2.0,
    val maxNormalTimingIdleDeg: Double = 22.0,
    val mode06MisfireWarnCount: Double = 5.0,
    // R6: Aki, Cranking & pengisian
    val koeoBatteryMinV: Double = 12.0,
    val crankingBatteryMinV: Double = 9.6,
    val runningBatteryMinV: Double = 13.0,
    val runningBatteryMaxV: Double = 15.0,
    // R8: KOEO Plausibility
    val maxMapBaroDiffKpa: Double = 7.0,
    val minTpsSweepMaxPct: Double = 70.0,
    // R9: Volumetric Efficiency (VE%) — guardrail ketat WOT/Snap!
    val minWotTpsForVePct: Double = 70.0,
    val minRpmForVe: Double = 2800.0,
    val minHealthyVePct: Double = 70.0,
    // R10: Integritas Reset ECU (Inspeksi Mobil Bekas)
    val suspiciousResetMaxKm: Double = 50.0,
    val suspiciousResetMaxMin: Double = 60.0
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
    val relatedPids: List<CanonicalPid> = emptyList(),
    val costOrderedChecks: List<CostOrderedCheck> = emptyList()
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
    val assessedSystems: Set<EngineSystem>,
    val inspectionReport: InspectionReport? = null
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
    val formulaVersion: String = "score-v2.0",
    val disclaimer: String = "Indeks bantu AGOS SCANNING — bukan standar pabrikan resmi"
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
    val ringkasanPelanggan: String = "",
    val anomali: List<String>,
    val kemungkinanPenyebab: List<ProbableCause>,
    val prosedurPemeriksaan: List<String>,
    val checklistBiaya: List<CostOrderedCheck> = emptyList(),
    val risikoBerkendara: DrivingRiskLevel = DrivingRiskLevel.AMAN_SEMENTARA,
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
