package com.smartscanning.efi.obd.simulator

import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.VehicleProfile
import com.smartscanning.efi.obd.protocol.IndonesiaVehiclePresets
import com.smartscanning.efi.obd.transport.ObdTransport
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sin

enum class SimulatorScenario(
    val title: String,
    val subtitle: String,
    val badge: String,
    val presetId: String,
    val defaultComplaint: ComplaintCategory,
    val defaultComplaintNote: String,
    val vin: String
) {
    HEALTHY_AVANZA(
        title = "Mesin Sehat (Toyota Avanza 1.5)",
        subtitle = "0 DTC, Fuel Trim stabil ±2%, VE 86%, aki & pengisian prima, semua I/M monitor siap.",
        badge = "SEHAT",
        presetId = "toyota_avanza_15",
        defaultComplaint = ComplaintCategory.IDLE_TIDAK_STABIL,
        defaultComplaintNote = "Cek rutin tune-up berkala, ingin pastikan kondisi mesin sehat.",
        vin = "MHKM5FA3JKK019284"
    ),
    LEAF_ON_MAF(
        title = "Daun di Sensor MAF (Innova 2.0 • 0 DTC)",
        subtitle = "Hidup 3 detik lalu mati tanpa Check Engine; nilai MAF beku di 2,10 g/s meski digas ke 2.500 RPM!",
        badge = "KRITIS • R1",
        presetId = "toyota_innova_20",
        defaultComplaint = ComplaintCategory.MATI_MENDADAK,
        defaultComplaintNote = "Mesin sempat hidup 3 detik lalu mati lagi, tidak ada lampu Check Engine menyala.",
        vin = "MHFJW8EM5H2301944"
    ),
    VACUUM_LEAK(
        title = "Kebocoran Vakum Intake (Honda Brio 1.2)",
        subtitle = "DTC P0171; Total Fuel Trim +21% saat idle lalu turun ke +2,5% saat ditahan di 2.500 RPM.",
        badge = "LEAK • R2",
        presetId = "honda_brio_12",
        defaultComplaint = ComplaintCategory.IDLE_TIDAK_STABIL,
        defaultComplaintNote = "Putaran idle pincang dan kadang terdengar desis halus dari ruang mesin.",
        vin = "MHRDD1750LJ044512"
    ),
    FUEL_PUMP_WEAK(
        title = "Pompa BBM Lemah (Mitsubishi Xpander 1.5)",
        subtitle = "DTC P0171 + P0300; Total Trim +15% saat idle dan makin parah jadi +24% di 2.500 RPM!",
        badge = "BBM • R2+R5",
        presetId = "mitsubishi_xpander_15",
        defaultComplaint = ComplaintCategory.TENAGA_LOYO,
        defaultComplaintNote = "Tarikan ngempos saat menanjak dan mesin terasa brebet di putaran menengah.",
        vin = "MK2NCWPARLJ082311"
    ),
    CLOGGED_CATALYST_VE(
        title = "Knalpot / Katalis Mampet (Suzuki Ertiga 1.5)",
        subtitle = "Pending P0420; Peak Efisiensi Volumetrik (VE%) anjlok ke 54% saat digeber + MAP tinggi.",
        badge = "VE% RENDAH • R9",
        presetId = "suzuki_ertiga_15",
        defaultComplaint = ComplaintCategory.TENAGA_LOYO,
        defaultComplaintNote = "Mobil sangat berat di putaran atas, napas mesin seperti tertahan walau busi baru.",
        vin = "MHYKZE81SLJ510293"
    ),
    USED_CAR_RESET_TRAP(
        title = "Inspeksi Mobil Bekas Jebakan (Toyota Rush 1.5)",
        subtitle = "Check Engine mati & 0 Current DTC — tapi baru di-reset 12 km lalu! Mode 0A P0420+P0303 & Mode 06 Silinder #3 misfire!",
        badge = "JEBAKAN • R10",
        presetId = "toyota_rush_15",
        defaultComplaint = ComplaintCategory.INSPEKSI_BEKAS,
        defaultComplaintNote = "Cek mobil bekas sebelum beli; penjual bilang mesin mulus tidak ada lampu error.",
        vin = "MHKE8FB3JLK077410"
    );

    fun toVehicleProfile(): VehicleProfile {
        val preset = IndonesiaVehiclePresets.findById(presetId)
        return preset?.toVehicleProfile() ?: VehicleProfile()
    }
}

