package com.smartscanning.efi.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.EngineCondition
import com.smartscanning.efi.core.model.VehicleProfile
import com.smartscanning.efi.core.model.VerificationStatus
import com.smartscanning.efi.core.pid.PidNormalizer
import com.smartscanning.efi.data.db.FullDiagnosticSession
import com.smartscanning.efi.data.db.WorkshopAccuracySummary
import com.smartscanning.efi.data.learn.LearnCatalog
import com.smartscanning.efi.input.ActiveCaptureTask
import com.smartscanning.efi.input.LiveCaptureState
import com.smartscanning.efi.ui.components.AnalogHealthGauge
import com.smartscanning.efi.ui.components.EkgMonitorPanel
import com.smartscanning.efi.ui.components.LedColor
import com.smartscanning.efi.ui.components.MedicalFolderCard
import com.smartscanning.efi.ui.components.MiniEkgLine
import com.smartscanning.efi.ui.components.SkeuoKeyTile
import com.smartscanning.efi.ui.components.SkeuoPhysicalButton
import com.smartscanning.efi.ui.components.SkeuoScreenBackground
import com.smartscanning.efi.ui.components.StatusLed
import com.smartscanning.efi.ui.components.StethoscopeMedallion
import com.smartscanning.efi.ui.components.StickyTipNote
import com.smartscanning.efi.ui.theme.LocalSkeuoPalette
import kotlinx.coroutines.delay

/**
 * Layar 1 PRD: Splash — Logo Stetoskop berdenyut.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val p = LocalSkeuoPalette.current
    val inf = rememberInfiniteTransition(label = "splashPulse")
    val scale by inf.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "pulseScale"
    )
    LaunchedEffect(Unit) {
        delay(1100)
        onFinished()
    }
    SkeuoScreenBackground {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            StethoscopeMedallion(size = 96.dp, modifier = Modifier.scale(scale))
            Spacer(Modifier.height(18.dp))
            Text("ASISTEN SMART SCANNING", fontSize = 20.sp, fontWeight = FontWeight.Black, color = p.foreground)
            Spacer(Modifier.height(4.dp))
            Text("Stetoskop Digital • Rekam Medis Mesin EFI", fontSize = 13.sp, color = p.muted)
        }
    }
}

/**
 * Layar 2 PRD: Onboarding Izin + Panduan Android 13+ "Allow Restricted Settings" + Uji Fase 0.
 */
