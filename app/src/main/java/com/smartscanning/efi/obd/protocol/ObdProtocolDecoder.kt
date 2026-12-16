package com.smartscanning.efi.obd.protocol

import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.Mode06TestResult
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.ReadinessMonitor
import com.smartscanning.efi.core.model.ReadinessReport
import kotlin.math.round

/**
 * Decoder byte-level protokol OBD-II standar SAE J1979 / ISO 15031 / ISO 15765-4
 * yang 100% murni Kotlin (dapat diuji unit test tanpa perangkat Android).
 */
object ObdProtocolDecoder {

    private val hexPairRegex = Regex("""[0-9A-Fa-f]{2}""")

    /**
     * Membersihkan respons mentah ELM327 (menghapus SEARCHING..., prompt '>', spasi,
     * dan merakit multi-frame ISO-TP '0: ... 1: ...') menjadi deretan byte hex bersih.
     */
    fun extractPayloadBytes(rawResponse: String, expectedResponseHeaderHex: String): List<Int> {
        val cleanedLines = rawResponse
            .replace("\r", "\n")
            .split("\n")
            .map { it.trim().uppercase() }
            .filter { line ->
                line.isNotEmpty() &&
                    !line.startsWith("SEARCHING") &&
                    !line.startsWith("BUS INIT") &&
                    !line.startsWith("NO DATA") &&
                    !line.startsWith("STOPPED") &&
                    !line.startsWith("UNABLE") &&
                    !line.startsWith("ERROR") &&
                    line != ">"
            }

        if (cleanedLines.isEmpty()) return emptyList()

        // Deteksi format multi-frame ISO-TP berawalan indeks "0:", "1:", "2:"
        val hasIsoTpIndex = cleanedLines.any { Regex("""^[0-9A-F]:.*""").matches(it) }
        val combinedHex = if (hasIsoTpIndex) {
            cleanedLines
                .filter { Regex("""^[0-9A-F]:.*""").matches(it) }
                .joinToString("") { it.substringAfter(":").replace(" ", "") }
        } else {
            // Gabungkan token hex dari baris yang memuat expected header (atau seluruh baris valid)
            val normalizedLines = cleanedLines.map { line ->
                var s = line.replace(">", "").replace(" ", "")
                // Jika ATH1 aktif dan ada 3-hex CAN ID (7E8..7EF) + length byte di depan
                if (s.length >= 8 && (s.startsWith("7E") || s.startsWith("7F"))) {
                    val idx = s.indexOf(expectedResponseHeaderHex.uppercase())
                    if (idx in 3..6) s = s.substring(idx)
                }
                s
            }
            val matching = normalizedLines.filter { it.contains(expectedResponseHeaderHex.uppercase()) }
            (matching.ifEmpty { normalizedLines }).joinToString("")
        }

        val target = expectedResponseHeaderHex.uppercase().replace(" ", "")
        val startIdx = combinedHex.indexOf(target)
        if (startIdx < 0) return emptyList()

        val afterHeader = combinedHex.substring(startIdx + target.length)
        return hexPairRegex.findAll(afterHeader)
            .map { it.value.toInt(16) }
            .toList()
    }

    /**
     * Mem-parse bitmap Supported PIDs (01 00, 01 20, 01 40, 01 60, 01 80).
     * Mengembalikan himpunan kode PID hex 2-digit (misal "0C", "0D", "10").
     */
    fun parseSupportedPidsBitmap(rawResponse: String, basePid: Int): Set<Int> {
        val header = "41%02X".format(basePid)
        val bytes = extractPayloadBytes(rawResponse, header)
        if (bytes.size < 4) return emptySet()
        val result = mutableSetOf<Int>()
        for (byteIndex in 0 until 4) {
            val b = bytes[byteIndex]
            for (bit in 0 until 8) {
                if ((b and (1 shl (7 - bit))) != 0) {
                    val pidNum = basePid + byteIndex * 8 + bit + 1
                    result.add(pidNum)
                }
            }
        }
        return result
    }

