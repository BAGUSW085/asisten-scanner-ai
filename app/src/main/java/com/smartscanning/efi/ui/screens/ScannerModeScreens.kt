package com.smartscanning.efi.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.InspectionReport
import com.smartscanning.efi.core.model.InspectionVerdictLevel
import com.smartscanning.efi.guided.GuidedDiagnosticState
import com.smartscanning.efi.guided.GuidedStage
import com.smartscanning.efi.obd.elm.FullDtcBundle
import com.smartscanning.efi.obd.elm.LiveTelemetrySnapshot
import com.smartscanning.efi.obd.elm.ObdConnectionState
import com.smartscanning.efi.obd.simulator.SimEnginePhase
import com.smartscanning.efi.ui.components.LedColor
import com.smartscanning.efi.ui.components.NeuBadge
import com.smartscanning.efi.ui.components.NeuButton
import com.smartscanning.efi.ui.components.NeuCard
import com.smartscanning.efi.ui.components.NeuChip
import com.smartscanning.efi.ui.components.NeuInsetPanel
import com.smartscanning.efi.ui.components.NeuLiveDial
import com.smartscanning.efi.ui.components.StatusLed
import com.smartscanning.efi.ui.theme.LocalNeuPalette

/**
 * FR-10..FR-13: Layar Mode "Dokter Memeriksa" (4 Tahap Terpandu + Suara TTS + Safety Interlock + VE%).
 */
