package com.smartscanning.efi.obd.elm

import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.DongleProfile
import com.smartscanning.efi.core.model.DongleTier
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.FreezeFrameEntry
import com.smartscanning.efi.core.model.Mode06TestResult
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.ReadinessReport
import com.smartscanning.efi.obd.protocol.ObdProtocolDecoder
import com.smartscanning.efi.obd.protocol.VolumetricEfficiencyCalculator
import com.smartscanning.efi.obd.simulator.SimEnginePhase
import com.smartscanning.efi.obd.simulator.SimulatedEcuTransport
import com.smartscanning.efi.obd.simulator.SimulatorScenario
import com.smartscanning.efi.obd.transport.ObdTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ConnectionPhase {
    DISCONNECTED,
    CONNECTING,
    INITIALIZING_ELM,
    CONNECTED,
    ERROR
}

data class ObdConnectionState(
    val phase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val statusText: String = "Belum terhubung — pilih Simulator ECU atau Dongle ELM327",
    val dongleProfile: DongleProfile? = null,
    val supportedPids: Set<Int> = emptySet(),
    val isSimulator: Boolean = false,
    val activeScenario: SimulatorScenario = SimulatorScenario.LEAF_ON_MAF,
    val activeSimPhase: SimEnginePhase = SimEnginePhase.IDLE,
    val errorMessage: String? = null
)

data class LiveTelemetrySnapshot(
    val updatedAtMs: Long = 0L,
    val values: Map<CanonicalPid, PidSample> = emptyMap(),
    val pollingHz: Double = 0.0,
    val isPolling: Boolean = false
) {
    fun valueOf(pid: CanonicalPid): Double? = values[pid]?.value
}

data class FullDtcBundle(
    val currentDtcs: List<DtcEntry> = emptyList(),
    val pendingDtcs: List<DtcEntry> = emptyList(),
    val permanentDtcs: List<DtcEntry> = emptyList(),
    val freezeFrame: List<FreezeFrameEntry> = emptyList(),
    val readiness: ReadinessReport? = null,
    val mode06Results: List<Mode06TestResult> = emptyList(),
    val vinLocal: String? = null
) {
    val allDtcs: List<DtcEntry> get() = currentDtcs + pendingDtcs + permanentDtcs
}

/**
 * Pengelola sesi ELM327 / STN / Simulator terpadu:
 * - ELM327 Auto-Doctor (deteksi chip Tier A/B/C + latensi + dukungan PID)
 * - Adaptive Polling Scheduler (diprioritaskan ke 5-8 PID penting saat tes aktif)
 * - Multi-Mode Reader (01, 02, 03, 04, 06, 07, 09, 0A)
 */
