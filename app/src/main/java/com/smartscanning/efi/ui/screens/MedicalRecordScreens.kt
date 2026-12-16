package com.smartscanning.efi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CostTier
import com.smartscanning.efi.core.model.DiagnosticFinding
import com.smartscanning.efi.core.model.DrivingRiskLevel
import com.smartscanning.efi.core.model.EngineSystem
import com.smartscanning.efi.core.model.Severity
import com.smartscanning.efi.core.model.VerificationStatus
import com.smartscanning.efi.data.db.FullDiagnosticSession
import com.smartscanning.efi.data.db.SimilarCaseMemory
import com.smartscanning.efi.ui.components.AnalogHealthGauge
import com.smartscanning.efi.ui.components.EngineFlowDiagram
import com.smartscanning.efi.ui.components.NeuBadge
import com.smartscanning.efi.ui.components.NeuButton
import com.smartscanning.efi.ui.components.NeuCard
import com.smartscanning.efi.ui.components.NeuChip
import com.smartscanning.efi.ui.components.NeuInsetPanel
import com.smartscanning.efi.ui.components.RpmVsSecondaryChart
import com.smartscanning.efi.ui.components.SystemRadarChart
import com.smartscanning.efi.ui.theme.LocalNeuPalette

@Composable
fun ResultScreen(
    session: FullDiagnosticSession?,
    beforePair: FullDiagnosticSession?,
    similarCases: List<SimilarCaseMemory>,
    aiStatusBanner: String,
    isAnalyzing: Boolean,
    onOpenFindingDetail: (DiagnosticFinding) -> Unit,
    onOpenGlossaryForPid: (CanonicalPid) -> Unit,
    onShareWhatsappPng: (FullDiagnosticSession, FullDiagnosticSession?) -> Unit,
    onExportPdf: (FullDiagnosticSession, FullDiagnosticSession?) -> Unit,
    onStartAfterServiceScan: (FullDiagnosticSession) -> Unit,
    onOpenVerify: () -> Unit,
    onReanalyzeWithAi: () -> Unit,
    onBackToHome: () -> Unit
) {
    val p = LocalNeuPalette.current
    if (session == null) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Belum ada Rekam Medis aktif.", fontWeight = FontWeight.Bold, color = p.textPrimary)
                Spacer(Modifier.height(12.dp))
                NeuButton("Kembali ke Beranda", onClick = onBackToHome)
            }
        }
        return
    }

    val riskColor = when (session.report.risikoBerkendara) {
        DrivingRiskLevel.AMAN_SEMENTARA -> p.success
        DrivingRiskLevel.SEGERA_PERIKSA -> p.warning
        DrivingRiskLevel.JANGAN_DIPAKAI -> p.danger
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Kartu Hero Skor Kesehatan & Risiko Berkendara
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    NeuBadge(session.sessionRole.label, p.accent)
                    Spacer(Modifier.height(4.dp))
                    Text(session.vehicleLabel, fontSize = 17.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
                    Text("${session.basket.vehicle.displacementCc} cc • ${session.basket.dtcs.size} DTC • ${session.evaluation.ruleEngineVersion}", fontSize = 11.5.sp, color = p.textSecondary)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AnalogHealthGauge(score = session.healthScore.totalScore, size = 148.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeuBadge(session.report.risikoBerkendara.shortLabel, riskColor)
                    Text(
                        text = session.report.ringkasanPelanggan.ifBlank { session.report.kesimpulan },
                        fontSize = 12.sp,
                        color = p.textPrimary
                    )
                    session.basket.peakVePercent?.let { ve ->
                        NeuBadge("Peak VE: %.1f%%".format(ve), if (ve < 70.0) p.danger else p.accentSecondary)
                    }
                    session.basket.minCrankingVoltageV?.let { v ->
                        NeuBadge("Crank Min: %.2fV".format(v), if (v < 9.6) p.warning else p.success)
                    }
                }
            }
            if (aiStatusBanner.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                NeuInsetPanel(contentPadding = PaddingValues(9.dp)) {
                    Text(aiStatusBanner, fontSize = 11.sp, color = p.textSecondary)
                }
            }
        }

        // 2. Kartu Perbandingan Before vs After Servis (bila berpasangan!)
        if (beforePair != null) {
            val delta = session.healthScore.totalScore - beforePair.healthScore.totalScore
            val deltaColor = if (delta >= 0) p.success else p.danger
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("📈 Perbandingan Before → After Servis", fontSize = 14.5.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
                    NeuBadge(if (delta >= 0) "+$delta POIN" else "$delta POIN", deltaColor)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricWell("Skor Sebelum", "${beforePair.healthScore.totalScore}/100", Modifier.weight(1f))
                    MetricWell("Skor Sesudah", "${session.healthScore.totalScore}/100", Modifier.weight(1f))
                    MetricWell("DTC", "${beforePair.basket.dtcs.size} → ${session.basket.dtcs.size}", Modifier.weight(1f))
                }
            }
        }

        // 3. Tombol Aksi Utama Bengkel (Share WA + PDF + Scan Sesudah Servis + Verifikasi)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeuButton(
                text = "Kirim Kartu WA",
                icon = "📲",
                primary = true,
                onClick = { onShareWhatsappPng(session, beforePair) },
                modifier = Modifier.weight(1f)
            )
            NeuButton(
                text = "Ekspor PDF",
                icon = "📄",
                onClick = { onExportPdf(session, beforePair) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeuButton(
                text = "Scan After Servis",
                icon = "🔄",
                onClick = { onStartAfterServiceScan(session) },
                modifier = Modifier.weight(1f)
            )
            NeuButton(
                text = "Verifikasi Bongkar",
                icon = "✅",
                onClick = onOpenVerify,
                modifier = Modifier.weight(1f)
            )
        }

        // 4. Kartu Memori Bengkel (FR-51)
        if (similarCases.isNotEmpty()) {
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                Text("🧠 Memori Pengalaman Bengkel Anda", fontSize = 14.sp, fontWeight = FontWeight.Black, color = p.accentSecondary)
                Spacer(Modifier.height(6.dp))
                similarCases.forEach { mem ->
                    NeuInsetPanel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Text(
                            text = "${mem.count}x kasus serupa (${mem.matchReason}) pada ${mem.vehicleLabel} terbukti: ${mem.actualDamage}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.textPrimary
                        )
                    }
                }
            }
        }

        // 5. Urutan Pengecekan Hemat Biaya (Rp 0 -> Mahal) — Killer Feature #5!
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Text("💰 Urutan Pengecekan (Rp 0 → Paling Mahal)", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
            Text("Mencegah salah ganti sensor mahal sebelum uji fisik termurah dilakukan.", fontSize = 11.5.sp, color = p.textSecondary)
            Spacer(Modifier.height(10.dp))
            session.report.checklistBiaya.forEach { chk ->
                val tierColor = when (chk.tier) {
                    CostTier.RP_0_VISUAL -> p.success
                    CostTier.MURAH -> p.accent
                    CostTier.MENENGAH -> p.warning
                    CostTier.MAHAL -> p.danger
                }
                NeuInsetPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentPadding = PaddingValues(11.dp)
                ) {
                    NeuBadge(chk.tier.label, tierColor)
                    Spacer(Modifier.height(5.dp))
                    Text(chk.step, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = p.textPrimary)
                    if (chk.reason.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(chk.reason, fontSize = 11.sp, color = p.textSecondary)
                    }
                }
            }
        }

        // 6. Diagram Jalur Mesin Interaktif & Radar 5 Sistem
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Text("Diagram Aliran Mesin & Radar 5 Sistem", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
            Spacer(Modifier.height(10.dp))
            val suspectSystems = session.evaluation.findings.filter { it.severity != Severity.INFO }.map { it.system }.toSet()
            EngineFlowDiagram(
                suspectSystems = suspectSystems,
                onNodeClicked = { sys ->
                    val targetPid = when (sys) {
                        EngineSystem.UDARA -> CanonicalPid.MAF
                        EngineSystem.BBM -> CanonicalPid.STFT
                        EngineSystem.PENGAPIAN -> CanonicalPid.IGNITION_ADVANCE
                        EngineSystem.PENDINGIN -> CanonicalPid.ECT
                        EngineSystem.LISTRIK -> CanonicalPid.BATTERY_VOLTAGE
                    }
                    onOpenGlossaryForPid(targetPid)
                }
            )
            Spacer(Modifier.height(14.dp))
            SystemRadarChart(details = session.healthScore.systemDetails)
        }

        // 7. Grafik Pantau Gerak (bila ada sampel dinamis)
        if (session.basket.dynamicSamples.isNotEmpty()) {
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                val secPid = when {
                    session.basket.dynamicSamples.any { it.pid == CanonicalPid.MAF } -> CanonicalPid.MAF
                    session.basket.dynamicSamples.any { it.pid == CanonicalPid.STFT } -> CanonicalPid.STFT
                    else -> CanonicalPid.MAP
                }
                Text("Grafik Uji Dinamis (RPM vs ${secPid.name})", fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                Spacer(Modifier.height(8.dp))
                RpmVsSecondaryChart(
                    dynamicSamples = session.basket.dynamicSamples,
                    secondaryPid = secPid,
                    hasAnomaly = session.evaluation.findings.any { it.severity != Severity.INFO }
                )
            }
        }

        // 8. Daftar Temuan Aturan R1–R10
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Text("Temuan Otak Diagnosa EFI (${session.evaluation.findings.size})", fontSize = 15.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
            Spacer(Modifier.height(8.dp))
            if (session.evaluation.findings.isEmpty()) {
                Text("✓ Tidak ditemukan pelanggaran ambang batas pada 10 aturan EFI.", fontSize = 13.sp, color = p.success, fontWeight = FontWeight.Bold)
            } else {
                session.evaluation.findings.forEach { f ->
                    val sevColor = when (f.severity) {
                        Severity.KRITIS -> p.danger
                        Severity.PERINGATAN -> p.warning
                        Severity.INFO -> p.accentSecondary
                    }
                    NeuInsetPanel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onOpenFindingDetail(f) },
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NeuBadge("${f.ruleCode} • ${f.severity.label}", sevColor)
                            Text("${(f.confidence * 100).toInt()}% yakin →", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = p.accent)
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(f.title, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
                        Spacer(Modifier.height(3.dp))
                        Text(f.evidence, fontSize = 12.sp, color = p.textSecondary)
                    }
                }
            }
        }

        // 9. Kesimpulan Teknis & Tombol Perkaya AI
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Text("Kesimpulan & Dasar Logika", fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text(session.report.kesimpulan, fontSize = 12.5.sp, color = p.textPrimary)
            Spacer(Modifier.height(8.dp))
            Text(session.report.dasarLogika, fontSize = 12.sp, color = p.textSecondary)
            Spacer(Modifier.height(10.dp))
            NeuButton(
                text = if (isAnalyzing) "Menghubungi Gemini AI..." else "Perkaya Narasi dengan Gemini AI",
                icon = "✨",
                enabled = !isAnalyzing,
                onClick = onReanalyzeWithAi,
                modifier = Modifier.fillMaxWidth()
            )
        }

        NeuButton(text = "Kembali ke Beranda", onClick = onBackToHome, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
fun FindingDetailScreen(
    finding: DiagnosticFinding?,
    onOpenGlossaryPid: (CanonicalPid) -> Unit,
    onBack: () -> Unit
) {
    val p = LocalNeuPalette.current
    if (finding == null) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            NeuButton("Kembali", onClick = onBack)
        }
        return
    }

    val sevColor = when (finding.severity) {
        Severity.KRITIS -> p.danger
        Severity.PERINGATAN -> p.warning
        Severity.INFO -> p.accentSecondary
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NeuCard(modifier = Modifier.fillMaxWidth()) {
            NeuBadge("${finding.ruleCode} • ${finding.severity.label} • ${(finding.confidence * 100).toInt()}%", sevColor)
            Spacer(Modifier.height(8.dp))
            Text(finding.title, fontSize = 18.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
            Spacer(Modifier.height(8.dp))
            NeuInsetPanel(modifier = Modifier.fillMaxWidth()) {
                Text("Bukti Angka Sensor:", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = p.accent)
                Spacer(Modifier.height(4.dp))
                Text(finding.evidence, fontSize = 13.sp, color = p.textPrimary)
            }
            Spacer(Modifier.height(10.dp))
            Text("Dasar Logika EFI:", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
            Text(finding.logicBasis, fontSize = 12.5.sp, color = p.textSecondary)
        }

        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Text("Langkah Pemeriksaan Fisik", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = p.textPrimary)
            Spacer(Modifier.height(8.dp))
            finding.physicalChecks.forEachIndexed { idx, step ->
                Text("${idx + 1}. $step", fontSize = 13.sp, color = p.textPrimary, modifier = Modifier.padding(vertical = 4.dp))
            }
        }

        if (finding.relatedPids.isNotEmpty()) {
            NeuCard(modifier = Modifier.fillMaxWidth()) {
                Text("Pelajari Parameter Terkait", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    finding.relatedPids.take(4).forEach { pid ->
                        NeuChip(pid.name, selected = false, onClick = { onOpenGlossaryPid(pid) })
                    }
                }
            }
        }

        NeuButton("Kembali ke Rekam Medis", onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun VerificationScreen(
    session: FullDiagnosticSession?,
    onSaveVerification: (Long, VerificationStatus, String, String, String?) -> Unit,
    onBack: () -> Unit
) {
    val p = LocalNeuPalette.current
    if (session == null) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            NeuButton("Kembali", onClick = onBack)
        }
        return
    }

    var selectedStatus by remember(session.id) { mutableStateOf(session.verification.status) }
    var actualDamage by remember(session.id) { mutableStateOf(session.verification.actualDamage) }
    var notes by remember(session.id) { mutableStateOf(session.verification.notes) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("✅ Verifikasi Hasil Bongkar", fontSize = 20.sp, fontWeight = FontWeight.Black, color = p.textPrimary)
        Text(
            text = "Catat kerusakan asli yang ditemukan setelah pembongkaran agar Memori Bengkel AGOS SCANNING makin cerdas di mobil ${session.vehicleLabel}.",
            fontSize = 12.5.sp,
            color = p.textSecondary
        )

        NeuCard(modifier = Modifier.fillMaxWidth()) {
            Text("Keselarasan Analisis:", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VerificationStatus.entries.filter { it != VerificationStatus.BELUM }.forEach { st ->
                    NeuChip(
                        label = st.label,
                        selected = selectedStatus == st,
                        onClick = { selectedStatus = st },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = actualDamage,
                onValueChange = { actualDamage = it },
                label = { Text("Kerusakan fisik aktual (mis. Daun menempel di MAF / Selang PCV sobek)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Tindakan perbaikan & catatan bengkel") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
        }

        NeuButton(
            text = "Simpan ke Memori Bengkel",
            icon = "💾",
            primary = true,
            onClick = {
                val st = if (selectedStatus == VerificationStatus.BELUM) VerificationStatus.SESUAI else selectedStatus
                onSaveVerification(session.id, st, actualDamage, notes, null)
                onBack()
            },
            modifier = Modifier.fillMaxWidth()
        )
        NeuButton("Batal", onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}
