package com.smartscanning.efi

import com.smartscanning.efi.core.ai.GeminiNarratorClient
import com.smartscanning.efi.core.demo.SampleWorkshopCases
import com.smartscanning.efi.core.model.AirSensorType
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CaptureMode
import com.smartscanning.efi.core.model.CostTier
import com.smartscanning.efi.core.model.DongleTier
import com.smartscanning.efi.core.model.DtcEntry
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.EngineCondition
import com.smartscanning.efi.core.model.EngineSystem
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FreezeFrameEntry
import com.smartscanning.efi.core.model.InspectionVerdictLevel
import com.smartscanning.efi.core.model.Mode06TestResult
import com.smartscanning.efi.core.model.O2SensorType
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.ReadinessMonitor
import com.smartscanning.efi.core.model.ReadinessReport
import com.smartscanning.efi.core.model.Severity
import com.smartscanning.efi.core.model.VehicleProfile
import com.smartscanning.efi.core.report.OfflineTemplateReportBuilder
import com.smartscanning.efi.core.rules.EfiRuleEngine
import com.smartscanning.efi.core.scoring.HealthScoreCalculator
import com.smartscanning.efi.obd.elm.Elm327SessionManager
import com.smartscanning.efi.obd.protocol.ObdProtocolDecoder
import com.smartscanning.efi.obd.protocol.VolumetricEfficiencyCalculator
import com.smartscanning.efi.obd.simulator.SimulatorScenario
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EfiCoreUnitTest {

    @Test
    fun obdDecoder_decodesStandardPidsDtcsMode06ReadinessAndVin() {
        // RPM: 0x0B 0xB8 = 3000 -> /4 = 750 RPM
        val rpm = ObdProtocolDecoder.decodeStandardPid(0x0C, "41 0C 0B B8", 1000L)
        assertNotNull(rpm)
        assertEquals(750.0, rpm!!.value, 0.1)

        // ECT: 0x82 = 130 -> 130 - 40 = 90 C
        val ect = ObdProtocolDecoder.decodeStandardPid(0x05, "41 05 82", 1000L)
        assertEquals(90.0, ect!!.value, 0.1)

        // STFT: 0x90 = 144 -> (144-128)*100/128 = +12.5%
        val stft = ObdProtocolDecoder.decodeStandardPid(0x06, "41 06 90", 1000L)
        assertEquals(12.5, stft!!.value, 0.1)

        // Mode 03 DTC: P0171 (01 71) + P0300 (03 00)
        val dtcs = ObdProtocolDecoder.decodeDtcResponse("43 02 01 71 03 00", DtcStatus.CURRENT)
        assertEquals(2, dtcs.size)
        assertEquals("P0171", dtcs[0].code)
        assertEquals("P0300", dtcs[1].code)

        // Mode 0A Permanent DTC: P0420 (04 20)
        val perm = ObdProtocolDecoder.decodeDtcResponse("4A 01 04 20", DtcStatus.PERMANENT)
        assertEquals(1, perm.size)
        assertEquals("P0420", perm[0].code)
        assertEquals(DtcStatus.PERMANENT, perm[0].status)

        // Mode 06 Cylinder #3 (MID A4) 14 misfires, max 20
        val m06 = ObdProtocolDecoder.decodeMode06CanResponse("46 A4 0C 24 00 0E 00 00 00 14", 0xA4)
        assertEquals(1, m06.size)
        assertEquals(3, m06[0].cylinderIndex)
        assertEquals(14.0, m06[0].value, 0.1)

        // Mode 01 01 Readiness (MIL OFF, 4 monitors NOT READY)
        val readiness = ObdProtocolDecoder.decodeReadinessPid0101("41 01 00 07 E5 E5")
        assertNotNull(readiness)
        assertFalse(readiness!!.milOn)
        assertTrue(readiness.notReadyMonitors.size >= 4)

        // Mode 09 02 VIN
        val vinRaw = "49 02 01 " + "MHKM5FA3JKK019284".toByteArray().joinToString(" ") { "%02X".format(it) }
        val vin = ObdProtocolDecoder.decodeVinMode0902(vinRaw)
        assertEquals("MHKM5FA3JKK019284", vin)
    }

    @Test
    fun volumetricEfficiency_computesRealisticPhysicsFor1500ccEngine() {
        // 1500cc @ 4000 RPM, IAT 35C, BARO 101.3 kPa -> theoretical ~57.3 g/s
        val theo = VolumetricEfficiencyCalculator.theoreticalAirMassFlowGramsPerSec(1500, 4000.0, 35.0, 101.325)
        assertTrue("Expected ~55..60 g/s, got $theo", theo in 54.0..60.0)

        val healthyVe = VolumetricEfficiencyCalculator.calculateVeFromMaf(50.0, 1500, 4000.0, 35.0, 101.325)
        assertNotNull(healthyVe)
        assertTrue("Healthy WOT VE should be ~85-90%, got $healthyVe", healthyVe!! in 82.0..92.0)

        val cloggedVe = VolumetricEfficiencyCalculator.calculateVeFromMaf(30.0, 1500, 4000.0, 35.0, 101.325)
        assertTrue("Clogged VE should be <60%, got $cloggedVe", cloggedVe!! < 60.0)
    }

    @Test
    fun simulatorAndSessionManager_readsUsedCarResetTrapEndToEnd() = runTest {
        val manager = Elm327SessionManager()
        val ok = manager.connectSimulator(SimulatorScenario.USED_CAR_RESET_TRAP)
        assertTrue(ok)
        assertEquals(DongleTier.SIMULATOR, manager.connectionState.value.dongleProfile?.tier)

        val bundle = manager.readFullDiagnosticBundle()
        assertEquals(0, bundle.currentDtcs.size) // Lampu Check Engine mati!
        assertEquals(1, bundle.pendingDtcs.size)
        assertEquals(2, bundle.permanentDtcs.size) // Mode 0A P0420 + P0303!
        assertEquals(12.0, bundle.readiness?.distanceSinceClearKm ?: -1.0, 0.1)
        assertTrue(bundle.mode06Results.any { it.cylinderIndex == 3 && it.value == 14.0 })
        assertEquals(SimulatorScenario.USED_CAR_RESET_TRAP.vin, bundle.vinLocal)

        val basket = EvidenceBasket(
            vehicle = SimulatorScenario.USED_CAR_RESET_TRAP.toVehicleProfile(),
            dtcChecked = true,
            dtcs = bundle.allDtcs,
            readiness = bundle.readiness,
            mode06Results = bundle.mode06Results,
            vinLocal = bundle.vinLocal,
            minCrankingVoltageV = 9.1
        )
        val eval = EfiRuleEngine.evaluate(basket)
        assertEquals(InspectionVerdictLevel.WASPADA_MANIPULASI, eval.inspectionReport?.verdict)
        assertTrue(eval.findings.any { it.findingCode == "SUSPICIOUS_RECENT_ECU_RESET" && it.ruleCode == "R10" })
        assertTrue(eval.findings.any { it.findingCode == "PERMANENT_DTC_PRESENT" && it.ruleCode == "R10" })
        assertTrue(eval.findings.any { it.findingCode == "MODE06_EARLY_MISFIRE" && it.ruleCode == "R5" })
        assertTrue(eval.findings.any { it.findingCode == "CRANKING_VOLTAGE_DROP" && it.ruleCode == "R6" })

        manager.disconnect()
    }

    @Test
    fun rule1_detectsMafStuckOnZeroDtcCase_andProducesCostOrderedChecklist() {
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
        assertTrue(report.checklistBiaya.isNotEmpty())
        assertEquals(CostTier.RP_0_VISUAL, report.checklistBiaya.first().tier)
    }

    @Test
    fun rule2_andRule7_detectVacuumLeakVsFuelDelivery() {
        val leakBasket = SampleWorkshopCases.innovaVacuumLeakCase(2_000_000L)
        val leakEval = EfiRuleEngine.evaluate(leakBasket)
        assertTrue(leakEval.findings.any { it.findingCode == "VACUUM_LEAK_SUSPECT" && it.ruleCode == "R2" })
        assertTrue(leakEval.findings.any { it.findingCode == "ACTIVE_FAULT_CONFIRMED" && it.ruleCode == "R7" })

        val t0 = 10_000L
        val fuelBasket = EvidenceBasket(
            dynamicSamples = listOf(
                PidSample("RPM", CanonicalPid.RPM, 750.0, "rpm", t0, CaptureMode.DYNAMIC),
                PidSample("STFT", CanonicalPid.STFT, 8.0, "%", t0, CaptureMode.DYNAMIC),
                PidSample("LTFT", CanonicalPid.LTFT, 8.0, "%", t0, CaptureMode.DYNAMIC),
                PidSample("ECT", CanonicalPid.ECT, 88.0, "°C", t0, CaptureMode.DYNAMIC),
                PidSample("RPM", CanonicalPid.RPM, 2500.0, "rpm", t0 + 6000L, CaptureMode.DYNAMIC),
                PidSample("STFT", CanonicalPid.STFT, 14.0, "%", t0 + 6000L, CaptureMode.DYNAMIC),
                PidSample("LTFT", CanonicalPid.LTFT, 10.0, "%", t0 + 6000L, CaptureMode.DYNAMIC)
            ),
            dtcChecked = true
        )
        val fuelEval = EfiRuleEngine.evaluate(fuelBasket)
        assertTrue(fuelEval.findings.any { it.findingCode == "FUEL_DELIVERY_OR_MAF_SUSPECT" })
    }

    @Test
    fun rule8_andRule9_enforceKoeoMapBaroAndVeWotGuardrail() {
        // R8: KOEO MAP=88 vs BARO=101 -> selisih 13 kPa (>7 kPa)
        val koeoBasket = EvidenceBasket(
            dtcChecked = true,
            koeoSamples = listOf(
                PidSample("MAP", CanonicalPid.MAP, 88.0, "kPa", 1000L, CaptureMode.GUIDED_KOEO),
                PidSample("BARO", CanonicalPid.BARO, 101.0, "kPa", 1000L, CaptureMode.GUIDED_KOEO)
            ),
            // R9 Guardrail test: VE 45% pada IDLE (TPS 14%, RPM 750) TIDAK BOLEH memicu R9!
            peakVePercent = 45.0,
            peakVeTpsPercent = 14.0,
            peakVeRpm = 750.0
        )
        val eval1 = EfiRuleEngine.evaluate(koeoBasket)
        assertTrue(eval1.findings.any { it.findingCode == "KOEO_MAP_BARO_MISMATCH" && it.ruleCode == "R8" })
        assertFalse("R9 must NOT trigger at idle TPS!", eval1.findings.any { it.findingCode == "LOW_VOLUMETRIC_EFFICIENCY" })

        // R9 valid at WOT / Snap (TPS 84%, RPM 3800, VE 54%) -> MUST trigger!
        val wotBasket = koeoBasket.copy(peakVePercent = 54.0, peakVeTpsPercent = 84.0, peakVeRpm = 3800.0)
        val eval2 = EfiRuleEngine.evaluate(wotBasket)
        assertTrue(eval2.findings.any { it.findingCode == "LOW_VOLUMETRIC_EFFICIENCY" && it.ruleCode == "R9" })
    }

    @Test
    fun rule6_detectsNoCkpRpmDuringCranking() {
        val basket = EvidenceBasket(
            dtcChecked = true,
            minCrankingVoltageV = 10.2,
            crankingDurationSec = 2.4,
            crankingRpmMax = 0.0
        )
        val eval = EfiRuleEngine.evaluate(basket)
        assertTrue(eval.findings.any { it.findingCode == "NO_CKP_CRANKING_RPM" && it.severity == Severity.KRITIS })
    }

    @Test
    fun healthScore_marksUnassessedSystemsAsNullInsteadOf100() {
        val basket = EvidenceBasket(
            scrollSamples = listOf(
                PidSample("Battery Voltage", CanonicalPid.BATTERY_VOLTAGE, 14.0, "V", 1000L, CaptureMode.OBD_LIVE)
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
    }

    @Test
    fun geminiParser_parsesStructuredCostOrderedResponse() {
        val basket = SampleWorkshopCases.avanzaMafStuckCase(1_000_000L)
        val eval = EfiRuleEngine.evaluate(basket)
        val score = HealthScoreCalculator.calculate(eval)
        val fallback = OfflineTemplateReportBuilder.build(basket, eval, score)

        val fakeResp = """
        {
          "id": "v1_test_agos",
          "status": "completed",
          "steps": [
            {
              "type": "model_output",
              "content": [
                {
                  "type": "text",
                  "text": "{\"kesimpulan\":\"Indikasi kuat kegagalan respons sensor MAF.\",\"ringkasan_pelanggan\":\"Sensor udara MAF terindikasi tersumbat.\",\"anomali\":[\"MAF statis di 2.10 g/s\"],\"kemungkinan_penyebab\":[{\"penyebab\":\"Elemen MAF terhalang\",\"alasan\":\"ΔMAF 0 saat RPM naik\",\"tingkat_keyakinan\":\"Tinggi\"}],\"checklist_biaya\":[{\"tier\":\"RP_0_VISUAL\",\"langkah\":\"Cek fisik kawat MAF\",\"alasan\":\"Tanpa biaya\"}],\"risiko_berkendara\":\"SEGERA_PERIKSA\",\"dasar_logika\":\"Hukum kontinuitas aliran udara\",\"keterbatasan\":[\"Uji simulasi\"]}"
                }
              ]
            }
          ]
        }
        """.trimIndent()

        val client = GeminiNarratorClient()
        val parsed = client.parseInteractionsResponse(fakeResp, eval, score, fallback)
        assertNotNull(parsed)
        assertEquals("GEMINI_AI", parsed?.source)
        assertEquals(CostTier.RP_0_VISUAL, parsed?.checklistBiaya?.firstOrNull()?.tier)
        assertTrue(parsed?.ringkasanPelanggan?.contains("MAF") == true)
    }
}
