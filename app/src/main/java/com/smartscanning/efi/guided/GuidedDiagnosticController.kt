package com.smartscanning.efi.guided

import android.content.Context
import android.speech.tts.TextToSpeech
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.obd.elm.Elm327SessionManager
import com.smartscanning.efi.obd.simulator.SimEnginePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

enum class GuidedStage(
    val stepNumber: Int,
    val title: String,
    val instruction: String,
    val voicePrompt: String
) {
    READY(
        0,
        "Persiapan Pemeriksaan",
        "Pastikan mobil berhenti, gigi di P atau Netral, rem tangan terpasang, lalu tekan Mulai.",
        "Selamat datang di mode Dokter Memeriksa AGOS SCANNING. Pastikan mobil berhenti dan rem tangan terpasang."
    ),
    STAGE_1_KOEO(
        1,
        "Tahap 1 • Kontak ON, Mesin Mati (KOEO)",
        "Putar kunci ke ON tanpa menyalakan mesin. Aplikasi memeriksa kewajaran suhu ECT vs IAT, MAP vs BARO, dan tegangan aki diam.",
        "Tahap satu. Putar kunci kontak ke ON dengan mesin mati. Tahan lima detik untuk memeriksa sensor diam dan tegangan aki."
    ),
    STAGE_2_CRANKING(
        2,
        "Tahap 2 • Tes Starter (Cranking & CKP)",
        "Silakan starter mesin sekarang! Aplikasi merekam tegangan drop terendah aki dan sinyal RPM sensor CKP saat distarter.",
        "Tahap dua. Silakan starter mesin mobil sekarang. Saya merekam penurunan tegangan aki dan sinyal sensor CKP."
    ),
    STAGE_3_IDLE_LOAD(
        3,
        "Tahap 3 • Idle Panas & Beban AC",
        "Biarkan mesin idle stabil, lalu nyalakan AC dan lampu utama untuk menguji kesehatan alternator serta Fuel Trim di putaran idle.",
        "Tahap tiga. Biarkan mesin idle lalu nyalakan AC dan lampu utama selama enam detik untuk menguji pengisian alternator dan campuran idle."
    ),
    STAGE_4_RPM2500_SNAP(
        4,
        "Tahap 4 • Tahan 2.500 RPM & Geber Singkat",
        "Tahan gas di kisaran 2.300–2.700 RPM selama 6 detik, lalu lakukan 1x geber singkat (Snap Throttle) untuk menghitung VE% dan memisahkan Vacuum Leak vs Pompa BBM!",
        "Tahap empat. Naikkan dan tahan gas di dua ribu lima ratus RPM, lalu lakukan satu kali geber singkat untuk menguji efisiensi napas mesin dan suplai bahan bakar."
    ),
    COMPLETED(
        5,
        "Pengambilan Data Selesai!",
        "Seluruh bukti diagnostik, DTC, Freeze Frame, Readiness, dan Mode 06 telah terkumpul. Siap menyusun Rekam Medis!",
        "Pemeriksaan selesai. Seluruh data sensor telah terkumpul. Menyusun Rekam Medis mesin sekarang."
    )
}

data class GuidedDiagnosticState(
    val active: Boolean = false,
    val stage: GuidedStage = GuidedStage.READY,
    val voiceGuidanceEnabled: Boolean = true,
    val progressPercent: Float = 0f,
    val countdownSec: Int = 0,
    val safetyInterlockTriggered: Boolean = false,
    val liveRpm: Double = 0.0,
    val liveVoltage: Double = 0.0,
    val liveMafOrMapText: String = "-",
    val liveStftLtftText: String = "-",
    val liveVePercent: Double? = null,
    val minCrankingVoltageV: Double? = null,
    val crankingRpmMax: Double? = null,
    val peakVePercent: Double? = null,
    val collectedSampleCount: Int = 0,
    val statusDetail: String = "Siap memulai pemeriksaan terpandu 4 tahap."
)

/**
 * FR-10..FR-13: Orkestrator Mode "Dokter Memeriksa" (4 Tahap + Panduan Suara TTS Indonesia + Safety Interlock VSS > 3 km/h).
 */
