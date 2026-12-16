package com.smartscanning.efi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.DiagnosticFinding
import com.smartscanning.efi.core.model.EngineSystem
import com.smartscanning.efi.core.model.Severity
import com.smartscanning.efi.core.model.VerificationStatus
import com.smartscanning.efi.data.db.FullDiagnosticSession
import com.smartscanning.efi.ui.components.AnalogHealthGauge
import com.smartscanning.efi.ui.components.EkgMonitorPanel
import com.smartscanning.efi.ui.components.EngineFlowDiagram
import com.smartscanning.efi.ui.components.LedColor
import com.smartscanning.efi.ui.components.MedicalFolderCard
import com.smartscanning.efi.ui.components.RpmVsSecondaryChart
import com.smartscanning.efi.ui.components.SeverityStamp
import com.smartscanning.efi.ui.components.SkeuoPhysicalButton
import com.smartscanning.efi.ui.components.StatusLed
import com.smartscanning.efi.ui.components.StethoscopeMedallion
import com.smartscanning.efi.ui.components.SystemRadarChart
import com.smartscanning.efi.ui.theme.LocalSkeuoPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Layar 7 PRD: Hasil Analisa — Gauge Skor, Stempel, Radar 5 Sistem, Diagram Jalur Mesin,
 * Grafik RPM vs MAF/MAP/STFT, Kartu Temuan, Resep Tindakan (checklist), Dasar Logika, Keterbatasan.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResultScreen(
    session: FullDiagnosticSession?,
    aiStatusBanner: String,
    isAnalyzing: Boolean,
    onOpenFindingDetail: (DiagnosticFinding) -> Unit,
    onOpenGlossaryForPid: (CanonicalPid) -> Unit,
    onOpenVerify: () -> Unit,
    onReanalyzeWithAi: () -> Unit,
    onBackToHome: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    if (session == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Belum ada hasil pemeriksaan aktif.", fontWeight = FontWeight.Bold, color = p.foreground)
            Spacer(Modifier.height(12.dp))
            SkeuoPhysicalButton("Kembali ke Beranda", onClick = onBackToHome)
        }
        return
    }

    val scroll = rememberScrollState()
    val eval = session.evaluation
    val score = session.healthScore
    val report = session.report
    val topFinding = eval.findings.firstOrNull()
    val suspectSystems = eval.findings
        .filter { it.severity != Severity.INFO }
        .map { it.system }
        .toSet()

    val stampColor = when (topFinding?.severity) {
        Severity.KRITIS -> p.danger
        Severity.PERINGATAN -> p.warning
        else -> p.ok
    }
    val stampText = topFinding?.severity?.label ?: "NORMAL"

    var selectedChartPid by remember(session.id) {
        mutableStateOf(
            when {
                session.basket.dynamicSamples.any { it.pid == CanonicalPid.MAF } -> CanonicalPid.MAF
                session.basket.dynamicSamples.any { it.pid == CanonicalPid.MAP } -> CanonicalPid.MAP
                else -> CanonicalPid.STFT
            }
        )
    }

    // State checklist lokal untuk Resep Tindakan
    var checkedSteps by remember(session.id) { mutableStateOf(setOf<Int>()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                StethoscopeMedallion(size = 42.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Hasil Pemeriksaan", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)
                    val dtcTag = if (session.basket.dtcs.isEmpty()) "0 DTC" else session.basket.dtcs.joinToString { it.code }
                    Text("${session.vehicleLabel} • $dtcTag", fontSize = 12.sp, color = p.muted)
                }
            }
            StatusLed(
                ledColor = when (topFinding?.severity) {
                    Severity.KRITIS -> LedColor.RED
                    Severity.PERINGATAN -> LedColor.AMBER
                    else -> LedColor.GREEN
                },
                size = 14.dp,
                blink = topFinding?.severity == Severity.KRITIS
            )
        }

        // Banner sumber laporan (AI Gemini vs Template Offline)
        if (aiStatusBanner.isNotBlank()) {
            Text(
                text = "Sumber: ${if (report.source == "GEMINI_AI") "Gemini AI Formal" else "Rule Engine Lokal (Offline)"} — $aiStatusBanner",
                fontSize = 11.5.sp,
                color = p.muted
            )
        }

        // Kartu Diagnosa Utama + Gauge + Stempel
        MedicalFolderCard(tabTitle = "Diagnosa", stitched = true) {
            Box(modifier = Modifier.fillMaxWidth()) {
                SeverityStamp(
                    label = stampText,
                    color = stampColor,
                    modifier = Modifier.align(Alignment.TopEnd)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnalogHealthGauge(score = score.totalScore, size = 142.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = topFinding?.title ?: "Tidak Ada Anomali Kritis",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = stampColor
                        )
                        Text(
                            text = "Keluhan: ${session.basket.complaintCategory.shortLabel}",
                            fontSize = 11.5.sp,
                            color = p.muted
                        )
                        if (topFinding != null) {
                            Text(
                                text = "Keyakinan ${(topFinding.confidence * 100).roundToInt()}% • Aturan ${topFinding.ruleCode}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.foreground
                            )
                        }
                        if (score.cappedByCritical) {
                            Text(
                                text = "Skor dibatasi ≤ 59 karena terdapat temuan KRITIS.",
                                fontSize = 10.5.sp,
                                color = p.danger
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = report.kesimpulan,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = p.foreground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${score.disclaimer} (${score.formulaVersion} • ${report.ruleEngineVersion})",
                fontSize = 10.5.sp,
                color = p.muted
            )
        }

        // FR-61: Radar 5 Sistem Mesin
        EkgMonitorPanel(title = "Peta Kesehatan 5 Sistem", rightTag = "● EFI") {
            SystemRadarChart(details = score.systemDetails)
        }

        // FR-62: Diagram Jalur Mesin Interaktif
        EkgMonitorPanel(
            title = "Jalur Mesin",
            rightTag = if (suspectSystems.isEmpty()) "NORMAL" else "CURIGA: ${suspectSystems.joinToString { it.label.uppercase() }}"
        ) {
            EngineFlowDiagram(
                suspectSystems = suspectSystems,
                onNodeClicked = { clickedSys ->
                    val matching = eval.findings.firstOrNull { it.system == clickedSys } ?: eval.findings.firstOrNull()
                    if (matching != null) {
                        onOpenFindingDetail(matching)
                    } else {
                        val defaultPid = when (clickedSys) {
                            EngineSystem.UDARA -> CanonicalPid.MAF
                            EngineSystem.BBM -> CanonicalPid.STFT
                            EngineSystem.PENGAPIAN -> CanonicalPid.IGNITION_ADVANCE
                            EngineSystem.PENDINGIN -> CanonicalPid.ECT
                            EngineSystem.LISTRIK -> CanonicalPid.BATTERY_VOLTAGE
                        }
                        onOpenGlossaryForPid(defaultPid)
                    }
                }
            )
        }

        // FR-63: Grafik Pantau Gerak (RPM vs MAF/MAP/STFT)
        EkgMonitorPanel(title = "Pantau Gerak • RPM vs ${selectedChartPid.name}", rightTag = "10 DTK") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(CanonicalPid.MAF, CanonicalPid.MAP, CanonicalPid.STFT, CanonicalPid.LTFT).forEach { pid ->
                    val sel = pid == selectedChartPid
                    Text(
                        text = pid.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) p.monitorBgBottom else p.monitorText,
                        modifier = Modifier
                            .background(if (sel) p.monitorLine else p.monitorBgBottom, RoundedCornerShape(6.dp))
                            .border(1.dp, p.monitorLine.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .clickable { selectedChartPid = pid }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            RpmVsSecondaryChart(
                dynamicSamples = session.basket.dynamicSamples,
                secondaryPid = selectedChartPid,
                hasAnomaly = eval.findings.any { it.ruleCode == "R1" || it.ruleCode == "R2" }
            )
        }

        // Daftar Temuan Rule Engine (Bisa diklik -> Layar 8 "Kenapa?")
        if (eval.findings.isNotEmpty()) {
            MedicalFolderCard(tabTitle = "Temuan Anomali (${eval.findings.size})") {
                eval.findings.forEachIndexed { idx, f ->
                    if (idx > 0) Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, p.edge, RoundedCornerShape(10.dp))
                            .clickable { onOpenFindingDetail(f) }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "[${f.ruleCode}] ${f.title}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (f.severity == Severity.KRITIS) p.danger else p.foreground,
                                modifier = Modifier.weight(1f)
                            )
                            Text("Kenapa? →", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, color = p.accent)
                        }
                        Text(f.evidence, fontSize = 12.sp, color = p.muted)
                    }
                }
            }
        }

        // Resep Tindakan (Checklist Prosedur Pemeriksaan Fisik)
        MedicalFolderCard(tabTitle = "Resep Tindakan (Urutan Cek Fisik)") {
            report.prosedurPemeriksaan.forEachIndexed { idx, stepText ->
                val done = idx in checkedSteps
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            checkedSteps = if (done) checkedSteps - idx else checkedSteps + idx
                        }
                        .padding(vertical = 6.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .background(if (done) p.ok else p.paperBottom, RoundedCornerShape(5.dp))
                            .border(1.5.dp, if (done) p.ok else p.edge, RoundedCornerShape(5.dp))
                    ) {
                        if (done) Text("✓", fontSize = 13.sp, fontWeight = FontWeight.Black, color = p.onAccent)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${idx + 1}. $stepText",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = if (done) p.muted else p.foreground
                    )
                }
            }
        }

        // Dasar Logika & Keterbatasan Data
        MedicalFolderCard(tabTitle = "Dasar Logika & Keterbatasan") {
            Text(report.dasarLogika, fontSize = 12.5.sp, lineHeight = 18.sp, color = p.foreground)
            if (report.keterbatasan.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Keterbatasan & Catatan Data:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.warning)
                report.keterbatasan.forEach { note ->
                    Text("• $note", fontSize = 12.sp, color = p.muted)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(report.disclaimer, fontSize = 11.sp, color = p.muted)
        }

        // Status Verifikasi & Tombol Aksi
        if (session.verification.status != VerificationStatus.BELUM) {
            MedicalFolderCard(tabTitle = "Verifikasi Bengkel Tercatat") {
                Text(
                    text = "Status: ${session.verification.status.label}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.ok
                )
                if (session.verification.actualDamage.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Kerusakan Aktual: ${session.verification.actualDamage}", fontSize = 12.5.sp, color = p.foreground)
                }
            }
        }

        SkeuoPhysicalButton(
            text = if (session.verification.status == VerificationStatus.BELUM) "Catat Hasil Bongkar Aktual" else "Perbarui Hasil Bongkar",
            leadingIcon = "✅",
            onClick = onOpenVerify
        )

        SkeuoPhysicalButton(
            text = if (isAnalyzing) "Menghubungi Gemini..." else "Analisis Ulang dengan Gemini AI",
            leadingIcon = "✨",
            secondary = true,
            enabled = !isAnalyzing,
            onClick = onReanalyzeWithAi
        )

        Spacer(Modifier.height(14.dp))
    }
}