    /**
     * Dekode respons Mode 01 (Live Data) atau Mode 02 (Freeze Frame) untuk satu PID standar.
     * Mode 01 merespons header `41 <PID>`, Mode 02 merespons `42 <PID> 00`.
     */
    fun decodeStandardPid(
        pidCode: Int,
        rawResponse: String,
        timestampMs: Long,
        mode: CaptureMode = CaptureMode.OBD_LIVE,
        isFreezeFrame: Boolean = false
    ): PidSample? {
        val header = if (isFreezeFrame) "42%02X".format(pidCode) else "41%02X".format(pidCode)
        var bytes = extractPayloadBytes(rawResponse, header)
        if (isFreezeFrame && bytes.size >= 2) {
            // Byte pertama setelah 42 <PID> adalah nomor frame (00)
            bytes = bytes.drop(1)
        }
        if (bytes.isEmpty()) return null

        val a = bytes[0]
        val b = bytes.getOrNull(1) ?: 0
        val c = bytes.getOrNull(2) ?: 0
        val d = bytes.getOrNull(3) ?: 0

        return when (pidCode) {
            0x04 -> PidSample("Calculated Engine Load", CanonicalPid.CALC_LOAD, round2(a * 100.0 / 255.0), "%", timestampMs, mode)
            0x05 -> PidSample("Engine Coolant Temp (ECT)", CanonicalPid.ECT, round2(a - 40.0), "°C", timestampMs, mode)
            0x06 -> PidSample("Short Term Fuel Trim B1", CanonicalPid.STFT, round2((a - 128.0) * 100.0 / 128.0), "%", timestampMs, mode)
            0x07 -> PidSample("Long Term Fuel Trim B1", CanonicalPid.LTFT, round2((a - 128.0) * 100.0 / 128.0), "%", timestampMs, mode)
            0x0B -> PidSample("Intake Manifold Pressure (MAP)", CanonicalPid.MAP, round2(a.toDouble()), "kPa", timestampMs, mode)
            0x0C -> if (bytes.size >= 2) PidSample("Engine Speed (RPM)", CanonicalPid.RPM, round2((256 * a + b) / 4.0), "rpm", timestampMs, mode) else null
            0x0D -> PidSample("Vehicle Speed", CanonicalPid.VEHICLE_SPEED, round2(a.toDouble()), "km/h", timestampMs, mode)
            0x0E -> PidSample("Ignition Timing Advance", CanonicalPid.IGNITION_ADVANCE, round2(a / 2.0 - 64.0), "°BTDC", timestampMs, mode)
            0x0F -> PidSample("Intake Air Temp (IAT)", CanonicalPid.IAT, round2(a - 40.0), "°C", timestampMs, mode)
            0x10 -> if (bytes.size >= 2) PidSample("Mass Air Flow (MAF)", CanonicalPid.MAF, round2((256 * a + b) / 100.0), "g/s", timestampMs, mode) else null
            0x11 -> PidSample("Throttle Position (TPS)", CanonicalPid.TPS, round2(a * 100.0 / 255.0), "%", timestampMs, mode)
            0x14 -> PidSample("O2 Sensor B1S1", CanonicalPid.O2_B1S1, round3(a / 200.0), "V", timestampMs, mode)
            0x15 -> PidSample("O2 Sensor B1S2", CanonicalPid.O2_B1S2, round3(a / 200.0), "V", timestampMs, mode)
            0x21 -> if (bytes.size >= 2) PidSample("Jarak MIL Menyala", CanonicalPid.DIST_WITH_MIL, round2((256 * a + b).toDouble()), "km", timestampMs, mode) else null
            0x24 -> if (bytes.size >= 4) {
                // Wideband O2 / A-F Sensor (SAE J1979 PID 24): AB = Lambda * 32768, CD = Voltage * 8192 (0..8V)
                val voltage = round3(((256 * c + d) * 8.0) / 65536.0)
                PidSample("A/F Sensor B1S1 (Wideband)", CanonicalPid.AF_B1S1, voltage, "V", timestampMs, mode)
            } else null
            0x34 -> if (bytes.size >= 2) {
                // Wideband Lambda (PID 34): AB = Equivalence Ratio * 32768
                val lambda = round3(((256 * a + b) * 2.0) / 65536.0)
                PidSample("Wideband Lambda (λ)", CanonicalPid.LAMBDA_B1S1, lambda, "λ", timestampMs, mode)
            } else null
            0x30 -> PidSample("Warm-up Sejak DTC Dihapus", CanonicalPid.WARMUPS_SINCE_CLEAR, a.toDouble(), "x", timestampMs, mode)
            0x31 -> if (bytes.size >= 2) PidSample("Jarak Sejak DTC Dihapus", CanonicalPid.DIST_SINCE_CLEAR, round2((256 * a + b).toDouble()), "km", timestampMs, mode) else null
            0x33 -> PidSample("Barometric Pressure (BARO)", CanonicalPid.BARO, round2(a.toDouble()), "kPa", timestampMs, mode)
            0x42 -> if (bytes.size >= 2) PidSample("Control Module Voltage", CanonicalPid.BATTERY_VOLTAGE, round2((256 * a + b) / 1000.0), "V", timestampMs, mode) else null
            0x4E -> if (bytes.size >= 2) PidSample("Waktu Sejak DTC Dihapus", CanonicalPid.TIME_SINCE_CLEAR, round2((256 * a + b).toDouble()), "mnt", timestampMs, mode) else null
            else -> null
        }
    }