@Composable
fun OnboardingPermissionsScreen(
    hasOverlayPerm: Boolean,
    hasAccessibilityPerm: Boolean,
    hasMicPerm: Boolean,
    hasWifiConnected: Boolean,
    captureState: LiveCaptureState,
    onRequestOverlay: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestOcrProjection: () -> Unit,
    onTogglePhase0Inspect: (Boolean) -> Unit,
    onContinueToHome: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    val scroll = rememberScrollState()
    val phase0Active = captureState.activeTask == ActiveCaptureTask.PHASE0_DIAGNOSTIC_INSPECT

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StethoscopeMedallion(size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Kesiapan Perangkat & Fase 0", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)
                Text("Samsung A32 • Diagzone Pro 2", fontSize = 12.sp, color = p.muted)
            }
        }

        MedicalFolderCard(tabTitle = "Status Izin Sistem", stitched = true) {
            PermissionRow("1. Izin Tombol Melayang (Overlay)", hasOverlayPerm, "Aktifkan") { onRequestOverlay() }
            Spacer(Modifier.height(10.dp))
            PermissionRow("2. Izin Pembaca Layar (Accessibility)", hasAccessibilityPerm, "Buka Aksesibilitas") { onOpenAccessibilitySettings() }
            Spacer(Modifier.height(10.dp))
            PermissionRow("3. Izin Mikrofon (Keluhan Suara)", hasMicPerm, "Izinkan") { onRequestMic() }
            Spacer(Modifier.height(10.dp))
            PermissionRow("4. Cadangan OCR Layar (Opsional)", captureState.ocrFallbackReady, "Siapkan OCR") { onRequestOcrProjection() }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusLed(if (hasWifiConnected) LedColor.GREEN else LedColor.AMBER)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (hasWifiConnected) "5. Wi-Fi / Internet terhubung (AI Siap)" else "5. Offline (Tetap bisa pakai Rule Engine lokal)",
                    fontSize = 12.5.sp,
                    color = p.foreground
                )
            }
        }

        // FR-03: Panduan Android 13+ Restricted Settings
        MedicalFolderCard(tabTitle = "Panduan Android 13+ (One UI Samsung)") {
            Text(
                text = "Jika tombol Aksesibilitas untuk Asisten Smart Scanning berwarna abu-abu / 'Pengaturan dibatasi':",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = p.foreground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "1. Buka Pengaturan HP → Aplikasi → Asisten Smart Scanning.\n" +
                    "2. Ketuk ikon titik tiga (⋮) di pojok kanan atas.\n" +
                    "3. Pilih 'Izinkan pengaturan terbatas' (Allow restricted settings).\n" +
                    "4. Kembali ke Aksesibilitas → Aplikasi terinstal → aktifkan Asisten Smart Scanning.",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = p.muted
            )
        }

        // Built-in Fase 0 Diagnostic Check
        EkgMonitorPanel(title = "Uji Fase 0: Cek Baca Layar Diagzone", rightTag = if (phase0Active) "● AKTIF" else "SIAGA") {
            Text(
                text = "Aktifkan uji ini lalu buka layar Live Data (mode daftar) pada Diagzone Pro 2, kemudian kembali ke sini untuk melihat apakah teks angka berhasil terbaca otomatis.",
                fontSize = 12.sp,
                color = p.monitorText
            )
            Spacer(Modifier.height(8.dp))
            val res = captureState.phase0Result
            if (res.totalNodesRead > 0) {
                Text(
                    text = "Paket: ${res.packageName}\nTeks terbaca: ${res.totalNodesRead} baris | PID dikenali: ${res.recognizedPidCount} | DTC: ${res.recognizedDtcCount}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.monitorLine
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Contoh: ${res.sampleLines.take(6).joinToString(" | ")}",
                    fontSize = 11.sp,
                    color = p.monitorText
                )
            } else {
                Text("Belum ada hasil uji layar Diagzone.", fontSize = 11.5.sp, color = p.monitorText)
            }
            Spacer(Modifier.height(8.dp))
            SkeuoPhysicalButton(
                text = if (phase0Active) "Hentikan Uji Fase 0" else "Mulai Uji Fase 0 (Buka Diagzone)",
                secondary = phase0Active,
                onClick = { onTogglePhase0Inspect(!phase0Active) }
            )
        }

        SkeuoPhysicalButton(
            text = "Masuk ke Meja Dokter Mesin",
            leadingIcon = "🩺",
            onClick = onContinueToHome
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            StatusLed(if (granted) LedColor.GREEN else LedColor.AMBER, blink = !granted)
            Spacer(Modifier.width(10.dp))
            Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = p.foreground)
        }
        if (!granted) {
            Text(
                text = actionLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = p.accent,
                modifier = Modifier
                    .border(1.dp, p.accent, RoundedCornerShape(8.dp))
                    .clickable { onAction() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        } else {
            Text("Aktif ✓", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.ok)
        }
    }
}

/**
 * Layar 3 PRD: Beranda ("Meja Dokter Mesin").
 */
