package com.smartscanning.efi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.RuleThresholds
import com.smartscanning.efi.core.model.ThemeMode
import com.smartscanning.efi.core.model.VerificationStatus
import com.smartscanning.efi.core.model.WorkshopProfile
import com.smartscanning.efi.data.db.FullDiagnosticSession
import com.smartscanning.efi.data.db.WorkshopAccuracySummary
import com.smartscanning.efi.data.learn.LearnCatalog
import com.smartscanning.efi.data.prefs.AppSettingsState
import com.smartscanning.efi.obd.elm.ObdConnectionState
import com.smartscanning.efi.ui.components.MiniEkgLine
import com.smartscanning.efi.ui.components.NeuBadge
import com.smartscanning.efi.ui.components.NeuButton
import com.smartscanning.efi.ui.components.NeuCard
import com.smartscanning.efi.ui.components.NeuChip
import com.smartscanning.efi.ui.components.NeuInsetPanel
import com.smartscanning.efi.ui.theme.LocalNeuPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    sessions: List<FullDiagnosticSession>,
    accuracy: WorkshopAccuracySummary,
    onOpenSession: (FullDiagnosticSession) -> Unit,
    onStartAfterService: (FullDiagnosticSession) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit
) {
    val p = LocalNeuPalette.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yy • HH:mm", Locale("id", "ID")) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("📋 Riwayat & Akurasi Bengkel", fontSize = 20.sp, fontWeight = FontWeight.Black, color = p.textPrimary)

        // Kartu Statistik Akurasi Bengkel
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Performa Memori Bengkel", fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                NeuBadge(
                    text = if (accuracy.totalVerified > 0) "Akurasi ${accuracy.overallAccuracyPct}%" else "Belum Terverifikasi",
                    tint = if (accuracy.totalVerified > 0) p.success else p.accentSecondary
                )
            }
            Spacer(Modifier.height(8.dp))
            MiniEkgLine()
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricWell("Total Scan", "${accuracy.totalSessions}", Modifier.weight(1f))
                MetricWell("Terverifikasi", "${accuracy.totalVerified}", Modifier.weight(1f))
                MetricWell("Cocok Tepat", "${accuracy.exactMatchCount}", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeuButton("Ekspor CSV", icon = "📊", onClick = onExportCsv, modifier = Modifier.weight(1f))
                NeuButton("Backup JSON", icon = "📦", onClick = onExportJson, modifier = Modifier.weight(1f))
            }
        }

        if (sessions.isEmpty()) {
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                Text("Belum ada riwayat Rekam Medis tersimpan.", fontWeight = FontWeight.Bold, color = p.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Jalankan Mode Dokter Memeriksa, Inspeksi Mobil Bekas, atau Scan Cepat di Beranda (bisa langsung memakai Simulator ECU!).",
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
            }
        } else {
            sessions.forEach { sess ->
                val scoreColor = when {
                    sess.healthScore.totalScore < 50 -> p.danger
                    sess.healthScore.totalScore < 75 -> p.warning
                    else -> p.success
                }
                NeuCard(
                    onClick = { onOpenSession(sess) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                NeuBadge(sess.sessionRole.shortBadge, p.accent)
                                if (sess.verification.status != VerificationStatus.BELUM) {
                                    NeuBadge(sess.verification.status.label, p.success)
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(sess.vehicleLabel, fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
                            Text(
                                "${dateFmt.format(Date(sess.createdAtMs))} • ${sess.basket.dtcs.size} DTC",
                                fontSize = 11.5.sp,
                                color = p.textSecondary
                            )
                        }
                        NeuBadge("${sess.healthScore.totalScore}/100", scoreColor)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = sess.evaluation.findings.firstOrNull()?.title ?: "Kondisi EFI dalam batas normal",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NeuChip(
                            label = "🔄 Scan After Servis",
                            selected = false,
                            onClick = { onStartAfterService(sess) }
                        )
                        TextButton(onClick = { onDeleteSession(sess.id) }) {
                            Text("Hapus", color = p.danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun SettingsAndLearnScreen(
    settings: AppSettingsState,
    connState: ObdConnectionState,
    initialHighlightedPid: CanonicalPid?,
    onSetTheme: (ThemeMode) -> Unit,
    onSetSound: (Boolean) -> Unit,
    onSetHaptic: (Boolean) -> Unit,
    onSetVoiceGuidance: (Boolean) -> Unit,
    onSetAnimation: (AnimationLevel) -> Unit,
    onSaveWorkshop: (WorkshopProfile) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSetModel: (String) -> Unit,
    onUpdateThresholds: (RuleThresholds) -> Unit,
    onResetThresholds: () -> Unit
) {
    val p = LocalNeuPalette.current
    var selectedTab by remember(initialHighlightedPid) { mutableIntStateOf(if (initialHighlightedPid != null) 1 else 0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("⚙️ Pengaturan & Belajar EFI", fontSize = 20.sp, fontWeight = FontWeight.Black, color = p.textPrimary)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeuChip("⚙️ Pengaturan & Bengkel", selected = selectedTab == 0, onClick = { selectedTab = 0 }, modifier = Modifier.weight(1f))
            NeuChip("📚 Mode Belajar EFI", selected = selectedTab == 1, onClick = { selectedTab = 1 }, modifier = Modifier.weight(1f))
        }

        if (selectedTab == 0) {
            SettingsBody(
                settings = settings,
                connState = connState,
                onSetTheme = onSetTheme,
                onSetSound = onSetSound,
                onSetHaptic = onSetHaptic,
                onSetVoiceGuidance = onSetVoiceGuidance,
                onSetAnimation = onSetAnimation,
                onSaveWorkshop = onSaveWorkshop,
                onSaveApiKey = onSaveApiKey,
                onSetModel = onSetModel,
                onUpdateThresholds = onUpdateThresholds,
                onResetThresholds = onResetThresholds
            )
        } else {
            LearnBody(initialHighlightedPid = initialHighlightedPid)
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun SettingsBody(
    settings: AppSettingsState,
    connState: ObdConnectionState,
    onSetTheme: (ThemeMode) -> Unit,
    onSetSound: (Boolean) -> Unit,
    onSetHaptic: (Boolean) -> Unit,
    onSetVoiceGuidance: (Boolean) -> Unit,
    onSetAnimation: (AnimationLevel) -> Unit,
    onSaveWorkshop: (WorkshopProfile) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSetModel: (String) -> Unit,
    onUpdateThresholds: (RuleThresholds) -> Unit,
    onResetThresholds: () -> Unit
) {
    val p = LocalNeuPalette.current
    var wsName by remember(settings.workshopProfile) { mutableStateOf(settings.workshopProfile.workshopName) }
    var wsMech by remember(settings.workshopProfile) { mutableStateOf(settings.workshopProfile.mechanicName) }
    var wsWa by remember(settings.workshopProfile) { mutableStateOf(settings.workshopProfile.phoneWhatsapp) }
    var apiKeyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var modelInput by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var leanLimit by remember(settings.thresholds) { mutableStateOf(settings.thresholds.fuelTrimLeanLimitPct.toString()) }
    var veMin by remember(settings.thresholds) { mutableStateOf(settings.thresholds.minHealthyVePct.toString()) }

    // 1. Tema Neumorphism
    NeuCard(modifier = Modifier.fillMaxWidth()) {
        Text("Tampilan Neumorphism (Soft UI)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                NeuChip(
                    label = when (mode) {
                        ThemeMode.TERANG -> "☀️ Terang"
                        ThemeMode.GELAP -> "🌙 Gelap"
                        ThemeMode.SISTEM -> "📱 Sistem"
                    },
                    selected = settings.themeMode == mode,
                    onClick = { onSetTheme(mode) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        SettingSwitchRow("Panduan Suara Dokter (TTS Indonesia)", settings.voiceGuidanceEnabled, onSetVoiceGuidance)
        SettingSwitchRow("Efek Suara Klik", settings.soundEnabled, onSetSound)
        SettingSwitchRow("Getar (Haptic Feedback)", settings.hapticEnabled, onSetHaptic)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimationLevel.entries.forEach { lvl ->
                NeuChip("Animasi ${lvl.label}", selected = settings.animationLevel == lvl, onClick = { onSetAnimation(lvl) }, modifier = Modifier.weight(1f))
            }
        }
    }

    // 2. Identitas Bengkel (untuk kop Kartu Rekam Medis WhatsApp!)
    NeuCard(modifier = Modifier.fillMaxWidth()) {
        Text("🏪 Profil Bengkel (Kop Kartu WhatsApp)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
        Text("Otomatis tercetak saat mengirim Kartu Rekam Medis / Before–After ke WhatsApp pelanggan.", fontSize = 11.5.sp, color = p.textSecondary)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = wsName, onValueChange = { wsName = it }, label = { Text("Nama Bengkel") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = wsMech, onValueChange = { wsMech = it }, label = { Text("Nama Mekanik / Teknisi") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = wsWa, onValueChange = { wsWa = it }, label = { Text("No. WhatsApp Bengkel") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(10.dp))
        NeuButton(
            text = "Simpan Profil Bengkel",
            icon = "💾",
            primary = true,
            onClick = { onSaveWorkshop(settings.workshopProfile.copy(workshopName = wsName.trim(), mechanicName = wsMech.trim(), phoneWhatsapp = wsWa.trim())) },
            modifier = Modifier.fillMaxWidth()
        )
    }

    // 3. Status ELM327 Auto-Doctor
    NeuCard(modifier = Modifier.fillMaxWidth()) {
        Text("🩺 ELM327 Auto-Doctor", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
        Spacer(Modifier.height(6.dp))
        val prof = connState.dongleProfile
        if (prof == null) {
            Text("Belum ada adaptor terhubung.", fontSize = 12.5.sp, color = p.textSecondary)
        } else {
            NeuInsetPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Perangkat: ${prof.name}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Text("Chip: ${prof.chipIdentity}", fontSize = 12.sp, color = p.textSecondary)
                Text("Kelas: ${prof.tier.label}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
                Text("Protokol: ${prof.protocolName} (${prof.avgLatencyMs} ms)", fontSize = 12.sp, color = p.textSecondary)
                Spacer(Modifier.height(4.dp))
                Text(prof.advisoryNote, fontSize = 11.5.sp, color = p.textSecondary)
            }
        }
    }

    // 4. Gemini AI (Opsional — 100% tetap jalan offline tanpa API Key!)
    NeuCard(modifier = Modifier.fillMaxWidth()) {
        Text("✨ Narasi AI Gemini (Opsional)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
        Text("Kunci disimpan terenkripsi AES-256. Tanpa kunci, seluruh 10 aturan EFI tetap berjalan 100% offline.", fontSize = 11.5.sp, color = p.textSecondary)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = { apiKeyInput = it },
            label = { Text("Gemini API Key (BYOK Beta)") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = modelInput,
            onValueChange = { modelInput = it },
            label = { Text("Model Gemini") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(10.dp))
        NeuButton(
            text = "Simpan Konfigurasi AI",
            icon = "🔐",
            onClick = {
                onSaveApiKey(apiKeyInput)
                onSetModel(modelInput)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }

    // 5. Kalibrasi Ambang Aturan EFI
    NeuCard(modifier = Modifier.fillMaxWidth()) {
        Text("🎛️ Kalibrasi Ambang Rule Engine (R1–R10)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = leanLimit, onValueChange = { leanLimit = it }, label = { Text("Batas Lean (%)") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(value = veMin, onValueChange = { veMin = it }, label = { Text("Min VE% Sehat") }, modifier = Modifier.weight(1f), singleLine = true)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeuButton(
                text = "Simpan Ambang",
                onClick = {
                    val l = leanLimit.toDoubleOrNull() ?: settings.thresholds.fuelTrimLeanLimitPct
                    val v = veMin.toDoubleOrNull() ?: settings.thresholds.minHealthyVePct
                    onUpdateThresholds(settings.thresholds.copy(fuelTrimLeanLimitPct = l, fuelTrimRichLimitPct = -l, minHealthyVePct = v))
                },
                modifier = Modifier.weight(1f)
            )
            NeuButton("Reset Bawaan", onClick = onResetThresholds, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val p = LocalNeuPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp, color = p.textPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LearnBody(initialHighlightedPid: CanonicalPid?) {
    val p = LocalNeuPalette.current
    val todayTip = remember { LearnCatalog.tipOfToday() }
    var quizIdx by remember { mutableIntStateOf(0) }
    var chosenAnswer by remember { mutableStateOf<Int?>(null) }

    // Tip Harian
    NeuCard(modifier = Modifier.fillMaxWidth()) {
        NeuBadge("TIPS BENGKEL HARI INI • ${todayTip.tag}", p.accent)
        Spacer(Modifier.height(6.dp))
        Text(todayTip.title, fontSize = 15.5.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(todayTip.body, fontSize = 12.5.sp, color = p.textSecondary)
    }

    // Mini Kuis EFI
    val q = LearnCatalog.quizzes[quizIdx % LearnCatalog.quizzes.size]
    NeuCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("🎯 Mini-Kuis Diagnosa EFI (${quizIdx + 1}/${LearnCatalog.quizzes.size})", fontSize = 14.5.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
            TextButton(onClick = {
                quizIdx = (quizIdx + 1) % LearnCatalog.quizzes.size
                chosenAnswer = null
            }) { Text("Soal Berikutnya →") }
        }
        Text(q.question, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.textPrimary)
        Spacer(Modifier.height(8.dp))
        q.options.forEachIndexed { idx, opt ->
            val selected = chosenAnswer == idx
            NeuInsetPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clickable { chosenAnswer = idx },
                contentPadding = PaddingValues(10.dp)
            ) {
                val color = when {
                    chosenAnswer == null -> p.textPrimary
                    idx == q.correctIndex -> p.success
                    selected -> p.danger
                    else -> p.textSecondary
                }
                Text("${('A' + idx)}. $opt", fontSize = 12.5.sp, fontWeight = if (selected || (chosenAnswer != null && idx == q.correctIndex)) FontWeight.Bold else FontWeight.Normal, color = color)
            }
        }
        if (chosenAnswer != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (chosenAnswer == q.correctIndex) "✅ Tepat! ${q.explanation}" else "❌ Kurang tepat. ${q.explanation}",
                fontSize = 12.sp,
                color = if (chosenAnswer == q.correctIndex) p.success else p.warning,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    // Glosarium 12 PID
    Text("📖 Glosarium Parameter EFI", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
    val sortedGlossary = remember(initialHighlightedPid) {
        if (initialHighlightedPid == null) LearnCatalog.glossary
        else LearnCatalog.glossary.sortedByDescending { it.pid == initialHighlightedPid }
    }
    sortedGlossary.forEach { item ->
        val highlighted = item.pid == initialHighlightedPid
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(item.title, fontSize = 14.5.sp, fontWeight = FontWeight.Black, color = if (highlighted) p.accent else p.textPrimary)
                if (highlighted) NeuBadge("DARI HASIL", p.accent)
            }
            Spacer(Modifier.height(4.dp))
            Text(item.meaning, fontSize = 12.5.sp, color = p.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text("Normal: ${item.normalRange}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = p.success)
            Text("Penyimpangan: ${item.deviationCauses}", fontSize = 11.5.sp, color = p.textSecondary)
            Text("Contoh Lapangan: ${item.fieldExample}", fontSize = 11.5.sp, color = p.accentSecondary)
        }
    }
}