    /**
     * Dekode tegangan aki dari perintah `ATRV` (misal "12.6V" atau "14.2V").
     */
    fun parseAtrvVoltage(rawResponse: String): Double? {
        val match = Regex("""(\d{1,2}\.\d{1,2})\s*[Vv]?""").find(rawResponse)
        return match?.groupValues?.get(1)?.toDoubleOrNull()?.let { round2(it) }
    }

    /**
     * Dekode PID `01 01` (Status MIL, jumlah DTC, dan I/M Readiness Monitors untuk mesin bensin).
     */
    fun decodeReadinessPid0101(rawResponse: String): ReadinessReport? {
        val bytes = extractPayloadBytes(rawResponse, "4101")
        if (bytes.size < 4) return null

        val a = bytes[0]
        val b = bytes[1]
        val c = bytes[2]
        val d = bytes[3]

        val milOn = (a and 0x80) != 0
        val dtcCount = a and 0x7F

        // Bit 0..2 byte B = supported continuous (Misfire, Fuel System, Components); Bit 4..6 = incomplete (1 = NOT ready)
        val monitors = mutableListOf<ReadinessMonitor>()
        monitors.add(ReadinessMonitor("Misfire Monitor", supported = (b and 0x01) != 0, ready = (b and 0x10) == 0))
        monitors.add(ReadinessMonitor("Sistem Bahan Bakar", supported = (b and 0x02) != 0, ready = (b and 0x20) == 0))
        monitors.add(ReadinessMonitor("Komponen Menyeluruh", supported = (b and 0x04) != 0, ready = (b and 0x40) == 0))

        // Untuk mesin bensin (bit 3 byte B == 0): Byte C = supported, Byte D = incomplete (1 = NOT ready)
        val sparkIgnitionNames = listOf(
            0 to "Katalisator (Catalyst)",
            1 to "Katalisator Berpemanas",
            2 to "Sistem EVAP",
            3 to "Sistem Udara Sekunder",
            5 to "Sensor Oksigen (O2 / A-F)",
            6 to "Pemanas Sensor O2",
            7 to "Sistem EGR / VVT"
        )
        for ((bit, name) in sparkIgnitionNames) {
            val mask = 1 shl bit
            val sup = (c and mask) != 0
            val ready = (d and mask) == 0
            monitors.add(ReadinessMonitor(name, supported = sup, ready = ready))
        }

        return ReadinessReport(
            milOn = milOn,
            dtcCountReported = dtcCount,
            monitors = monitors
        )
    }

