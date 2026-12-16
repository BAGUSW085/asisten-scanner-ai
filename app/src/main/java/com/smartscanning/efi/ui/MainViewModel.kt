package com.smartscanning.efi.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smartscanning.efi.SmartScanningApp
import com.smartscanning.efi.core.demo.SampleWorkshopCases
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.DiagnosticFinding
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.EngineCondition
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.RuleThresholds
import com.smartscanning.efi.core.model.Severity
import com.smartscanning.efi.core.model.ThemeMode
import com.smartscanning.efi.core.model.VehicleProfile
import com.smartscanning.efi.core.model.VerificationRecord
import com.smartscanning.efi.core.model.VerificationStatus
import com.smartscanning.efi.core.rules.EfiRuleEngine
import com.smartscanning.efi.core.scoring.HealthScoreCalculator
import com.smartscanning.efi.data.db.FullDiagnosticSession
import com.smartscanning.efi.data.db.WorkshopAccuracySummary
import com.smartscanning.efi.data.prefs.AppSettingsState
import com.smartscanning.efi.input.ActiveCaptureTask
import com.smartscanning.efi.input.LiveCaptureState
import com.smartscanning.efi.input.OverlayCommand
import com.smartscanning.efi.input.ScreenCaptureBus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class AnalysisUiState(
    val isAnalyzing: Boolean = false,
    val activeSession: FullDiagnosticSession? = null,
    val selectedFinding: DiagnosticFinding? = null,
    val aiStatusBanner: String = "",
    val toastMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SmartScanningApp
    private val repository = app.repository
    private val preferences = app.preferences
    private val gemini = app.geminiClient
    val feedback = app.feedback

    val settings: StateFlow<AppSettingsState> = preferences.state
    val captureState: StateFlow<LiveCaptureState> = ScreenCaptureBus.state

    val sessions: StateFlow<List<FullDiagnosticSession>> = repository.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val accuracySummary: StateFlow<WorkshopAccuracySummary> = sessions
        .map { repository.computeWorkshopAccuracy(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            WorkshopAccuracySummary(0, 0, 0, 0, 0, emptyList())
        )

    private val _uiState = MutableStateFlow(AnalysisUiState())
    val uiState: StateFlow<AnalysisUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            ScreenCaptureBus.commands.collect { cmd ->
                when (cmd) {
                    OverlayCommand.EvidenceCapturedFeedback -> feedback.evidenceCapturedFeedback()
                    OverlayCommand.OpenAnalyzeResult -> analyzeCurrentBasket()
                }
            }
        }
    }

    fun consumeToast() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }

    fun showToast(msg: String) {
        _uiState.value = _uiState.value.copy(toastMessage = msg)
    }

    fun startNewSessionWithCategory(category: ComplaintCategory) {
        ScreenCaptureBus.resetSessionBasket(preserveVehicle = true)
        ScreenCaptureBus.updateBasket { it.copy(complaintCategory = category) }
    }

    fun updateVehicleAndComplaint(
        vehicle: VehicleProfile,
        category: ComplaintCategory,
        complaintText: String
    ) {
        ScreenCaptureBus.updateBasket {
            it.copy(
                vehicle = vehicle,
                complaintCategory = category,
                complaintText = complaintText
            )
        }
    }

    fun addManualDtc(code: String, desc: String, status: DtcStatus = DtcStatus.CURRENT) {
        val clean = code.trim().uppercase()
        if (clean.length < 4) return
        ScreenCaptureBus.updateBasket { b ->
            val updated = (b.dtcs.filterNot { it.code == clean } + DtcEntry(clean, desc.ifBlank { "Kode DTC manual" }, status))
            b.copy(dtcChecked = true, dtcs = updated)
        }
        feedback.evidenceCapturedFeedback()
    }

    fun addManualPidSample(pid: CanonicalPid, value: Double, mode: CaptureMode = CaptureMode.SCROLL) {
        val sample = PidSample(
            rawName = pid.displayName,
            pid = pid,
            value = value,
            unit = pid.standardUnit,
            timestampMs = System.currentTimeMillis(),
            mode = mode
        )
        ScreenCaptureBus.updateBasket { b ->
            if (mode == CaptureMode.DYNAMIC) {
                b.copy(dynamicSamples = b.dynamicSamples + sample)
            } else {
                val filtered = b.scrollSamples.filterNot { it.pid == pid }
                b.copy(scrollSamples = filtered + sample)
            }
        }
        feedback.clickFeedback()
    }

    fun runSampleCase(caseIndex: Int, onReadyToOpenResult: () -> Unit) {
        val sampleBasket = if (caseIndex == 0) {
            SampleWorkshopCases.avanzaMafStuckCase()
        } else {
            SampleWorkshopCases.innovaVacuumLeakCase()
        }
        ScreenCaptureBus.setBasket(sampleBasket)
        analyzeCurrentBasket(onCompleted = onReadyToOpenResult)
    }

    fun analyzeCurrentBasket(onCompleted: (() -> Unit)? = null) {
        val basket = ScreenCaptureBus.state.value.basket
        analyzeBasket(basket = basket, existingId = 0L, onCompleted = onCompleted)
    }

    fun reanalyzeSession(session: FullDiagnosticSession) {
        analyzeBasket(basket = session.basket, existingId = session.id)
    }

    private fun analyzeBasket(
        basket: EvidenceBasket,
        existingId: Long,
        onCompleted: (() -> Unit)? = null
    ) {
        if (_uiState.value.isAnalyzing) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAnalyzing = true, aiStatusBanner = "Menganalisis 7 aturan EFI...")

            val currentSettings = settings.value
            val evaluation = EfiRuleEngine.evaluate(basket, currentSettings.thresholds)
            val healthScore = HealthScoreCalculator.calculate(evaluation)

            // Perbarui tipe sensor terdeteksi di profil
            val enrichedBasket = basket.copy(
                vehicle = basket.vehicle.copy(
                    airSensorType = evaluation.detectedAirSensor,
                    o2SensorType = evaluation.detectedO2Sensor
                )
            )

            _uiState.value = _uiState.value.copy(
                aiStatusBanner = if (currentSettings.geminiApiKey.isNotBlank()) {
                    "Menyusun laporan formal dengan Gemini AI..."
                } else {
                    "Menyusun laporan template Rule Engine lokal..."
                }
            )

            val aiOutcome = gemini.generateReport(
                apiKey = currentSettings.geminiApiKey,
                model = currentSettings.geminiModel,
                basket = enrichedBasket,
                eval = evaluation,
                score = healthScore
            )

            val existingVerification = if (existingId > 0L) {
                repository.getSession(existingId)?.verification ?: VerificationRecord()
            } else VerificationRecord()

            val savedId = repository.saveSession(
                existingId = existingId,
                basket = enrichedBasket,
                evaluation = evaluation,
                healthScore = healthScore,
                report = aiOutcome.report,
                verification = existingVerification
            )
            val savedSession = repository.getSession(savedId)

            if (evaluation.findings.any { it.severity == Severity.KRITIS }) {
                feedback.criticalAlertFeedback()
            } else {
                feedback.evidenceCapturedFeedback()
            }

            _uiState.value = _uiState.value.copy(
                isAnalyzing = false,
                activeSession = savedSession,
                selectedFinding = savedSession?.evaluation?.findings?.firstOrNull(),
                aiStatusBanner = aiOutcome.statusNote
            )
            onCompleted?.invoke()
        }
    }

    fun openSession(session: FullDiagnosticSession) {
        _uiState.value = _uiState.value.copy(
            activeSession = session,
            selectedFinding = session.evaluation.findings.firstOrNull(),
            aiStatusBanner = if (session.report.source == "GEMINI_AI") "Laporan AI Gemini" else "Laporan Template Offline"
        )
    }

    fun selectFinding(finding: DiagnosticFinding?) {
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
            repository.updateVerification(sessionId, record)
            val refreshed = repository.getSession(sessionId)
            _uiState.value = _uiState.value.copy(
                activeSession = refreshed,
                toastMessage = "Hasil pembongkaran tersimpan ke Rekam Medis Bengkel."
            )
            feedback.evidenceCapturedFeedback()
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            if (_uiState.value.activeSession?.id == sessionId) {
                _uiState.value = _uiState.value.copy(activeSession = null)
            }
            showToast("Rekam medis dihapus.")
        }
    }

    fun exportCsv(onFileReady: (File) -> Unit) {
        viewModelScope.launch {
            val file = repository.exportSessionsToCsv(app)
            onFileReady(file)
        }
    }

    fun exportJson(onFileReady: (File) -> Unit) {
        viewModelScope.launch {
            val file = repository.exportSessionsToJson(app)
            onFileReady(file)
        }
    }

    fun togglePhase0Diagnostic(enable: Boolean) {
        ScreenCaptureBus.inspectAnyPackageForPhase0 = enable
        ScreenCaptureBus.startTask(
            if (enable) ActiveCaptureTask.PHASE0_DIAGNOSTIC_INSPECT else ActiveCaptureTask.IDLE
        )
    }

    // Settings mutations
    fun setThemeMode(mode: ThemeMode) = preferences.updateTheme(mode)
    fun setSoundEnabled(enabled: Boolean) {
        preferences.updateSound(enabled)
        feedback.soundEnabled = enabled
    }
    fun setHapticEnabled(enabled: Boolean) {
        preferences.updateHaptic(enabled)
        feedback.hapticEnabled = enabled
    }
    fun setAnimationLevel(level: AnimationLevel) = preferences.updateAnimationLevel(level)
    fun setGeminiApiKey(key: String) {
        preferences.updateGeminiApiKey(key)
        showToast("Kunci API tersimpan terenkripsi di perangkat.")
    }
    fun setGeminiModel(model: String) = preferences.updateGeminiModel(model)
    fun setOverlayOnlyOnDiagzone(only: Boolean) = preferences.updateOverlayOnlyOnDiagzone(only)
    fun setAllowlist(prefixes: String) {
        preferences.updateAllowlist(prefixes)
        ScreenCaptureBus.allowlistPrefixes = prefixes.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }
    fun updateThresholds(thresholds: RuleThresholds) {
        preferences.updateThresholds(thresholds)
        showToast("Ambang batas aturan EFI diperbarui.")
    }
    fun resetThresholds() {
        preferences.resetThresholds()
        showToast("Ambang batas dikembalikan ke hipotesis awal.")
    }
    fun completeOnboarding() = preferences.markOnboardingCompleted()
}
