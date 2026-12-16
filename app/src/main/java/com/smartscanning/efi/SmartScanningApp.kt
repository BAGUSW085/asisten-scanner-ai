package com.smartscanning.efi

import android.app.Application
import com.smartscanning.efi.core.ai.GeminiNarratorClient
import com.smartscanning.efi.data.db.AppDatabase
import com.smartscanning.efi.data.db.DiagnosticRepository
import com.smartscanning.efi.data.prefs.AppPreferences
import com.smartscanning.efi.guided.GuidedDiagnosticController
import com.smartscanning.efi.input.FeedbackController
import com.smartscanning.efi.obd.elm.Elm327SessionManager
import com.smartscanning.efi.obd.transport.BluetoothScannerHelper

class SmartScanningApp : Application() {

    lateinit var preferences: AppPreferences
        private set
    lateinit var repository: DiagnosticRepository
        private set
    lateinit var geminiClient: GeminiNarratorClient
        private set
    lateinit var feedback: FeedbackController
        private set
    lateinit var obdManager: Elm327SessionManager
        private set
    lateinit var btScanner: BluetoothScannerHelper
        private set
    lateinit var guidedController: GuidedDiagnosticController
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        val db = AppDatabase.getInstance(this)
        repository = DiagnosticRepository(db.diagnosticDao())
        geminiClient = GeminiNarratorClient()
        feedback = FeedbackController(this)
        obdManager = Elm327SessionManager()
        btScanner = BluetoothScannerHelper(this)
        guidedController = GuidedDiagnosticController(this, obdManager)

        val st = preferences.state.value
        feedback.soundEnabled = st.soundEnabled
        feedback.hapticEnabled = st.hapticEnabled
        guidedController.setVoiceEnabled(st.voiceGuidanceEnabled)
    }
}
