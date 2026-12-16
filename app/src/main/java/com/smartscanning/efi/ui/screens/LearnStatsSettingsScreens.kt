package com.smartscanning.efi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.RuleThresholds
import com.smartscanning.efi.core.model.ThemeMode
import com.smartscanning.efi.data.db.WorkshopAccuracySummary
import com.smartscanning.efi.data.learn.LearnCatalog
import com.smartscanning.efi.data.prefs.AppSettingsState
import com.smartscanning.efi.ui.components.EkgMonitorPanel
import com.smartscanning.efi.ui.components.MedicalFolderCard
import com.smartscanning.efi.ui.components.MiniEkgLine
import com.smartscanning.efi.ui.components.SkeuoPhysicalButton
import com.smartscanning.efi.ui.components.StickyTipNote
import com.smartscanning.efi.ui.theme.LocalSkeuoPalette

/**
 * Layar 11 PRD: Mode Belajar — Tips Harian, Glosarium 12 PID Interaktif, Mini-Kuis EFI (FR-64).
 */
@Composable
fun LearnScreen(initialHighlightedPid: CanonicalPid? = null) {
    val p = LocalSkeuoPalette.current
    var activeTab by remember(initialHighlightedPid) {
        mutableIntStateOf(if (initialHighlightedPid != null) 1 else 0)
    }
    var searchQuery by remember { mutableStateOf("") }
    var expandedPid by remember(initialHighlightedPid) { mutableStateOf(initialHighlightedPid) }

    // State kuis
    var quizIdx by remember { mutableIntStateOf(0) }
    var selectedOpt by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Mode Belajar Diagnostik EFI", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)

        // Tab pemilih
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("Tips", "Glosarium PID", "Mini-Kuis").forEachIndexed { i, title ->
                val sel = i == activeTab
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (sel) p.onAccent else p.foreground,
                    modifier = Modifier
                        .weight(1f)
                        .background(if (sel) p.accent else p.paperBottom, RoundedCornerShape(10.dp))
                        .border(1.dp, if (sel) p.accent else p.edge, RoundedCornerShape(10.dp))
                        .clickable { activeTab = i }
                        .padding(vertical = 10.dp, horizontal = 8.dp)
                )
            }
        }

        when (activeTab) {
            0 -> {
                LearnCatalog.dailyTips.forEach { tip ->
                    StickyTipNote(title = "${tip.title} [${tip.tag}]", body = tip.body)
                }
            }
            1 -> {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Cari parameter (MAF, STFT, ECT, O2...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val items = LearnCatalog.glossary.filter {
                    searchQuery.isBlank() ||
                        it.title.contains(searchQuery, ignoreCase = true) ||
                        it.meaning.contains(searchQuery, ignoreCase = true)
                }
                items.forEach { item ->
                    val expanded = expandedPid == item.pid
                    MedicalFolderCard(
                        tabTitle = item.pid.system.label,
                        modifier = Modifier.clickable { expandedPid = if (expanded) null else item.pid }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)
                            Text(if (expanded) "▲" else "▼", color = p.accent, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(item.meaning, fontSize = 12.5.sp, color = p.muted)
                        if (expanded) {
                            Spacer(Modifier.height(8.dp))
                            Text("Rentang Normal EFI:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.ok)
                            Text(item.normalRange, fontSize = 12.sp, color = p.foreground)
                            Spacer(Modifier.height(6.dp))
                            Text("Penyebab Menyimpang:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.warning)
                            Text(item.deviationCauses, fontSize = 12.sp, color = p.foreground)
                            Spacer(Modifier.height(6.dp))
                            Text("Contoh Kasus Lapangan:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
                            Text(item.fieldExample, fontSize = 12.sp, color = p.foreground)
                        }
                    }
                }
            }
            2 -> {
                val q = LearnCatalog.quizzes[quizIdx % LearnCatalog.quizzes.size]
                MedicalFolderCard(tabTitle = "Soal ${quizIdx + 1} / ${LearnCatalog.quizzes.size}", stitched = true) {
                    Text(q.question, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp, color = p.foreground)
                    Spacer(Modifier.height(12.dp))
                    q.options.forEachIndexed { idx, opt ->
                        val isPicked = selectedOpt == idx
                        val isRight = idx == q.correctIndex
                        val bgColor = when {
                            selectedOpt == null -> p.paperBottom
                            isRight -> p.ok.copy(alpha = 0.22f)
                            isPicked && !isRight -> p.danger.copy(alpha = 0.22f)
                            else -> p.paperBottom
                        }
                        Text(
                            text = "${('A' + idx)}. $opt",
                            fontSize = 12.5.sp,
                            fontWeight = if (isPicked || (selectedOpt != null && isRight)) FontWeight.Bold else FontWeight.Normal,
                            color = p.foreground,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(bgColor, RoundedCornerShape(10.dp))
                                .border(1.dp, if (isPicked) p.accent else p.edge, RoundedCornerShape(10.dp))
                                .clickable { selectedOpt = idx }
                                .padding(12.dp)
                        )
                    }
                    if (selectedOpt != null) {
                        Spacer(Modifier.height(10.dp))
                        val benar = selectedOpt == q.correctIndex
                        Text(
                            text = if (benar) "✓ Jawaban Tepat!" else "✕ Kurang Tepat",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (benar) p.ok else p.danger
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(q.explanation, fontSize = 12.5.sp, lineHeight = 18.sp, color = p.foreground)
                        Spacer(Modifier.height(10.dp))
                        SkeuoPhysicalButton("Soal Berikutnya →", secondary = true, onClick = {
                            quizIdx = (quizIdx + 1) % LearnCatalog.quizzes.size
                            selectedOpt = null
                        })
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Layar 12 PRD: Statistik Akurasi Bengkel (FR-65).
 */
@Composable
fun AccuracyStatsScreen(
    accuracy: WorkshopAccuracySummary,
    onBack: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Statistik Akurasi Bengkel", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)

        EkgMonitorPanel(title = "Indeks Akurasi Keseluruhan", rightTag = "TARGET v1.0 ≥ 70%") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (accuracy.totalVerified > 0) "${accuracy.overallAccuracyPct}%" else "--%",
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    color = p.monitorLine
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text("Sesuai penuh: ${accuracy.matchedCount}", fontSize = 12.sp, color = p.monitorLine)
                    Text("Sesuai sebagian: ${accuracy.partialCount}", fontSize = 12.sp, color = p.monitorText)
                    Text("Tidak sesuai: ${accuracy.mismatchCount}", fontSize = 12.sp, color = p.monitorText)
                }
            }
            Spacer(Modifier.height(6.dp))
            MiniEkgLine()
        }

        MedicalFolderCard(tabTitle = "Akurasi per Kategori Keluhan") {
            if (accuracy.byCategory.isEmpty()) {
                Text(
                    text = "Belum ada kasus yang diverifikasi hasil bongkarnya. Lakukan verifikasi pada layar Hasil Analisa agar statistik bengkel mulai terisi.",
                    fontSize = 12.5.sp,
                    color = p.muted
                )
            } else {
                accuracy.byCategory.forEach { stat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stat.category.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.foreground)
                            Text("${stat.matchedCount} sesuai, ${stat.partialCount} sebagian dari ${stat.totalVerified} kasus", fontSize = 11.5.sp, color = p.muted)
                        }
                        Text("${stat.accuracyPct}%", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.accent)
                    }
                }
            }
        }

        SkeuoPhysicalButton("Kembali", secondary = true, onClick = onBack)
    }
}

/**
 * Layar 13 PRD: Pengaturan — API Key Gemini (terenkripsi), Tema 3 Mode, Suara/Haptic, Animasi, Ambang Aturan (FR-02).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettingsState,
    onSetTheme: (ThemeMode) -> Unit,
    onSetSound: (Boolean) -> Unit,
    onSetHaptic: (Boolean) -> Unit,
    onSetAnimation: (AnimationLevel) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSetModel: (String) -> Unit,
    onSetAllowlist: (String) -> Unit,
    onUpdateThresholds: (RuleThresholds) -> Unit,
    onResetThresholds: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    var apiKeyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var modelInput by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var allowlistInput by remember(settings.diagzonePackageAllowlist) { mutableStateOf(settings.diagzonePackageAllowlist) }

    var leanLimit by remember(settings.thresholds) { mutableStateOf(settings.thresholds.fuelTrimLeanLimitPct.toString()) }
    var mafStuckMax by remember(settings.thresholds) { mutableStateOf(settings.thresholds.mafStuckDeltaMax.toString()) }
    var opTempMin by remember(settings.thresholds) { mutableStateOf(settings.thresholds.operatingTempMinC.toString()) }
    var overheatMin by remember(settings.thresholds) { mutableStateOf(settings.thresholds.overheatMinC.toString()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Pengaturan Aplikasi", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)

        // Tema 3 Mode (FR-02, NFR-11: ganti tanpa restart!)
        MedicalFolderCard(tabTitle = "Tema Tampilan (Skeuomorphism)") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    val sel = mode == settings.themeMode
                    Text(
                        text = mode.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) p.onAccent else p.foreground,
                        modifier = Modifier
                            .background(if (sel) p.accent else p.paperBottom, RoundedCornerShape(10.dp))
                            .border(1.dp, if (sel) p.accent else p.edge, RoundedCornerShape(10.dp))
                            .clickable { onSetTheme(mode) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Efek Suara Halus", fontSize = 13.sp, color = p.foreground)
                Switch(checked = settings.soundEnabled, onCheckedChange = onSetSound)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Umpan Balik Getar (Haptic)", fontSize = 13.sp, color = p.foreground)
                Switch(checked = settings.hapticEnabled, onCheckedChange = onSetHaptic)
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Kekuatan Animasi", fontSize = 13.sp, color = p.foreground)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnimationLevel.entries.forEach { lvl ->
                        val sel = lvl == settings.animationLevel
                        Text(
                            text = lvl.label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) p.onAccent else p.foreground,
                            modifier = Modifier
                                .background(if (sel) p.accent else p.paperBottom, RoundedCornerShape(8.dp))
                                .border(1.dp, if (sel) p.accent else p.edge, RoundedCornerShape(8.dp))
                                .clickable { onSetAnimation(lvl) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Kunci API Gemini (Terenkripsi — NFR-04)
        MedicalFolderCard(tabTitle = "Lapisan AI — Google Gemini API") {
            Text(
                text = "Kunci API disimpan terenkripsi (AES-256) hanya di HP ini. Hanya data teknis anonim yang dikirim; plat nomor & VIN tidak pernah dikirim.",
                fontSize = 11.5.sp,
                color = p.muted
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text("Gemini API Key (Google AI Studio)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = modelInput,
                onValueChange = { modelInput = it },
                label = { Text("Model Gemini (default: gemini-4-hydrogen)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            SkeuoPhysicalButton(
                text = "Simpan Pengaturan AI",
                leadingIcon = "🔐",
                secondary = true,
                onClick = {
                    onSaveApiKey(apiKeyInput)
                    onSetModel(modelInput)
                }
            )
        }

        // Kalibrasi Ambang Aturan EFI (FR-02, R2)
        MedicalFolderCard(tabTitle = "Kalibrasi Ambang Aturan EFI") {
            Text(
                text = "Nilai bawaan adalah hipotesis awal EFI. Sesuaikan dengan hasil uji lapangan di bengkelmu.",
                fontSize = 11.5.sp,
                color = p.muted
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = leanLimit,
                    onValueChange = { leanLimit = it },
                    label = { Text("Batas Trim ±(%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = mafStuckMax,
                    onValueChange = { mafStuckMax = it },
                    label = { Text("ΔMAF Beku (g/s)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = opTempMin,
                    onValueChange = { opTempMin = it },
                    label = { Text("Suhu Kerja (°C)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = overheatMin,
                    onValueChange = { overheatMin = it },
                    label = { Text("Overheat (°C)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SkeuoPhysicalButton(
                    text = "Simpan Ambang",
                    secondary = true,
                    onClick = {
                        val lean = leanLimit.toDoubleOrNull() ?: settings.thresholds.fuelTrimLeanLimitPct
                        val maf = mafStuckMax.toDoubleOrNull() ?: settings.thresholds.mafStuckDeltaMax
                        val op = opTempMin.toDoubleOrNull() ?: settings.thresholds.operatingTempMinC
                        val oh = overheatMin.toDoubleOrNull() ?: settings.thresholds.overheatMinC
                        onUpdateThresholds(
                            settings.thresholds.copy(
                                version = "custom-${System.currentTimeMillis() / 1000}",
                                fuelTrimLeanLimitPct = lean,
                                fuelTrimRichLimitPct = -kotlin.math.abs(lean),
                                mafStuckDeltaMax = maf,
                                operatingTempMinC = op,
                                overheatMinC = oh
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
                SkeuoPhysicalButton(
                    text = "Reset Bawaan",
                    secondary = true,
                    onClick = onResetThresholds,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Privasi Allowlist Paket Scanner (NFR-05) & Uji Fase 0
        MedicalFolderCard(tabTitle = "Allowlist Paket Scanner & Fase 0") {
            OutlinedTextField(
                value = allowlistInput,
                onValueChange = { allowlistInput = it },
                label = { Text("Prefix Paket Diizinkan (pisahkan koma)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SkeuoPhysicalButton(
                    text = "Simpan Allowlist",
                    secondary = true,
                    onClick = { onSetAllowlist(allowlistInput) },
                    modifier = Modifier.weight(1f)
                )
                SkeuoPhysicalButton(
                    text = "Izin & Fase 0",
                    secondary = true,
                    onClick = onOpenPermissions,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))
    }
}
