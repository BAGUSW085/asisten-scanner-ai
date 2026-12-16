package com.smartscanning.efi.input

import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FreezeFrameEntry
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.UnknownPidEntry
import com.smartscanning.efi.core.pid.PidNormalizer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ActiveCaptureTask {
    IDLE,
    CAPTURE_DTC,
    CAPTURE_FREEZE_FRAME,
    CAPTURE_SCROLL,
    CAPTURE_DYNAMIC_10S,
    PHASE0_DIAGNOSTIC_INSPECT
}

data class Phase0InspectResult(
    val packageName: String = "",
    val totalNodesRead: Int = 0,
    val sampleLines: List<String> = emptyList(),
    val recognizedPidCount: Int = 0,
    val recognizedDtcCount: Int = 0,
    val updatedAtMs: Long = 0L
)

data class LiveCaptureState(
    val accessibilityConnected: Boolean = false,
    val overlayRunning: Boolean = false,
    val ocrFallbackReady: Boolean = false,
    val currentForegroundPackage: String = "",
    val activeTask: ActiveCaptureTask = ActiveCaptureTask.IDLE,
    val dynamicSecondsElapsed: Int = 0,
    val dynamicGuidanceText: String = "",
    val lastStatusMessage: String = "Siaga menunggu pengambilan data",
    val basket: EvidenceBasket = EvidenceBasket(),
    val phase0Result: Phase0InspectResult = Phase0InspectResult()
)

sealed interface OverlayCommand {
    data object OpenAnalyzeResult : OverlayCommand
    data object EvidenceCapturedFeedback : OverlayCommand
}

/**
 * Bus reaktif terpusat yang memisahkan Lapisan Input (Accessibility / OCR / Manual / Tahap 2 OBD-II)
 * dari Lapisan Core EFI & UI.
 */
object ScreenCaptureBus {

    private val _state = MutableStateFlow(LiveCaptureState())
    val state: StateFlow<LiveCaptureState> = _state.asStateFlow()

    private val _commands = MutableSharedFlow<OverlayCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<OverlayCommand> = _commands.asSharedFlow()

    @Volatile
    var allowlistPrefixes: List<String> = listOf("com.diagzone", "cn.x431", "com.launch", "com.thinkcar")

    @Volatile
    var inspectAnyPackageForPhase0: Boolean = false

    fun setAccessibilityConnected(connected: Boolean) {
        _state.value = _state.value.copy(accessibilityConnected = connected)
    }

    fun setOverlayRunning(running: Boolean) {
        _state.value = _state.value.copy(overlayRunning = running)
    }

    fun setOcrFallbackReady(ready: Boolean) {
        _state.value = _state.value.copy(ocrFallbackReady = ready)
    }

    fun updateForegroundPackage(pkg: String) {
        if (pkg.isNotBlank()) {
            _state.value = _state.value.copy(currentForegroundPackage = pkg)
        }
    }

    fun updateBasket(transform: (EvidenceBasket) -> EvidenceBasket) {
        _state.value = _state.value.copy(basket = transform(_state.value.basket))
    }

    fun setBasket(basket: EvidenceBasket) {
        _state.value = _state.value.copy(basket = basket)
    }

    fun resetSessionBasket(preserveVehicle: Boolean = false) {
        val current = _state.value.basket
        val fresh = if (preserveVehicle) EvidenceBasket(vehicle = current.vehicle) else EvidenceBasket()
        _state.value = _state.value.copy(
            basket = fresh,
            activeTask = ActiveCaptureTask.IDLE,
            dynamicSecondsElapsed = 0,
            lastStatusMessage = "Keranjang bukti direset untuk pemeriksaan baru"
        )
    }

    fun startTask(task: ActiveCaptureTask) {
        val msg = when (task) {
            ActiveCaptureTask.IDLE -> "Perekaman dihentikan"
            ActiveCaptureTask.CAPTURE_DTC -> "Membaca layar Kode DTC Diagzone..."
            ActiveCaptureTask.CAPTURE_FREEZE_FRAME -> "Membaca layar Freeze Frame..."
            ActiveCaptureTask.CAPTURE_SCROLL -> "Merekam Scroll Live Data — geser daftar pelan ke bawah"
            ActiveCaptureTask.CAPTURE_DYNAMIC_10S -> "Pantau Gerak aktif: tahan Idle lalu naikkan gas ke 2500 RPM"
            ActiveCaptureTask.PHASE0_DIAGNOSTIC_INSPECT -> "Fase 0: Menguji keterbacaan teks layar scanner..."
        }
        _state.value = _state.value.copy(
            activeTask = task,
            dynamicSecondsElapsed = 0,
            dynamicGuidanceText = if (task == ActiveCaptureTask.CAPTURE_DYNAMIC_10S) "Tahan IDLE (0–4 dtk)..." else "",
            lastStatusMessage = msg
        )
    }

    fun updateDynamicProgress(secondsElapsed: Int, guidance: String) {
        _state.value = _state.value.copy(
            dynamicSecondsElapsed = secondsElapsed,
            dynamicGuidanceText = guidance
        )
    }

    fun markZeroDtc() {
        updateBasket { it.copy(dtcChecked = true, dtcs = emptyList()) }
        _state.value = _state.value.copy(
            activeTask = ActiveCaptureTask.IDLE,
            lastStatusMessage = "Status 0 DTC (Nihil) dicatat ke Keranjang Bukti"
        )
        _commands.tryEmit(OverlayCommand.EvidenceCapturedFeedback)
    }

