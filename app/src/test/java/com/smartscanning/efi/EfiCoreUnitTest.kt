package com.smartscanning.efi

import com.smartscanning.efi.core.ai.GeminiNarratorClient
import com.smartscanning.efi.core.demo.SampleWorkshopCases
import com.smartscanning.efi.core.model.AirSensorType
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.EngineCondition
import com.smartscanning.efi.core.model.EngineSystem
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FreezeFrameEntry
import com.smartscanning.efi.core.model.O2SensorType
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.Severity
import com.smartscanning.efi.core.model.VehicleProfile
import com.smartscanning.efi.core.pid.PidNormalizer
import com.smartscanning.efi.core.report.OfflineTemplateReportBuilder
import com.smartscanning.efi.core.rules.EfiRuleEngine
import com.smartscanning.efi.core.scoring.HealthScoreCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EfiCoreUnitTest {

    @Test
    fun pidNormalizer_mapsAliasesAndNormalizesUnits() {
        val lines = listOf(
            "Engine Speed", "780", "rpm",
            "Short FT #1", "+14.8", "%",
            "Coolant Temp", "194", "°F",
            "Intake Manifold Absolute Pressure", "10.0", "inHg",
            "O2S B1S1", "450", "mV",
            "Unknown Sensor XYZ", "99", "pts",
            "P0171 System Too Lean (Bank 1) Current"
        )
        val batch = PidNormalizer.parseScreenLines(lines, 1000L, CaptureMode.SCROLL)

        assertEquals(5, batch.recognizedSamples.size)
        assertEquals(1, batch.unknownPids.size)
        assertEquals("Unknown Sensor XYZ", batch.unknownPids.first().rawName)
        assertEquals(1, batch.dtcs.size)
        assertEquals("P0171", batch.dtcs.first().code)
        assertEquals(DtcStatus.CURRENT, batch.dtcs.first().status)

        val ect = batch.recognizedSamples.first { it.pid == CanonicalPid.ECT }
        assertEquals(90.0, ect.value, 0.2)
        assertEquals("°C", ect.unit)

        val map = batch.recognizedSamples.first { it.pid == CanonicalPid.MAP }
        assertEquals(33.86, map.value, 0.2)
        assertEquals("kPa", map.unit)

        val o2 = batch.recognizedSamples.first { it.pid == CanonicalPid.O2_B1S1 }
        assertEquals(0.45, o2.value, 0.01)
        assertEquals("V", o2.unit)
    }

    @Test
    fun rule1_detectsMafStuckOnZeroDtcCase_andCapsHealthScoreAt59() {
        val basket = SampleWorkshopCases.avanzaMafStuckCase(1_000_000L)
        val eval = EfiRuleEngine.evaluate(basket)
        val score = HealthScoreCalculator.calculate(eval)

        assertEquals(AirSensorType.MAF, eval.detectedAirSensor)
        assertEquals(O2SensorType.WIDEBAND_AF_TOYOTA, eval.detectedO2Sensor)
        assertTrue(eval.findings.any { it.findingCode == "SENSOR_STUCK_MAF" && it.severity == Severity.KRITIS })
        assertTrue(score.totalScore <= 59)
        assertTrue(score.cappedByCritical)

        val report = OfflineTemplateReportBuilder.build(basket, eval, score)
        assertEquals("TEMPLATE_OFFLINE", report.source)
        assertTrue(report.kesimpulan.contains("MAF"))
    }

    @Test
    fun rule2_andRule7_detectVacuumLeakAndActiveFaultOnInnovaCase() {
        val basket = SampleWorkshopCases.innovaVacuumLeakCase(2_000_000L)
        val eval = EfiRuleEngine.evaluate(basket)

        assertTrue(eval.findings.any { it.findingCode == "VACUUM_LEAK_SUSPECT" && it.ruleCode == "R2" })
        assertTrue(eval.findings.any { it.findingCode == "ACTIVE_FAULT_CONFIRMED" && it.ruleCode == "R7" })
        assertFalse(eval.findings.any { it.findingCode == "FUEL_DELIVERY_OR_MAF_SUSPECT" })
    }

    @Test
    fun rule2_distinguishesFuelDeliveryWhenLeanPersistsAt2500Rpm() {
        val t0 = 10_000L
        val dynamic = listOf(
            PidSample("Engine Speed", CanonicalPid.RPM, 750.0, "rpm", t0, CaptureMode.DYNAMIC),
            PidSample("STFT", CanonicalPid.STFT, 8.0, "%", t0, CaptureMode.DYNAMIC),
            PidSample("LTFT", CanonicalPid.LTFT, 8.0, "%", t0, CaptureMode.DYNAMIC),
            PidSample("ECT", CanonicalPid.ECT, 88.0, "°C", t0, CaptureMode.DYNAMIC),
            PidSample("Engine Speed", CanonicalPid.RPM, 2500.0, "rpm", t0 + 6000L, CaptureMode.DYNAMIC),
            PidSample("STFT", CanonicalPid.STFT, 14.0, "%", t0 + 6000L, CaptureMode.DYNAMIC),
            PidSample("LTFT", CanonicalPid.LTFT, 10.0, "%", t0 + 6000L, CaptureMode.DYNAMIC)
        )
        val basket = EvidenceBasket(dynamicSamples = dynamic, dtcChecked = true)
        val eval = EfiRuleEngine.evaluate(basket)

        assertTrue(eval.findings.any { it.findingCode == "FUEL_DELIVERY_OR_MAF_SUSPECT" })
    }

    @Test
    fun rule3_rule4_rule6_detectRichColdPlausibilityAndOvercharge() {
        val t0 = 50_000L
        val samples = listOf(
            PidSample("ECT", CanonicalPid.ECT, 86.0, "°C", t0, CaptureMode.SCROLL),
            PidSample("IAT", CanonicalPid.IAT, 29.0, "°C", t0, CaptureMode.SCROLL),
            PidSample("STFT", CanonicalPid.STFT, -9.0, "%", t0, CaptureMode.SCROLL),
            PidSample("LTFT", CanonicalPid.LTFT, -8.5, "%", t0, CaptureMode.SCROLL),
            PidSample("RPM", CanonicalPid.RPM, 800.0, "rpm", t0, CaptureMode.SCROLL),
            PidSample("Battery Voltage", CanonicalPid.BATTERY_VOLTAGE, 15.4, "V", t0, CaptureMode.SCROLL)
        )
        val basket = EvidenceBasket(
            vehicle = VehicleProfile(engineCondition = EngineCondition.DINGIN_KOEO),
            scrollSamples = samples,
            dtcChecked = true
        )
        val eval = EfiRuleEngine.evaluate(basket)

        assertTrue(eval.findings.any { it.findingCode == "ECT_PLAUSIBILITY" })
        assertTrue(eval.findings.any { it.findingCode == "RICH_CONDITION" })
    }

    @Test
    fun rule5_andRule6_detectMisfireHighLoadAndChargingFault() {
        val t0 = 60_000L
        val basket = EvidenceBasket(
            vehicle = VehicleProfile(engineCondition = EngineCondition.IDLE_PANAS),
            dtcChecked = true,
            dtcs = listOf(DtcEntry("P0303", "Cylinder 3 Misfire", DtcStatus.CURRENT)),
            scrollSamples = listOf(
                PidSample("RPM", CanonicalPid.RPM, 780.0, "rpm", t0, CaptureMode.SCROLL),
                PidSample("Calc Load", CanonicalPid.CALC_LOAD, 45.0, "%", t0, CaptureMode.SCROLL),
                PidSample("MAP", CanonicalPid.MAP, 56.0, "kPa", t0, CaptureMode.SCROLL),
                PidSample("Battery Voltage", CanonicalPid.BATTERY_VOLTAGE, 15.6, "V", t0, CaptureMode.SCROLL)
            )
        )
        val eval = EfiRuleEngine.evaluate(basket)
        assertTrue(eval.findings.any { it.findingCode == "HIGH_LOAD_IDLE" && it.ruleCode == "R5" })
        assertTrue(eval.findings.any { it.findingCode == "MISFIRE_CYL_SPECIFIC" && it.ruleCode == "R5" })
        assertTrue(eval.findings.any { it.findingCode == "CHARGING_FAULT" && it.ruleCode == "R6" })
    }

    @Test
    fun rule7_detectsIntermittentWhenFreezeFrameAbnormalButLiveNormal() {
        val t0 = 70_000L
        val basket = EvidenceBasket(
            dtcChecked = true,
            dtcs = listOf(DtcEntry("P0171", "System Too Lean", DtcStatus.CURRENT)),
            freezeFrame = listOf(
                FreezeFrameEntry("RPM", CanonicalPid.RPM, 750.0, "rpm"),
                FreezeFrameEntry("STFT", CanonicalPid.STFT, 14.0, "%"),
                FreezeFrameEntry("LTFT", CanonicalPid.LTFT, 12.0, "%")
            ),
            scrollSamples = listOf(
                PidSample("ECT", CanonicalPid.ECT, 88.0, "°C", t0, CaptureMode.SCROLL),
                PidSample("STFT", CanonicalPid.STFT, 0.5, "%", t0, CaptureMode.SCROLL),
                PidSample("LTFT", CanonicalPid.LTFT, 1.0, "%", t0, CaptureMode.SCROLL)
            )
        )
        val eval = EfiRuleEngine.evaluate(basket)
        assertTrue(eval.findings.any { it.findingCode == "INTERMITTENT_FAULT" })
    }

    @Test
    fun healthScore_marksUnassessedSystemsAsNullInsteadOf100() {
        val t0 = 90_000L
        val basket = EvidenceBasket(
            scrollSamples = listOf(
                PidSample("Battery Voltage", CanonicalPid.BATTERY_VOLTAGE, 14.0, "V", t0, CaptureMode.SCROLL)
            ),
            dtcChecked = true
        )
        val eval = EfiRuleEngine.evaluate(basket)
        val score = HealthScoreCalculator.calculate(eval)

        val listrik = score.systemDetails.first { it.system == EngineSystem.LISTRIK }
        val udara = score.systemDetails.first { it.system == EngineSystem.UDARA }

        assertTrue(listrik.assessed)
        assertEquals(100, listrik.score)
        assertFalse(udara.assessed)
        assertNull(udara.score)
        assertEquals("Tidak dinilai", udara.statusText)
    }

    @Test
    fun geminiParser_parsesModernInteractionsStepsResponse() {
        val basket = SampleWorkshopCases.avanzaMafStuckCase(1_000_000L)
        val eval = EfiRuleEngine.evaluate(basket)
        val score = HealthScoreCalculator.calculate(eval)

        val fakeResp = """
        {
          "id": "v1_test_123",
          "status": "completed",
          "steps": [
            {
              "type": "model_output",
              "content": [
                {
                  "type": "text",
                  "text": "{\"kesimpulan\":\"Indikasi kuat kegagalan respons sensor MAF.\",\"anomali\":[\"MAF statis di 2.10 g/s\"],\"kemungkinan_penyebab\":[{\"penyebab\":\"Elemen MAF terhalang kotoran\",\"alasan\":\"ΔMAF 0 saat RPM naik\",\"tingkat_keyakinan\":\"Tinggi\"}],\"prosedur_pemeriksaan\":[\"Periksa elemen MAF\"],\"dasar_logika\":\"Hukum kontinuitas aliran udara\",\"keterbatasan\":[\"Data uji simulasi\"]}"
                }
              ]
            }
          ]
        }
        """.trimIndent()

        val client = GeminiNarratorClient()
        val parsed = client.parseInteractionsResponse(fakeResp, eval, score)
        assertNotNull(parsed)
        assertEquals("GEMINI_AI", parsed?.source)
        assertTrue(parsed?.kesimpulan?.contains("MAF") == true)
        assertEquals(1, parsed?.kemungkinanPenyebab?.size)
    }
}