@Composable
fun HomeScreen(
    sessions: List<FullDiagnosticSession>,
    accuracy: WorkshopAccuracySummary,
    overlayRunning: Boolean,
    accessibilityConnected: Boolean,
    onToggleOverlay: () -> Unit,
    onQuickComplaint: (ComplaintCategory) -> Unit,
    onRunDemoCase: (Int) -> Unit,
    onOpenSession: (FullDiagnosticSession) -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenAccuracyStats: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    val scroll = rememberScrollState()
    val latest = sessions.firstOrNull()
    val tip = remember { LearnCatalog.tipOfToday() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header identitas
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StethoscopeMedallion(size = 46.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Asisten Smart Scanning", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)
                    Text("Meja Dokter Mesin • EFI", fontSize = 12.sp, color = p.muted)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .border(1.dp, p.edge, RoundedCornerShape(99.dp))
                    .clickable { onOpenOnboarding() }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                StatusLed(if (accessibilityConnected) LedColor.GREEN else LedColor.AMBER, size = 10.dp, blink = true)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (accessibilityConnected) "SIAP" else "IZIN",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (accessibilityConnected) p.ok else p.warning
                )
            }
        }

        // Kartu Pasien Terakhir + Gauge Analog
        MedicalFolderCard(tabTitle = "Pasien Terakhir", stitched = true) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnalogHealthGauge(
                    score = latest?.healthScore?.totalScore ?: 100,
                    size = 144.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Kendaraan", fontSize = 11.sp, color = p.muted)
                    Text(
                        text = latest?.vehicleLabel ?: "Belum ada sesi",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.foreground
                    )
                    Text(
                        text = latest?.basket?.complaintCategory?.shortLabel ?: "Siap memeriksa mesin EFI",
                        fontSize = 12.sp,
                        color = p.muted
                    )
                    if (latest != null) {
                        Text(
                            text = "⚠ ${latest.evaluation.findings.size} temuan • Lihat Hasil →",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.accent,
                            modifier = Modifier
                                .clickable { onOpenSession(latest) }
                                .padding(vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "Indeks bantu — bukan standar resmi",
                        fontSize = 10.5.sp,
                        color = p.muted
                    )
                }
            }
        }

        // Tombol Utama Aktivasi Overlay
        SkeuoPhysicalButton(
            text = if (overlayRunning) "Matikan Tombol Melayang" else "Aktifkan Tombol Melayang",
            leadingIcon = "🩺",
            secondary = overlayRunning,
            onClick = onToggleOverlay
        )

        // Anamnesis Cepat — 6 Keluhan Standar (FR-22)
        Text("ANAMNESIS CEPAT — PILIH KELUHAN", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp, color = p.muted)
        val complaintIcons = mapOf(
            ComplaintCategory.MATI_MENDADAK to "🚗",
            ComplaintCategory.BREBET_PINCANG to "💨",
            ComplaintCategory.BOROS_BBM to "⛽",
            ComplaintCategory.IDLE_TIDAK_STABIL to "🔄",
            ComplaintCategory.TENAGA_LOYO to "⛰️",
            ComplaintCategory.LAMPU_CEL to "⚠️"
        )
        val cats = ComplaintCategory.entries
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cats.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { cat ->
                        SkeuoKeyTile(
                            icon = complaintIcons[cat] ?: "🔧",
                            label = cat.shortLabel,
                            onClick = { onQuickComplaint(cat) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Monitor Akurasi Bengkel ala EKG (FR-65)
        EkgMonitorPanel(
            title = "Akurasi Bengkel",
            rightTag = "LIHAT DETAIL →",
            modifier = Modifier.clickable { onOpenAccuracyStats() }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (accuracy.totalVerified > 0) "${accuracy.overallAccuracyPct}%" else "--%",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    color = p.monitorLine
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${accuracy.exactMatchCount} sesuai dari ${accuracy.totalVerified} verifikasi",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.monitorText
                    )
                    Text(
                        text = "Total ${accuracy.totalSessions} sesi terekam",
                        fontSize = 11.sp,
                        color = p.monitorText.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            MiniEkgLine()
        }

        // Memo Tips Hari Ini (FR-64)
        StickyTipNote(title = "Tips Hari Ini: ${tip.title}", body = tip.body)

        // Uji Instan 2 Kasus Nyata Bengkel (Simulasi)
        MedicalFolderCard(tabTitle = "Uji Cepat Kasus Simulasi") {
            Text(
                text = "Uji 7 aturan EFI & tampilan hasil secara langsung sebelum menghubungkan ke kendaraan:",
                fontSize = 12.sp,
                color = p.muted
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SkeuoPhysicalButton(
                    text = "Avanza MAF (0 DTC)",
                    secondary = true,
                    onClick = { onRunDemoCase(0) },
                    modifier = Modifier.weight(1f)
                )
                SkeuoPhysicalButton(
                    text = "Innova P0171",
                    secondary = true,
                    onClick = { onRunDemoCase(1) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Rekam Medis Terbaru
        if (sessions.isNotEmpty()) {
            Text("REKAM MEDIS TERBARU", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp, color = p.muted)
            sessions.take(3).forEach { s ->
                MedicalFolderCard(modifier = Modifier.clickable { onOpenSession(s) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.vehicleLabel, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = p.foreground)
                            Text(s.basket.complaintCategory.label, fontSize = 12.sp, color = p.muted)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val led = when (s.verification.status) {
                                VerificationStatus.SESUAI -> LedColor.GREEN
                                VerificationStatus.SEBAGIAN, VerificationStatus.BELUM -> LedColor.AMBER
                                VerificationStatus.TIDAK_SESUAI -> LedColor.RED
                            }
                            StatusLed(led, size = 10.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(s.verification.status.label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = p.foreground)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Layar 4 PRD: Sesi Baru — Form Mobil + Keluhan (Pilihan & Suara) + Saran PID + Input Bukti Manual/Overlay.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewSessionScreen(
    captureState: LiveCaptureState,
    isListeningVoice: Boolean,
    isAnalyzing: Boolean,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onUpdateSession: (VehicleProfile, ComplaintCategory, String) -> Unit,
    onAddManualDtc: (String, String) -> Unit,
    onMarkZeroDtc: () -> Unit,
    onAddManualPid: (CanonicalPid, Double) -> Unit,
    onActivateOverlay: () -> Unit,
    onAnalyzeNow: () -> Unit
) {
    val p = LocalSkeuoPalette.current
    val basket = captureState.basket
    val scroll = rememberScrollState()

    var brand by remember(basket.vehicle.brand) { mutableStateOf(basket.vehicle.brand) }
    var model by remember(basket.vehicle.model) { mutableStateOf(basket.vehicle.model) }
    var yearStr by remember(basket.vehicle.year) { mutableStateOf(basket.vehicle.year.toString()) }
    var transmission by remember(basket.vehicle.transmission) { mutableStateOf(basket.vehicle.transmission) }
    var condition by remember(basket.vehicle.engineCondition) { mutableStateOf(basket.vehicle.engineCondition) }
    var category by remember(basket.complaintCategory) { mutableStateOf(basket.complaintCategory) }
    var complaintText by remember(basket.complaintText) { mutableStateOf(basket.complaintText) }

    var manualDtcCode by remember { mutableStateOf("") }
    var manualDtcDesc by remember { mutableStateOf("") }
    var selectedManualPid by remember { mutableStateOf(CanonicalPid.MAF) }
    var manualPidValue by remember { mutableStateOf("") }

    val recommended = remember(category, basket.dtcs) {
        PidNormalizer.recommendedPidsFor(category, basket.dtcs)
    }

    fun syncProfile() {
        onUpdateSession(
            basket.vehicle.copy(
                brand = brand.ifBlank { "Toyota" },
                model = model,
                year = yearStr.toIntOrNull() ?: 2015,
                transmission = transmission,
                engineCondition = condition
            ),
            category,
            complaintText
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Pemeriksaan Pasien Baru (EFI)", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = p.foreground)

        // Profil Kendaraan (FR-20 — tanpa plat/VIN ke cloud)
        MedicalFolderCard(tabTitle = "Data Teknis Kendaraan", stitched = true) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it; syncProfile() },
                    label = { Text("Merek") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; syncProfile() },
                    label = { Text("Model (Avanza/Brio)") },
                    singleLine = true,
                    modifier = Modifier.weight(1.3f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = yearStr,
                    onValueChange = { yearStr = it.filter { c -> c.isDigit() }.take(4); syncProfile() },
                    label = { Text("Tahun") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
                OutlinedTextField(
                    value = transmission,
                    onValueChange = { transmission = it; syncProfile() },
                    label = { Text("Transmisi (MT/AT)") },
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("Kondisi Mesin Saat Diuji:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EngineCondition.entries.forEach { ec ->
                    val sel = ec == condition
                    Text(
                        text = ec.label,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) p.onAccent else p.foreground,
                        modifier = Modifier
                            .background(if (sel) p.accent else p.paperBottom, RoundedCornerShape(99.dp))
                            .border(1.dp, if (sel) p.accent else p.edge, RoundedCornerShape(99.dp))
                            .clickable { condition = ec; syncProfile() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Anamnesis / Keluhan + Input Suara (FR-21)
        MedicalFolderCard(tabTitle = "Anamnesis (Keluhan)") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ComplaintCategory.entries.forEach { cat ->
                    val sel = cat == category
                    Text(
                        text = cat.shortLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) p.onAccent else p.foreground,
                        modifier = Modifier
                            .background(if (sel) p.accent else p.paperBottom, RoundedCornerShape(8.dp))
                            .border(1.dp, if (sel) p.accent else p.edge, RoundedCornerShape(8.dp))
                            .clickable { category = cat; syncProfile() }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = complaintText,
                onValueChange = { complaintText = it; syncProfile() },
                label = { Text("Catatan keluhan detail (ketik atau tekan Mic)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Spacer(Modifier.height(8.dp))
            SkeuoPhysicalButton(
                text = if (isListeningVoice) "Mendengarkan... Ketuk untuk Stop" else "Rekam Keluhan via Mikrofon",
                leadingIcon = "🎤",
                secondary = !isListeningVoice,
                onClick = { if (isListeningVoice) onStopVoice() else onStartVoice() }
            )
        }

        // FR-23: Panduan Checklist 6-8 PID Wajib di Diagzone
        EkgMonitorPanel(title = "Saran Centang Live Data di Diagzone", rightTag = "${recommended.size} PID") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                recommended.forEach { pid ->
                    val captured = (basket.scrollSamples + basket.dynamicSamples).any { it.pid == pid }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(
                                if (captured) p.monitorLine.copy(alpha = 0.22f) else p.monitorBgBottom,
                                RoundedCornerShape(8.dp)
                            )
                            .border(1.dp, if (captured) p.monitorLine else p.monitorLine.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = (if (captured) "✓ " else "☐ ") + pid.displayName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (captured) p.monitorLine else p.monitorText
                        )
                    }
                }
            }
        }

        // Keranjang Bukti & Input/Koreksi Manual (FR-24, FR-37)
        MedicalFolderCard(tabTitle = "Keranjang Bukti & Input Manual") {
            val dtcInfo = when {
                basket.dtcs.isNotEmpty() -> basket.dtcs.joinToString { it.code }
                basket.dtcChecked -> "0 DTC (Nihil)"
                else -> "Belum diisi"
            }
            Text(
                text = "• DTC: $dtcInfo\n" +
                    "• Freeze Frame: ${basket.freezeFrame.size} parameter\n" +
                    "• Live Data Scroll: ${basket.scrollSamples.size} parameter\n" +
                    "• Pantau Gerak: ${basket.dynamicSamples.size} sampel",
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = p.foreground
            )
            Spacer(Modifier.height(10.dp))
            SkeuoPhysicalButton(
                text = "Buka Tombol Melayang di Atas Diagzone",
                leadingIcon = "🩺",
                secondary = true,
                onClick = { syncProfile(); onActivateOverlay() }
            )
            Spacer(Modifier.height(12.dp))

            // Input Manual DTC
            Text("Tambah / Koreksi DTC Manual:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = manualDtcCode,
                    onValueChange = { manualDtcCode = it.uppercase().take(6) },
                    label = { Text("Kode (P0171)") },
                    singleLine = true,
                    modifier = Modifier.weight(0.9f)
                )
                OutlinedTextField(
                    value = manualDtcDesc,
                    onValueChange = { manualDtcDesc = it },
                    label = { Text("Deskripsi singkat") },
                    singleLine = true,
                    modifier = Modifier.weight(1.3f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SkeuoPhysicalButton(
                    text = "+ Tambah DTC",
                    secondary = true,
                    onClick = {
                        if (manualDtcCode.length >= 4) {
                            onAddManualDtc(manualDtcCode, manualDtcDesc)
                            manualDtcCode = ""
                            manualDtcDesc = ""
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                SkeuoPhysicalButton(
                    text = "Tandai 0 DTC",
                    secondary = true,
                    onClick = onMarkZeroDtc,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            // Input Manual Nilai PID (FR-37)
            Text("Input / Koreksi Nilai PID Manual:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    CanonicalPid.RPM, CanonicalPid.MAF, CanonicalPid.MAP,
                    CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.ECT,
                    CanonicalPid.IAT, CanonicalPid.BATTERY_VOLTAGE, CanonicalPid.CALC_LOAD
                ).forEach { pid ->
                    val sel = pid == selectedManualPid
                    Text(
                        text = pid.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) p.onAccent else p.foreground,
                        modifier = Modifier
                            .background(if (sel) p.accent else p.paperBottom, RoundedCornerShape(6.dp))
                            .border(1.dp, if (sel) p.accent else p.edge, RoundedCornerShape(6.dp))
                            .clickable { selectedManualPid = pid }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = manualPidValue,
                    onValueChange = { manualPidValue = it },
                    label = { Text("Nilai (${selectedManualPid.standardUnit})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                SkeuoPhysicalButton(
                    text = "+ Simpan",
                    secondary = true,
                    onClick = {
                        val v = manualPidValue.replace(',', '.').toDoubleOrNull()
                        if (v != null) {
                            onAddManualPid(selectedManualPid, v)
                            manualPidValue = ""
                        }
                    },
                    modifier = Modifier.weight(0.8f)
                )
            }
        }

        // Tombol Analisa
        SkeuoPhysicalButton(
            text = if (isAnalyzing) "Stetoskop Sedang Menganalisis..." else "Analisa Kondisi Mesin",
            leadingIcon = "🔍",
            enabled = !isAnalyzing,
            onClick = { syncProfile(); onAnalyzeNow() }
        )

        Spacer(Modifier.height(14.dp))
    }
}