/**
 * Layar 8 PRD: Detail Temuan ("Kenapa?") + Tautan langsung ke Glosarium PID.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindingDetailScreen(
    finding: DiagnosticFinding?,
    onOpenGlossaryPid: (CanonicalPid) -> Unit,
    onBack: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Penjelasan Logika (\"Kenapa?\")", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)

        if (finding == null) {
            MedicalFolderCard { Text("Tidak ada temuan dipilih.", color = p.muted) }
        } else {
            MedicalFolderCard(tabTitle = "Aturan ${finding.ruleCode} • Sistem ${finding.system.label}", stitched = true) {
                Text(finding.title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Tingkat: ${finding.severity.label} • Keyakinan: ${(finding.confidence * 100).roundToInt()}%",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.accent
                )
                Spacer(Modifier.height(10.dp))
                Text("Bukti Data yang Memicu:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted)
                Text(finding.evidence, fontSize = 13.sp, color = p.foreground)
                Spacer(Modifier.height(10.dp))
                Text("Dasar Teori Teknik Mesin EFI:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted)
                Text(finding.logicBasis, fontSize = 13.sp, lineHeight = 19.sp, color = p.foreground)
            }

            MedicalFolderCard(tabTitle = "Prosedur Pengecekan Fisik") {
                finding.physicalChecks.forEachIndexed { idx, step ->
                    Text("${idx + 1}. $step", fontSize = 12.5.sp, lineHeight = 18.sp, color = p.foreground)
                    Spacer(Modifier.height(6.dp))
                }
            }

            if (finding.relatedPids.isNotEmpty()) {
                MedicalFolderCard(tabTitle = "Pelajari Parameter Terkait di Glosarium") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        finding.relatedPids.forEach { pid ->
                            Text(
                                text = "📖 ${pid.displayName}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.accent,
                                modifier = Modifier
                                    .border(1.dp, p.accent, RoundedCornerShape(8.dp))
                                    .clickable { onOpenGlossaryPid(pid) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        SkeuoPhysicalButton("Kembali ke Hasil", secondary = true, onClick = onBack)
    }
}

/**
 * Layar 9 PRD: Verifikasi Hasil Pembongkaran Aktual (FR-72).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerificationScreen(
    session: FullDiagnosticSession?,
    onSaveVerification: (Long, VerificationStatus, String, String, String?) -> Unit,
    onBack: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    if (session == null) {
        onBack()
        return
    }

    var status by remember(session.id) {
        mutableStateOf(
            if (session.verification.status == VerificationStatus.BELUM) VerificationStatus.SESUAI
            else session.verification.status
        )
    }
    var actualDamage by remember(session.id) { mutableStateOf(session.verification.actualDamage) }
    var notes by remember(session.id) { mutableStateOf(session.verification.notes) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Verifikasi Hasil Pembongkaran", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)

        MedicalFolderCard(tabTitle = session.vehicleLabel, stitched = true) {
            Text(
                text = "Saran Utama Sistem: ${session.evaluation.findings.firstOrNull()?.title ?: "Tidak ada anomali kritis"}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = p.foreground
            )
            Spacer(Modifier.height(12.dp))
            Text("Apakah arah diagnosa sesuai hasil bongkar?", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    VerificationStatus.SESUAI,
                    VerificationStatus.SEBAGIAN,
                    VerificationStatus.TIDAK_SESUAI
                ).forEach { st ->
                    val sel = st == status
                    Text(
                        text = st.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) p.onAccent else p.foreground,
                        modifier = Modifier
                            .background(if (sel) p.accent else p.paperBottom, RoundedCornerShape(10.dp))
                            .border(1.dp, if (sel) p.accent else p.edge, RoundedCornerShape(10.dp))
                            .clickable { status = st }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = actualDamage,
                onValueChange = { actualDamage = it },
                label = { Text("Kerusakan Aktual Setelah Dibongkar") },
                placeholder = { Text("Contoh: Elemen MAF tertutupi daun tipis / selang PCV retak") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Tindakan Perbaikan & Kondisi Akhir (Opsional)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SkeuoPhysicalButton(
            text = "Simpan Verifikasi ke Rekam Medis",
            leadingIcon = "💾",
            onClick = {
                onSaveVerification(session.id, status, actualDamage, notes, session.verification.photoUri)
                onBack()
            }
        )
        SkeuoPhysicalButton("Batal", secondary = true, onClick = onBack)
    }
}

/**
 * Layar 10 PRD: Riwayat (Rekam Medis Mobil) + Filter + Ekspor CSV/JSON (FR-73).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    sessions: List<FullDiagnosticSession>,
    onOpenSession: (FullDiagnosticSession) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    var filterStatus by remember { mutableStateOf<VerificationStatus?>(null) }
    val filtered = remember(sessions, filterStatus) {
        if (filterStatus == null) sessions else sessions.filter { it.verification.status == filterStatus }
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Rekam Medis Bengkel (${sessions.size})", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)

        // Filter chip
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val opts: List<Pair<String, VerificationStatus?>> = listOf(
                "Semua" to null,
                "Menunggu" to VerificationStatus.BELUM,
                "Sesuai" to VerificationStatus.SESUAI,
                "Sebagian" to VerificationStatus.SEBAGIAN,
                "Tidak Sesuai" to VerificationStatus.TIDAK_SESUAI
            )
            opts.forEach { (label, st) ->
                val sel = filterStatus == st
                Text(
                    text = label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (sel) p.onAccent else p.foreground,
                    modifier = Modifier
                        .background(if (sel) p.accent else p.paperBottom, RoundedCornerShape(99.dp))
                        .border(1.dp, if (sel) p.accent else p.edge, RoundedCornerShape(99.dp))
                        .clickable { filterStatus = st }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // Ekspor Arsip & Dataset Riset (FR-73)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SkeuoPhysicalButton("Ekspor CSV", leadingIcon = "📄", secondary = true, onClick = onExportCsv, modifier = Modifier.weight(1f))
            SkeuoPhysicalButton("Ekspor JSON", leadingIcon = "🗂️", secondary = true, onClick = onExportJson, modifier = Modifier.weight(1f))
        }

        if (filtered.isEmpty()) {
            MedicalFolderCard {
                Text("Belum ada rekam medis pada filter ini.", color = p.muted, fontSize = 13.sp)
            }
        } else {
            filtered.forEach { s ->
                MedicalFolderCard(modifier = Modifier.clickable { onOpenSession(s) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.vehicleLabel, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = p.foreground)
                            Text(dateFmt.format(Date(s.createdAtMs)), fontSize = 11.sp, color = p.muted)
                        }
                        Text(
                            text = "Skor ${s.healthScore.totalScore}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            color = if (s.healthScore.totalScore < 50) p.danger else if (s.healthScore.totalScore < 75) p.warning else p.ok
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Keluhan: ${s.basket.complaintCategory.label}",
                        fontSize = 12.sp,
                        color = p.foreground
                    )
                    if (s.verification.actualDamage.isNotBlank()) {
                        Text(
                            text = "Bongkar Aktual: ${s.verification.actualDamage}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.accent
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val led = when (s.verification.status) {
                                VerificationStatus.SESUAI -> LedColor.GREEN
                                VerificationStatus.SEBAGIAN, VerificationStatus.BELUM -> LedColor.AMBER
                                VerificationStatus.TIDAK_SESUAI -> LedColor.RED
                            }
                            StatusLed(led, size = 9.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(s.verification.status.label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = p.muted)
                        }
                        Text(
                            text = "Hapus",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.danger,
                            modifier = Modifier
                                .clickable { onDeleteSession(s.id) }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