    /**
     * Memproses teks layar yang datang dari AccessibilityService (Rencana A) atau ML Kit OCR (Rencana B).
     */
    fun ingestRawScreenLines(
        packageName: String,
        lines: List<String>,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val current = _state.value
        val task = current.activeTask
        if (task == ActiveCaptureTask.IDLE || lines.isEmpty()) return

        val captureMode = when (task) {
            ActiveCaptureTask.CAPTURE_DYNAMIC_10S -> CaptureMode.DYNAMIC
            else -> CaptureMode.SCROLL
        }
        val parsed = PidNormalizer.parseScreenLines(lines, timestampMs, captureMode)

        when (task) {
            ActiveCaptureTask.PHASE0_DIAGNOSTIC_INSPECT -> {
                _state.value = current.copy(
                    phase0Result = Phase0InspectResult(
                        packageName = packageName,
                        totalNodesRead = lines.size,
                        sampleLines = lines.take(25),
                        recognizedPidCount = parsed.recognizedSamples.size,
                        recognizedDtcCount = parsed.dtcs.size,
                        updatedAtMs = timestampMs
                    ),
                    lastStatusMessage = "Fase 0 ($packageName): ${lines.size} teks terbaca, ${parsed.recognizedSamples.size} PID & ${parsed.dtcs.size} DTC dikenali."
                )
            }

            ActiveCaptureTask.CAPTURE_DTC -> {
                val mergedDtcs = (current.basket.dtcs + parsed.dtcs).distinctBy { it.code }
                _state.value = current.copy(
                    basket = current.basket.copy(dtcChecked = true, dtcs = mergedDtcs),
                    activeTask = ActiveCaptureTask.IDLE,
                    lastStatusMessage = if (mergedDtcs.isNotEmpty()) {
                        "Tertangkap ${mergedDtcs.size} DTC: ${mergedDtcs.joinToString { it.code }}"
                    } else {
                        "Tidak ada kode DTC ditemukan pada layar (ditandai 0 DTC)"
                    }
                )
                _commands.tryEmit(OverlayCommand.EvidenceCapturedFeedback)
            }

            ActiveCaptureTask.CAPTURE_FREEZE_FRAME -> {
                if (parsed.recognizedSamples.isNotEmpty()) {
                    val newFf = PidNormalizer.toFreezeFrameEntries(parsed.recognizedSamples)
                    val mergedFf = mergeFreezeFrames(current.basket.freezeFrame, newFf)
                    _state.value = current.copy(
                        basket = current.basket.copy(freezeFrame = mergedFf),
                        activeTask = ActiveCaptureTask.IDLE,
                        lastStatusMessage = "Freeze Frame tertangkap: ${mergedFf.size} parameter"
                    )
                    _commands.tryEmit(OverlayCommand.EvidenceCapturedFeedback)
                }
            }

            ActiveCaptureTask.CAPTURE_SCROLL -> {
                if (parsed.recognizedSamples.isNotEmpty() || parsed.unknownPids.isNotEmpty()) {
                    val mergedScroll = mergeScrollSamples(current.basket.scrollSamples, parsed.recognizedSamples)
                    val mergedUnknown = mergeUnknowns(current.basket.unknownPids, parsed.unknownPids)
                    _state.value = current.copy(
                        basket = current.basket.copy(
                            scrollSamples = mergedScroll,
                            unknownPids = mergedUnknown
                        ),
                        lastStatusMessage = "Scroll: ${mergedScroll.size} parameter baku masuk (${mergedUnknown.size} belum di kamus)"
                    )
                }
            }

            ActiveCaptureTask.CAPTURE_DYNAMIC_10S -> {
                if (parsed.recognizedSamples.isNotEmpty()) {
                    val appended = (current.basket.dynamicSamples + parsed.recognizedSamples).takeLast(600)
                    _state.value = current.copy(
                        basket = current.basket.copy(dynamicSamples = appended),
                        lastStatusMessage = "Pantau Gerak: ${appended.size} sampel terekam"
                    )
                }
            }

            ActiveCaptureTask.IDLE -> Unit
        }
    }

    fun requestAnalyzeFromOverlay() {
        _state.value = _state.value.copy(activeTask = ActiveCaptureTask.IDLE)
        _commands.tryEmit(OverlayCommand.OpenAnalyzeResult)
    }

    private fun mergeScrollSamples(existing: List<PidSample>, incoming: List<PidSample>): List<PidSample> {
        val map = LinkedHashMap<String, PidSample>()
        existing.forEach { map[it.pid?.name ?: it.rawName.lowercase()] = it }
        incoming.forEach { map[it.pid?.name ?: it.rawName.lowercase()] = it } // snapshot terbaru menang
        return map.values.toList()
    }

    private fun mergeFreezeFrames(existing: List<FreezeFrameEntry>, incoming: List<FreezeFrameEntry>): List<FreezeFrameEntry> {
        val map = LinkedHashMap<String, FreezeFrameEntry>()
        existing.forEach { map[it.pid?.name ?: it.rawName.lowercase()] = it }
        incoming.forEach { map[it.pid?.name ?: it.rawName.lowercase()] = it }
        return map.values.toList()
    }

    private fun mergeUnknowns(existing: List<UnknownPidEntry>, incoming: List<UnknownPidEntry>): List<UnknownPidEntry> {
        val map = LinkedHashMap<String, UnknownPidEntry>()
        existing.forEach { map[it.rawName.lowercase()] = it }
        incoming.forEach { map[it.rawName.lowercase()] = it }
        return map.values.toList().take(40)
    }
}
