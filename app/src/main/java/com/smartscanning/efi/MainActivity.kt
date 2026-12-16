package com.smartscanning.efi

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.input.ScreenCaptureBus
import com.smartscanning.efi.input.VoiceComplaintHelper
import com.smartscanning.efi.overlay.FloatingOverlayService
import com.smartscanning.efi.ui.MainViewModel
import com.smartscanning.efi.ui.components.BottomNavItem
import com.smartscanning.efi.ui.components.MetalBottomNavBar
import com.smartscanning.efi.ui.components.SkeuoScreenBackground
import com.smartscanning.efi.ui.screens.AccuracyStatsScreen
import com.smartscanning.efi.ui.screens.FindingDetailScreen
import com.smartscanning.efi.ui.screens.HistoryScreen
import com.smartscanning.efi.ui.screens.HomeScreen
import com.smartscanning.efi.ui.screens.LearnScreen
import com.smartscanning.efi.ui.screens.NewSessionScreen
import com.smartscanning.efi.ui.screens.OnboardingPermissionsScreen
import com.smartscanning.efi.ui.screens.ResultScreen
import com.smartscanning.efi.ui.screens.SettingsScreen
import com.smartscanning.efi.ui.screens.SplashScreen
import com.smartscanning.efi.ui.screens.VerificationScreen
import com.smartscanning.efi.ui.theme.AsistenSmartScanningTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var voiceHelper: VoiceComplaintHelper
    private var isListeningVoiceState = mutableStateOf(false)
    private var openAnalyzeTrigger = mutableStateOf(false)

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceInput()
        } else {
            Toast.makeText(this, "Izin mikrofon diperlukan untuk keluhan suara.", Toast.LENGTH_SHORT).show()
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* opsional Android 13+ */ }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val intent = Intent(this, FloatingOverlayService::class.java).apply {
                action = FloatingOverlayService.ACTION_INIT_OCR
                putExtra(FloatingOverlayService.EXTRA_OCR_RESULT_CODE, result.resultCode)
                putExtra(FloatingOverlayService.EXTRA_OCR_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, intent)
            Toast.makeText(this, "Cadangan OCR layar siap digunakan.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voiceHelper = VoiceComplaintHelper(this)
        handleIncomingIntent(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsState()
            val captureState by viewModel.captureState.collectAsState()
            val sessions by viewModel.sessions.collectAsState()
            val accuracy by viewModel.accuracySummary.collectAsState()
            val uiState by viewModel.uiState.collectAsState()
            val isListeningVoice by isListeningVoiceState
            val shouldOpenAnalyze by openAnalyzeTrigger

            var glossaryHighlightPid by remember { mutableStateOf<CanonicalPid?>(null) }

            LaunchedEffect(uiState.toastMessage) {
                uiState.toastMessage?.let {
                    Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                    viewModel.consumeToast()
                }
            }

            AsistenSmartScanningTheme(
                themeMode = settings.themeMode,
                animationLevel = settings.animationLevel
            ) {
                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route ?: "splash"

                LaunchedEffect(shouldOpenAnalyze) {
                    if (shouldOpenAnalyze) {
                        openAnalyzeTrigger.value = false
                        viewModel.analyzeCurrentBasket {
                            navController.navigate("result") { launchSingleTop = true }
                        }
                    }
                }

                val showBottomNav = currentRoute in setOf("home", "history", "learn", "settings")
                val bottomItems = remember {
                    listOf(
                        BottomNavItem("home", "🩺", "Beranda"),
                        BottomNavItem("history", "📋", "Riwayat"),
                        BottomNavItem("learn", "📚", "Belajar"),
                        BottomNavItem("settings", "⚙️", "Atur")
                    )
                }

                SkeuoScreenBackground {
                    Scaffold(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        bottomBar = {
                            if (showBottomNav) {
                                MetalBottomNavBar(
                                    items = bottomItems,
                                    currentRoute = currentRoute,
                                    onNavigate = { target ->
                                        if (target != currentRoute) {
                                            if (target == "learn") glossaryHighlightPid = null
                                            navController.navigate(target) {
                                                popUpTo("home") { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            NavHost(navController = navController, startDestination = "splash") {
                                composable("splash") {
                                    SplashScreen(onFinished = {
                                        val next = if (settings.onboardingCompleted) "home" else "onboarding"
                                        navController.navigate(next) {
                                            popUpTo("splash") { inclusive = true }
                                        }
                                    })
                                }

                                composable("onboarding") {
                                    OnboardingPermissionsScreen(
                                        hasOverlayPerm = Settings.canDrawOverlays(this@MainActivity),
                                        hasAccessibilityPerm = captureState.accessibilityConnected,
                                        hasMicPerm = ContextCompat.checkSelfPermission(
                                            this@MainActivity,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED,
                                        hasWifiConnected = isNetworkAvailable(),
                                        captureState = captureState,
                                        onRequestOverlay = { requestOverlayPermission() },
                                        onOpenAccessibilitySettings = {
                                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                        },
                                        onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                        onRequestOcrProjection = { requestMediaProjection() },
                                        onTogglePhase0Inspect = { viewModel.togglePhase0Diagnostic(it) },
                                        onContinueToHome = {
                                            viewModel.completeOnboarding()
                                            navController.navigate("home") {
                                                popUpTo("onboarding") { inclusive = true }
                                            }
                                        }
                                    )
                                }

                                composable("home") {
                                    HomeScreen(
                                        sessions = sessions,
                                        accuracy = accuracy,
                                        overlayRunning = captureState.overlayRunning,
                                        accessibilityConnected = captureState.accessibilityConnected,
                                        onToggleOverlay = { toggleFloatingOverlay() },
                                        onQuickComplaint = { cat ->
                                            viewModel.startNewSessionWithCategory(cat)
                                            navController.navigate("new_session")
                                        },
                                        onRunDemoCase = { idx ->
                                            viewModel.runSampleCase(idx) {
                                                navController.navigate("result")
                                            }
                                        },
                                        onOpenSession = { sess ->
                                            viewModel.openSession(sess)
                                            navController.navigate("result")
                                        },
                                        onOpenOnboarding = { navController.navigate("onboarding") },
                                        onOpenAccuracyStats = { navController.navigate("stats") }
                                    )
                                }

                                composable("new_session") {
                                    NewSessionScreen(
                                        captureState = captureState,
                                        isListeningVoice = isListeningVoice,
                                        isAnalyzing = uiState.isAnalyzing,
                                        onStartVoice = { ensureMicAndStartVoice() },
                                        onStopVoice = {
                                            voiceHelper.stop()
                                            isListeningVoiceState.value = false
                                        },
                                        onUpdateSession = { veh, cat, txt ->
                                            viewModel.updateVehicleAndComplaint(veh, cat, txt)
                                        },
                                        onAddManualDtc = { code, desc -> viewModel.addManualDtc(code, desc) },
                                        onMarkZeroDtc = { ScreenCaptureBus.markZeroDtc() },
                                        onAddManualPid = { pid, v -> viewModel.addManualPidSample(pid, v) },
                                        onActivateOverlay = {
                                            if (!captureState.overlayRunning) toggleFloatingOverlay()
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Tombol melayang aktif — sekarang buka Diagzone Pro 2!",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        },
                                        onAnalyzeNow = {
                                            viewModel.analyzeCurrentBasket {
                                                navController.navigate("result")
                                            }
                                        }
                                    )
                                }

                                composable("result") {
                                    ResultScreen(
                                        session = uiState.activeSession,
                                        aiStatusBanner = uiState.aiStatusBanner,
                                        isAnalyzing = uiState.isAnalyzing,
                                        onOpenFindingDetail = { finding ->
                                            viewModel.selectFinding(finding)
                                            navController.navigate("finding_detail")
                                        },
                                        onOpenGlossaryForPid = { pid ->
                                            glossaryHighlightPid = pid
                                            navController.navigate("learn")
                                        },
                                        onOpenVerify = { navController.navigate("verify") },
                                        onReanalyzeWithAi = {
                                            uiState.activeSession?.let { viewModel.reanalyzeSession(it) }
                                        },
                                        onBackToHome = {
                                            navController.navigate("home") { popUpTo("home") { inclusive = true } }
                                        }
                                    )
                                }

                                composable("finding_detail") {
                                    FindingDetailScreen(
                                        finding = uiState.selectedFinding,
                                        onOpenGlossaryPid = { pid ->
                                            glossaryHighlightPid = pid
                                            navController.navigate("learn")
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable("verify") {
                                    VerificationScreen(
                                        session = uiState.activeSession,
                                        onSaveVerification = { id, st, dmg, notes, photo ->
                                            viewModel.saveVerification(id, st, dmg, notes, photo)
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable("history") {
                                    HistoryScreen(
                                        sessions = sessions,
                                        onOpenSession = { sess ->
                                            viewModel.openSession(sess)
                                            navController.navigate("result")
                                        },
                                        onDeleteSession = { viewModel.deleteSession(it) },
                                        onExportCsv = { viewModel.exportCsv { shareFile(it, "text/csv") } },
                                        onExportJson = { viewModel.exportJson { shareFile(it, "application/json") } }
                                    )
                                }

                                composable("learn") {
                                    LearnScreen(initialHighlightedPid = glossaryHighlightPid)
                                }

                                composable("stats") {
                                    AccuracyStatsScreen(
                                        accuracy = accuracy,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable("settings") {
                                    SettingsScreen(
                                        settings = settings,
                                        onSetTheme = { viewModel.setThemeMode(it) },
                                        onSetSound = { viewModel.setSoundEnabled(it) },
                                        onSetHaptic = { viewModel.setHapticEnabled(it) },
                                        onSetAnimation = { viewModel.setAnimationLevel(it) },
                                        onSaveApiKey = { viewModel.setGeminiApiKey(it) },
                                        onSetModel = { viewModel.setGeminiModel(it) },
                                        onSetAllowlist = { viewModel.setAllowlist(it) },
                                        onUpdateThresholds = { viewModel.updateThresholds(it) },
                                        onResetThresholds = { viewModel.resetThresholds() },
                                        onOpenPermissions = { navController.navigate("onboarding") }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceHelper.stop()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("OPEN_ANALYZE_NOW", false) == true) {
            openAnalyzeTrigger.value = true
        }
    }

    private fun requestOverlayPermission() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        startActivity(intent)
    }

    private fun toggleFloatingOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Aktifkan izin 'Tampil di atas aplikasi lain' terlebih dahulu.", Toast.LENGTH_LONG).show()
            requestOverlayPermission()
            return
        }
        val running = ScreenCaptureBus.state.value.overlayRunning
        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            if (running) action = FloatingOverlayService.ACTION_STOP
        }
        if (running) {
            startService(intent)
        } else {
            ContextCompat.startForegroundService(this, intent)
        }
    }

    private fun requestMediaProjection() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Aktifkan izin Overlay terlebih dahulu sebelum menyiapkan OCR layar.", Toast.LENGTH_LONG).show()
            requestOverlayPermission()
            return
        }
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    private fun ensureMicAndStartVoice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startVoiceInput()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startVoiceInput() {
        voiceHelper.startListening(
            onListeningChanged = { isListeningVoiceState.value = it },
            onResultText = { spoken ->
                ScreenCaptureBus.updateBasket { b ->
                    val merged = if (b.complaintText.isBlank()) spoken else "${b.complaintText}. $spoken"
                    b.copy(complaintText = merged)
                }
            },
            onError = { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun shareFile(file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, "Bagikan Rekam Medis Bengkel"))
    }
}