@Composable
fun GuidedDoctorScreen(
    guidedState: GuidedDiagnosticState,
    connState: ObdConnectionState,
    isAnalyzing: Boolean,
    onToggleVoice: (Boolean) -> Unit,
    onStartGuided: () -> Unit,
    onRunAutoSimDemo: () -> Unit,
    onNextStage: () -> Unit,
    onJumpToStage: (GuidedStage) -> Unit,
    onSetSimPhase: (SimEnginePhase) -> Unit,
    onFinalizeAndAnalyze: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalNeuPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("🩺 Dokter Memeriksa", fontSize = 20.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
                Text("Pemeriksaan Aktif 4 Tahap + Panduan Suara", fontSize = 12.sp, color = p.textSecondary)
            }
            NeuChip(
                label = if (guidedState.voiceGuidanceEnabled) "🔊 Suara ON" else "🔇 Bisu",
                selected = guidedState.voiceGuidanceEnabled,
                onClick = { onToggleVoice(!guidedState.voiceGuidanceEnabled) }
            )
        }

        // Safety Interlock Banner (FR-13)
        if (guidedState.safetyInterlockTriggered) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(p.danger.copy(alpha = 0.16f))
                    .border(1.8.dp, p.danger, RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Column {
                    Text("⛔ SAFETY INTERLOCK AKTIF!", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.danger)
                    Spacer(Modifier.height(4.dp))
                    Text(guidedState.statusDetail, fontSize = 12.5.sp, color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Stepper 4 Tahap
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf(
                    GuidedStage.STAGE_1_KOEO to "1. KOEO",
                    GuidedStage.STAGE_2_CRANKING to "2. Starter",
                    GuidedStage.STAGE_3_IDLE_LOAD to "3. Idle+AC",
                    GuidedStage.STAGE_4_RPM2500_SNAP to "4. 2500/Snap"
                ).forEach { (st, lbl) ->
                    val active = guidedState.stage == st
                    val done = guidedState.stage.stepNumber > st.stepNumber
                    NeuChip(
                        label = if (done) "✓ $lbl" else lbl,
                        selected = active || done,
                        onClick = { onJumpToStage(st) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { guidedState.progressPercent },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(6.dp)),
                color = p.accent,
                trackColor = p.insetSurface
            )
            Spacer(Modifier.height(12.dp))
            Text(guidedState.stage.title, fontSize = 16.sp, fontWeight = FontWeight.Black, color = p.accent)
            Spacer(Modifier.height(4.dp))
            Text(guidedState.statusDetail, fontSize = 13.sp, color = p.textPrimary)
            if (guidedState.countdownSec > 0) {
                Spacer(Modifier.height(8.dp))
                NeuBadge("Hitung Mundur Tahap: ${guidedState.countdownSec} detik", p.warning)
            }
        }

        // Live Telemetry Wells (RPM, VE%, Voltage, Trim)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            NeuLiveDial(
                title = "PUTARAN",
                value = guidedState.liveRpm,
                maxValue = 5000.0,
                unit = "RPM",
                accentColor = if (guidedState.liveRpm in 2300.0..2750.0) p.success else p.accent
            )
            NeuLiveDial(
                title = "PEAK VE%",
                value = guidedState.peakVePercent ?: guidedState.liveVePercent ?: 0.0,
                maxValue = 110.0,
                unit = "% NAPAS",
                accentColor = when {
                    (guidedState.peakVePercent ?: 85.0) < 70.0 -> p.danger
                    else -> p.accentSecondary
                }
            )
        }

        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricWell("Tegangan Aki", "%.2f V".format(guidedState.liveVoltage), Modifier.weight(1f))
                MetricWell("Min Cranking", guidedState.minCrankingVoltageV?.let { "%.2f V".format(it) } ?: "-", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricWell("Aliran Udara", guidedState.liveMafOrMapText, Modifier.weight(1f))
                MetricWell("Fuel Trim", guidedState.liveStftLtftText, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Sampel terekam: ${guidedState.collectedSampleCount} titik data • Max CKP Cranking: ${guidedState.crankingRpmMax?.toInt() ?: "-"} RPM",
                fontSize = 11.5.sp,
                color = p.textSecondary
            )
        }

        // Panel Kontrol Simulator (khusus saat Mode Simulator aktif!)
        if (connState.isSimulator) {
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🧪 Kontrol Simulator ECU", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = p.accentSecondary)
                    NeuBadge(connState.activeScenario.badge, p.accentSecondary)
                }
                Spacer(Modifier.height(8.dp))
                NeuButton(
                    text = "Jalankan Otomatis 4 Tahap + Analisis",
                    icon = "▶️",
                    primary = true,
                    enabled = !isAnalyzing,
                    onClick = onRunAutoSimDemo,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text("Atau simulasikan fase mesin secara manual:", fontSize = 11.5.sp, color = p.textSecondary)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SimEnginePhase.entries.forEach { phase ->
                        NeuChip(
                            label = phase.label,
                            selected = connState.activeSimPhase == phase,
                            onClick = { onSetSimPhase(phase) }
                        )
                    }
                }
            }
        }

        // Tombol Kontrol Alur
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (guidedState.stage == GuidedStage.READY) {
                NeuButton(
                    text = "Mulai Manual (Tahap 1)",
                    icon = "🩺",
                    primary = !connState.isSimulator,
                    onClick = onStartGuided,
                    modifier = Modifier.weight(1f)
                )
            } else if (guidedState.stage != GuidedStage.COMPLETED) {
                NeuButton(
                    text = "Lanjut Tahap Berikutnya",
                    icon = "⏭️",
                    onClick = onNextStage,
                    modifier = Modifier.weight(1f)
                )
            }
            NeuButton(
                text = if (isAnalyzing) "Menyusun..." else "Analisis Rekam Medis",
                icon = "📋",
                primary = guidedState.stage == GuidedStage.COMPLETED || guidedState.collectedSampleCount > 0,
                enabled = !isAnalyzing,
                onClick = onFinalizeAndAnalyze,
                modifier = Modifier.weight(1f)
            )
        }

        NeuButton(text = "Kembali ke Beranda", onClick = onBack, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * FR-20..FR-22: Layar Mode "Inspeksi Mobil Bekas" (Anti-Tipu Reset ECU + Mode 06 + Mode 0A + VIN Lokal).
 */
@Composable
fun UsedCarInspectionScreen(
    inspection: InspectionReport?,
    isInspecting: Boolean,
    vehicleTitle: String,
    onRunInspection: () -> Unit,
    onOpenFullReport: () -> Unit,
    onShareWhatsappCard: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalNeuPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("🔍 Inspeksi Mobil Bekas", fontSize = 21.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
        Text(
            text = "Deteksi manipulasi reset ECU, I/M Readiness, Permanent DTC (Mode 0A), Misfire dini (Mode 06), dan VIN lokal pada $vehicleTitle.",
            fontSize = 12.5.sp,
            color = p.textSecondary
        )

        NeuButton(
            text = if (isInspecting) "Memindai Memori ECU..." else "Mulai Inspeksi Anti-Tipu (1-Klik)",
            icon = "🛡️",
            primary = true,
            enabled = !isInspecting,
            onClick = onRunInspection,
            modifier = Modifier.fillMaxWidth()
        )

        if (inspection != null) {
            val verdictColor = when (inspection.verdict) {
                InspectionVerdictLevel.LAYAK_BERSIH -> p.success
                InspectionVerdictLevel.PERLU_PERHATIAN -> p.warning
                InspectionVerdictLevel.WASPADA_MANIPULASI -> p.danger
            }

            // Stempel Keputusan Besar
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(verdictColor.copy(alpha = 0.14f))
                        .border(2.dp, verdictColor, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = inspection.verdict.label,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = verdictColor,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = inspection.headline,
                            fontSize = 12.5.sp,
                            color = p.textPrimary,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Info Reset ECU & VIN Lokal
                Spacer(Modifier.height(12.dp))
                val r = inspection.readiness
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricWell("Jarak Sejak Reset", r?.distanceSinceClearKm?.let { "${it.toInt()} km" } ?: "-", Modifier.weight(1f))
                    MetricWell("Waktu Sejak Reset", r?.timeSinceClearMin?.let { "${it.toInt()} mnt" } ?: "-", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricWell("Warm-up Siklus", r?.warmupsSinceClear?.let { "${it}x" } ?: "-", Modifier.weight(1f))
                    MetricWell("VIN (Lokal Only)", inspection.vinLocal ?: "Tidak terbaca", Modifier.weight(1f))
                }
            }

            // Bendera Merah (Red Flags)
            if (inspection.redFlags.isNotEmpty()) {
                NeuCard(modifier = Modifier.fillMaxWidth()) {
                    Text("🚩 TEMUAN BAHAYA / INDIKASI MANIPULASI", fontSize = 13.sp, fontWeight = FontWeight.Black, color = p.danger)
                    Spacer(Modifier.height(8.dp))
                    inspection.redFlags.forEach { flag ->
                        NeuInsetPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            Text("• $flag", fontSize = 12.5.sp, color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Bendera Hijau (Green Flags)
            if (inspection.greenFlags.isNotEmpty()) {
                NeuCard(modifier = Modifier.fillMaxWidth()) {
                    Text("✅ PEMERIKSAAN LOLOS / BERSIH", fontSize = 13.sp, fontWeight = FontWeight.Black, color = p.success)
                    Spacer(Modifier.height(8.dp))
                    inspection.greenFlags.forEach { ok ->
                        Text("✓ $ok", fontSize = 12.5.sp, color = p.textPrimary, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }

            // I/M Readiness Monitors
            inspection.readiness?.supportedMonitors?.takeIf { it.isNotEmpty() }?.let { mons ->
                NeuCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Status I/M Readiness Monitors", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    mons.forEach { mon ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(mon.name, fontSize = 12.5.sp, color = p.textPrimary)
                            NeuBadge(
                                text = if (mon.ready) "SIAP (READY)" else "BELUM SIAP",
                                tint = if (mon.ready) p.success else p.danger
                            )
                        }
                    }
                }
            }

            // Tombol Aksi
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeuButton(
                    text = "Kirim Sertifikat WA",
                    icon = "📲",
                    primary = true,
                    onClick = onShareWhatsappCard,
                    modifier = Modifier.weight(1f)
                )
                NeuButton(
                    text = "Rekam Medis Penuh",
                    icon = "📋",
                    onClick = onOpenFullReport,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        NeuButton(text = "Kembali", onClick = onBack, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * FR-60..FR-62: Tab 2 — Live Monitor Murni, Pedal Gas Simulator, DTC Multi-Mode & Hapus DTC Aman.
 */
@Composable
fun LiveMonitorScreen(
    connState: ObdConnectionState,
    telemetry: LiveTelemetrySnapshot,
    dtcBundle: FullDtcBundle,
    isReadingDtc: Boolean,
    onTogglePolling: () -> Unit,
    onSetSimPhase: (SimEnginePhase, Double?) -> Unit,
    onRefreshDtc: () -> Unit,
    onConfirmClearDtc: () -> Unit,
    onQuickAnalyze: () -> Unit
) {
    val p = LocalNeuPalette.current
    var showClearDialog by remember { mutableStateOf(false) }
    var simThrottle by remember { mutableFloatStateOf(14f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("📊 Live Monitor & DTC", fontSize = 20.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
                Text("Streaming OBD-II Langsung • ${telemetry.pollingHz} Hz", fontSize = 12.sp, color = p.textSecondary)
            }
            NeuChip(
                label = if (telemetry.isPolling) "⏸️ Jeda" else "▶️ Jalan",
                selected = telemetry.isPolling,
                onClick = onTogglePolling
            )
        }

        // Dua Gauge Neumorphic Utama: RPM & VE%
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            NeuLiveDial(
                title = "RPM MESIN",
                value = telemetry.valueOf(CanonicalPid.RPM) ?: 0.0,
                maxValue = 6000.0,
                unit = "RPM",
                accentColor = p.accent
            )
            NeuLiveDial(
                title = "EFISIENSI VE",
                value = telemetry.valueOf(CanonicalPid.VOLUMETRIC_EFF) ?: 0.0,
                maxValue = 110.0,
                unit = "% VE",
                accentColor = p.accentSecondary
            )
        }

        // Kontrol Pedal Gas Virtual saat Simulator aktif
        if (connState.isSimulator) {
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("🧪 Pedal Gas Virtual Simulator", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = p.accentSecondary)
                    Text("TPS ${simThrottle.toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Black, color = p.accent)
                }
                Slider(
                    value = simThrottle,
                    onValueChange = {
                        simThrottle = it
                        onSetSimPhase(
                            if (it >= 70f) SimEnginePhase.SNAP_THROTTLE else if (it >= 25f) SimEnginePhase.RPM_2500 else SimEnginePhase.IDLE,
                            it.toDouble()
                        )
                    },
                    valueRange = 10f..95f
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(SimEnginePhase.KOEO, SimEnginePhase.CRANKING, SimEnginePhase.IDLE, SimEnginePhase.RPM_2500, SimEnginePhase.SNAP_THROTTLE).forEach { ph ->
                        NeuChip(
                            label = ph.label,
                            selected = connState.activeSimPhase == ph,
                            onClick = { onSetSimPhase(ph, null) }
                        )
                    }
                }
            }
        }

        // Grid Live PID 2 Kolom
        val displayPids = listOf(
            CanonicalPid.MAF, CanonicalPid.MAP,
            CanonicalPid.STFT, CanonicalPid.LTFT,
            CanonicalPid.ECT, CanonicalPid.IAT,
            CanonicalPid.TPS, CanonicalPid.BATTERY_VOLTAGE,
            CanonicalPid.O2_B1S1, CanonicalPid.AF_B1S1,
            CanonicalPid.IGNITION_ADVANCE, CanonicalPid.CALC_LOAD,
            CanonicalPid.BARO, CanonicalPid.VEHICLE_SPEED
        )
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Text("Parameter Sensor Mesin Real-Time", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
            Spacer(Modifier.height(10.dp))
            displayPids.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { pid ->
                        val sample = telemetry.values[pid]
                        val txt = sample?.let { "%.2f %s".format(it.value, it.unit) } ?: "—"
                        MetricWell(pid.displayName.substringBefore("(").trim(), txt, Modifier.weight(1f))
                    }
                }
            }
        }

        // Kartu DTC Multi-Mode (Mode 03, Mode 07, Mode 0A) & Mode 06
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Kode Kerusakan (Mode 03 / 07 / 0A)", fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                NeuBadge("${dtcBundle.allDtcs.size} KODE", if (dtcBundle.allDtcs.isEmpty()) p.success else p.danger)
            }
            Spacer(Modifier.height(10.dp))
            if (dtcBundle.allDtcs.isEmpty()) {
                NeuInsetPanel(modifier = Modifier.fillMaxWidth()) {
                    Text("✓ Tidak ada kode DTC aktif, pending, maupun permanen.", fontSize = 12.5.sp, color = p.success, fontWeight = FontWeight.Bold)
                }
            } else {
                dtcBundle.allDtcs.forEach { dtc ->
                    val tint = when (dtc.status) {
                        DtcStatus.CURRENT -> p.danger
                        DtcStatus.PERMANENT -> p.danger
                        DtcStatus.PENDING -> p.warning
                        DtcStatus.HISTORY -> p.textSecondary
                    }
                    NeuInsetPanel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentPadding = PaddingValues(11.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(dtc.code, fontSize = 15.sp, fontWeight = FontWeight.Black, color = tint)
                            NeuBadge(dtc.status.label, tint)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(dtc.description, fontSize = 12.sp, color = p.textPrimary)
                    }
                }
            }

            if (dtcBundle.mode06Results.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Mode 06 • Misfire per Silinder (Pra-Check Engine)", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = p.accent)
                Spacer(Modifier.height(6.dp))
                dtcBundle.mode06Results.forEach { m ->
                    val warn = !m.passed || m.value >= 5.0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusLed(if (warn) LedColor.RED else LedColor.GREEN, size = 9.dp, blink = warn)
                            Spacer(Modifier.width(8.dp))
                            Text(m.label, fontSize = 12.sp, color = p.textPrimary)
                        }
                        Text(
                            text = "${m.value.toInt()} / maks ${m.maxLimit?.toInt() ?: "-"}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (warn) p.danger else p.success
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeuButton(
                    text = if (isReadingDtc) "Membaca..." else "Baca Ulang DTC",
                    icon = "🔄",
                    enabled = !isReadingDtc,
                    onClick = onRefreshDtc,
                    modifier = Modifier.weight(1f)
                )
                NeuButton(
                    text = "Hapus DTC",
                    icon = "🧹",
                    danger = true,
                    onClick = { showClearDialog = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        NeuButton(
            text = "Buat Rekam Medis dari Data Ini",
            icon = "🩺",
            primary = true,
            onClick = onQuickAnalyze,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Konfirmasi Hapus DTC (Mode 04)", fontWeight = FontWeight.Black) },
            text = {
                Text(
                    "AGOS SCANNING akan otomatis menyimpan cadangan snapshot DTC & Freeze Frame ke Riwayat sebelum menghapus.\n\n" +
                        "Catatan: Menghapus DTC akan memadamkan lampu Check Engine, mereset status I/M Readiness, dan TIDAK menghapus Permanent DTC (Mode 0A). Pastikan kunci kontak ON & mesin mati."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    onConfirmClearDtc()
                }) { Text("Ya, Backup & Hapus DTC", color = p.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
fun MetricWell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val p = LocalNeuPalette.current
    NeuInsetPanel(modifier = modifier, cornerRadius = 14.dp, contentPadding = PaddingValues(10.dp)) {
        Text(label, fontSize = 10.5.sp, color = p.textSecondary, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 14.5.sp, fontWeight = FontWeight.Black, color = p.textPrimary, maxLines = 1)
    }
}
