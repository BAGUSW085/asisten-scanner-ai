package com.smartscanning.efi.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smartscanning.efi.SmartScanningApp
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.DiagnosticFinding
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.InspectionReport
import com.smartscanning.efi.core.model.RuleThresholds
import com.smartscanning.efi.core.model.SessionRole
import com.smartscanning.efi.core.model.ThemeMode
import com.smartscanning.efi.core.model.VehicleProfile
import com.smartscanning.efi.core.model.VerificationRecord
import com.smartscanning.efi.core.model.VerificationStatus
import com.smartscanning.efi.core.model.WorkshopProfile
import com.smartscanning.efi.core.rules.EfiRuleEngine
import com.smartscanning.efi.core.scoring.HealthScoreCalculator
import com.smartscanning.efi.data.db.FullDiagnosticSession
import com.smartscanning.efi.data.db.SimilarCaseMemory
import com.smartscanning.efi.data.db.WorkshopAccuracySummary
import com.smartscanning.efi.data.prefs.AppSettingsState
import com.smartscanning.efi.export.MedicalCardGenerator
import com.smartscanning.efi.guided.GuidedDiagnosticState
import com.smartscanning.efi.guided.GuidedStage
import com.smartscanning.efi.obd.elm.ConnectionPhase
import com.smartscanning.efi.obd.elm.FullDtcBundle
import com.smartscanning.efi.obd.elm.LiveTelemetrySnapshot
import com.smartscanning.efi.obd.elm.ObdConnectionState
import com.smartscanning.efi.obd.protocol.IndonesiaVehiclePreset
import com.smartscanning.efi.obd.simulator.SimEnginePhase
import com.smartscanning.efi.obd.simulator.SimulatorScenario
import com.smartscanning.efi.obd.transport.DiscoveredObdDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class MainUiState(
    val activeVehicle: VehicleProfile = SimulatorScenario.LEAF_ON_MAF.toVehicleProfile(),
    val complaintCategory: ComplaintCategory = ComplaintCategory.MATI_MENDADAK,
    val complaintText: String = "",
    val activeSessionRole: SessionRole = SessionRole.GENERAL,
    val pairedBeforeSession: FullDiagnosticSession? = null,
    val isAnalyzing: Boolean = false,
    val isReadingDtc: Boolean = false,
    val isInspecting: Boolean = false,
    val liveDtcBundle: FullDtcBundle = FullDtcBundle(),
    val latestInspection: InspectionReport? = null,
    val activeSession: FullDiagnosticSession? = null,
    val activeBeforePair: FullDiagnosticSession? = null,
    val similarCases: List<SimilarCaseMemory> = emptyList(),
    val selectedFinding: DiagnosticFinding? = null,
    val aiStatusBanner: String = "",
    val discoveredDevices: List<DiscoveredObdDevice> = emptyList(),
    val isScanningBt: Boolean = false,
    val toastMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SmartScanningApp
    private val prefs = app.preferences
    private val repo = app.repository
    private val gemini = app.geminiClient
    private val feedback = app.feedback
    val obdManager = app.obdManager
    val btScanner = app.btScanner
    val guidedController = app.guidedController

    val settings: StateFlow<AppSettingsState> = prefs.state
    val connectionState: StateFlow<ObdConnectionState> = obdManager.connectionState
    val telemetry: StateFlow<LiveTelemetrySnapshot> = obdManager.telemetry
    val guidedState: StateFlow<GuidedDiagnosticState> = guidedController.state

    val sessions: StateFlow<List<FullDiagnosticSession>> = repo.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val accuracySummary: StateFlow<WorkshopAccuracySummary> = sessions
        .map { repo.computeWorkshopAccuracy(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WorkshopAccuracySummary(0, 0, 0, 0, 0, emptyList()))

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        // Otomatis hubungkan Simulator ECU saat pertama dibuka agar user langsung bisa mencoba seluruh fitur!
        connectSimulator(SimulatorScenario.LEAF_ON_MAF)
    }

    // =====================================================
    // KONEKSI SIMULATOR & BLUETOOTH ELM327 (CLASSIC + BLE)
    // =====================================================

    fun connectSimulator(scenario: SimulatorScenario) {
        viewModelScope.launch {
            val vehicle = scenario.toVehicleProfile()
            obdManager.activeDisplacementCc = vehicle.displacementCc
            val ok = obdManager.connectSimulator(scenario)
            if (ok) {
                _uiState.value = _uiState.value.copy(
                    activeVehicle = vehicle,
                    complaintCategory = scenario.defaultComplaint,
                    complaintText = scenario.defaultComplaintNote,
                    toastMessage = "Simulator aktif: ${scenario.title}"
                )
                refreshDtcBundleSilently()
                obdManager.startPolling()
            }
        }
    }

    fun switchSimulatorScenario(scenario: SimulatorScenario) {
        if (connectionState.value.phase != ConnectionPhase.CONNECTED || !connectionState.value.isSimulator) {
            connectSimulator(scenario)
            return
        }
        obdManager.switchSimulatorScenario(scenario)
        val vehicle = scenario.toVehicleProfile()
        _uiState.value = _uiState.value.copy(
            activeVehicle = vehicle,
            complaintCategory = scenario.defaultComplaint,
            complaintText = scenario.defaultComplaintNote,
            latestInspection = null,
            toastMessage = "Skenario Simulator: ${scenario.title}"
        )
        viewModelScope.launch { refreshDtcBundleSilently() }
    }

    fun setSimulatorPhase(phase: SimEnginePhase, manualThrottle: Double? = null) {
        obdManager.setSimulatorEnginePhase(phase, manualThrottle)
    }

    fun scanBluetoothDevices() {
        val paired = btScanner.getPairedClassicDevices()
        _uiState.value = _uiState.value.copy(discoveredDevices = paired, isScanningBt = true)
        btScanner.startBleScan { found ->
            val current = _uiState.value.discoveredDevices
            if (current.none { it.address == found.address }) {
                _uiState.value = _uiState.value.copy(discoveredDevices = current + found)
            }
        }
    }

    fun stopBluetoothScan() {
        btScanner.stopBleScan()
        _uiState.value = _uiState.value.copy(isScanningBt = false)
    }

    fun connectBluetoothDevice(device: DiscoveredObdDevice) {
        stopBluetoothScan()
        val transport = btScanner.createTransport(device)
        if (transport == null) {
            postToast("Adaptor Bluetooth tidak tersedia.")
            return
        }
        viewModelScope.launch {
            val ok = obdManager.connectBluetoothTransport(transport)
            if (ok) {
                feedback.evidenceCapturedFeedback()
                postToast("Terhubung ke ${device.name}!")
                refreshDtcBundleSilently()
                obdManager.startPolling()
            } else {
                feedback.criticalAlertFeedback()
                postToast("Gagal terhubung ke ${device.name}. Pastikan kontak mobil ON.")
            }
        }
    }

    fun disconnectObd() {
        viewModelScope.launch {
            guidedController.cancelGuided()
            obdManager.disconnect()
            postToast("Koneksi OBD diputus.")
        }
    }

    // =====================================================
    // PROFIL MOBIL, KELUHAN & BEFORE-AFTER PAIRING
    // =====================================================

    fun selectVehiclePreset(preset: IndonesiaVehiclePreset) {
        val veh = preset.toVehicleProfile()
        obdManager.activeDisplacementCc = veh.displacementCc
        _uiState.value = _uiState.value.copy(
            activeVehicle = veh,
            toastMessage = "Profil mobil: ${veh.brand} ${veh.model} (${veh.displacementCc} cc)"
        )
    }

    fun updateVehicle(vehicle: VehicleProfile) {
        obdManager.activeDisplacementCc = vehicle.displacementCc
        _uiState.value = _uiState.value.copy(activeVehicle = vehicle)
    }

    fun updateComplaint(category: ComplaintCategory, text: String) {
        _uiState.value = _uiState.value.copy(complaintCategory = category, complaintText = text)
    }

    fun appendVoiceComplaint(spoken: String) {
        val cur = _uiState.value.complaintText
        val merged = if (cur.isBlank()) spoken else "$cur. $spoken"
        _uiState.value = _uiState.value.copy(complaintText = merged)
    }

    fun startAfterServicePairing(beforeSession: FullDiagnosticSession) {
        obdManager.activeDisplacementCc = beforeSession.basket.vehicle.displacementCc
        _uiState.value = _uiState.value.copy(
            activeVehicle = beforeSession.basket.vehicle,
            complaintCategory = beforeSession.basket.complaintCategory,
            complaintText = "Scan Sesudah Servis (pembanding Sesi #${beforeSession.id})",
            activeSessionRole = SessionRole.AFTER_SERVICE,
            pairedBeforeSession = beforeSession,
            toastMessage = "Mode Scan Sesudah Servis aktif! Jalankan Dokter Memeriksa atau Scan Cepat."
        )
    }

    fun resetSessionRoleToGeneral() {
        _uiState.value = _uiState.value.copy(
            activeSessionRole = SessionRole.GENERAL,
            pairedBeforeSession = null
        )
    }

    // =====================================================
    // LIVE MONITOR, BACA/HAPUS DTC AMAN, INSPEKSI MOBIL BEKAS
    // =====================================================

    fun toggleLivePolling() {
        if (telemetry.value.isPolling) {
            obdManager.stopPolling()
        } else {
            obdManager.startPolling()
        }
    }

    fun refreshDtcAndMode06() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isReadingDtc = true)
            val bundle = obdManager.readFullDiagnosticBundle()
            _uiState.value = _uiState.value.copy(
                isReadingDtc = false,
                liveDtcBundle = bundle,
                toastMessage = "Terbaca ${bundle.currentDtcs.size} Aktif, ${bundle.pendingDtcs.size} Pending, ${bundle.permanentDtcs.size} Permanen, ${bundle.mode06Results.size} Mode 06."
            )
            feedback.evidenceCapturedFeedback()
        }
    }

    private suspend fun refreshDtcBundleSilently() {
        val bundle = obdManager.readFullDiagnosticBundle()
        _uiState.value = _uiState.value.copy(liveDtcBundle = bundle)
    }

    /**
     * FR-62: Hapus DTC (Mode 04) aman — WAJIB simpan snapshot sebelum menghapus agar bukti tidak hilang!
     */
    fun safeClearDtcs() {
        viewModelScope.launch {
            val preBundle = obdManager.readFullDiagnosticBundle()
            if (preBundle.allDtcs.isNotEmpty()) {
                // Auto-backup ke riwayat sebelum hapus
                val snapBasket = buildBasketFromCurrentData(preBundle, SessionRole.BEFORE_SERVICE)
                val eval = EfiRuleEngine.evaluate(snapBasket, settings.value.thresholds)
                val score = HealthScoreCalculator.calculate(eval)
                val report = com.smartscanning.efi.core.report.OfflineTemplateReportBuilder.build(snapBasket, eval, score)
                repo.saveSession(basket = snapBasket, evaluation = eval, healthScore = score, report = report)
            }
            val cleared = obdManager.clearDtcsMode04()
            val afterBundle = obdManager.readFullDiagnosticBundle()
            _uiState.value = _uiState.value.copy(
                liveDtcBundle = afterBundle,
                toastMessage = if (cleared) {
                    "DTC dihapus (Mode 04) & snapshot cadangan otomatis disimpan. Permanent DTC (Mode 0A) tetap dijaga ECU."
                } else "Gagal menghapus DTC — pastikan kontak ON dan mesin mati."
            )
            if (cleared) feedback.evidenceCapturedFeedback() else feedback.criticalAlertFeedback()
        }
    }

    /**
     * FR-20..FR-22: Mode Inspeksi Mobil Bekas Anti-Tipu Reset ECU (1-Klik < 2 Menit).
     */
    fun runUsedCarInspection(onSavedSession: (() -> Unit)? = null) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isInspecting = true)
            val bundle = obdManager.readFullDiagnosticBundle()
            val basket = buildBasketFromCurrentData(bundle, SessionRole.USED_CAR_INSPECTION)
            val eval = EfiRuleEngine.evaluate(basket, settings.value.thresholds)
            val score = HealthScoreCalculator.calculate(eval)
            val outcome = gemini.generateReport(
                apiKey = settings.value.geminiApiKey,
                model = settings.value.geminiModel,
                basket = basket,
                eval = eval,
                score = score
            )
            val savedId = repo.saveSession(
                basket = basket,
                evaluation = eval,
                healthScore = score,
                report = outcome.report
            )
            val saved = repo.getSession(savedId)
            val similar = saved?.let { repo.findSimilarVerifiedCases(it, sessions.value) } ?: emptyList()

            _uiState.value = _uiState.value.copy(
                isInspecting = false,
                liveDtcBundle = bundle,
                latestInspection = eval.inspectionReport,
                activeSession = saved,
                activeBeforePair = null,
                similarCases = similar,
                aiStatusBanner = outcome.statusNote
            )
            if (eval.inspectionReport?.redFlags?.isNotEmpty() == true) {
                feedback.criticalAlertFeedback()
            } else {
                feedback.evidenceCapturedFeedback()
            }
            onSavedSession?.invoke()
        }
    }

    // =====================================================
    // ANALISIS FULL REKAM MEDIS (DARI DOKTER MEMERIKSA / LIVE SCAN)
    // =====================================================

    fun finalizeGuidedAndAnalyze(onReady: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAnalyzing = true)
            val bundle = obdManager.readFullDiagnosticBundle()
            val role = _uiState.value.activeSessionRole
            val baseBasket = buildBasketFromCurrentData(bundle, role)
            val enrichedBasket = guidedController.applyCollectedEvidenceToBasket(baseBasket)
            runAnalysisAndSave(enrichedBasket, onReady)
        }
    }

    fun runQuickLiveAnalysis(onReady: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAnalyzing = true)
            val bundle = obdManager.readFullDiagnosticBundle()
            val role = _uiState.value.activeSessionRole
            val basket = buildBasketFromCurrentData(bundle, role)
            runAnalysisAndSave(basket, onReady)
        }
    }

    private suspend fun runAnalysisAndSave(basket: EvidenceBasket, onReady: () -> Unit) {
        val eval = EfiRuleEngine.evaluate(basket, settings.value.thresholds)
        val score = HealthScoreCalculator.calculate(eval)
        val outcome = gemini.generateReport(
            apiKey = settings.value.geminiApiKey,
            model = settings.value.geminiModel,
            basket = basket,
            eval = eval,
            score = score
        )
        val savedId = repo.saveSession(
            basket = basket,
            evaluation = eval,
            healthScore = score,
            report = outcome.report
        )
        val saved = repo.getSession(savedId)
        val beforePair = _uiState.value.pairedBeforeSession
            ?: saved?.pairedBeforeSessionId?.let { repo.getSession(it) }
        val similar = saved?.let { repo.findSimilarVerifiedCases(it, sessions.value) } ?: emptyList()

        _uiState.value = _uiState.value.copy(
            isAnalyzing = false,
            activeSession = saved,
            activeBeforePair = beforePair,
            similarCases = similar,
            aiStatusBanner = outcome.statusNote,
            activeSessionRole = SessionRole.GENERAL,
            pairedBeforeSession = null
        )
        if (eval.findings.any { it.severity == com.smartscanning.efi.core.model.Severity.KRITIS }) {
            feedback.criticalAlertFeedback()
        } else {
            feedback.evidenceCapturedFeedback()
        }
        obdManager.startPolling()
        onReady()
    }

    private fun buildBasketFromCurrentData(bundle: FullDtcBundle, role: SessionRole): EvidenceBasket {
        val liveList = telemetry.value.values.values.toList()
        return EvidenceBasket(
            vehicle = _uiState.value.activeVehicle,
            complaintCategory = _uiState.value.complaintCategory,
            complaintText = _uiState.value.complaintText,
            dtcChecked = true,
            dtcs = bundle.allDtcs,
            freezeFrame = bundle.freezeFrame,
            scrollSamples = liveList,
            mode06Results = bundle.mode06Results,
            readiness = bundle.readiness,
            vinLocal = bundle.vinLocal,
            dongleProfile = connectionState.value.dongleProfile,
            sessionRole = role,
            pairedBeforeSessionId = _uiState.value.pairedBeforeSession?.id
        )
    }

    fun openSession(session: FullDiagnosticSession) {
        viewModelScope.launch {
            val beforePair = session.pairedBeforeSessionId?.let { repo.getSession(it) }
            val similar = repo.findSimilarVerifiedCases(session, sessions.value)
            _uiState.value = _uiState.value.copy(
                activeSession = session,
                activeBeforePair = beforePair,
                similarCases = similar,
                aiStatusBanner = if (session.report.source == "GEMINI_AI") {
                    "Laporan tersimpan (Gemini AI • ${session.evaluation.ruleEngineVersion})"
                } else {
                    "Laporan tersimpan (Rule Engine Offline • ${session.evaluation.ruleEngineVersion})"
                }
            )
        }
    }

    fun reanalyzeSession(session: FullDiagnosticSession) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAnalyzing = true)
            val eval = EfiRuleEngine.evaluate(session.basket, settings.value.thresholds)
            val score = HealthScoreCalculator.calculate(eval)
            val outcome = gemini.generateReport(
                apiKey = settings.value.geminiApiKey,
                model = settings.value.geminiModel,
                basket = session.basket,
                eval = eval,
                score = score
            )
            repo.saveSession(
                existingId = session.id,
                basket = session.basket,
                evaluation = eval,
                healthScore = score,
                report = outcome.report,
                verification = session.verification
            )
            val refreshed = repo.getSession(session.id)
            _uiState.value = _uiState.value.copy(
                isAnalyzing = false,
                activeSession = refreshed,
                aiStatusBanner = outcome.statusNote
            )
        }
    }

    fun selectFinding(finding: DiagnosticFinding) {
        _uiState.value = _uiState.value.copy(selectedFinding = finding)
    }

    fun saveVerification(
        sessionId: Long,
        status: VerificationStatus,
        actualDamage: String,
        notes: String,
        photoUri: String?
    ) {
        viewModelScope.launch {
            val record = VerificationRecord(
                status = status,
                actualDamage = actualDamage.trim(),
                notes = notes.trim(),
                photoUri = photoUri,
                verifiedAtMs = System.currentTimeMillis()
            )
            repo.updateVerification(sessionId, record)
            val updated = repo.getSession(sessionId)
            _uiState.value = _uiState.value.copy(
                activeSession = updated,
                toastMessage = "Verifikasi hasil bongkar disimpan ke Memori Bengkel!"
            )
            feedback.evidenceCapturedFeedback()
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repo.deleteSession(sessionId)
            if (_uiState.value.activeSession?.id == sessionId) {
                _uiState.value = _uiState.value.copy(activeSession = null)
            }
            postToast("Riwayat sesi dihapus.")
        }
    }

    // =====================================================
    // EKSPOR KARTU REKAM MEDIS WA (PNG / PDF) & CSV / JSON
    // =====================================================

    fun exportMedicalCardPng(session: FullDiagnosticSession, beforePair: FullDiagnosticSession?, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                MedicalCardGenerator.generatePngCard(app, session, settings.value.workshopProfile, beforePair)
            }
            onReady(file)
        }
    }

    fun exportMedicalCardPdf(session: FullDiagnosticSession, beforePair: FullDiagnosticSession?, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                MedicalCardGenerator.generatePdfCard(app, session, settings.value.workshopProfile, beforePair)
            }
            onReady(file)
        }
    }

    fun exportCsv(onFileReady: (File) -> Unit) {
        viewModelScope.launch { onFileReady(repo.exportSessionsToCsv(app)) }
    }

    fun exportJson(onFileReady: (File) -> Unit) {
        viewModelScope.launch { onFileReady(repo.exportSessionsToJson(app)) }
    }

    // =====================================================
    // PENGATURAN
    // =====================================================

    fun completeOnboarding() = prefs.markOnboardingCompleted()
    fun setThemeMode(mode: ThemeMode) = prefs.updateTheme(mode)
    fun setSoundEnabled(enabled: Boolean) { prefs.updateSound(enabled); feedback.soundEnabled = enabled }
    fun setHapticEnabled(enabled: Boolean) { prefs.updateHaptic(enabled); feedback.hapticEnabled = enabled }
    fun setVoiceGuidanceEnabled(enabled: Boolean) { prefs.updateVoiceGuidance(enabled); guidedController.setVoiceEnabled(enabled) }
    fun setAnimationLevel(level: AnimationLevel) = prefs.updateAnimationLevel(level)
    fun setGeminiApiKey(key: String) { prefs.updateGeminiApiKey(key); postToast("Kunci API Gemini disimpan terenkripsi.") }
    fun setGeminiModel(model: String) = prefs.updateGeminiModel(model)
    fun updateWorkshopProfile(profile: WorkshopProfile) { prefs.updateWorkshopProfile(profile); postToast("Profil bengkel diperbarui.") }
    fun updateThresholds(thresholds: RuleThresholds) { prefs.updateThresholds(thresholds); postToast("Ambang aturan EFI diperbarui.") }
    fun resetThresholds() { prefs.resetThresholds(); postToast("Ambang aturan dikembalikan ke bawaan.") }

    fun postToast(message: String) {
        _uiState.value = _uiState.value.copy(toastMessage = message)
    }

    fun consumeToast() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }
}