    /**
     * Dekode DTC dari Mode 03 (`43`), Mode 07 (`47`), atau Mode 0A (`4A`) per standar SAE J2012.
     */
    fun decodeDtcResponse(rawResponse: String, status: DtcStatus): List<DtcEntry> {
        val header = when (status) {
            DtcStatus.CURRENT -> "43"
            DtcStatus.PENDING -> "47"
            DtcStatus.PERMANENT -> "4A"
            DtcStatus.HISTORY -> "43"
        }
        val bytes = extractPayloadBytes(rawResponse, header)
        if (bytes.size < 2) return emptyList()

        // Pada CAN (ISO 15765-4), byte pertama setelah 43/47/4A adalah jumlah DTC (1 byte), diikuti pasangan 2 byte!
        // Pada KWP/ISO9141 lama, langsung pasangan 2 byte. Deteksi secara aman:
        val dtcBytes = if (bytes.size % 2 == 1 && bytes[0] * 2 <= bytes.size - 1) {
            bytes.drop(1)
        } else {
            bytes
        }

        val result = mutableListOf<DtcEntry>()
        val seen = mutableSetOf<String>()
        var i = 0
        while (i + 1 < dtcBytes.size) {
            val b1 = dtcBytes[i]
            val b2 = dtcBytes[i + 1]
            i += 2
            if (b1 == 0 && b2 == 0) continue

            val prefix = when ((b1 and 0xC0) shr 6) {
                0 -> 'P'
                1 -> 'C'
                2 -> 'B'
                else -> 'U'
            }
            val d1 = (b1 and 0x30) shr 4
            val d2 = b1 and 0x0F
            val d3 = (b2 and 0xF0) shr 4
            val d4 = b2 and 0x0F
            val code = "%c%X%X%X%X".format(prefix, d1, d2, d3, d4)
            if (seen.add(code)) {
                result.add(
                    DtcEntry(
                        code = code,
                        description = DtcDictionaryId.describe(code),
                        status = status
                    )
                )
            }
        }
        return result
    }

    /**
     * Dekode Mode 06 CAN (ISO 15765-4) khusus untuk MID Misfire Silinder (`A1`..`A8`) & Monitor Emisi.
     * Format standar CAN Mode 06 per record = 9 byte: [MID][TID][UASID][VAL_H][VAL_L][MIN_H][MIN_L][MAX_H][MAX_L]
     * Saat kita mengirim `06 A2`, respons berisi `46 A2 [TID] [UASID] [VH] [VL] [MINH] [MINL] [MAXH] [MAXL]`.
     */
    fun decodeMode06CanResponse(rawResponse: String, requestedMid: Int): List<Mode06TestResult> {
        val header = "46%02X".format(requestedMid)
        val bytes = extractPayloadBytes(rawResponse, header)
        if (bytes.size < 8) return emptyList()

        // Record pertama setelah `46 <MID>` terdiri dari 8 byte; record berikutnya (jika ada) 9 byte diawali MID lagi
        val results = mutableListOf<Mode06TestResult>()
        var idx = 0
        var first = true
        while (idx + (if (first) 8 else 9) <= bytes.size) {
            val mid = if (first) requestedMid else bytes[idx++]
            first = false
            val tid = bytes[idx++]
            val uasid = bytes[idx++]
            val rawVal = (bytes[idx++] shl 8) or bytes[idx++]
            val rawMin = (bytes[idx++] shl 8) or bytes[idx++]
            val rawMax = (bytes[idx++] shl 8) or bytes[idx++]

            val scale = when (uasid) {
                0x24 -> 1.0 // counts
                0x0A -> 0.122 // mV
                0x01 -> 1.0
                else -> 1.0
            }
            val unit = when (uasid) {
                0x24 -> "cnt"
                0x0A -> "mV"
                else -> "cnt"
            }

            val value = round2(rawVal * scale)
            val minL = round2(rawMin * scale)
            val maxL = round2(rawMax * scale)
            val passed = value in minL..maxL

            val cylIdx = if (mid in 0xA2..0xA9) (mid - 0xA1) else null
            val label = when {
                cylIdx != null && tid == 0x0C -> "Misfire Silinder #$cylIdx (Siklus Berjalan)"
                cylIdx != null && tid == 0x0B -> "Misfire Silinder #$cylIdx (Rata-rata 10 Siklus)"
                cylIdx != null -> "Monitor Misfire Silinder #$cylIdx (TID %02X)".format(tid)
                mid == 0x21 -> "Efisiensi Katalisator Bank 1 (TID %02X)".format(tid)
                mid == 0x01 -> "Monitor Sensor O2 B1S1 (TID %02X)".format(tid)
                else -> "Monitor Mode 06 MID %02X / TID %02X".format(mid, tid)
            }

            results.add(
                Mode06TestResult(
                    midHex = "%02X".format(mid),
                    tidHex = "%02X".format(tid),
                    label = label,
                    value = value,
                    minLimit = minL,
                    maxLimit = maxL,
                    unit = unit,
                    passed = passed,
                    cylinderIndex = cylIdx
                )
            )
        }
        return results
    }

