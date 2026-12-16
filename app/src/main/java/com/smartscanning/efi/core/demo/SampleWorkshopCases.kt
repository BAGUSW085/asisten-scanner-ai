package com.smartscanning.efi.core.demo

import com.smartscanning.efi.core.model.AirSensorType
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.ComplaintCategory
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.EngineCondition
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FreezeFrameEntry
import com.smartscanning.efi.core.model.O2SensorType
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.VehicleProfile

/**
 * 2 kasus simulasi realistis berbasis diskusi bengkel untuk pengujian instan sebelum colok ke mobil nyata.
 * Seluruh angka bersifat ilustratif.
 */
object SampleWorkshopCases {

    fun avanzaMafStuckCase(baseTimeMs: Long = System.currentTimeMillis()): EvidenceBasket {
        val scroll = listOf(
            PidSample("Engine Speed", CanonicalPid.RPM, 780.0, "rpm", baseTimeMs, CaptureMode.SCROLL),
            PidSample("MAF", CanonicalPid.MAF, 2.10, "g/s", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Short FT #1", CanonicalPid.STFT, 4.7, "%", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Long FT #1", CanonicalPid.LTFT, 2.3, "%", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Coolant Temp", CanonicalPid.ECT, 84.0, "°C", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Intake Air", CanonicalPid.IAT, 36.0, "°C", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Throttle Pos", CanonicalPid.TPS, 14.5, "%", baseTimeMs, CaptureMode.SCROLL),
            PidSample("IGN Advance", CanonicalPid.IGNITION_ADVANCE, 10.0, "°BTDC", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Calc Load", CanonicalPid.CALC_LOAD, 24.3, "%", baseTimeMs, CaptureMode.SCROLL),
            PidSample("AFS Voltage B1S1", CanonicalPid.AF_B1S1, 3.28, "V", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Battery Voltage", CanonicalPid.BATTERY_VOLTAGE, 13.9, "V", baseTimeMs, CaptureMode.SCROLL)
        )

        val frames = listOf(
            Triple(0L, 820.0, 14.5),
            Triple(2000L, 840.0, 14.6),
            Triple(4000L, 1520.0, 22.0),
            Triple(6000L, 2420.0, 31.5),
            Triple(8000L, 2480.0, 32.1),
            Triple(10000L, 480.0, 14.5)
        )
        val dynamic = frames.flatMap { (offset, rpm, tps) ->
            val t = baseTimeMs + offset
            listOf(
                PidSample("Engine Speed", CanonicalPid.RPM, rpm, "rpm", t, CaptureMode.DYNAMIC),
                PidSample("MAF", CanonicalPid.MAF, 2.10, "g/s", t, CaptureMode.DYNAMIC), // TERKUNCI!
                PidSample("Throttle Pos", CanonicalPid.TPS, tps, "%", t, CaptureMode.DYNAMIC),
                PidSample("Short FT #1", CanonicalPid.STFT, if (rpm > 1800) 21.0 else 4.5, "%", t, CaptureMode.DYNAMIC),
                PidSample("Long FT #1", CanonicalPid.LTFT, 2.3, "%", t, CaptureMode.DYNAMIC)
            )
        }

        return EvidenceBasket(
            vehicle = VehicleProfile(
                brand = "Toyota",
                model = "Avanza 1.3 G (Simulasi)",
                year = 2015,
                transmission = "Manual",
                engineCondition = EngineCondition.IDLE_PANAS,
                airSensorType = AirSensorType.MAF,
                o2SensorType = O2SensorType.WIDEBAND_AF_TOYOTA
            ),
            complaintCategory = ComplaintCategory.MATI_MENDADAK,
            complaintText = "Mesin menyala sekitar 3 detik kemudian mati kembali; lampu Check Engine tidak menyala (0 DTC).",
            dtcChecked = true,
            dtcs = emptyList(),
            freezeFrame = emptyList(),
            scrollSamples = scroll,
            dynamicSamples = dynamic
        )
    }

    fun innovaVacuumLeakCase(baseTimeMs: Long = System.currentTimeMillis()): EvidenceBasket {
        val scroll = listOf(
            PidSample("Engine Speed", CanonicalPid.RPM, 745.0, "rpm", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Short FT #1", CanonicalPid.STFT, 16.4, "%", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Long FT #1", CanonicalPid.LTFT, 21.1, "%", baseTimeMs, CaptureMode.SCROLL),
            PidSample("MAF", CanonicalPid.MAF, 2.35, "g/s", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Coolant Temp", CanonicalPid.ECT, 90.0, "°C", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Intake Air", CanonicalPid.IAT, 42.0, "°C", baseTimeMs, CaptureMode.SCROLL),
            PidSample("AFS Voltage B1S1", CanonicalPid.AF_B1S1, 3.58, "V", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Throttle Pos", CanonicalPid.TPS, 15.1, "%", baseTimeMs, CaptureMode.SCROLL),
            PidSample("IGN Advance", CanonicalPid.IGNITION_ADVANCE, 12.5, "°BTDC", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Calc Load", CanonicalPid.CALC_LOAD, 29.8, "%", baseTimeMs, CaptureMode.SCROLL),
            PidSample("Battery Voltage", CanonicalPid.BATTERY_VOLTAGE, 14.1, "V", baseTimeMs, CaptureMode.SCROLL)
        )

        val freezeFrame = listOf(
            FreezeFrameEntry("Engine Speed", CanonicalPid.RPM, 740.0, "rpm"),
            FreezeFrameEntry("Vehicle Speed", CanonicalPid.VEHICLE_SPEED, 0.0, "km/h"),
            FreezeFrameEntry("Coolant Temp", CanonicalPid.ECT, 89.0, "°C"),
            FreezeFrameEntry("Short FT #1", CanonicalPid.STFT, 16.4, "%"),
            FreezeFrameEntry("Long FT #1", CanonicalPid.LTFT, 21.1, "%")
        )

        val dynSteps = listOf(
            // offset, rpm, maf, stft, ltft
            arrayOf(0.0, 745.0, 2.35, 16.4, 21.1),
            arrayOf(2000.0, 750.0, 2.38, 15.8, 21.1),
            arrayOf(4000.0, 1620.0, 6.10, 7.4, 14.2),
            arrayOf(6000.0, 2480.0, 10.40, 1.1, 5.8),
            arrayOf(8000.0, 2510.0, 10.65, -0.8, 3.2),
            arrayOf(10000.0, 2490.0, 10.50, -0.4, 2.9)
        )
        val dynamic = dynSteps.flatMap { row ->
            val t = baseTimeMs + row[0].toLong()
            listOf(
                PidSample("Engine Speed", CanonicalPid.RPM, row[1], "rpm", t, CaptureMode.DYNAMIC),
                PidSample("MAF", CanonicalPid.MAF, row[2], "g/s", t, CaptureMode.DYNAMIC),
                PidSample("Short FT #1", CanonicalPid.STFT, row[3], "%", t, CaptureMode.DYNAMIC),
                PidSample("Long FT #1", CanonicalPid.LTFT, row[4], "%", t, CaptureMode.DYNAMIC),
                PidSample("Throttle Pos", CanonicalPid.TPS, if (row[1] > 1800) 27.6 else 15.1, "%", t, CaptureMode.DYNAMIC)
            )
        }

        return EvidenceBasket(
            vehicle = VehicleProfile(
                brand = "Toyota",
                model = "Innova 2.0 G (Simulasi)",
                year = 2014,
                transmission = "Otomatis",
                engineCondition = EngineCondition.IDLE_PANAS,
                airSensorType = AirSensorType.MAF,
                o2SensorType = O2SensorType.WIDEBAND_AF_TOYOTA
            ),
            complaintCategory = ComplaintCategory.IDLE_TIDAK_STABIL,
            complaintText = "Mesin pincang dan bergetar saat idle, konsumsi BBM boros, serta lampu Check Engine menyala.",
            dtcChecked = true,
            dtcs = listOf(DtcEntry("P0171", "System Too Lean (Bank 1)", DtcStatus.CURRENT)),
            freezeFrame = freezeFrame,
            scrollSamples = scroll,
            dynamicSamples = dynamic
        )
    }
}
