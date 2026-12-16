package com.smartscanning.efi.core.pid

import com.smartscanning.efi.core.model.AirSensorType
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.FreezeFrameEntry
import com.smartscanning.efi.core.model.O2SensorType
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.UnknownPidEntry
import java.util.Locale

data class ParsedScreenBatch(
    val recognizedSamples: List<PidSample>,
    val unknownPids: List<UnknownPidEntry>,
    val dtcs: List<DtcEntry>
)

/**
 * Kamus alias PID untuk Toyota, Daihatsu, Honda, Mitsubishi, Suzuki, Nissan pada Diagzone Pro 2,
 * sekaligus normalisasi satuan dan deteksi otomatis tipe sensor (MAF vs MAP, O2 Narrowband vs Wideband A/F).
 */
object PidNormalizer {

    private val aliasMap: List<Pair<CanonicalPid, List<String>>> = listOf(
        CanonicalPid.RPM to listOf(
            "engine speed", "engine rpm", "rpm", "putaran mesin", "eng speed", "ne speed"
        ),
        CanonicalPid.MAF to listOf(
            "mass air flow", "maf", "air flow rate", "intake air flow", "air mass", "vg sensor"
        ),
        CanonicalPid.MAP to listOf(
            "intake manifold absolute pressure", "manifold absolute pressure", "manifold pressure",
            "map sensor", "map", "intake pressure", "pim", "barometric"
        ),
        CanonicalPid.STFT to listOf(
            "short ft #1", "short ft b1", "short term fuel trim", "stft b1", "stft",
            "short fuel trim", "o2 feedback trim", "short term ft", "sft b1", "short ft1"
        ),
        CanonicalPid.LTFT to listOf(
            "long ft #1", "long ft b1", "long term fuel trim", "ltft b1", "ltft",
            "long fuel trim", "long term ft", "lft b1", "long ft1"
        ),
        CanonicalPid.AF_B1S1 to listOf(
            "afs voltage b1s1", "afs b1s1", "a/f sensor", "af sensor", "air fuel ratio sensor",
            "afs voltage", "wideband o2", "a/f lambda", "o2s b1s1 (af)"
        ),
        CanonicalPid.O2_B1S1 to listOf(
            "o2s b1s1", "o2 b1s1", "o2 sensor b1s1", "oxygen sensor b1s1", "o2s11",
            "ho2s b1s1", "o2 sensor 1", "o2 voltage b1s1", "oxygen sensor 1"
        ),
        CanonicalPid.O2_B1S2 to listOf(
            "o2s b1s2", "o2 b1s2", "o2 sensor b1s2", "oxygen sensor b1s2", "o2s12",
            "ho2s b1s2", "o2 sensor 2", "rear o2", "downstream o2"
        ),
        CanonicalPid.ECT to listOf(
            "coolant temp", "engine coolant temp", "water temp", "ect", "suhu air",
            "suhu pendingin", "engine coolant", "coolant temperature"
        ),
        CanonicalPid.IAT to listOf(
            "intake air temp", "intake air", "iat", "air intake temp", "suhu udara masuk",
            "intake temperature"
        ),
        CanonicalPid.TPS to listOf(
            "throttle pos", "throttle position", "tps", "throttle opening", "throttle valve",
            "absolute throttle", "bukaan throttle", "vta1"
        ),
        CanonicalPid.IGNITION_ADVANCE to listOf(
            "ign advance", "ignition advance", "spark advance", "timing advance",
            "ignition timing", "sudut pengapian", "ign timing"
        ),
        CanonicalPid.CALC_LOAD to listOf(
            "calc load", "calculated load", "engine load", "beban mesin", "calculated engine load"
        ),
        CanonicalPid.BATTERY_VOLTAGE to listOf(
            "battery voltage", "ig voltage", "batt voltage", "tegangan aki", "control module voltage",
            "+b voltage", "battery", "ecu voltage"
        ),
        CanonicalPid.INJECTOR_PW to listOf(
            "injector", "injection duration", "injector pulse", "inj pulse", "injection time",
            "injector pw"
        ),
        CanonicalPid.MISFIRE_COUNT to listOf(
            "misfire", "cyl #1 misfire", "cyl #2 misfire", "cyl #3 misfire", "cyl #4 misfire",
            "all cyl misfire", "misfire count"
        ),
        CanonicalPid.ISC_DUTY to listOf(
            "isc duty", "isc step", "iacv", "idle air control", "isc position", "idle speed control"
        ),
        CanonicalPid.VEHICLE_SPEED to listOf(
            "vehicle speed", "vss", "kecepatan kendaraan", "spd"
        )
    )