class GuidedDiagnosticController(
    context: Context,
    private val obdManager: Elm327SessionManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var autoSimJob: Job? = null
    private var stageTimerJob: Job? = null

    private val _state = MutableStateFlow(GuidedDiagnosticState())
    val state: StateFlow<GuidedDiagnosticState> = _state.asStateFlow()

    private val koeoSamples = mutableListOf<PidSample>()
    private val crankingSamples = mutableListOf<PidSample>()
    private val dynamicSamples = mutableListOf<PidSample>()
    private var minCrankV: Double? = null
    private var maxCrankRpm: Double? = null
    private var crankStartMs: Long? = null
    private var crankDurSec: Double = 0.0
    private var peakVe: Double? = null
    private var peakVeTps: Double? = null
    private var peakVeRpm: Double? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("id", "ID"))
                ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
    }

    fun setVoiceEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(voiceGuidanceEnabled = enabled)
        if (!enabled) tts?.stop()
    }

    fun startGuidedSession() {
        resetCollectedData()
        _state.value = _state.value.copy(
            active = true,
            stage = GuidedStage.STAGE_1_KOEO,
            progressPercent = 0.15f,
            safetyInterlockTriggered = false,
            statusDetail = "Merekam sensor diam KOEO (ECT, IAT, MAP, BARO, Aki)..."
        )
        enterStage(GuidedStage.STAGE_1_KOEO)
    }

    fun jumpToStage(target: GuidedStage) {
        stageTimerJob?.cancel()
        autoSimJob?.cancel()
        if (target == GuidedStage.COMPLETED) {
            finishGuidedAndCollect()
        } else {
            enterStage(target)
        }
    }

    fun nextStage() {
        val next = when (_state.value.stage) {
            GuidedStage.READY -> GuidedStage.STAGE_1_KOEO
            GuidedStage.STAGE_1_KOEO -> GuidedStage.STAGE_2_CRANKING
            GuidedStage.STAGE_2_CRANKING -> GuidedStage.STAGE_3_IDLE_LOAD
            GuidedStage.STAGE_3_IDLE_LOAD -> GuidedStage.STAGE_4_RPM2500_SNAP
            GuidedStage.STAGE_4_RPM2500_SNAP -> GuidedStage.COMPLETED
            GuidedStage.COMPLETED -> GuidedStage.COMPLETED
        }
        jumpToStage(next)
    }

    /**
     * Mode Demo Otomatis Simulator: menjalankan seluruh 4 tahap secara otomatis pada Simulator ECU
     * supaya user yang belum punya dongle ELM327 langsung melihat & mendengar kehebatan "Dokter Memeriksa"!
     */
    fun runAutoSimulatorDemo(onAllCompleted: () -> Unit) {
        if (!obdManager.connectionState.value.isSimulator) return
        autoSimJob?.cancel()
        resetCollectedData()
        _state.value = _state.value.copy(active = true, safetyInterlockTriggered = false)

        autoSimJob = scope.launch {
            // Tahap 1: KOEO
            obdManager.setSimulatorEnginePhase(SimEnginePhase.KOEO)
            enterStage(GuidedStage.STAGE_1_KOEO, autoAdvance = false)
            countdownLoop(3, "Simulator KOEO • Membaca ECT, IAT, MAP vs BARO, Aki...")

            // Tahap 2: Cranking
            obdManager.setSimulatorEnginePhase(SimEnginePhase.CRANKING)
            enterStage(GuidedStage.STAGE_2_CRANKING, autoAdvance = false)
            countdownLoop(3, "Simulator Starter • Merekam drop tegangan aki & CKP RPM...")

            // Tahap 3: Idle + AC
            obdManager.setSimulatorEnginePhase(SimEnginePhase.IDLE)
            enterStage(GuidedStage.STAGE_3_IDLE_LOAD, autoAdvance = false)
            countdownLoop(3, "Simulator Idle Panas • Merekam STFT/LTFT & MAF/MAP...")
            obdManager.setSimulatorEnginePhase(SimEnginePhase.IDLE_AC_LOAD)
            countdownLoop(3, "Simulator Beban AC + Lampu • Menguji Alternator...")

            // Tahap 4: 2500 RPM + Snap Throttle
            obdManager.setSimulatorEnginePhase(SimEnginePhase.RPM_2500)
            enterStage(GuidedStage.STAGE_4_RPM2500_SNAP, autoAdvance = false)
            countdownLoop(4, "Simulator Tahan 2.500 RPM • Memisahkan Vacuum Leak vs Fuel Pump...")
            obdManager.setSimulatorEnginePhase(SimEnginePhase.SNAP_THROTTLE)
            speak("Melakukan geber singkat untuk menghitung Efisiensi Volumetrik.")
            countdownLoop(3, "Simulator Snap Throttle (WOT) • Menghitung Peak VE%...")

            obdManager.setSimulatorEnginePhase(SimEnginePhase.IDLE)
            finishGuidedAndCollect()
            onAllCompleted()
        }
    }

    private suspend fun countdownLoop(seconds: Int, detail: String) {
        for (sec in seconds downTo 1) {
            _state.value = _state.value.copy(countdownSec = sec, statusDetail = detail)
            delay(1000)
        }
        _state.value = _state.value.copy(countdownSec = 0)
    }

    private fun enterStage(stage: GuidedStage, autoAdvance: Boolean = false) {
        stageTimerJob?.cancel()
        val progress = when (stage) {
            GuidedStage.READY -> 0f
            GuidedStage.STAGE_1_KOEO -> 0.22f
            GuidedStage.STAGE_2_CRANKING -> 0.45f
            GuidedStage.STAGE_3_IDLE_LOAD -> 0.70f
            GuidedStage.STAGE_4_RPM2500_SNAP -> 0.90f
            GuidedStage.COMPLETED -> 1.0f
        }
        _state.value = _state.value.copy(
            active = stage != GuidedStage.COMPLETED,
            stage = stage,
            progressPercent = progress,
            statusDetail = stage.instruction
        )
        speak(stage.voicePrompt)

        val (pids, mode) = when (stage) {
            GuidedStage.STAGE_1_KOEO -> Elm327SessionManager.KOEO_PIDS to CaptureMode.GUIDED_KOEO
            GuidedStage.STAGE_2_CRANKING -> Elm327SessionManager.CRANKING_PIDS to CaptureMode.GUIDED_CRANK
            GuidedStage.STAGE_3_IDLE_LOAD -> Elm327SessionManager.IDLE_LOAD_PIDS to CaptureMode.GUIDED_IDLE
            GuidedStage.STAGE_4_RPM2500_SNAP -> Elm327SessionManager.DYNAMIC_HIGH_SPEED_PIDS to CaptureMode.GUIDED_2500
            else -> Elm327SessionManager.DEFAULT_DASHBOARD_PIDS to CaptureMode.OBD_LIVE
        }

        if (stage == GuidedStage.STAGE_2_CRANKING) {
            crankStartMs = System.currentTimeMillis()
        }

        obdManager.startPolling(targetPids = pids, captureMode = mode) { batch ->
            handleSampleBatch(stage, batch)
        }

        if (autoAdvance && stage == GuidedStage.STAGE_1_KOEO) {
            stageTimerJob = scope.launch {
                countdownLoop(5, "Membaca sensor diam KOEO...")
            }
        }
    }

    private fun handleSampleBatch(stage: GuidedStage, batch: List<PidSample>) {
        // FR-13: Safety Interlock — kunci tes aktif bila mobil sedang melaju (> 3 km/h)
        val vss = batch.firstOrNull { it.pid == CanonicalPid.VEHICLE_SPEED }?.value
        if (vss != null && vss > 3.0) {
            obdManager.stopPolling()
            autoSimJob?.cancel()
            _state.value = _state.value.copy(
                safetyInterlockTriggered = true,
                statusDetail = "TERKUNCI DEMI KESELAMATAN: Mobil melaju (${vss.toInt()} km/h). Hentikan mobil dan pasang rem tangan!"
            )
            speak("Peringatan keselamatan. Hentikan kendaraan terlebih dahulu sebelum melanjutkan pemeriksaan aktif.")
            return
        }

        val map = batch.associateBy { it.pid }
        val rpm = map[CanonicalPid.RPM]?.value
        val batt = map[CanonicalPid.BATTERY_VOLTAGE]?.value
        val maf = map[CanonicalPid.MAF]?.value
        val mapKpa = map[CanonicalPid.MAP]?.value
        val stft = map[CanonicalPid.STFT]?.value
        val ltft = map[CanonicalPid.LTFT]?.value
        val tps = map[CanonicalPid.TPS]?.value
        val ve = map[CanonicalPid.VOLUMETRIC_EFF]?.value

        when (stage) {
            GuidedStage.STAGE_1_KOEO -> koeoSamples.addAll(batch)
            GuidedStage.STAGE_2_CRANKING -> {
                crankingSamples.addAll(batch)
                if (batt != null && (minCrankV == null || batt < minCrankV!!)) {
                    minCrankV = batt
                }
                if (rpm != null && (maxCrankRpm == null || rpm > maxCrankRpm!!)) {
                    maxCrankRpm = rpm
                }
                crankStartMs?.let { start ->
                    crankDurSec = (System.currentTimeMillis() - start) / 1000.0
                }
            }
            GuidedStage.STAGE_3_IDLE_LOAD, GuidedStage.STAGE_4_RPM2500_SNAP -> {
                dynamicSamples.addAll(batch)
                // Rekam Peak VE% dengan guardrail ketat (hanya saat TPS >= 70% atau RPM >= 2800)
                if (ve != null && ((tps != null && tps >= 70.0) || (rpm != null && rpm >= 2800.0))) {
                    if (peakVe == null || ve > peakVe!!) {
                        peakVe = ve
                        peakVeTps = tps
                        peakVeRpm = rpm
                    }
                }
            }
            else -> Unit
        }

        val airText = when {
            maf != null -> "MAF %.2f g/s".format(maf)
            mapKpa != null -> "MAP %.0f kPa".format(mapKpa)
            else -> _state.value.liveMafOrMapText
        }
        val trimText = if (stft != null || ltft != null) {
            "STFT %+.1f%% • LTFT %+.1f%%".format(stft ?: 0.0, ltft ?: 0.0)
        } else _state.value.liveStftLtftText

        _state.value = _state.value.copy(
            liveRpm = rpm ?: _state.value.liveRpm,
            liveVoltage = batt ?: _state.value.liveVoltage,
            liveMafOrMapText = airText,
            liveStftLtftText = trimText,
            liveVePercent = ve ?: _state.value.liveVePercent,
            minCrankingVoltageV = minCrankV,
            crankingRpmMax = maxCrankRpm,
            peakVePercent = peakVe,
            collectedSampleCount = koeoSamples.size + crankingSamples.size + dynamicSamples.size
        )
    }

    private fun finishGuidedAndCollect() {
        stageTimerJob?.cancel()
        obdManager.stopPolling()
        _state.value = _state.value.copy(
            active = false,
            stage = GuidedStage.COMPLETED,
            progressPercent = 1.0f,
            countdownSec = 0,
            statusDetail = "Seluruh tahapan selesai! Tekan Analisis untuk membuka Rekam Medis."
        )
        speak(GuidedStage.COMPLETED.voicePrompt)
    }

    fun applyCollectedEvidenceToBasket(base: EvidenceBasket): EvidenceBasket {
        return base.copy(
            koeoSamples = koeoSamples.toList(),
            crankingSamples = crankingSamples.toList(),
            dynamicSamples = dynamicSamples.toList(),
            minCrankingVoltageV = minCrankV,
            crankingDurationSec = if (crankDurSec > 0) crankDurSec else null,
            crankingRpmMax = maxCrankRpm,
            peakVePercent = peakVe,
            peakVeTpsPercent = peakVeTps,
            peakVeRpm = peakVeRpm
        )
    }

    fun cancelGuided() {
        autoSimJob?.cancel()
        stageTimerJob?.cancel()
        obdManager.stopPolling()
        tts?.stop()
        _state.value = _state.value.copy(active = false, stage = GuidedStage.READY, countdownSec = 0)
    }

    private fun resetCollectedData() {
        koeoSamples.clear()
        crankingSamples.clear()
        dynamicSamples.clear()
        minCrankV = null
        maxCrankRpm = null
        crankStartMs = null
        crankDurSec = 0.0
        peakVe = null
        peakVeTps = null
        peakVeRpm = null
    }

    fun speak(text: String) {
        if (!_state.value.voiceGuidanceEnabled || !ttsReady) return
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "agos_guided_${System.currentTimeMillis()}")
        } catch (_: Exception) {}
    }

    fun release() {
        cancelGuided()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {}
        tts = null
    }
}