class Elm327SessionManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var transport: ObdTransport? = null
    private var simTransport: SimulatedEcuTransport? = null
    private var pollingJob: Job? = null

    private val _connectionState = MutableStateFlow(ObdConnectionState())
    val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    private val _telemetry = MutableStateFlow(LiveTelemetrySnapshot())
    val telemetry: StateFlow<LiveTelemetrySnapshot> = _telemetry.asStateFlow()

    @Volatile var activeDisplacementCc: Int = 1496

    suspend fun connectSimulator(scenario: SimulatorScenario): Boolean {
        val sim = SimulatedEcuTransport(scenario)
        simTransport = sim
        return connectWithTransport(sim, isSim = true, scenario = scenario)
    }

    fun switchSimulatorScenario(scenario: SimulatorScenario) {
        simTransport?.selectScenario(scenario)
        activeDisplacementCc = scenario.toVehicleProfile().displacementCc
        _connectionState.value = _connectionState.value.copy(
            activeScenario = scenario,
            activeSimPhase = SimEnginePhase.IDLE,
            statusText = "Simulator aktif: ${scenario.title}",
            dongleProfile = _connectionState.value.dongleProfile?.copy(
                name = "AGOS Simulator (${scenario.badge})"
            )
        )
    }

    fun setSimulatorEnginePhase(phase: SimEnginePhase, manualThrottle: Double? = null) {
        simTransport?.enginePhase = phase
        simTransport?.manualThrottlePct = manualThrottle
        _connectionState.value = _connectionState.value.copy(activeSimPhase = phase)
    }

    suspend fun connectBluetoothTransport(btTransport: ObdTransport): Boolean {
        simTransport = null
        return connectWithTransport(btTransport, isSim = false, scenario = _connectionState.value.activeScenario)
    }

    private suspend fun connectWithTransport(
        newTransport: ObdTransport,
        isSim: Boolean,
        scenario: SimulatorScenario
    ): Boolean {
        stopPolling()
        try { transport?.disconnect() } catch (_: Exception) {}
        transport = newTransport

        _connectionState.value = _connectionState.value.copy(
            phase = ConnectionPhase.CONNECTING,
            statusText = "Menghubungkan ke ${newTransport.deviceName}...",
            errorMessage = null,
            isSimulator = isSim,
            activeScenario = scenario
        )

        return try {
            newTransport.connect()
            _connectionState.value = _connectionState.value.copy(
                phase = ConnectionPhase.INITIALIZING_ELM,
                statusText = "Menjalankan ELM327 Auto-Doctor & cek protokol ECU..."
            )

            val (profile, supportedPids) = runElmAutoDoctor(newTransport, isSim)
            _connectionState.value = _connectionState.value.copy(
                phase = ConnectionPhase.CONNECTED,
                statusText = if (isSim) "Terhubung • ${scenario.title}" else "Terhubung • ${profile.protocolName}",
                dongleProfile = profile,
                supportedPids = supportedPids,
                isSimulator = isSim,
                activeScenario = scenario,
                errorMessage = null
            )
            true
        } catch (e: Exception) {
            try { newTransport.disconnect() } catch (_: Exception) {}
            transport = null
            _connectionState.value = _connectionState.value.copy(
                phase = ConnectionPhase.ERROR,
                statusText = "Gagal terhubung ke adaptor OBD",
                errorMessage = e.message ?: "Pastikan kontak mobil ON dan dongle ELM327 aktif."
            )
            false
        }
    }

    /**
     * FR-02 & FR-03: ELM327 Auto-Doctor — inisialisasi AT standar, klasifikasi kualitas chip (Tier A/B/C),
     * dan pemindaian bitmap PID yang didukung ECU (`01 00`..`01 60`).
     */
    private suspend fun runElmAutoDoctor(
        t: ObdTransport,
        isSim: Boolean
    ): Pair<DongleProfile, Set<Int>> {
        val latencies = mutableListOf<Long>()
        suspend fun timed(cmd: String, timeout: Long = 2500L): String {
            val t0 = System.currentTimeMillis()
            val res = t.sendCommand(cmd, timeout)
            latencies.add((System.currentTimeMillis() - t0).coerceAtLeast(1L))
            return res
        }

        val atz = timed("ATZ", 3500L)
        timed("ATE0")
        timed("ATL0")
        timed("ATS0")
        timed("ATH0")
        val ati = timed("ATI").ifBlank { atz }
        val stdi = timed("STDI")
        val atal = timed("ATAL")
        timed("ATSP0")

        // Uji komunikasi ke ECU & scan bitmap PID
        val pids = mutableSetOf<Int>()
        val r00 = timed("0100", 4000L)
        pids.addAll(ObdProtocolDecoder.parseSupportedPidsBitmap(r00, 0x00))
        if (0x20 in pids) {
            pids.addAll(ObdProtocolDecoder.parseSupportedPidsBitmap(timed("0120"), 0x20))
        }
        if (0x40 in pids) {
            pids.addAll(ObdProtocolDecoder.parseSupportedPidsBitmap(timed("0140"), 0x40))
        }
        if (0x60 in pids) {
            pids.addAll(ObdProtocolDecoder.parseSupportedPidsBitmap(timed("0160"), 0x60))
        }

        val protocol = timed("ATDP").ifBlank { "AUTO OBD-II" }
        val avgMs = if (latencies.isEmpty()) 50L else latencies.average().toLong()

        val isStn = stdi.contains("STN", ignoreCase = true) || stdi.contains("OBDLINK", ignoreCase = true)
        val supportsAtal = atal.contains("OK", ignoreCase = true)
        val isCloneV21 = !isSim && !isStn && ati.contains("2.1") && !supportsAtal

        val tier = when {
            isSim -> DongleTier.SIMULATOR
            isStn -> DongleTier.TIER_A_PRO
            !isCloneV21 && avgMs < 180L -> DongleTier.TIER_B_STANDARD
            else -> DongleTier.TIER_C_LIMITED
        }

        val advisory = when (tier) {
            DongleTier.SIMULATOR -> "Mode Simulator aktif — gunakan kontrol fase mesin virtual untuk menguji seluruh fitur."
            DongleTier.TIER_A_PRO -> "Chip STN/Pro terdeteksi (${avgMs} ms) — mendukung polling cepat & Mode 06 penuh."
            DongleTier.TIER_B_STANDARD -> "ELM327 v1.5 stabil (${avgMs} ms) — siap untuk diagnosa EFI harian dan tes aktif."
            DongleTier.TIER_C_LIMITED -> "Dongle clone terbatas terdeteksi (${avgMs} ms) — Safe Mode aktif otomatis. Untuk Mode 06 & kecepatan optimal disarankan ELM327 v1.5 PIC18F25K80 atau Vgate vLinker."
        }

        val profile = DongleProfile(
            name = t.deviceName,
            address = t.deviceAddress,
            transportType = t.transportLabel,
            chipIdentity = if (isStn) stdi.take(40) else ati.take(40).ifBlank { "ELM327 Compatible" },
            protocolName = protocol.replace("AUTO,", "").trim().take(42),
            tier = tier,
            avgLatencyMs = avgMs,
            supportsMode06 = tier != DongleTier.TIER_C_LIMITED,
            supportsMultiPid = tier == DongleTier.TIER_A_PRO || tier == DongleTier.SIMULATOR,
            supportedPidCount = pids.size,
            advisoryNote = advisory
        )
        return profile to pids
    }

    /**
     * Memulai polling berkelanjutan dengan daftar PID prioritas (Adaptive Polling Scheduler).
     */
    fun startPolling(
        targetPids: List<Int> = DEFAULT_DASHBOARD_PIDS,
        captureMode: CaptureMode = CaptureMode.OBD_LIVE,
        onBatchSampled: ((List<PidSample>) -> Unit)? = null
    ) {
        stopPolling()
        val t = transport ?: return
        if (!t.isConnected) return

        val profile = _connectionState.value.dongleProfile
        val supported = _connectionState.value.supportedPids
        val effectivePids = if (supported.isNotEmpty()) {
            targetPids.filter { it in supported || it == 0x42 || it == 0x0C || it == 0x05 }
                .ifEmpty { targetPids }
        } else targetPids

        val interCmdDelayMs = when (profile?.tier) {
            DongleTier.TIER_C_LIMITED -> 70L
            DongleTier.TIER_B_STANDARD -> 18L
            else -> 6L
        }

        pollingJob = scope.launch {
            _telemetry.value = _telemetry.value.copy(isPolling = true)
            while (isActive && t.isConnected) {
                val cycleStart = System.currentTimeMillis()
                val batch = mutableListOf<PidSample>()
                val currentMap = _telemetry.value.values.toMutableMap()

                for (pid in effectivePids) {
                    if (!isActive || !t.isConnected) break
                    try {
                        val raw = t.sendCommand("01%02X".format(pid), timeoutMs = 1200L)
                        val sample = ObdProtocolDecoder.decodeStandardPid(
                            pidCode = pid,
                            rawResponse = raw,
                            timestampMs = System.currentTimeMillis(),
                            mode = captureMode
                        )
                        if (sample != null && sample.pid != null) {
                            currentMap[sample.pid] = sample
                            batch.add(sample)
                        }
                    } catch (_: Exception) {}
                    if (interCmdDelayMs > 0) delay(interCmdDelayMs)
                }

                // Fallback tegangan aki via ATRV jika ECU tidak mendukung PID 01 42
                if (CanonicalPid.BATTERY_VOLTAGE !in currentMap) {
                    try {
                        val v = ObdProtocolDecoder.parseAtrvVoltage(t.sendCommand("ATRV", 900L))
                        if (v != null) {
                            val s = PidSample("Battery Voltage (ATRV)", CanonicalPid.BATTERY_VOLTAGE, v, "V", System.currentTimeMillis(), captureMode)
                            currentMap[CanonicalPid.BATTERY_VOLTAGE] = s
                            batch.add(s)
                        }
                    } catch (_: Exception) {}
                }

                // Hitung real-time Efisiensi Volumetrik (VE%) bila RPM + MAF/MAP tersedia
                val rpmVal = currentMap[CanonicalPid.RPM]?.value
                val mafVal = currentMap[CanonicalPid.MAF]?.value
                val mapVal = currentMap[CanonicalPid.MAP]?.value
                val iatVal = currentMap[CanonicalPid.IAT]?.value ?: 35.0
                val baroVal = currentMap[CanonicalPid.BARO]?.value ?: 101.325
                val loadVal = currentMap[CanonicalPid.CALC_LOAD]?.value
                if (rpmVal != null && rpmVal >= 450.0) {
                    val ve = if (mafVal != null && mafVal > 0.2) {
                        VolumetricEfficiencyCalculator.calculateVeFromMaf(
                            mafGramsPerSec = mafVal,
                            displacementCc = activeDisplacementCc,
                            rpm = rpmVal,
                            iatCelsius = iatVal,
                            baroKpa = baroVal
                        )
                    } else if (mapVal != null) {
                        VolumetricEfficiencyCalculator.estimateVeFromMapAtWot(
                            mapKpa = mapVal,
                            baroKpa = baroVal,
                            calcLoadPct = loadVal
                        )
                    } else null
                    if (ve != null) {
                        val veSample = PidSample("Efisiensi Volumetrik (VE%)", CanonicalPid.VOLUMETRIC_EFF, ve, "%", System.currentTimeMillis(), captureMode)
                        currentMap[CanonicalPid.VOLUMETRIC_EFF] = veSample
                        batch.add(veSample)
                    }
                }

                val elapsedMs = (System.currentTimeMillis() - cycleStart).coerceAtLeast(1L)
                val hz = kotlin.math.round((1000.0 / elapsedMs) * 10.0) / 10.0
                _telemetry.value = LiveTelemetrySnapshot(
                    updatedAtMs = System.currentTimeMillis(),
                    values = currentMap,
                    pollingHz = hz,
                    isPolling = true
                )
                if (batch.isNotEmpty()) {
                    onBatchSampled?.invoke(batch)
                }
                delay(40)
            }
            _telemetry.value = _telemetry.value.copy(isPolling = false)
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        _telemetry.value = _telemetry.value.copy(isPolling = false)
    }

    /**
     * Pembacaan penuh Multi-Mode (Mode 03 Current, Mode 07 Pending, Mode 0A Permanent,
     * Mode 02 Freeze Frame, Mode 01 Readiness/01/30/31/4E, Mode 06 Misfire Silinder, Mode 09 VIN).
     */
    suspend fun readFullDiagnosticBundle(): FullDtcBundle {
        val t = transport ?: return FullDtcBundle()
        if (!t.isConnected) return FullDtcBundle()

        val wasPolling = pollingJob?.isActive == true
        stopPolling()
        delay(60)

        val currentDtcs = runCatching {
            ObdProtocolDecoder.decodeDtcResponse(t.sendCommand("03", 3000L), DtcStatus.CURRENT)
        }.getOrDefault(emptyList())

        val pendingDtcs = runCatching {
            ObdProtocolDecoder.decodeDtcResponse(t.sendCommand("07", 2500L), DtcStatus.PENDING)
        }.getOrDefault(emptyList())

        val permanentDtcs = runCatching {
            ObdProtocolDecoder.decodeDtcResponse(t.sendCommand("0A", 2500L), DtcStatus.PERMANENT)
        }.getOrDefault(emptyList())

        // Mode 02 Freeze Frame (ambil PID kunci jika ada DTC)
        val freezeFrame = mutableListOf<FreezeFrameEntry>()
        if (currentDtcs.isNotEmpty() || pendingDtcs.isNotEmpty()) {
            val ffPids = listOf(0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x10, 0x11)
            for (pid in ffPids) {
                runCatching {
                    val raw = t.sendCommand("02%02X00".format(pid), 1400L)
                    val s = ObdProtocolDecoder.decodeStandardPid(pid, raw, System.currentTimeMillis(), isFreezeFrame = true)
                    if (s != null) {
                        freezeFrame.add(FreezeFrameEntry(s.rawName, s.pid, s.value, s.unit))
                    }
                }
            }
        }

        // Readiness & Anti-Tipu Reset ECU (01 01, 01 21, 01 30, 01 31, 01 4E)
        val baseReadiness = runCatching {
            ObdProtocolDecoder.decodeReadinessPid0101(t.sendCommand("0101", 2000L))
        }.getOrNull()

        val distClear = runCatching {
            ObdProtocolDecoder.decodeStandardPid(0x31, t.sendCommand("0131", 1500L), System.currentTimeMillis())?.value
        }.getOrNull()
        val timeClear = runCatching {
            ObdProtocolDecoder.decodeStandardPid(0x4E, t.sendCommand("014E", 1500L), System.currentTimeMillis())?.value
        }.getOrNull()
        val warmupsClear = runCatching {
            ObdProtocolDecoder.decodeStandardPid(0x30, t.sendCommand("0130", 1500L), System.currentTimeMillis())?.value?.toInt()
        }.getOrNull()
        val distMil = runCatching {
            ObdProtocolDecoder.decodeStandardPid(0x21, t.sendCommand("0121", 1500L), System.currentTimeMillis())?.value
        }.getOrNull()

        val readiness = (baseReadiness ?: ReadinessReport()).copy(
            distanceSinceClearKm = distClear,
            timeSinceClearMin = timeClear,
            warmupsSinceClear = warmupsClear,
            distanceWithMilKm = distMil
        )

        // Mode 06 Misfire Silinder 1..4 (MID A2..A5)
        val mode06 = mutableListOf<Mode06TestResult>()
        if (_connectionState.value.dongleProfile?.supportsMode06 != false) {
            for (mid in listOf(0xA2, 0xA3, 0xA4, 0xA5)) {
                runCatching {
                    val raw = t.sendCommand("06%02X".format(mid), 1500L)
                    mode06.addAll(ObdProtocolDecoder.decodeMode06CanResponse(raw, mid))
                }
            }
        }

        // Mode 09 VIN (hanya disimpan lokal di perangkat, tidak pernah dikirim ke AI!)
        val vin = runCatching {
            ObdProtocolDecoder.decodeVinMode0902(t.sendCommand("0902", 2500L))
        }.getOrNull()

        if (wasPolling) startPolling()

        return FullDtcBundle(
            currentDtcs = currentDtcs,
            pendingDtcs = pendingDtcs,
            permanentDtcs = permanentDtcs,
            freezeFrame = freezeFrame,
            readiness = readiness,
            mode06Results = mode06,
            vinLocal = vin
        )
    }

    /**
     * FR-62: Hapus DTC (Mode 04) dengan aman.
     */
    suspend fun clearDtcsMode04(): Boolean {
        val t = transport ?: return false
        if (!t.isConnected) return false
        val wasPolling = pollingJob?.isActive == true
        stopPolling()
        delay(50)
        val ok = runCatching {
            val res = t.sendCommand("04", 3000L)
            res.contains("44", ignoreCase = true) || res.contains("OK", ignoreCase = true)
        }.getOrDefault(false)
        if (wasPolling) startPolling()
        return ok
    }

    suspend fun disconnect() {
        stopPolling()
        try { transport?.disconnect() } catch (_: Exception) {}
        transport = null
        simTransport = null
        _connectionState.value = ObdConnectionState()
        _telemetry.value = LiveTelemetrySnapshot()
    }

    companion object {
        val DEFAULT_DASHBOARD_PIDS = listOf(
            0x0C, // RPM
            0x10, // MAF
            0x0B, // MAP
            0x06, // STFT
            0x07, // LTFT
            0x05, // ECT
            0x0F, // IAT
            0x11, // TPS
            0x14, // O2 B1S1
            0x24, // Wideband A/F B1S1
            0x0E, // Ignition Advance
            0x04, // Calc Load
            0x42, // Voltage
            0x33, // BARO
            0x0D  // VSS
        )

        val KOEO_PIDS = listOf(0x05, 0x0F, 0x0B, 0x33, 0x11, 0x42, 0x0C, 0x0D)
        val CRANKING_PIDS = listOf(0x42, 0x0C, 0x0D)
        val IDLE_LOAD_PIDS = listOf(0x0C, 0x05, 0x06, 0x07, 0x10, 0x0B, 0x14, 0x24, 0x0E, 0x04, 0x42, 0x0D)
        val DYNAMIC_HIGH_SPEED_PIDS = listOf(0x0C, 0x11, 0x10, 0x0B, 0x06, 0x07, 0x14, 0x24, 0x0D)
    }
}
