package com.smartscanning.efi.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.DongleTier
import com.smartscanning.efi.core.model.SessionRole
import com.smartscanning.efi.core.model.VehicleProfile
import com.smartscanning.efi.data.db.FullDiagnosticSession
import com.smartscanning.efi.data.db.WorkshopAccuracySummary
import com.smartscanning.efi.obd.elm.ConnectionPhase
import com.smartscanning.efi.obd.elm.LiveTelemetrySnapshot
import com.smartscanning.efi.obd.elm.ObdConnectionState
import com.smartscanning.efi.obd.protocol.IndonesiaVehiclePreset
import com.smartscanning.efi.obd.protocol.IndonesiaVehiclePresets
import com.smartscanning.efi.obd.simulator.SimulatorScenario
import com.smartscanning.efi.obd.transport.DiscoveredObdDevice
import com.smartscanning.efi.ui.MainUiState
import com.smartscanning.efi.ui.components.LedColor
import com.smartscanning.efi.ui.components.MiniEkgLine
import com.smartscanning.efi.ui.components.NeuBadge
import com.smartscanning.efi.ui.components.NeuButton
import com.smartscanning.efi.ui.components.NeuCard
import com.smartscanning.efi.ui.components.NeuChip
import com.smartscanning.efi.ui.components.NeuInsetPanel
import com.smartscanning.efi.ui.components.StatusLed
import com.smartscanning.efi.ui.components.neuShadow
import com.smartscanning.efi.ui.theme.LocalNeuPalette
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val p = LocalNeuPalette.current
    LaunchedEffect(Unit) {
        delay(900)
        onFinished()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(122.dp)
                    .neuShadow(p.lightShadow, p.darkShadow, cornerRadius = 61.dp, offset = 7.dp, blurRadius = 15.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(p.surfaceElevated, p.surface)))
                    .border(2.dp, p.accent.copy(alpha = 0.55f), CircleShape)
            ) {
                Text("🩺", fontSize = 52.sp)
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = "AGOS SCANNING",
                fontSize = 27.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.6.sp,
                color = p.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Dokter Mesin Bensin EFI • ELM327 & Simulator",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.accent,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            NeuInsetPanel(modifier = Modifier.width(210.dp), contentPadding = PaddingValues(10.dp)) {
                MiniEkgLine()
            }
        }
    }
}

