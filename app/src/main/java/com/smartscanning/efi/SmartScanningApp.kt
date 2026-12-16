package com.smartscanning.efi

import android.app.Application
import com.smartscanning.efi.core.ai.GeminiNarratorClient
import com.smartscanning.efi.data.db.AppDatabase
import com.smartscanning.efi.data.db.DiagnosticRepository
import com.smartscanning.efi.data.prefs.AppPreferences
import com.smartscanning.efi.input.FeedbackController
import com.smartscanning.efi.input.ScreenCaptureBus

class SmartScanningApp : Application() {

    lateinit var preferences: AppPreferences
        private set
    lateinit var repository: DiagnosticRepository
        private set
    lateinit var geminiClient: GeminiNarratorClient
        private set
    lateinit var feedback: FeedbackController
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        val db = AppDatabase.getInstance(this)
        repository = DiagnosticRepository(db.diagnosticDao())
        geminiClient = GeminiNarratorClient()
        feedback = FeedbackController(this)

        // Sinkronisasi awal pengaturan allowlist & feedback
        val st = preferences.state.value
        feedback.soundEnabled = st.soundEnabled
        feedback.hapticEnabled = st.hapticEnabled
        ScreenCaptureBus.allowlistPrefixes = st.diagzonePackageAllowlist
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
}
