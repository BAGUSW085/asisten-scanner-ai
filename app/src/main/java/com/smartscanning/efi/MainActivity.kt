package com.smartscanning.efi

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.input.VoiceComplaintHelper
import com.smartscanning.efi.obd.simulator.SimulatorScenario
import com.smartscanning.efi.ui.MainViewModel
import com.smartscanning.efi.ui.components.BottomNavItem
import com.smartscanning.efi.ui.components.NeuBottomNavBar
import com.smartscanning.efi.ui.components.NeuScreenBackground
import com.smartscanning.efi.ui.screens.BluetoothDevicePickerDialog
import com.smartscanning.efi.ui.screens.FindingDetailScreen
import com.smartscanning.efi.ui.screens.GuidedDoctorScreen
import com.smartscanning.efi.ui.screens.HistoryScreen
import com.smartscanning.efi.ui.screens.HomeScreen
import com.smartscanning.efi.ui.screens.LiveMonitorScreen
import com.smartscanning.efi.ui.screens.ResultScreen
import com.smartscanning.efi.ui.screens.SettingsAndLearnScreen
import com.smartscanning.efi.ui.screens.SplashScreen
import com.smartscanning.efi.ui.screens.UsedCarInspectionScreen
import com.smartscanning.efi.ui.screens.VerificationScreen
import com.smartscanning.efi.ui.theme.AgosScanningTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var voiceHelper: VoiceComplaintHelper
    private var isListeningVoiceState = mutableStateOf(false)
    private var showBtPickerState = mutableStateOf(false)

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceInput()
        else Toast.makeText(this, "Izin mikrofon diperlukan untuk keluhan suara mekanik.", Toast.LENGTH_SHORT).show()
    }

    private val btPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        if (allGranted) {
            showBtPickerState.value = true
            viewModel.scanBluetoothDevices()
        } else {
            Toast.makeText(this, "Izin Bluetooth diperlukan untuk memindai dongle ELM327/vLinker.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voiceHelper = VoiceComplaintHelper(this)

        setContent {
            val settings by viewModel.settings.collectAsState()
            val connState by viewModel.connectionState.collectAsState()
            val telemetry by viewModel.telemetry.collectAsState()
            val guidedState by viewModel.guidedState.collectAsState()
            val sessions by viewModel.sessions.collectAsState()
            val accuracy by viewModel.accuracySummary.collectAsState()
            val uiState by viewModel.uiState.collectAsState()
            val isListeningVoice by isListeningVoiceState
            val showBtPicker by showBtPickerState

            var glossaryHighlightPid by remember { mutableStateOf<CanonicalPid?>(null) }

            LaunchedEffect(uiState.toastMessage) {
                uiState.toastMessage?.let {
                    Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                    viewModel.consumeToast()
                }
            }

            AgosScanningTheme(
                themeMode = settings.themeMode,
                animationLevel = settings.animationLevel
            ) {
                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route ?: "splash"

                val showBottomNav = currentRoute in setOf("home", "monitor", "history", "settings")
                val bottomItems = remember {
                    listOf(
                        BottomNavItem("home", "🩺", "Beranda"),
                        BottomNavItem("monitor", "📊", "Monitor"),
                        BottomNavItem("history", "📋", "Riwayat"),
                        BottomNavItem("settings", "⚙️", "Atur")
                    )
                }

                NeuScreenBackground {
                    Scaffold(
                        containerColor = Color.Transparent,
                        bottomBar = {
                            if (showBottomNav) {
                                NeuBottomNavBar(
                                    items = bottomItems,
                                    currentRoute = currentRoute,
                                    onNavigate = { target ->
                                        if (target != currentRoute) {
                                            if (target == "settings") glossaryHighlightPid = null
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
                                        viewModel.completeOnboarding()
                                        navController.navigate("home") {
                                            popUpTo("splash") { inclusive = true }
                                        }
                                    })
                                }

                                composable("home") {
                                    HomeScreen(
                                        uiState = uiState,
                                        connState = connState,
                                        telemetry = telemetry,
                                        sessions = sessions,
                                        accuracy = accuracy,
                                        isListeningVoice = isListeningVoice,
                                        onSwitchScenario = { viewModel.switchSimulatorScenario(it) },
                                        onOpenBluetoothPicker = { ensureBtPermissionsAndOpenPicker() },
                                        onConnectSimulator = { viewModel.connectSimulator(SimulatorScenario.LEAF_ON_MAF) },
                                        onSelectPreset = { viewModel.selectVehiclePreset(it) },
                                        onUpdateVehicle = { viewModel.updateVehicle(it) },
                                        onUpdateComplaint = { cat, txt -> viewModel.updateComplaint(cat, txt) },
                                        onToggleVoiceComplaint = {
                                            if (isListeningVoice) {
                                                voiceHelper.stop()
                                                isListeningVoiceState.value = false
                                            } else ensureMicAndStartVoice()
                                        },
                                        onCancelAfterPairing = { viewModel.resetSessionRoleToGeneral() },
                                        onOpenGuidedDoctor = { navController.navigate("guided_doctor") },
                                        onOpenUsedCarInspection = { navController.navigate("used_car_inspection") },
                                        onOpenLiveMonitor = { navController.navigate("monitor") },
                                        onQuickAnalyzeNow = {
                                            viewModel.runQuickLiveAnalysis {
                                                navController.navigate("result")
                                            }
                                        },
                                        onOpenSession = { sess ->
                                            viewModel.openSession(sess)
                                            navController.navigate("result")
                                        }
                                    )
                                }

                                composable("guided_doctor") {
                                    GuidedDoctorScreen(
                                        guidedState = guidedState,
                                        connState = connState,
                                        isAnalyzing = uiState.isAnalyzing,
                                        onToggleVoice = { viewModel.setVoiceGuidanceEnabled(it) },
                                        onStartGuided = { viewModel.guidedController.startGuidedSession() },
                                        onRunAutoSimDemo = {
                                            viewModel.guidedController.runAutoSimulatorDemo {
                                                viewModel.finalizeGuidedAndAnalyze {
                                                    navController.navigate("result")
                                                }
                                            }
                                        },
                                        onNextStage = { viewModel.guidedController.nextStage() },
                                        onJumpToStage = { viewModel.guidedController.jumpToStage(it) },
                                        onSetSimPhase = { viewModel.setSimulatorPhase(it) },
                                        onFinalizeAndAnalyze = {
                                            viewModel.finalizeGuidedAndAnalyze {
                                                navController.navigate("result")
                                            }
                                        },
                                        onBack = {
                                            viewModel.guidedController.cancelGuided()
                                            navController.popBackStack()
                                        }
                                    )
                                }

                                composable("used_car_inspection") {
                                    UsedCarInspectionScreen(
                                        inspection = uiState.latestInspection,
                                        isInspecting = uiState.isInspecting,
                                        vehicleTitle = "${uiState.activeVehicle.brand} ${uiState.activeVehicle.model} (${uiState.activeVehicle.year})",
                                        onRunInspection = { viewModel.runUsedCarInspection() },
                                        onOpenFullReport = { navController.navigate("result") },
                                        onShareWhatsappCard = {
                                            uiState.activeSession?.let { sess ->
                                                viewModel.exportMedicalCardPng(sess, null) { file ->
                                                    shareFile(file, "image/png", "Kirim Sertifikat Inspeksi ke WhatsApp")
                                                }
                                            }
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable("monitor") {
                                    LiveMonitorScreen(
                                        connState = connState,
                                        telemetry = telemetry,
                                        dtcBundle = uiState.liveDtcBundle,
                                        isReadingDtc = uiState.isReadingDtc,
                                        onTogglePolling = { viewModel.toggleLivePolling() },
                                        onSetSimPhase = { ph, thr -> viewModel.setSimulatorPhase(ph, thr) },
                                        onRefreshDtc = { viewModel.refreshDtcAndMode06() },
                                        onConfirmClearDtc = { viewModel.safeClearDtcs() },
                                        onQuickAnalyze = {
                                            viewModel.runQuickLiveAnalysis {
                                                navController.navigate("result")
                                            }
                                        }
                                    )
                                }

                                composable("result") {
                                    ResultScreen(
                                        session = uiState.activeSession,
                                        beforePair = uiState.activeBeforePair,
                                        similarCases = uiState.similarCases,
                                        aiStatusBanner = uiState.aiStatusBanner,
                                        isAnalyzing = uiState.isAnalyzing,
                                        onOpenFindingDetail = { finding ->
                                            viewModel.selectFinding(finding)
                                            navController.navigate("finding_detail")
                                        },
                                        onOpenGlossaryForPid = { pid ->
                                            glossaryHighlightPid = pid
                                            navController.navigate("settings")
                                        },
                                        onShareWhatsappPng = { sess, before ->
                                            viewModel.exportMedicalCardPng(sess, before) { file ->
                                                shareFile(file, "image/png", "Kirim Kartu Rekam Medis ke WhatsApp")
                                            }
                                        },
                                        onExportPdf = { sess, before ->
                                            viewModel.exportMedicalCardPdf(sess, before) { file ->
                                                shareFile(file, "application/pdf", "Bagikan Rekam Medis PDF")
                                            }
                                        },
                                        onStartAfterServiceScan = { beforeSess ->
                                            viewModel.startAfterServicePairing(beforeSess)
                                            navController.navigate("guided_doctor")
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
                                            navController.navigate("settings")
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
                                        accuracy = accuracy,
                                        onOpenSession = { sess ->
                                            viewModel.openSession(sess)
                                            navController.navigate("result")
                                        },
                                        onStartAfterService = { beforeSess ->
                                            viewModel.startAfterServicePairing(beforeSess)
                                            navController.navigate("guided_doctor")
                                        },
                                        onDeleteSession = { viewModel.deleteSession(it) },
                                        onExportCsv = { viewModel.exportCsv { shareFile(it, "text/csv", "Ekspor Riwayat CSV") } },
                                        onExportJson = { viewModel.exportJson { shareFile(it, "application/json", "Backup Dataset JSON") } }
                                    )
                                }

                                composable("settings") {
                                    SettingsAndLearnScreen(
                                        settings = settings,
                                        connState = connState,
                                        initialHighlightedPid = glossaryHighlightPid,
                                        onSetTheme = { viewModel.setThemeMode(it) },
                                        onSetSound = { viewModel.setSoundEnabled(it) },
                                        onSetHaptic = { viewModel.setHapticEnabled(it) },
                                        onSetVoiceGuidance = { viewModel.setVoiceGuidanceEnabled(it) },
                                        onSetAnimation = { viewModel.setAnimationLevel(it) },
                                        onSaveWorkshop = { viewModel.updateWorkshopProfile(it) },
                                        onSaveApiKey = { viewModel.setGeminiApiKey(it) },
                                        onSetModel = { viewModel.setGeminiModel(it) },
                                        onUpdateThresholds = { viewModel.updateThresholds(it) },
                                        onResetThresholds = { viewModel.resetThresholds() }
                                    )
                                }
                            }
                        }
                    }

                    if (showBtPicker) {
                        BluetoothDevicePickerDialog(
                            devices = uiState.discoveredDevices,
                            isScanning = uiState.isScanningBt,
                            onRefreshScan = { viewModel.scanBluetoothDevices() },
                            onSelectDevice = { dev ->
                                showBtPickerState.value = false
                                viewModel.connectBluetoothDevice(dev)
                            },
                            onUseSimulator = {
                                showBtPickerState.value = false
                                viewModel.stopBluetoothScan()
                                viewModel.connectSimulator(SimulatorScenario.LEAF_ON_MAF)
                            },
                            onDismiss = {
                                showBtPickerState.value = false
                                viewModel.stopBluetoothScan()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceHelper.stop()
        viewModel.stopBluetoothScan()
    }

    private fun ensureBtPermissionsAndOpenPicker() {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            showBtPickerState.value = true
            viewModel.scanBluetoothDevices()
        } else {
            btPermissionsLauncher.launch(missing.toTypedArray())
        }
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
            onResultText = { spoken -> viewModel.appendVoiceComplaint(spoken) },
            onError = { msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    private fun shareFile(file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "Rekam Medis Mesin EFI — AGOS SCANNING")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }
}
