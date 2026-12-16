package com.smartscanning.efi.core.pid

import com.smartscanning.efi.core.model.AirSensorType
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.O2SensorType
import com.smartscanning.efi.core.model.PidSample
import java.util.Locale

/**
 * Normalisasi satuan, deteksi otomatis tipe sensor udara (MAF vs MAP) & O2/A-F Sensor,
 * serta pemilihan PID prioritas berdasarkan keluhan & DTC untuk polling adaptif ELM327.
 */
object PidNormalizer {

    fun normalizeValueAndUnit(pid: CanonicalPid?, rawValue: Double, rawUnit: String): Pair<Double, String> {
        val u = rawUnit.lowercase(Locale.ROOT).trim()
        return when (pid) {
            CanonicalPid.ECT, CanonicalPid.IAT -> {
                if (u == "°f" || u == "f" || u.contains("fahr")) {
                    round2((rawValue - 32.0) * 5.0 / 9.0) to "°C"
                } else round2(rawValue) to "°C"
            }
            CanonicalPid.MAP, CanonicalPid.BARO -> when {
                u.contains("inhg") -> round2(rawValue * 3.38639) to "kPa"
                u == "psi" -> round2(rawValue * 6.89476) to "kPa"
                u == "mmhg" -> round2(rawValue * 0.133322) to "kPa"
                u == "bar" -> round2(rawValue * 100.0) to "kPa"
                else -> round2(rawValue) to "kPa"
            }
            CanonicalPid.O2_B1S1, CanonicalPid.O2_B1S2, CanonicalPid.AF_B1S1, CanonicalPid.BATTERY_VOLTAGE -> {
                if (u == "mv") round3(rawValue / 1000.0) to "V" else round3(rawValue) to "V"
            }
            CanonicalPid.VEHICLE_SPEED -> {
                if (u == "mph") round2(rawValue * 1.60934) to "km/h" else round2(rawValue) to "km/h"
            }
            null -> round2(rawValue) to rawUnit.ifBlank { "-" }
            else -> round2(rawValue) to pid.standardUnit
        }
    }

    fun detectAirSensorType(samples: List<PidSample>): AirSensorType {
        val hasMaf = samples.any { it.pid == CanonicalPid.MAF && it.value > 0.0 }
        val hasMap = samples.any { it.pid == CanonicalPid.MAP && it.value > 0.0 }
        return when {
            hasMaf && hasMap -> AirSensorType.BOTH
            hasMaf -> AirSensorType.MAF
            hasMap -> AirSensorType.MAP
            else -> AirSensorType.UNKNOWN
        }
    }

    fun detectO2SensorType(samples: List<PidSample>): O2SensorType {
        if (samples.any { it.pid == CanonicalPid.AF_B1S1 || it.pid == CanonicalPid.LAMBDA_B1S1 }) {
            return O2SensorType.WIDEBAND_AF_TOYOTA
        }
        val o2Samples = samples.filter { it.pid == CanonicalPid.O2_B1S1 }
        if (o2Samples.isEmpty()) return O2SensorType.UNKNOWN
        return if (o2Samples.any { it.value > 1.5 }) O2SensorType.WIDEBAND_AF_TOYOTA else O2SensorType.NARROWBAND
    }

    fun recommendedPidsFor(
        category: ComplaintCategory,
        dtcs: List<DtcEntry> = emptyList()
    ): List<CanonicalPid> {
        val base = when (category) {
            ComplaintCategory.MATI_MENDADAK -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.MAF, CanonicalPid.MAP,
                CanonicalPid.STFT, CanonicalPid.ECT, CanonicalPid.TPS,
                CanonicalPid.BATTERY_VOLTAGE
            )
            ComplaintCategory.BREBET_PINCANG -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.STFT, CanonicalPid.LTFT,
                CanonicalPid.MAF, CanonicalPid.IGNITION_ADVANCE,
                CanonicalPid.CALC_LOAD, CanonicalPid.O2_B1S1
            )
            ComplaintCategory.BOROS_BBM -> mutableListOf(
                CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.O2_B1S1,
                CanonicalPid.AF_B1S1, CanonicalPid.ECT, CanonicalPid.IAT,
                CanonicalPid.MAF, CanonicalPid.CALC_LOAD
            )
            ComplaintCategory.IDLE_TIDAK_STABIL -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.STFT, CanonicalPid.LTFT,
                CanonicalPid.MAP, CanonicalPid.TPS, CanonicalPid.ECT,
                CanonicalPid.BATTERY_VOLTAGE
            )
            ComplaintCategory.TENAGA_LOYO -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.MAF, CanonicalPid.MAP,
                CanonicalPid.VOLUMETRIC_EFF, CanonicalPid.TPS,
                CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.CALC_LOAD
            )
            ComplaintCategory.LAMPU_CEL, ComplaintCategory.INSPEKSI_BEKAS -> mutableListOf(
                CanonicalPid.RPM, CanonicalPid.STFT, CanonicalPid.LTFT,
                CanonicalPid.MAF, CanonicalPid.O2_B1S1, CanonicalPid.O2_B1S2,
                CanonicalPid.ECT, CanonicalPid.BATTERY_VOLTAGE
            )
        }
        dtcs.forEach { dtc ->
            when {
                dtc.code.startsWith("P017") -> listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.MAF, CanonicalPid.MAP).forEach { if (it !in base) base.add(0, it) }
                dtc.code.startsWith("P030") -> listOf(CanonicalPid.IGNITION_ADVANCE, CanonicalPid.STFT, CanonicalPid.CALC_LOAD).forEach { if (it !in base) base.add(0, it) }
                dtc.code.startsWith("P011") -> listOf(CanonicalPid.ECT, CanonicalPid.IAT).forEach { if (it !in base) base.add(0, it) }
            }
        }
        return base.distinct().take(8)
    }

    private fun round2(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0
    private fun round3(v: Double): Double = kotlin.math.round(v * 1000.0) / 1000.0
}