enum class SimEnginePhase(val label: String) {
    KOEO("Kontak ON • Mesin Mati"),
    CRANKING("Starter (Cranking)"),
    IDLE("Idle Suhu Kerja"),
    IDLE_AC_LOAD("Idle + AC & Lampu"),
    RPM_2500("Tahan 2.500 RPM"),
    SNAP_THROTTLE("Geber Singkat (WOT / Snap)"),
    DRIVING_TEST("Jalan 45 km/h (Uji Interlock)")
}

/**
 * FR-05: Simulator ECU OBD-II realistis yang membalas perintah AT & hex Mode 01/02/03/04/06/07/09/0A
 * persis seperti dongle ELM327/STN asli terhubung ke ECU mobil!
 */
class SimulatedEcuTransport(
    initialScenario: SimulatorScenario = SimulatorScenario.LEAF_ON_MAF
) : ObdTransport {

    @Volatile var scenario: SimulatorScenario = initialScenario
    @Volatile var enginePhase: SimEnginePhase = SimEnginePhase.IDLE
    @Volatile var manualThrottlePct: Double? = null
    @Volatile private var dtcsClearedByUser: Boolean = false
    @Volatile private var connected: Boolean = false
    private var tick: Int = 0

    override val deviceName: String get() = "AGOS Simulator (${scenario.badge})"
    override val deviceAddress: String get() = "SIM-ECU-01"
    override val transportLabel: String get() = "Simulator ECU Virtual"
    override val isConnected: Boolean get() = connected

    fun selectScenario(newScenario: SimulatorScenario) {
        scenario = newScenario
        dtcsClearedByUser = false
        manualThrottlePct = null
        enginePhase = SimEnginePhase.IDLE
    }

    override suspend fun connect() {
        delay(120)
        connected = true
    }

    override suspend fun disconnect() {
        connected = false
    }

    override suspend fun sendCommand(command: String, timeoutMs: Long): String {
        if (!connected) return "ERROR"
        delay(18) // Simulasi latensi STN/vLinker cepat ~18–25 ms
        tick++
        val cmd = command.trim().uppercase().replace(" ", "")

        // Perintah AT / ST
        return when {
            cmd == "ATZ" -> "ELM327 v2.3 (AGOS-SIM)"
            cmd == "ATI" -> "ELM327 v2.3 (AGOS-SIM)"
            cmd == "STDI" -> "STN2120 AGOS-SIM v1.0"
            cmd.startsWith("ATE") || cmd.startsWith("ATL") || cmd.startsWith("ATS") ||
                cmd.startsWith("ATH") || cmd.startsWith("ATSP") || cmd == "ATAL" -> "OK"
            cmd == "ATDP" -> "AUTO, ISO 15765-4 (CAN 11/500)"
            cmd == "ATRV" -> "%.1fV".format(currentBatteryVoltage())
            cmd == "0100" -> "41 00 BE 3F A8 13" // Mendukung PID 01,04,05,06,07,0B,0C,0D,0E,0F,10,11,14,15,20
            cmd == "0120" -> "41 20 80 01 80 01" // Mendukung 21, 24, 30, 31, 33, 34, 40
            cmd == "0140" -> "41 40 40 04 00 00" // Mendukung 42, 4E
            cmd == "0160" -> "41 60 00 00 00 00"
            cmd.startsWith("01") && cmd.length == 4 -> handleMode01(cmd.substring(2).toInt(16))
            cmd.startsWith("02") && cmd.length >= 4 -> handleMode02(cmd.substring(2, 4).toInt(16))
            cmd == "03" -> handleMode03CurrentDtc()
            cmd == "04" -> {
                dtcsClearedByUser = true
                "44"
            }
            cmd.startsWith("06") && cmd.length == 4 -> handleMode06(cmd.substring(2).toInt(16))
            cmd == "07" -> handleMode07PendingDtc()
            cmd == "0902" -> handleMode09Vin()
            cmd == "0A" -> handleMode0APermanentDtc()
            else -> "NO DATA"
        }
    }

    private fun currentRpm(): Double {
        val jitter = sin(tick * 0.8) * 18.0
        val base = when (enginePhase) {
            SimEnginePhase.KOEO -> 0.0
            SimEnginePhase.CRANKING -> 225.0 + jitter * 0.5
            SimEnginePhase.IDLE -> when (scenario) {
                SimulatorScenario.VACUUM_LEAK -> 920.0 + jitter * 2.5
                SimulatorScenario.FUEL_PUMP_WEAK -> 710.0 + jitter * 2.0
                else -> 760.0 + jitter
            }
            SimEnginePhase.IDLE_AC_LOAD -> 870.0 + jitter
            SimEnginePhase.RPM_2500 -> 2520.0 + jitter * 1.4
            SimEnginePhase.SNAP_THROTTLE -> 3850.0 + jitter * 2.0
            SimEnginePhase.DRIVING_TEST -> 2150.0 + jitter
        }
        val thr = manualThrottlePct
        return if (thr != null && enginePhase != SimEnginePhase.KOEO && enginePhase != SimEnginePhase.CRANKING) {
            (750.0 + thr * 42.0 + jitter).coerceIn(0.0, 6200.0)
        } else {
            base.coerceAtLeast(0.0)
        }
    }

    private fun currentTps(): Double {
        manualThrottlePct?.let { return it.coerceIn(0.0, 100.0) }
        return when (enginePhase) {
            SimEnginePhase.KOEO -> if (tick % 6 == 0) 92.0 else 12.0
            SimEnginePhase.CRANKING -> 14.0
            SimEnginePhase.IDLE -> 13.5
            SimEnginePhase.IDLE_AC_LOAD -> 17.5
            SimEnginePhase.RPM_2500 -> 28.0
            SimEnginePhase.SNAP_THROTTLE -> 84.0
            SimEnginePhase.DRIVING_TEST -> 31.0
        }
    }

    private fun currentBatteryVoltage(): Double {
        val dropBad = scenario == SimulatorScenario.USED_CAR_RESET_TRAP
        return when (enginePhase) {
            SimEnginePhase.KOEO -> if (dropBad) 11.8 else 12.6
            SimEnginePhase.CRANKING -> if (dropBad) 9.1 else 10.7
            SimEnginePhase.IDLE -> if (dropBad) 13.6 else 14.1
            SimEnginePhase.IDLE_AC_LOAD -> if (dropBad) 12.8 else 13.8
            else -> 14.2
        }
    }

    private fun currentStftLtft(): Pair<Double, Double> {
        if (enginePhase == SimEnginePhase.KOEO || enginePhase == SimEnginePhase.CRANKING) return 0.0 to 0.0
        val ripple = sin(tick * 0.7) * 0.9
        return when (scenario) {
            SimulatorScenario.HEALTHY_AVANZA -> (0.8 + ripple) to 1.2
            SimulatorScenario.LEAF_ON_MAF -> when (enginePhase) {
                SimEnginePhase.RPM_2500, SimEnginePhase.SNAP_THROTTLE -> (14.5 + ripple) to 4.2
                else -> (6.2 + ripple) to 3.8
            }
            SimulatorScenario.VACUUM_LEAK -> when (enginePhase) {
                SimEnginePhase.RPM_2500, SimEnginePhase.SNAP_THROTTLE -> (-0.8 + ripple) to 3.2 // Total ~+2.4% (drop tajam!)
                else -> (11.5 + ripple) to 9.8 // Total ~+21.3% saat idle
            }
            SimulatorScenario.FUEL_PUMP_WEAK -> when (enginePhase) {
                SimEnginePhase.RPM_2500, SimEnginePhase.SNAP_THROTTLE -> (14.8 + ripple) to 9.5 // Total ~+24.3% makin tinggi!
                else -> (7.2 + ripple) to 8.4 // Total ~+15.6% saat idle
            }
            SimulatorScenario.CLOGGED_CATALYST_VE -> (2.1 + ripple) to 3.4
            SimulatorScenario.USED_CAR_RESET_TRAP -> (3.5 + ripple) to 1.0
        }
    }

    private fun currentMaf(): Double {
        val rpm = currentRpm()
        if (rpm < 100.0) return 0.0
        if (scenario == SimulatorScenario.LEAF_ON_MAF) {
            // Kasus terkenal: MAF beku di 2.10 g/s akibat daun menempel!
            return 2.10 + sin(tick * 0.3) * 0.03
        }
        val cc = scenario.toVehicleProfile().displacementCc
        val baseTheo = (cc / 1_000_000.0) * (rpm / 120.0) * 1140.0 // ~g/s pada 100% VE
        val veFactor = when (enginePhase) {
            SimEnginePhase.CRANKING -> 0.28
            SimEnginePhase.IDLE -> 0.24
            SimEnginePhase.IDLE_AC_LOAD -> 0.31
            SimEnginePhase.RPM_2500 -> if (scenario == SimulatorScenario.CLOGGED_CATALYST_VE) 0.32 else 0.42
            SimEnginePhase.SNAP_THROTTLE -> if (scenario == SimulatorScenario.CLOGGED_CATALYST_VE) 0.54 else 0.87
            else -> 0.48
        }
        return (baseTheo * veFactor).coerceIn(0.5, 180.0)
    }

    private fun currentMap(): Double {
        return when (enginePhase) {
            SimEnginePhase.KOEO -> 100.0 // Tekanan atmosfer
            SimEnginePhase.CRANKING -> 76.0
            SimEnginePhase.IDLE -> when (scenario) {
                SimulatorScenario.VACUUM_LEAK -> 52.0
                SimulatorScenario.CLOGGED_CATALYST_VE -> 54.0
                else -> 31.0
            }
            SimEnginePhase.IDLE_AC_LOAD -> when (scenario) {
                SimulatorScenario.CLOGGED_CATALYST_VE -> 59.0
                else -> 38.0
            }
            SimEnginePhase.RPM_2500 -> if (scenario == SimulatorScenario.CLOGGED_CATALYST_VE) 66.0 else 36.0
            SimEnginePhase.SNAP_THROTTLE -> if (scenario == SimulatorScenario.CLOGGED_CATALYST_VE) 68.0 else 94.0
            SimEnginePhase.DRIVING_TEST -> 52.0
        }
    }

    private fun handleMode01(pid: Int): String {
        val (stft, ltft) = currentStftLtft()
        val rpm = currentRpm()
        return when (pid) {
            0x01 -> encodeReadiness0101()
            0x04 -> {
                val load = when (enginePhase) {
                    SimEnginePhase.KOEO -> 0.0
                    SimEnginePhase.IDLE -> if (scenario == SimulatorScenario.CLOGGED_CATALYST_VE) 44.0 else 22.0
                    SimEnginePhase.IDLE_AC_LOAD -> 31.0
                    SimEnginePhase.RPM_2500 -> 36.0
                    SimEnginePhase.SNAP_THROTTLE -> if (scenario == SimulatorScenario.CLOGGED_CATALYST_VE) 56.0 else 86.0
                    else -> 28.0
                }
                "41 04 %02X".format((load * 255.0 / 100.0).roundToInt().coerceIn(0, 255))
            }
            0x05 -> { // ECT
                val ect = if (enginePhase == SimEnginePhase.KOEO) 31 else 89
                "41 05 %02X".format((ect + 40).coerceIn(0, 255))
            }
            0x06 -> "41 06 %02X".format(((stft * 128.0 / 100.0) + 128.0).roundToInt().coerceIn(0, 255))
            0x07 -> "41 07 %02X".format(((ltft * 128.0 / 100.0) + 128.0).roundToInt().coerceIn(0, 255))
            0x0B -> "41 0B %02X".format(currentMap().roundToInt().coerceIn(0, 255))
            0x0C -> {
                val raw = (rpm * 4.0).roundToInt().coerceIn(0, 65535)
                "41 0C %02X %02X".format((raw shr 8) and 0xFF, raw and 0xFF)
            }
            0x0D -> {
                val vss = if (enginePhase == SimEnginePhase.DRIVING_TEST) 45 else 0
                "41 0D %02X".format(vss)
            }
            0x0E -> { // Timing advance
                val adv = when (enginePhase) {
                    SimEnginePhase.KOEO -> 0.0
                    SimEnginePhase.IDLE -> 11.5
                    SimEnginePhase.RPM_2500 -> 26.0
                    else -> 18.0
                }
                "41 0E %02X".format(((adv + 64.0) * 2.0).roundToInt().coerceIn(0, 255))
            }
            0x0F -> { // IAT
                val iat = if (enginePhase == SimEnginePhase.KOEO) 30 else 38
                "41 0F %02X".format((iat + 40).coerceIn(0, 255))
            }
            0x10 -> { // MAF
                val raw = (currentMaf() * 100.0).roundToInt().coerceIn(0, 65535)
                "41 10 %02X %02X".format((raw shr 8) and 0xFF, raw and 0xFF)
            }
            0x11 -> "41 11 %02X".format((currentTps() * 255.0 / 100.0).roundToInt().coerceIn(0, 255))
            0x14 -> { // Narrowband O2 B1S1
                val v = if (enginePhase == SimEnginePhase.KOEO) 0.45
                else (0.45 + sin(tick * 1.4) * 0.34).coerceIn(0.08, 0.88)
                "41 14 %02X FF".format((v * 200.0).roundToInt().coerceIn(0, 255))
            }
            0x15 -> { // Downstream O2 B1S2
                val v = if (scenario == SimulatorScenario.CLOGGED_CATALYST_VE) {
                    (0.45 + sin(tick * 1.2) * 0.30).coerceIn(0.10, 0.85)
                } else 0.68
                "41 15 %02X FF".format((v * 200.0).roundToInt().coerceIn(0, 255))
            }
            0x21 -> { // Distance with MIL
                val km = if (scenario == SimulatorScenario.VACUUM_LEAK || scenario == SimulatorScenario.FUEL_PUMP_WEAK) 85 else 0
                "41 21 %02X %02X".format((km shr 8) and 0xFF, km and 0xFF)
            }
            0x24 -> { // Wideband A/F Sensor (khusus Innova / Honda Wideband)
                if (scenario == SimulatorScenario.LEAF_ON_MAF || scenario == SimulatorScenario.VACUUM_LEAK) {
                    val eqRaw = (1.02 * 32768.0).roundToInt().coerceIn(0, 65535)
                    val afVolt = if (scenario == SimulatorScenario.LEAF_ON_MAF) 3.45 else 3.31
                    val vRaw = (afVolt * 65536.0 / 8.0).roundToInt().coerceIn(0, 65535)
                    "41 24 %02X %02X %02X %02X".format((eqRaw shr 8) and 0xFF, eqRaw and 0xFF, (vRaw shr 8) and 0xFF, vRaw and 0xFF)
                } else "NO DATA"
            }
            0x30 -> { // Warmups since DTC clear
                val warmups = if (dtcsClearedByUser || scenario == SimulatorScenario.USED_CAR_RESET_TRAP) 1 else 42
                "41 30 %02X".format(warmups)
            }
            0x31 -> { // Distance since DTC clear (km)
                val km = when {
                    dtcsClearedByUser -> 0
                    scenario == SimulatorScenario.USED_CAR_RESET_TRAP -> 12
                    else -> 2480
                }
                "41 31 %02X %02X".format((km shr 8) and 0xFF, km and 0xFF)
            }
            0x33 -> "41 33 %02X".format(101) // BARO 101 kPa
            0x42 -> { // Control module voltage (mV)
                val mv = (currentBatteryVoltage() * 1000.0).roundToInt().coerceIn(0, 65535)
                "41 42 %02X %02X".format((mv shr 8) and 0xFF, mv and 0xFF)
            }
            0x4E -> { // Time since DTC clear (minutes)
                val mins = when {
                    dtcsClearedByUser -> 0
                    scenario == SimulatorScenario.USED_CAR_RESET_TRAP -> 18
                    else -> 4320
                }
                "41 4E %02X %02X".format((mins shr 8) and 0xFF, mins and 0xFF)
            }
            else -> "NO DATA"
        }
    }

    private fun encodeReadiness0101(): String {
        val activeCount = if (dtcsClearedByUser) 0 else when (scenario) {
            SimulatorScenario.VACUUM_LEAK -> 1
            SimulatorScenario.FUEL_PUMP_WEAK -> 2
            else -> 0
        }
        val milBit = if (activeCount > 0) 0x80 else 0x00
        val a = milBit or activeCount
        val b = 0x07 // Misfire, Fuel, Components supported & ready (bit 4..6 = 0)
        val c = 0xE5 // Catalyst(0), EVAP(2), O2(5), O2 Heater(6), EGR/VVT(7) supported
        val d = if (dtcsClearedByUser || scenario == SimulatorScenario.USED_CAR_RESET_TRAP) {
            0xE5 // 4+ monitor NOT READY (baru di-reset!)
        } else {
            0x00 // Semua monitor READY!
        }
        return "41 01 %02X %02X %02X %02X".format(a, b, c, d)
    }

    private fun handleMode02(pid: Int): String {
        if (dtcsClearedByUser) return "NO DATA"
        if (scenario != SimulatorScenario.VACUUM_LEAK && scenario != SimulatorScenario.FUEL_PUMP_WEAK) return "NO DATA"
        return when (pid) {
            0x05 -> "42 05 00 %02X".format(88 + 40) // ECT 88 C
            0x06 -> {
                val stft = if (scenario == SimulatorScenario.VACUUM_LEAK) 13.0 else 15.0
                "42 06 00 %02X".format(((stft * 128.0 / 100.0) + 128.0).roundToInt())
            }
            0x07 -> {
                val ltft = if (scenario == SimulatorScenario.VACUUM_LEAK) 10.0 else 9.0
                "42 07 00 %02X".format(((ltft * 128.0 / 100.0) + 128.0).roundToInt())
            }
            0x0C -> {
                val rpm = if (scenario == SimulatorScenario.VACUUM_LEAK) 780 else 2650
                val raw = rpm * 4
                "42 0C 00 %02X %02X".format((raw shr 8) and 0xFF, raw and 0xFF)
            }
            0x0D -> {
                val spd = if (scenario == SimulatorScenario.VACUUM_LEAK) 0 else 68
                "42 0D 00 %02X".format(spd)
            }
            else -> "NO DATA"
        }
    }

    private fun handleMode03CurrentDtc(): String {
        if (dtcsClearedByUser) return "43 00"
        return when (scenario) {
            SimulatorScenario.VACUUM_LEAK -> "43 01 01 71" // P0171
            SimulatorScenario.FUEL_PUMP_WEAK -> "43 02 01 71 03 00" // P0171, P0300
            else -> "43 00"
        }
    }

    private fun handleMode07PendingDtc(): String {
        if (dtcsClearedByUser) return "47 00"
        return when (scenario) {
            SimulatorScenario.CLOGGED_CATALYST_VE -> "47 01 04 20" // Pending P0420
            SimulatorScenario.USED_CAR_RESET_TRAP -> "47 01 03 03" // Pending P0303
            else -> "47 00"
        }
    }

    private fun handleMode0APermanentDtc(): String {
        // Permanent DTC TIDAK BISA dihapus oleh Mode 04!
        return when (scenario) {
            SimulatorScenario.USED_CAR_RESET_TRAP -> "4A 02 04 20 03 03" // P0420 + P0303 permanen!
            SimulatorScenario.FUEL_PUMP_WEAK -> "4A 01 01 71"
            else -> "4A 00"
        }
    }

    private fun handleMode06(mid: Int): String {
        val isTrap = scenario == SimulatorScenario.USED_CAR_RESET_TRAP
        val isFuelWeak = scenario == SimulatorScenario.FUEL_PUMP_WEAK
        val count = when (mid) {
            0xA2 -> if (isFuelWeak) 4 else 0 // Silinder 1
            0xA3 -> if (isFuelWeak) 6 else 0 // Silinder 2
            0xA4 -> if (isTrap) 14 else if (isFuelWeak) 5 else 0 // Silinder 3 (misfire dini!)
            0xA5 -> if (isFuelWeak) 4 else 0 // Silinder 4
            else -> return "NO DATA"
        }
        val maxAllowed = 20
        // Format: 46 <MID> <TID=0C> <UASID=24(counts)> <VAL_H> <VAL_L> <MIN_H> <MIN_L> <MAX_H> <MAX_L>
        return "46 %02X 0C 24 00 %02X 00 00 00 %02X".format(mid, count, maxAllowed)
    }

    private fun handleMode09Vin(): String {
        val hexBytes = scenario.vin.toByteArray(Charsets.US_ASCII)
            .joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
        return "49 02 01 $hexBytes"
    }
}