@Composable
fun HomeScreen(
    uiState: MainUiState,
    connState: ObdConnectionState,
    telemetry: LiveTelemetrySnapshot,
    sessions: List<FullDiagnosticSession>,
    accuracy: WorkshopAccuracySummary,
    isListeningVoice: Boolean,
    onSwitchScenario: (SimulatorScenario) -> Unit,
    onOpenBluetoothPicker: () -> Unit,
    onConnectSimulator: () -> Unit,
    onSelectPreset: (IndonesiaVehiclePreset) -> Unit,
    onUpdateVehicle: (VehicleProfile) -> Unit,
    onUpdateComplaint: (ComplaintCategory, String) -> Unit,
    onToggleVoiceComplaint: () -> Unit,
    onCancelAfterPairing: () -> Unit,
    onOpenGuidedDoctor: () -> Unit,
    onOpenUsedCarInspection: () -> Unit,
    onOpenLiveMonitor: () -> Unit,
    onQuickAnalyzeNow: () -> Unit,
    onOpenSession: (FullDiagnosticSession) -> Unit
) {
    val p = LocalNeuPalette.current
    var showScenarioList by remember { mutableStateOf(false) }
    var showVehicleDialog by remember { mutableStateOf(false) }
    var showComplaintBox by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Header AGOS SCANNING
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "AGOS SCANNING",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp,
                    color = p.textPrimary
                )
                Text(
                    text = "Scanner Mesin EFI Murni • Otak Diagnosa R1–R10",
                    fontSize = 11.5.sp,
                    color = p.textSecondary,
                    fontWeight = FontWeight.Medium
                )
            }
            val tierBadge = connState.dongleProfile?.tier?.badge ?: "OFFLINE"
            val badgeTint = when (connState.dongleProfile?.tier) {
                DongleTier.SIMULATOR -> p.accentSecondary
                DongleTier.TIER_A_PRO, DongleTier.TIER_B_STANDARD -> p.success
                DongleTier.TIER_C_LIMITED -> p.warning
                null -> p.danger
            }
            NeuBadge(text = tierBadge, tint = badgeTint)
        }

        // Banner bila sedang mode Scan Sesudah Servis (Before -> After)
        if (uiState.activeSessionRole == SessionRole.AFTER_SERVICE && uiState.pairedBeforeSession != null) {
            NeuCard(
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        NeuBadge("MODE BEFORE → AFTER AKTIF", p.accent)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Membandingkan terhadap Sesi #${uiState.pairedBeforeSession.id} (Skor Awal: ${uiState.pairedBeforeSession.healthScore.totalScore}/100)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.textPrimary
                        )
                    }
                    TextButton(onClick = onCancelAfterPairing) {
                        Text("Batal", color = p.danger, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 2. Kartu Koneksi & ELM327 Auto-Doctor + Pemilih Simulator ECU
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    StatusLed(
                        ledColor = when (connState.phase) {
                            ConnectionPhase.CONNECTED -> if (connState.isSimulator) LedColor.BLUE else LedColor.GREEN
                            ConnectionPhase.CONNECTING, ConnectionPhase.INITIALIZING_ELM -> LedColor.AMBER
                            else -> LedColor.RED
                        },
                        size = 12.dp,
                        blink = connState.phase == ConnectionPhase.CONNECTED
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (connState.isSimulator) "Simulator ECU Aktif" else connState.dongleProfile?.name ?: "Adaptor OBD-II",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = connState.statusText,
                            fontSize = 11.5.sp,
                            color = p.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (telemetry.isPolling) {
                    NeuBadge("${telemetry.pollingHz} Hz", p.accent)
                }
            }

            connState.dongleProfile?.let { prof ->
                Spacer(Modifier.height(10.dp))
                NeuInsetPanel(contentPadding = PaddingValues(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Protokol: ${prof.protocolName}", fontSize = 11.sp, color = p.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${prof.avgLatencyMs} ms • ${prof.supportedPidCount} PID", fontSize = 11.sp, color = p.accent, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(prof.advisoryNote, fontSize = 11.sp, color = p.textSecondary)
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeuButton(
                    text = if (connState.isSimulator) "Ganti Kasus Sim" else "Pakai Simulator",
                    icon = "🧪",
                    primary = connState.isSimulator,
                    onClick = {
                        if (connState.isSimulator) showScenarioList = !showScenarioList else onConnectSimulator()
                    },
                    modifier = Modifier.weight(1f)
                )
                NeuButton(
                    text = "Bluetooth ELM",
                    icon = "📡",
                    primary = !connState.isSimulator,
                    onClick = onOpenBluetoothPicker,
                    modifier = Modifier.weight(1f)
                )
            }

            // Daftar 6 Skenario Simulator Realistis
            AnimatedVisibility(visible = showScenarioList || (connState.isSimulator && sessions.isEmpty())) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "PILIH 6 SKENARIO SIMULATOR ECU NYATA:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.accent,
                        letterSpacing = 0.5.sp
                    )
                    SimulatorScenario.entries.forEach { sc ->
                        val selected = connState.isSimulator && connState.activeScenario == sc
                        NeuInsetPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSwitchScenario(sc)
                                    showScenarioList = false
                                },
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = sc.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (selected) p.accent else p.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                NeuBadge(
                                    text = if (selected) "AKTIF" else sc.badge,
                                    tint = if (selected) p.accent else p.warning
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(sc.subtitle, fontSize = 11.sp, color = p.textSecondary)
                        }
                    }
                }
            }
        }

        // 3. Kartu Profil Mobil Indonesia (untuk Kalkulasi VE% & Sensor)
        NeuCard(
            onClick = { showVehicleDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("PROFIL MOBIL AKTIF (UNTUK RUMUS VE%)", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = p.accent)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${uiState.activeVehicle.brand} ${uiState.activeVehicle.model} (${uiState.activeVehicle.year})",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Black,
                        color = p.textPrimary
                    )
                    Text(
                        text = "${uiState.activeVehicle.displacementCc} cc • ${uiState.activeVehicle.transmission} • Ketuk untuk ganti preset mobil RI",
                        fontSize = 11.5.sp,
                        color = p.textSecondary
                    )
                }
                NeuBadge("${uiState.activeVehicle.displacementCc} cc", p.accentSecondary)
            }
        }

        // 4. Tiga Kartu Aksi Raksasa (Dirty-Hands Friendly)
        Text(
            text = "MENU PEMERIKSAAN UTAMA",
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = p.textSecondary,
            letterSpacing = 0.6.sp
        )

        // Aksi 1: Mode Dokter Memeriksa (Killer Feature #1)
        NeuCard(
            onClick = onOpenGuidedDoctor,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(p.accentContainer)
                ) {
                    Text("🩺", fontSize = 28.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Dokter Memeriksa", fontSize = 17.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
                        Spacer(Modifier.width(8.dp))
                        NeuBadge("SUARA + VE%", p.accent)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Tes aktif 4 tahap (KOEO → Starter CKP → Idle+AC → 2.500 RPM & Snap). Memisahkan Vacuum Leak vs Pompa BBM & menghitung VE% otomatis.",
                        fontSize = 12.sp,
                        color = p.textSecondary
                    )
                }
            }
        }

        // Aksi 2: Mode Inspeksi Mobil Bekas (Killer Feature #3)
        NeuCard(
            onClick = onOpenUsedCarInspection,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(p.warning.copy(alpha = 0.16f))
                ) {
                    Text("🔍", fontSize = 26.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Inspeksi Mobil Bekas", fontSize = 17.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
                        Spacer(Modifier.width(8.dp))
                        NeuBadge("ANTI-TIPU", p.warning)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Deteksi ECU baru di-reset, status I/M Readiness, Mode 0A Permanent DTC, Mode 06 Misfire Dini, & cek VIN lokal dalam 1 klik.",
                        fontSize = 12.sp,
                        color = p.textSecondary
                    )
                }
            }
        }

        // Aksi 3: Scan Cepat & Live Monitor
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NeuButton(
                text = if (uiState.isAnalyzing) "Menganalisis..." else "Scan Cepat AI",
                icon = "⚡",
                primary = true,
                enabled = !uiState.isAnalyzing && connState.phase == ConnectionPhase.CONNECTED,
                onClick = onQuickAnalyzeNow,
                modifier = Modifier.weight(1f)
            )
            NeuButton(
                text = "Live Monitor",
                icon = "📊",
                onClick = onOpenLiveMonitor,
                modifier = Modifier.weight(1f)
            )
        }

        // 5. Kartu Keluhan Suara Mekanik
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Keluhan Mesin / Suara Mekanik", fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                    Text(
                        text = uiState.complaintText.ifBlank { uiState.complaintCategory.label },
                        fontSize = 12.sp,
                        color = p.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                NeuChip(
                    label = if (isListeningVoice) "🎙️ Merekam..." else "🎙️ Suara",
                    selected = isListeningVoice,
                    onClick = onToggleVoiceComplaint
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ComplaintCategory.entries.forEach { cat ->
                    NeuChip(
                        label = cat.shortLabel,
                        selected = uiState.complaintCategory == cat,
                        onClick = { onUpdateComplaint(cat, uiState.complaintText) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (showComplaintBox) "Tutup catatan manual ▲" else "Tulis / edit catatan keluhan ▼",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = p.accent,
                modifier = Modifier.clickable { showComplaintBox = !showComplaintBox }
            )
            AnimatedVisibility(visible = showComplaintBox) {
                OutlinedTextField(
                    value = uiState.complaintText,
                    onValueChange = { onUpdateComplaint(uiState.complaintCategory, it) },
                    label = { Text("Gejala fisik (mis. pagi susah hidup, bau bensin)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    minLines = 2
                )
            }
        }

        // 6. Ringkasan Akurasi & Riwayat Terakhir
        if (sessions.isNotEmpty()) {
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Rekam Medis Terakhir", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                    if (accuracy.totalVerified > 0) {
                        NeuBadge("Akurasi ${accuracy.overallAccuracyPct}%", p.success)
                    }
                }
                Spacer(Modifier.height(10.dp))
                sessions.take(3).forEach { sess ->
                    NeuInsetPanel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onOpenSession(sess) },
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sess.vehicleLabel, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                                Text(
                                    "${sess.sessionRole.shortBadge} • ${sess.evaluation.findings.firstOrNull()?.title ?: "Kondisi Normal"}",
                                    fontSize = 11.5.sp,
                                    color = p.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val scColor = when {
                                sess.healthScore.totalScore < 50 -> p.danger
                                sess.healthScore.totalScore < 75 -> p.warning
                                else -> p.success
                            }
                            NeuBadge("${sess.healthScore.totalScore}/100", scColor)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showVehicleDialog) {
        VehiclePresetPickerDialog(
            current = uiState.activeVehicle,
            onSelectPreset = {
                onSelectPreset(it)
                showVehicleDialog = false
            },
            onSaveCustom = {
                onUpdateVehicle(it)
                showVehicleDialog = false
            },
            onDismiss = { showVehicleDialog = false }
        )
    }
}

@Composable
fun VehiclePresetPickerDialog(
    current: VehicleProfile,
    onSelectPreset: (IndonesiaVehiclePreset) -> Unit,
    onSaveCustom: (VehicleProfile) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalNeuPalette.current
    var ccText by remember { mutableStateOf(current.displacementCc.toString()) }
    var yearText by remember { mutableStateOf(current.year.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Profil Mobil Indonesia", fontWeight = FontWeight.Black) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ccText,
                        onValueChange = { ccText = it.filter(Char::isDigit) },
                        label = { Text("Kapasitas CC") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = yearText,
                        onValueChange = { yearText = it.filter(Char::isDigit) },
                        label = { Text("Tahun") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("Preset Populer Indonesia:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    modifier = Modifier.height(270.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(IndonesiaVehiclePresets.all) { preset ->
                        NeuInsetPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPreset(preset) },
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${preset.brand} ${preset.model}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary, modifier = Modifier.weight(1f))
                                Text("${preset.displacementCc} cc", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, color = p.accent)
                            }
                            Text(preset.workshopNote, fontSize = 10.5.sp, color = p.textSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cc = ccText.toIntOrNull()?.coerceIn(600, 6000) ?: current.displacementCc
                val yr = yearText.toIntOrNull()?.coerceIn(1996, 2030) ?: current.year
                onSaveCustom(current.copy(displacementCc = cc, year = yr))
            }) { Text("Simpan CC/Tahun") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        }
    )
}

@Composable
fun BluetoothDevicePickerDialog(
    devices: List<DiscoveredObdDevice>,
    isScanning: Boolean,
    onRefreshScan: () -> Unit,
    onSelectDevice: (DiscoveredObdDevice) -> Unit,
    onUseSimulator: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalNeuPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hubungkan Dongle ELM327 / vLinker", fontWeight = FontWeight.Black) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Mendukung Bluetooth Classic (ELM327 v1.5 PIC18F25K80) & BLE (Vgate vLinker MC+/FD). Belum punya dongle? Gunakan Simulator ECU!",
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
                Spacer(Modifier.height(10.dp))
                if (devices.isEmpty()) {
                    NeuInsetPanel(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (isScanning) "Mencari perangkat Bluetooth & BLE..." else "Belum ada perangkat Bluetooth terdeteksi. Pastikan Bluetooth aktif & dongle ELM327 sudah dicolok ke port OBD mobil.",
                            fontSize = 12.sp,
                            color = p.textSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.height(220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(devices) { dev ->
                            NeuInsetPanel(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectDevice(dev) },
                                contentPadding = PaddingValues(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dev.name, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                                        Text(dev.address, fontSize = 11.sp, color = p.textSecondary)
                                    }
                                    NeuBadge(if (dev.isBle) "BLE" else "SPP", if (dev.isBle) p.accentSecondary else p.accent)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRefreshScan) { Text("Pindai Ulang") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onUseSimulator) { Text("Pakai Simulator") }
                TextButton(onClick = onDismiss) { Text("Tutup") }
            }
        }
    )
}