    private val dtcRegex = Regex("""\b([PBCU][0-3][0-9A-F]{3})\b""", RegexOption.IGNORE_CASE)
    private val numericTokenRegex = Regex("""([+-]?\d+(?:[.,]\d+)?)\s*(rpm|g/s|gm/s|kpa|inhg|psi|mmhg|%|°c|c|°f|f|mv|v|ms|°btdc|deg|°|km/h|mph|cnt)?""", RegexOption.IGNORE_CASE)

    fun mapPidName(rawName: String): CanonicalPid? {
        val cleaned = rawName.lowercase(Locale.ROOT)
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isEmpty()) return null

        // Hindari "barometric" menimpa MAP jika jelas baro
        if (cleaned.contains("baro") && !cleaned.contains("manifold")) return null
        // Hindari "bank 2" tercampur jika ada spesifik B2, tetap biarkan B1S2 diprioritaskan sebelum B1S1
        if (cleaned.contains("b1s2") || cleaned.contains("sensor 2") || cleaned.contains("s12")) {
            if (cleaned.contains("o2") || cleaned.contains("oxygen")) return CanonicalPid.O2_B1S2
        }

        for ((canonical, aliases) in aliasMap) {
            if (aliases.any { alias ->
                    cleaned == alias ||
                        cleaned.contains(alias) ||
                        (alias.length >= 4 && cleaned.replace("-", " ").contains(alias))
                }) {
                // Pastikan "map" pendek tidak salah cocok ke kata "mapping" atau "ramp"
                if (canonical == CanonicalPid.MAP && !cleaned.contains("manifold") && !cleaned.contains("intake") && !cleaned.contains("pim")) {
                    if (!Regex("""\bmap\b""").containsMatchIn(cleaned)) continue
                }
                if (canonical == CanonicalPid.MAF && !cleaned.contains("mass") && !cleaned.contains("air flow")) {
                    if (!Regex("""\bmaf\b""").containsMatchIn(cleaned)) continue
                }
                if (canonical == CanonicalPid.ECT && !cleaned.contains("coolant") && !cleaned.contains("water")) {
                    if (!Regex("""\bect\b""").containsMatchIn(cleaned)) continue
                }
                if (canonical == CanonicalPid.IAT && !cleaned.contains("intake")) {
                    if (!Regex("""\biat\b""").containsMatchIn(cleaned)) continue
                }
                return canonical
            }
        }
        return null
    }

    /**
     * Normalisasi satuan ke standar SI bengkel (°C, kPa, V, g/s, %, rpm, ms, km/h).
     */
    fun normalizeValueAndUnit(pid: CanonicalPid?, rawValue: Double, rawUnit: String): Pair<Double, String> {
        val u = rawUnit.lowercase(Locale.ROOT).trim()
        return when (pid) {
            CanonicalPid.ECT, CanonicalPid.IAT -> {
                if (u == "°f" || u == "f" || u.contains("fahr")) {
                    val celsius = (rawValue - 32.0) * 5.0 / 9.0
                    round2(celsius) to "°C"
                } else {
                    round2(rawValue) to "°C"
                }
            }
            CanonicalPid.MAP -> when {
                u.contains("inhg") -> round2(rawValue * 3.38639) to "kPa"
                u == "psi" -> round2(rawValue * 6.89476) to "kPa"
                u == "mmhg" -> round2(rawValue * 0.133322) to "kPa"
                u == "bar" -> round2(rawValue * 100.0) to "kPa"
                else -> round2(rawValue) to "kPa"
            }
            CanonicalPid.O2_B1S1, CanonicalPid.O2_B1S2, CanonicalPid.AF_B1S1, CanonicalPid.BATTERY_VOLTAGE -> {
                if (u == "mv") round3(rawValue / 1000.0) to "V"
                else round3(rawValue) to "V"
            }
            CanonicalPid.VEHICLE_SPEED -> {
                if (u == "mph") round2(rawValue * 1.60934) to "km/h"
                else round2(rawValue) to "km/h"
            }
            null -> round2(rawValue) to rawUnit.ifBlank { "-" }
            else -> round2(rawValue) to pid.standardUnit
        }
    }

    /**
     * Mem-parse daftar baris teks mentah dari Accessibility Service atau OCR layar Diagzone Pro 2.
     * Mendukung format 1 baris ("Engine Speed 780 rpm") maupun 2-3 node berurutan ("Engine Speed", "780", "rpm").
     */
    fun parseScreenLines(
        lines: List<String>,
        timestampMs: Long,
        mode: CaptureMode
    ): ParsedScreenBatch {
        val recognized = mutableListOf<PidSample>()
        val unknowns = mutableListOf<UnknownPidEntry>()
        val dtcs = mutableListOf<DtcEntry>()
        val seenDtcCodes = mutableSetOf<String>()

        val cleanLines = lines.map { it.trim() }.filter { it.isNotEmpty() }
        var i = 0
        while (i < cleanLines.size) {
            val line = cleanLines[i]

            // 1. Cek apakah baris memuat kode DTC (P0171, P0300, dll.)
            val dtcMatch = dtcRegex.find(line)
            if (dtcMatch != null) {
                val code = dtcMatch.groupValues[1].uppercase(Locale.ROOT)
                if (seenDtcCodes.add(code)) {
                    val status = detectDtcStatus(line + " " + cleanLines.getOrNull(i + 1).orEmpty())
                    val descInline = line.substringAfter(dtcMatch.value).trim(' ', '-', ':', '|')
                    val descNext = if (descInline.length < 4) cleanLines.getOrNull(i + 1)?.takeIf {
                        dtcRegex.find(it) == null && !isPureNumeric(it)
                    }.orEmpty() else ""
                    dtcs.add(
                        DtcEntry(
                            code = code,
                            description = (if (descInline.length >= 4) descInline else descNext).ifBlank { "Kode kerusakan terdeteksi" },
                            status = status
                        )
                    )
                }
                i++
                continue
            }

            // 2. Cek apakah 1 baris sekaligus berisi "Nama Parameter : Nilai Satuan"
            val inlineParsed = tryParseSingleLinePid(line)
            if (inlineParsed != null) {
                val (rawName, numVal, rawUnit) = inlineParsed
                val mapped = mapPidName(rawName)
                if (mapped != null) {
                    val (normVal, normUnit) = normalizeValueAndUnit(mapped, numVal, rawUnit)
                    recognized.add(PidSample(rawName, mapped, normVal, normUnit, timestampMs, mode))
                } else if (looksLikeParameterLabel(rawName)) {
                    unknowns.add(UnknownPidEntry(rawName, numVal.toString(), rawUnit.ifBlank { "-" }))
                }
                i++
                continue
            }

            // 3. Cek pola 2-3 node Diagzone ListView: [Nama Parameter], [Nilai], (opsional)[Satuan]
            val next = cleanLines.getOrNull(i + 1)
            if (next != null && looksLikeParameterLabel(line)) {
                val valMatch = parseNumericWithOptionalUnit(next)
                if (valMatch != null) {
                    val (numVal, unitFromVal) = valMatch
                    val third = cleanLines.getOrNull(i + 2)
                    val unitFromThird = if (unitFromVal.isBlank() && third != null && isUnitToken(third)) third else ""
                    val finalUnit = unitFromVal.ifBlank { unitFromThird }
                    val mapped = mapPidName(line)
                    if (mapped != null) {
                        val (normVal, normUnit) = normalizeValueAndUnit(mapped, numVal, finalUnit)
                        recognized.add(PidSample(line, mapped, normVal, normUnit, timestampMs, mode))
                    } else {
                        unknowns.add(UnknownPidEntry(line, numVal.toString(), finalUnit.ifBlank { "-" }))
                    }
                    i += if (unitFromThird.isNotEmpty()) 3 else 2
                    continue
                }
            }
            i++
        }

        return ParsedScreenBatch(recognized, unknowns, dtcs)
    }

    fun toFreezeFrameEntries(samples: List<PidSample>): List<FreezeFrameEntry> =
        samples.distinctBy { it.pid ?: it.rawName }.map {
            FreezeFrameEntry(
                rawName = it.rawName,
                pid = it.pid,
                value = it.value,
                unit = it.unit
            )
        }

    /**
     * Deteksi tipe sensor udara hanya dari PID yang benar-benar ada (tidak menebak berdasarkan model mobil).
     */
    fun detectAirSensorType(samples: List<PidSample>): AirSensorType {
        val hasMaf = samples.any { it.pid == CanonicalPid.MAF }
        val hasMap = samples.any { it.pid == CanonicalPid.MAP }
        return when {
            hasMaf && hasMap -> AirSensorType.BOTH
            hasMaf -> AirSensorType.MAF
            hasMap -> AirSensorType.MAP
            else -> AirSensorType.UNKNOWN
        }
    }

    /**
     * Deteksi Wideband A/F Sensor Toyota (~2.5-4.5V) vs Narrowband O2 (0.0-1.2V) dari PID & nilai aktual.
     */
    fun detectO2SensorType(samples: List<PidSample>): O2SensorType {
        if (samples.any { it.pid == CanonicalPid.AF_B1S1 }) return O2SensorType.WIDEBAND_AF_TOYOTA
        val o2Samples = samples.filter { it.pid == CanonicalPid.O2_B1S1 }
        if (o2Samples.isEmpty()) return O2SensorType.UNKNOWN
        return if (o2Samples.any { it.value > 1.5 }) {
            O2SensorType.WIDEBAND_AF_TOYOTA
        } else {
            O2SensorType.NARROWBAND
        }
    }

    /**
     * FR-23: Panduan 6-8 parameter wajib untuk dicentang di Diagzone Pro 2 berdasarkan keluhan & DTC.
     */
    fun recommendedPidsFor(
        category: ComplaintCategory,
        dtcs: List<DtcEntry> = emptyList()
    ): List<CanonicalPid> {
        val base = when (category) {
            ComplaintCategory.MATI_MENDADAK -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.MAF, CanonicalPid.MAP,
                CanonicalPid.STFT, CanonicalPid.ECT, CanonicalPid.TPS,
                CanonicalPid.BATTERY_VOLTAGE, CanonicalPid.INJECTOR_PW
            )
            ComplaintCategory.BREBET_PINCANG -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.STFT, CanonicalPid.LTFT,
                CanonicalPid.MAF, CanonicalPid.IGNITION_ADVANCE,
                CanonicalPid.CALC_LOAD, CanonicalPid.MISFIRE_COUNT, CanonicalPid.O2_B1S1
            )
            ComplaintCategory.BOROS_BBM -> mutableListOf(
                CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.O2_B1S1,
                CanonicalPid.AF_B1S1, CanonicalPid.ECT, CanonicalPid.IAT,
                CanonicalPid.MAF, CanonicalPid.CALC_LOAD
            )
            ComplaintCategory.IDLE_TIDAK_STABIL -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.STFT, CanonicalPid.LTFT,
                CanonicalPid.MAP, CanonicalPid.TPS, CanonicalPid.ECT,
                CanonicalPid.ISC_DUTY, CanonicalPid.BATTERY_VOLTAGE
            )
            ComplaintCategory.TENAGA_LOYO -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.MAF, CanonicalPid.MAP,
                CanonicalPid.TPS, CanonicalPid.STFT, CanonicalPid.LTFT,
                CanonicalPid.IGNITION_ADVANCE, CanonicalPid.CALC_LOAD
            )
            ComplaintCategory.LAMPU_CEL -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.STFT, CanonicalPid.LTFT,
                CanonicalPid.MAF, CanonicalPid.O2_B1S1, CanonicalPid.O2_B1S2,
                CanonicalPid.ECT, CanonicalPid.BATTERY_VOLTAGE
            )
        }

        // Sesuaikan tambahan jika ada DTC spesifik
        dtcs.forEach { dtc ->
            when {
                dtc.code.startsWith("P017") -> {
                    listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.MAF, CanonicalPid.MAP, CanonicalPid.O2_B1S1)
                        .forEach { if (it !in base) base.add(0, it) }
                }
                dtc.code.startsWith("P030") -> {
                    listOf(CanonicalPid.MISFIRE_COUNT, CanonicalPid.IGNITION_ADVANCE, CanonicalPid.STFT, CanonicalPid.CALC_LOAD)
                        .forEach { if (it !in base) base.add(0, it) }
                }
                dtc.code.startsWith("P011") -> {
                    listOf(CanonicalPid.ECT, CanonicalPid.IAT).forEach { if (it !in base) base.add(0, it) }
                }
            }
        }
        return base.distinct().take(8)
    }

    private fun detectDtcStatus(text: String): DtcStatus {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("pending") -> DtcStatus.PENDING
            lower.contains("history") || lower.contains("stored") || lower.contains("past") -> DtcStatus.HISTORY
            else -> DtcStatus.CURRENT
        }
    }

    private fun tryParseSingleLinePid(line: String): Triple<String, Double, String>? {
        val parts = line.split(Regex("""[:|\t]"""), limit = 2)
        if (parts.size == 2) {
            val parsedNum = parseNumericWithOptionalUnit(parts[1].trim())
            if (parsedNum != null && parts[0].trim().length >= 2) {
                return Triple(parts[0].trim(), parsedNum.first, parsedNum.second)
            }
        }
        // Format spasi: "Engine Speed   780 rpm" atau "MAF 2.10 g/s"
        val match = Regex("""^([A-Za-z][A-Za-z0-9\s#/\-()]{1,42}?)\s+([+-]?\d+(?:[.,]\d+)?)\s*(rpm|g/s|gm/s|kpa|inhg|psi|mmhg|%|°c|c|°f|f|mv|v|ms|°btdc|deg|°|km/h|mph|cnt)?$""", RegexOption.IGNORE_CASE)
            .find(line)
        if (match != null) {
            val name = match.groupValues[1].trim()
            val value = match.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
            val unit = match.groupValues[3].trim()
            if (name.length >= 2) return Triple(name, value, unit)
        }
        return null
    }

    private fun parseNumericWithOptionalUnit(text: String): Pair<Double, String>? {
        val trimmed = text.trim()
        val m = numericTokenRegex.matchEntire(trimmed) ?: return null
        val value = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val unit = m.groupValues[2].trim()
        return value to unit
    }

    private fun isPureNumeric(text: String): Boolean =
        Regex("""^[+-]?\d+(?:[.,]\d+)?$""").matches(text.trim())

    private fun isUnitToken(text: String): Boolean {
        val u = text.lowercase(Locale.ROOT).trim()
        return u in setOf("rpm", "g/s", "gm/s", "kpa", "inhg", "psi", "mmhg", "%", "°c", "c", "°f", "f", "mv", "v", "ms", "°btdc", "deg", "°", "km/h", "mph", "cnt", "btdc")
    }

    private fun looksLikeParameterLabel(text: String): Boolean {
        if (text.length < 2 || text.length > 52) return false
        if (isPureNumeric(text) || isUnitToken(text)) return false
        val lower = text.lowercase(Locale.ROOT)
        val ignoredUiWords = setOf(
            "back", "ok", "cancel", "report", "record", "graph", "combine", "value", "unit",
            "name", "select all", "clear", "read data stream", "diagzone", "save", "share", "help"
        )
        if (lower in ignoredUiWords) return false
        return text.any { it.isLetter() }
    }

    private fun round2(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0
    private fun round3(v: Double): Double = kotlin.math.round(v * 1000.0) / 1000.0
}