    /**
     * Dekode Mode 09 PID 02 (VIN 17 karakter ASCII — hanya disimpan lokal, tidak dikirim ke AI!).
     */
    fun decodeVinMode0902(rawResponse: String): String? {
        val bytes = extractPayloadBytes(rawResponse, "4902")
        if (bytes.size < 10) return null
        val asciiBytes = if (bytes.firstOrNull() == 0x01) bytes.drop(1) else bytes
        val vin = asciiBytes
            .filter { it in 0x30..0x5A }
            .map { it.toChar() }
            .joinToString("")
            .trim()
        return vin.takeIf { it.length >= 11 }?.take(17)
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
    private fun round3(v: Double): Double = round(v * 1000.0) / 1000.0
}

/**
 * Kalkulator Fisika Efisiensi Volumetrik (VE%) untuk Mesin 4-Tak Bensin EFI (Ideal Gas Law).
 *
 * Rumus fisika:
 *   Theoretical Air Mass Flow (g/s) = (Vd_m3 * RPM / 120) * (P_Pa / (R_air * T_K)) * 1000
 *   VE% = (MAF_actual_g_s / Theoretical_Air_Mass_Flow_g_s) * 100
 *
 * Guardrail fisika: Evaluasi untuk deteksi knalpot/katalis/filter mampet HANYA valid pada
 * bukaan gas lebar (TPS >= 70% atau puncak Snap Throttle pada RPM >= 2800).
 */
object VolumetricEfficiencyCalculator {

    private const val R_DRY_AIR = 287.05 // J / (kg * K)

    fun theoreticalAirMassFlowGramsPerSec(
        displacementCc: Int,
        rpm: Double,
        iatCelsius: Double,
        baroKpa: Double = 101.325
    ): Double {
        if (displacementCc <= 0 || rpm <= 0.0) return 0.0
        val vdM3 = displacementCc / 1_000_000.0
        val pressurePa = baroKpa.coerceIn(70.0, 110.0) * 1000.0
        val tempKelvin = (iatCelsius + 273.15).coerceIn(240.0, 390.0)
        val airDensityKgPerM3 = pressurePa / (R_DRY_AIR * tempKelvin)
        val volumetricFlowM3PerSec = vdM3 * (rpm / 120.0) // 4-stroke: 1 intake per 2 rev = RPM / 120 rev/s
        return volumetricFlowM3PerSec * airDensityKgPerM3 * 1000.0
    }

    fun calculateVeFromMaf(
        mafGramsPerSec: Double,
        displacementCc: Int,
        rpm: Double,
        iatCelsius: Double = 35.0,
        baroKpa: Double = 101.325
    ): Double? {
        val theo = theoreticalAirMassFlowGramsPerSec(displacementCc, rpm, iatCelsius, baroKpa)
        if (theo <= 0.05 || mafGramsPerSec <= 0.0) return null
        val ve = (mafGramsPerSec / theo) * 100.0
        return round(ve * 10.0) / 10.0
    }

    /**
     * Estimasi VE% untuk mobil Speed-Density (MAP-only) saat beban tinggi / WOT:
     * Menggunakan rasio tekanan intake terhadap tekanan atmosfer (MAP / BARO) dikoreksi suhu udara.
     */
    fun estimateVeFromMapAtWot(
        mapKpa: Double,
        baroKpa: Double = 101.325,
        calcLoadPct: Double? = null
    ): Double? {
        if (mapKpa <= 0.0 || baroKpa <= 50.0) return null
        val pressureRatioVe = (mapKpa / baroKpa) * 92.0
        val blended = if (calcLoadPct != null && calcLoadPct > 10.0) {
            (pressureRatioVe * 0.55) + (calcLoadPct * 0.45)
        } else {
            pressureRatioVe
        }
        return round(blended.coerceIn(15.0, 125.0) * 10.0) / 10.0
    }
}
