package com.smartscanning.efi.core.rules

import com.smartscanning.efi.core.model.AirSensorType
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.CostOrderedCheck
import com.smartscanning.efi.core.model.CostTier
import com.smartscanning.efi.core.model.DiagnosticFinding
import com.smartscanning.efi.core.model.DtcStatus
import com.smartscanning.efi.core.model.EngineCondition
import com.smartscanning.efi.core.model.EngineSystem
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.InspectionReport
import com.smartscanning.efi.core.model.InspectionVerdictLevel
import com.smartscanning.efi.core.model.O2SensorType
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.model.RuleThresholds
import com.smartscanning.efi.core.model.Severity
import com.smartscanning.efi.core.pid.PidNormalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Mesin aturan deterministik EFI lokal v2.0 (100% offline):
 * Mengimplementasikan 10 aturan utama R1–R10 (termasuk KOEO Plausibility, Cranking/CKP,
 * Kalkulator VE%, Mode 06 Misfire Dini, dan Deteksi Manipulasi Reset ECU Mobil Bekas).
 */
object EfiRuleEngine {

    const val RULE_ENGINE_VERSION = "efi-rules-2.0.0"

    fun evaluate(
        basket: EvidenceBasket,
        thresholds: RuleThresholds = RuleThresholds()
    ): RuleEvaluationResult {
        val allLive = basket.scrollSamples + basket.dynamicSamples + basket.koeoSamples + basket.crankingSamples
        val airSensor = PidNormalizer.detectAirSensorType(allLive).let {
            if (it == AirSensorType.UNKNOWN) basket.vehicle.airSensorType else it
        }
        val o2Sensor = PidNormalizer.detectO2SensorType(allLive).let {
            if (it == O2SensorType.UNKNOWN) basket.vehicle.o2SensorType else it
        }

        val findings = mutableListOf<DiagnosticFinding>()
        val missingPrereqs = mutableListOf<String>()
        val partialNotes = mutableListOf<String>()
        val assessedSystems = mutableSetOf<EngineSystem>()

        if (!basket.dtcChecked && basket.dtcs.isEmpty()) {
            partialNotes.add("Data DTC belum diperiksa; analisis hanya bersandar pada Live Data yang tersedia.")
        }
        if (allLive.isEmpty()) {
            partialNotes.add("Belum ada sampel Live Data OBD yang direkam.")
        } else if (basket.dynamicSamples.isEmpty()) {
            partialNotes.add("Tes Dinamis (Idle → 2.500 RPM & Snap) belum dilakukan; deteksi sensor beku (R1), pemisahan Vacuum Leak vs Fuel Pump (R2), dan VE% (R9) belum dapat dipastikan penuh.")
        }

        // Petakan sistem yang benar-benar memiliki data
        allLive.mapNotNull { it.pid?.system }.forEach { assessedSystems.add(it) }
        basket.freezeFrame.mapNotNull { it.pid?.system }.forEach { assessedSystems.add(it) }
        if (basket.minCrankingVoltageV != null) assessedSystems.add(EngineSystem.LISTRIK)
        if (basket.peakVePercent != null) assessedSystems.add(EngineSystem.UDARA)
        if (basket.mode06Results.isNotEmpty()) assessedSystems.add(EngineSystem.PENGAPIAN)
        basket.dtcs.forEach { dtc ->
            when {
                dtc.code.startsWith("P017") || dtc.code.startsWith("P042") -> {
                    assessedSystems.add(EngineSystem.UDARA)
                    assessedSystems.add(EngineSystem.BBM)
                }
                dtc.code.startsWith("P030") || dtc.code.startsWith("P033") || dtc.code.startsWith("P034") ->
                    assessedSystems.add(EngineSystem.PENGAPIAN)
                dtc.code.startsWith("P011") || dtc.code.startsWith("P012") ->
                    assessedSystems.add(EngineSystem.PENDINGIN)
                dtc.code.startsWith("P056") -> assessedSystems.add(EngineSystem.LISTRIK)
            }
        }

        val latestEct = latestValue(allLive, CanonicalPid.ECT)
        val latestIat = latestValue(allLive, CanonicalPid.IAT)
        val isWarmEngine = when {
            latestEct != null -> latestEct >= thresholds.operatingTempMinC
            basket.vehicle.engineCondition == EngineCondition.IDLE_PANAS -> true
            else -> false
        }

        // R1: Sensor Beku & Respons Lambat (Kasus Daun di MAF + O2 Lazy)
        evaluateRule1StuckSensors(basket, o2Sensor, isWarmEngine, thresholds, findings, missingPrereqs)

        // R2 & R3: Matriks Fuel Trim (Vacuum Leak vs Suplai BBM / Rich)
        evaluateRule2And3FuelTrim(allLive, basket.dynamicSamples, isWarmEngine, latestEct, thresholds, findings, missingPrereqs)

        // R4: Kewajaran Suhu (ECT vs IAT, Thermostat, Overheat)
        evaluateRule4Temperature(basket, latestEct, latestIat, thresholds, findings)

        // R5: Beban Mesin, Pengapian, Misfire DTC & Mode 06 Misfire Dini
        evaluateRule5LoadIgnitionMisfire(allLive, basket, thresholds, findings)

        // R6: Kesehatan Aki, Cranking Drop + CKP Sync & Pengisian Alternator
        evaluateRule6BatteryCrankingCharging(allLive, basket, thresholds, findings)

        // R7: Triangulasi DTC + Freeze Frame + Live Data
        evaluateRule7Triangulation(basket, allLive, thresholds, findings)

        // R8 (BARU): Kewajaran Sensor Diam (KOEO: MAP vs BARO, TPS Sweep)
        evaluateRule8KoeoPlausibility(basket, thresholds, findings)

        // R9 (BARU): Kalkulator Efisiensi Volumetrik (VE%) — dengan Guardrail WOT/Snap!
        evaluateRule9VolumetricEfficiency(basket, thresholds, findings, missingPrereqs)

        // R10 (BARU): Integritas ECU & Deteksi Manipulasi Reset (Inspeksi Mobil Bekas)
        val inspectionReport = evaluateRule10EcuIntegrityAndInspection(basket, thresholds, findings)

        val sortedFindings = findings.sortedWith(
            compareBy<DiagnosticFinding> { it.severity.ordinal }.thenByDescending { it.confidence }
        )

        return RuleEvaluationResult(
            ruleEngineVersion = RULE_ENGINE_VERSION,
            thresholdVersion = thresholds.version,
            detectedAirSensor = airSensor,
            detectedO2Sensor = o2Sensor,
            findings = sortedFindings,
            missingPrerequisites = missingPrereqs.distinct(),
            partialEvidenceNotes = partialNotes.distinct(),
            assessedSystems = assessedSystems,
            inspectionReport = inspectionReport
        )
    }

    private fun evaluateRule1StuckSensors(
        basket: EvidenceBasket,
        o2Sensor: O2SensorType,
        isWarmEngine: Boolean,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>,
        missingPrereqs: MutableList<String>
    ) {
        val dynamicSamples = basket.dynamicSamples
        if (dynamicSamples.isEmpty()) return

        val timestamps = dynamicSamples.map { it.timestampMs }
        val durationSec = ((timestamps.maxOrNull() ?: 0L) - (timestamps.minOrNull() ?: 0L)) / 1000.0
        if (durationSec < t.minDynamicDurationSec) {
            missingPrereqs.add("Aturan R1 (Sensor Beku): durasi Pantau Gerak baru ${format1(durationSec)} dtk (minimal ${format1(t.minDynamicDurationSec)} dtk).")
            return
        }

        val rpmVals = valuesFor(dynamicSamples, CanonicalPid.RPM)
        val tpsVals = valuesFor(dynamicSamples, CanonicalPid.TPS)
        val mafVals = valuesFor(dynamicSamples, CanonicalPid.MAF)
        val mapVals = valuesFor(dynamicSamples, CanonicalPid.MAP)

        val deltaRpm = rangeOf(rpmVals)
        val deltaTps = rangeOf(tpsVals)
        val engineExcited = deltaRpm >= t.stuckRpmDeltaMin || deltaTps >= t.stuckTpsDeltaMin

        if (engineExcited && mafVals.size >= 2) {
            val deltaMaf = rangeOf(mafVals)
            if (deltaMaf < t.mafStuckDeltaMax) {
                val stuckVal = mafVals.first()
                val minRpm = rpmVals.minOrNull()?.toInt() ?: 0
                val maxRpm = rpmVals.maxOrNull()?.toInt() ?: 0
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R1",
                        findingCode = "SENSOR_STUCK_MAF",
                        title = "Sensor MAF Tidak Responsif (Terkunci / Terhalang)",
                        severity = Severity.KRITIS,
                        confidence = 0.96,
                        system = EngineSystem.UDARA,
                        evidence = "Nilai MAF statis di sekitar ${format2(stuckVal)} g/s (ΔMAF = ${format2(deltaMaf)} g/s) saat putaran berubah ${minRpm}→${maxRpm} RPM (ΔRPM = ${deltaRpm.toInt()}).",
                        physicalChecks = listOf(
                            "Lepas dan periksa elemen kawat panas MAF terhadap daun, debu, atau serpihan filter yang menempel.",
                            "Semprot elemen MAF menggunakan cairan MAF Sensor Cleaner khusus (jangan disentuh tangan).",
                            "Periksa konektor, pin soket, suplai tegangan, dan selang intake setelah MAF terhadap kebocoran besar."
                        ),
                        logicBasis = "Kenaikan putaran mesin ≥ ${t.stuckRpmDeltaMin.toInt()} RPM wajib menaikkan massa udara pada MAF. Angka terkunci walau 0 DTC adalah ciri khas MAF terhalang/sinyal beku.",
                        relatedPids = listOf(CanonicalPid.MAF, CanonicalPid.RPM, CanonicalPid.TPS),
                        costOrderedChecks = listOf(
                            CostOrderedCheck(CostTier.RP_0_VISUAL, "Buka rumah filter udara & cek visual kawat MAF (sering ada daun/kotoran menempel) + cek kekencangan soket."),
                            CostOrderedCheck(CostTier.MURAH, "Semprot elemen MAF dengan MAF Cleaner khusus & bersihkan filter udara."),
                            CostOrderedCheck(CostTier.MENENGAH, "Ukur tegangan sinyal MAF dengan multimeter/osiloskop saat digas."),
                            CostOrderedCheck(CostTier.MAHAL, "Ganti unit sensor MAF (setelah suplai kabel & kebocoran dipastikan sehat).")
                        )
                    )
                )
            }
        }

        if (engineExcited && mapVals.size >= 2) {
            val deltaMap = rangeOf(mapVals)
            if (deltaMap < t.mapStuckDeltaMax) {
                val stuckVal = mapVals.first()
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R1",
                        findingCode = "SENSOR_STUCK_MAP",
                        title = "Sensor MAP Tidak Responsif (Statis)",
                        severity = Severity.KRITIS,
                        confidence = 0.91,
                        system = EngineSystem.UDARA,
                        evidence = "Nilai MAP bertahan di ${format1(stuckVal)} kPa (ΔMAP = ${format1(deltaMap)} kPa) saat RPM/TPS berubah signifikan.",
                        physicalChecks = listOf(
                            "Periksa selang vakum menuju sensor MAP (terlepas, retak, atau tersumbat kerak oli).",
                            "Periksa soket, tegangan referensi 5V, massa, dan jalur sinyal sensor MAP."
                        ),
                        logicBasis = "Tekanan absolut intake manifold (MAP) wajib bereaksi cepat mengikuti bukaan throttle dan putaran mesin.",
                        relatedPids = listOf(CanonicalPid.MAP, CanonicalPid.RPM, CanonicalPid.TPS),
                        costOrderedChecks = listOf(
                            CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek selang vakum sensor MAP & soket kabel terhadap retak/lepas."),
                            CostOrderedCheck(CostTier.MURAH, "Bersihkan lubang port MAP dan bersihkan soket dengan contact cleaner."),
                            CostOrderedCheck(CostTier.MENENGAH, "Uji respon sinyal MAP memakai pompa vakum tangan & multimeter."),
                            CostOrderedCheck(CostTier.MAHAL, "Ganti sensor MAP bila referensi 5V & ground normal tetapi output tetap beku.")
                        )
                    )
                )
            }
        }

        if (o2Sensor == O2SensorType.NARROWBAND && isWarmEngine) {
            val o2Vals = valuesFor(dynamicSamples, CanonicalPid.O2_B1S1)
            val deltaO2 = rangeOf(o2Vals)
            val lazyMs = basket.o2ResponseLatencyMs
            if (o2Vals.size >= 4 && deltaO2 <= t.o2NarrowbandFlatlineDeltaMax) {
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R1",
                        findingCode = "SENSOR_STUCK_O2",
                        title = "Sinyal O2 Sensor B1S1 (Narrowband) Datar / Tidak Aktif",
                        severity = Severity.PERINGATAN,
                        confidence = 0.82,
                        system = EngineSystem.BBM,
                        evidence = "Tegangan O2 B1S1 datar di ${format2(o2Vals.average())} V (Δ = ${format2(deltaO2)} V) pada suhu kerja.",
                        physicalChecks = listOf(
                            "Verifikasi STFT/LTFT terlebih dahulu (jangan ganti O2 bila campuran memang mentok kurus/kaya).",
                            "Cek soket dan sekering pemanas (heater) O2 Sensor B1S1."
                        ),
                        logicBasis = "Pada suhu kerja dan loop tertutup, O2 Narrowband sehat berosilasi aktif antara ~0,1 V hingga ~0,8 V.",
                        relatedPids = listOf(CanonicalPid.O2_B1S1, CanonicalPid.STFT, CanonicalPid.ECT),
                        costOrderedChecks = listOf(
                            CostOrderedCheck(CostTier.RP_0_VISUAL, "Periksa soket O2 B1S1, kabel leleh dekat knalpot, dan kebocoran paking knalpot."),
                            CostOrderedCheck(CostTier.MENENGAH, "Ukur tahanan heater O2 (umumnya 3–15 Ω) dan uji respons O2 saat snap throttle."),
                            CostOrderedCheck(CostTier.MAHAL, "Ganti O2 Sensor B1S1 jika heater putus atau elemen tetap mati saat campuran digerakkan.")
                        )
                    )
                )
            } else if (lazyMs != null && lazyMs > t.o2LazyLatencyMaxMs) {
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R1",
                        findingCode = "O2_LAZY_RESPONSE",
                        title = "Respons Sensor O2 B1S1 Lamban (Lazy / Menua)",
                        severity = Severity.PERINGATAN,
                        confidence = 0.78,
                        system = EngineSystem.BBM,
                        evidence = "Waktu respons transisi O2 saat geber/lepas gas tercatat $lazyMs ms (ambang sehat ≤ ${t.o2LazyLatencyMaxMs} ms).",
                        physicalChecks = listOf(
                            "Periksa kebocoran halus pada sambungan manifold knalpot sebelum sensor O2.",
                            "Evaluasi usia pakai sensor O2 (umumnya menua setelah >100.000 km atau tercemar silikon/oli)."
                        ),
                        logicBasis = "Sensor O2 yang menua terlambat merespons perubahan AFR sehingga memicu konsumsi BBM lebih boros walau belum selalu menyalakan Check Engine.",
                        relatedPids = listOf(CanonicalPid.O2_B1S1, CanonicalPid.STFT),
                        costOrderedChecks = listOf(
                            CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek kebocoran gas buang di header/manifold knalpot & kebersihan soket O2."),
                            CostOrderedCheck(CostTier.MAHAL, "Pertimbangkan penggantian O2 Sensor B1S1 jika konsumsi BBM boros & respons tetap lambat.")
                        )
                    )
                )
            }
        }
    }

    private fun evaluateRule2And3FuelTrim(
        allLive: List<PidSample>,
        dynamicSamples: List<PidSample>,
        isWarmEngine: Boolean,
        latestEct: Double?,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>,
        missingPrereqs: MutableList<String>
    ) {
        val stftVals = valuesFor(allLive, CanonicalPid.STFT)
        val ltftVals = valuesFor(allLive, CanonicalPid.LTFT)
        if (stftVals.isEmpty() && ltftVals.isEmpty()) return

        if (!isWarmEngine) {
            val ectInfo = latestEct?.let { "${format1(it)} °C" } ?: "belum diketahui"
            missingPrereqs.add("Aturan R2/R3 (Fuel Trim): mesin belum mencapai suhu kerja (ECT $ectInfo, min ${format1(t.operatingTempMinC)} °C).")
            return
        }

        val idleTrim = averageTotalTrimInRpmBand(dynamicSamples, 300.0, t.idleRpmMax)
        val highRpmTrim = averageTotalTrimInRpmBand(dynamicSamples, t.highRpmThreshold, 6000.0)
        val fallbackTotalTrim = (stftVals.lastOrNull() ?: 0.0) + (ltftVals.lastOrNull() ?: 0.0)
        val effectiveIdleTrim = idleTrim ?: fallbackTotalTrim

        // R2: Campuran Kurus (Lean)
        if (effectiveIdleTrim > t.fuelTrimLeanLimitPct || (highRpmTrim != null && highRpmTrim > t.fuelTrimLeanLimitPct)) {
            if (idleTrim != null && highRpmTrim != null) {
                val trimDrop = idleTrim - highRpmTrim
                if (idleTrim > t.fuelTrimLeanLimitPct && trimDrop >= t.vacuumLeakDropDeltaPct) {
                    findings.add(
                        DiagnosticFinding(
                            ruleCode = "R2",
                            findingCode = "VACUUM_LEAK_SUSPECT",
                            title = "Indikasi Kuat Kebocoran Vakum Intake (Vacuum Leak)",
                            severity = Severity.PERINGATAN,
                            confidence = 0.93,
                            system = EngineSystem.UDARA,
                            evidence = "Total Fuel Trim saat idle tinggi (${signedPct(idleTrim)}), lalu turun tajam menjadi ${signedPct(highRpmTrim)} saat ditahan di ≥ ${t.highRpmThreshold.toInt()} RPM (turun ${format1(trimDrop)} poin).",
                            physicalChecks = listOf(
                                "Periksa seluruh selang vakum (PCV, booster rem, selang EVAP, sambungan karet intake) terhadap retak/lepas.",
                                "Periksa kerapatan gasket intake manifold & O-ring injektor.",
                                "Uji semprot titik curiga sambil memantau penurunan STFT di Live Monitor."
                            ),
                            logicBasis = "Kevakuman intake tertinggi saat idle membuat udara liar sangat dominan. Saat 2.500 RPM aliran udara utama jauh lebih besar sehingga rasio kebocoran mengecil dan trim membaik.",
                            relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.RPM, CanonicalPid.MAP),
                            costOrderedChecks = listOf(
                                CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek visual & raba seluruh selang vakum (PCV, booster rem, intake hose) dan dengarkan suara desis."),
                                CostOrderedCheck(CostTier.MURAH, "Kencangkan klem selang udara atau ganti selang vakum retak / O-ring injektor."),
                                CostOrderedCheck(CostTier.MENENGAH, "Lakukan uji asap (smoke test) intake manifold jika kebocoran halus tak terlihat.")
                            )
                        )
                    )
                } else {
                    findings.add(
                        DiagnosticFinding(
                            ruleCode = "R2",
                            findingCode = "FUEL_DELIVERY_OR_MAF_SUSPECT",
                            title = "Indikasi Suplai Bahan Bakar Lemah atau MAF Under-Reading",
                            severity = Severity.KRITIS,
                            confidence = 0.90,
                            system = EngineSystem.BBM,
                            evidence = "Total Fuel Trim tetap tinggi atau makin naik pada putaran tinggi (Idle: ${signedPct(idleTrim)}, ≥ ${t.highRpmThreshold.toInt()} RPM: ${signedPct(highRpmTrim)}).",
                            physicalChecks = listOf(
                                "Ukur tekanan pompa BBM dengan fuel pressure gauge saat idle dan digas (cek drop tekanan saat beban).",
                                "Periksa saringan bahan bakar (fuel filter) di tangki & kebersihan injektor.",
                                "Bersihkan sensor MAF (MAF kotor cenderung membaca aliran udara terlalu rendah)."
                            ),
                            logicBasis = "Berbeda dari vacuum leak yang membaik di RPM tinggi, campuran yang tetap kurus atau makin kurus saat 2.500 RPM mengarah kuat pada keterbatasan suplai BBM atau pembacaan MAF terlalu kecil.",
                            relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.RPM, CanonicalPid.MAF),
                            costOrderedChecks = listOf(
                                CostOrderedCheck(CostTier.RP_0_VISUAL, "Periksa kebocoran jalur BBM, kualitas bensin, dan kebersihan fisik sensor MAF/filter udara."),
                                CostOrderedCheck(CostTier.MURAH, "Bersihkan sensor MAF dengan MAF cleaner & bersihkan filter kasar (strainer) pompa bensin."),
                                CostOrderedCheck(CostTier.MENENGAH, "Ukur tekanan pompa bensin (fuel pressure gauge) saat idle dan digas; uji semprotan injektor."),
                                CostOrderedCheck(CostTier.MAHAL, "Ganti motor fuel pump / fuel filter assembly jika tekanan BBM di bawah spesifikasi (~300–350 kPa).")
                            )
                        )
                    )
                }
            } else {
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R2",
                        findingCode = "LEAN_CONDITION_UNDIFFERENTIATED",
                        title = "Campuran Bahan Bakar Kurus (Lean) Terdeteksi",
                        severity = Severity.PERINGATAN,
                        confidence = 0.74,
                        system = EngineSystem.BBM,
                        evidence = "Total Fuel Trim tercatat ${signedPct(effectiveIdleTrim)} (melebihi +${format1(t.fuelTrimLeanLimitPct)}%). Data pembanding 2.500 RPM belum tersedia.",
                        physicalChecks = listOf(
                            "Jalankan Mode Dokter Memeriksa (Tahap 4: tahan 2.500 RPM) agar aplikasi memisahkan Vacuum Leak vs Pompa BBM.",
                            "Cek awal selang vakum intake & kebersihan sensor MAF."
                        ),
                        logicBasis = "Fuel Trim positif berlebih menunjukkan ECM menambah durasi injeksi karena mendeteksi kelebihan oksigen.",
                        relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT),
                        costOrderedChecks = listOf(
                            CostOrderedCheck(CostTier.RP_0_VISUAL, "Lakukan tes tahan 2.500 RPM di Mode Dokter Memeriksa & cek visual selang vakum."),
                            CostOrderedCheck(CostTier.MURAH, "Bersihkan sensor MAF dan filter udara."),
                            CostOrderedCheck(CostTier.MENENGAH, "Ukur tekanan pompa BBM bila tarikan terasa ngempos saat menanjak.")
                        )
                    )
                )
            }
        }

        // R3: Campuran Kaya (Rich)
        if (effectiveIdleTrim < t.fuelTrimRichLimitPct && (highRpmTrim == null || highRpmTrim < t.fuelTrimRichLimitPct)) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R3",
                    findingCode = "RICH_CONDITION",
                    title = "Campuran Bahan Bakar Terlalu Kaya (Rich)",
                    severity = Severity.PERINGATAN,
                    confidence = 0.85,
                    system = EngineSystem.BBM,
                    evidence = "Total Fuel Trim negatif konsisten pada ${signedPct(effectiveIdleTrim)} (melewati ${format1(t.fuelTrimRichLimitPct)}%).",
                    physicalChecks = listOf(
                        "Periksa filter udara terhadap penyumbatan berat.",
                        "Verifikasi suhu ECT (ECT dingin palsu membuat ECM menyemprot bensin berlebih).",
                        "Periksa katup EVAP purge macet terbuka, tekanan BBM terlalu tinggi, atau injektor menetes."
                    ),
                    logicBasis = "Fuel Trim negatif konsisten menunjukkan ECM mengurangi semprotan BBM untuk mengompensasi campuran terlalu kaya.",
                    relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.ECT),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Buka kotak filter udara (cek buntu/basah) dan cek apakah katup selang EVAP menyedot terus."),
                        CostOrderedCheck(CostTier.MURAH, "Ganti filter udara kotor & bersihkan throttle body."),
                        CostOrderedCheck(CostTier.MENENGAH, "Uji kebocoran injektor (drop tekanan fuel rail setelah mesin dimatikan).")
                    )
                )
            )
        }
    }

    private fun evaluateRule4Temperature(
        basket: EvidenceBasket,
        ect: Double?,
        iat: Double?,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>
    ) {
        val koeoEct = latestValue(basket.koeoSamples, CanonicalPid.ECT)
        val koeoIat = latestValue(basket.koeoSamples, CanonicalPid.IAT)
        val checkColdEct = koeoEct ?: if (basket.vehicle.engineCondition == EngineCondition.DINGIN_KOEO) ect else null
        val checkColdIat = koeoIat ?: if (basket.vehicle.engineCondition == EngineCondition.DINGIN_KOEO) iat else null

        if (checkColdEct != null && checkColdIat != null) {
            val diff = abs(checkColdEct - checkColdIat)
            if (diff > t.coldEctIatDiffMaxC && checkColdEct < 70.0) {
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R4",
                        findingCode = "ECT_PLAUSIBILITY",
                        title = "Ketidakwajaran Sensor Suhu Dingin (ECT vs IAT)",
                        severity = Severity.KRITIS,
                        confidence = 0.90,
                        system = EngineSystem.PENDINGIN,
                        evidence = "Saat KOEO dingin, ECT terbaca ${format1(checkColdEct)} °C sedangkan IAT ${format1(checkColdIat)} °C (selisih ${format1(diff)} °C, ambang ≤ ${format1(t.coldEctIatDiffMaxC)} °C).",
                        physicalChecks = listOf(
                            "Ukur tahanan sensor ECT dengan multimeter saat mesin dingin.",
                            "Cek soket & kabel ECT terhadap putus (-40 °C) atau short."
                        ),
                        logicBasis = "Pada mesin dingin yang lama mati, suhu ECT dan IAT secara fisika harus mendekati suhu udara ruang.",
                        relatedPids = listOf(CanonicalPid.ECT, CanonicalPid.IAT),
                        costOrderedChecks = listOf(
                            CostOrderedCheck(CostTier.RP_0_VISUAL, "Pastikan mesin benar-benar dingin (>6 jam mati), lalu cek soket & kabel sensor ECT."),
                            CostOrderedCheck(CostTier.MENENGAH, "Ukur resistansi sensor ECT menggunakan multimeter."),
                            CostOrderedCheck(CostTier.MAHAL, "Ganti sensor ECT jika nilai tahanan melenceng jauh dari spesifikasi suhu ruang.")
                        )
                    )
                )
            }
        }

        if (ect == null) return
        if (ect >= t.overheatMinC) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R4",
                    findingCode = "OVERHEAT_RISK",
                    title = "BAHAYA: Risiko Panas Berlebih (Overheat)",
                    severity = Severity.KRITIS,
                    confidence = 0.96,
                    system = EngineSystem.PENDINGIN,
                    evidence = "Suhu air pendingin (ECT) mencapai ${format1(ect)} °C (ambang bahaya ≥ ${format1(t.overheatMinC)} °C).",
                    physicalChecks = listOf(
                        "Matikan mesin bila suhu terus naik! Periksa putaran motor fan radiator, relay, dan sekering fan.",
                        "Setelah mesin dingin, periksa volume coolant, kebocoran selang/radiator, thermostat, dan sirkulasi water pump."
                    ),
                    logicBasis = "Suhu pendingin di atas ${format1(t.overheatMinC)} °C berisiko tinggi melengkungkan kepala silinder dan merusak gasket.",
                    relatedPids = listOf(CanonicalPid.ECT),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek kipas radiator berputar/tidak, cek sekering/relay fan, dan cek ketinggian air di reservoir (saat dingin)."),
                        CostOrderedCheck(CostTier.MURAH, "Kuras/bleeding angin palsu radiator & cek tutup radiator."),
                        CostOrderedCheck(CostTier.MENENGAH, "Lakukan pressure test kebocoran sistem pendingin & cek pembukaan thermostat."),
                        CostOrderedCheck(CostTier.MAHAL, "Ganti motor fan, thermostat, water pump, atau servis radiator buntu sesuai hasil uji.")
                    )
                )
            )
        } else if (basket.vehicle.engineCondition == EngineCondition.IDLE_PANAS && ect < t.operatingTempMinC && basket.dynamicSamples.isNotEmpty()) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R4",
                    findingCode = "THERMOSTAT_SUSPECT",
                    title = "Suhu Kerja Mesin Terlalu Rendah (Indikasi Thermostat)",
                    severity = Severity.PERINGATAN,
                    confidence = 0.78,
                    system = EngineSystem.PENDINGIN,
                    evidence = "Pada kondisi suhu kerja, ECT tertahan di ${format1(ect)} °C (di bawah ambang normal ${format1(t.operatingTempMinC)} °C).",
                    physicalChecks = listOf(
                        "Periksa apakah thermostat macet terbuka atau pernah dilepas.",
                        "Pastikan kipas radiator tidak menyala terus sejak mesin baru hidup."
                    ),
                    logicBasis = "Mesin yang tidak mencapai suhu kerja optimal mempertahankan pengayaan BBM sehingga lebih boros.",
                    relatedPids = listOf(CanonicalPid.ECT),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Raba selang atas & bawah radiator saat pemanasan dan cek apakah kipas nyala terus."),
                        CostOrderedCheck(CostTier.MURAH, "Pasang kembali atau ganti thermostat sesuai suhu bukaan standar pabrikan (~82 °C).")
                    )
                )
            )
        }
    }

    private fun evaluateRule5LoadIgnitionMisfire(
        allLive: List<PidSample>,
        basket: EvidenceBasket,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>
    ) {
        val calcLoad = latestValue(allLive, CanonicalPid.CALC_LOAD)
        val mapVal = latestValue(allLive, CanonicalPid.MAP)
        val rpmVal = latestValue(allLive, CanonicalPid.RPM)
        val timing = latestValue(allLive, CanonicalPid.IGNITION_ADVANCE)
        val misfireCount = latestValue(allLive, CanonicalPid.MISFIRE_COUNT)

        val isAtIdle = rpmVal != null && rpmVal in 400.0..t.idleRpmMax
        if (isAtIdle && ((calcLoad != null && calcLoad > t.highCalcLoadIdlePct) || (mapVal != null && mapVal > t.highMapIdleKpa))) {
            val parts = mutableListOf<String>()
            if (calcLoad != null && calcLoad > t.highCalcLoadIdlePct) parts.add("Calc Load = ${format1(calcLoad)}%")
            if (mapVal != null && mapVal > t.highMapIdleKpa) parts.add("MAP Idle = ${format1(mapVal)} kPa")
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = "HIGH_LOAD_IDLE",
                    title = "Beban Mesin / Tekanan Intake Tinggi Saat Idle",
                    severity = Severity.PERINGATAN,
                    confidence = 0.80,
                    system = EngineSystem.UDARA,
                    evidence = "Saat idle (${rpmVal.toInt()} RPM) tercatat ${parts.joinToString(", ")}.",
                    physicalChecks = listOf(
                        "Pastikan pengujian dilakukan dengan AC mati.",
                        "Cek kebocoran vakum, throttle body kotor, hambatan knalpot/katalis, atau timing mekanis."
                    ),
                    logicBasis = "Mesin bensin sehat saat idle tanpa AC umumnya memiliki MAP 25–40 kPa dan Load 15–30%.",
                    relatedPids = listOf(CanonicalPid.CALC_LOAD, CanonicalPid.MAP, CanonicalPid.RPM),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Pastikan AC & beban listrik mati saat uji, cek selang vakum."),
                        CostOrderedCheck(CostTier.MURAH, "Bersihkan throttle body & filter udara."),
                        CostOrderedCheck(CostTier.MENENGAH, "Cek tekanan balik knalpot (backpressure) & kompresi silinder.")
                    )
                )
            )
        }

        if (isAtIdle && timing != null && (timing < t.minNormalTimingIdleDeg || timing > t.maxNormalTimingIdleDeg)) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = "IGNITION_TIMING_ANOMALY",
                    title = "Sudut Pengapian Menyimpang Saat Idle",
                    severity = Severity.INFO,
                    confidence = 0.70,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "Ignition Advance saat idle ${format1(timing)} °BTDC (umum ${format1(t.minNormalTimingIdleDeg)}–${format1(t.maxNormalTimingIdleDeg)} °BTDC).",
                    physicalChecks = listOf(
                        "Periksa celah busi, kualitas oktan BBM, knock sensor, dan tanda timing mekanis."
                    ),
                    logicBasis = "ECM memundurkan atau memajukan pengapian secara ekstrem untuk meredam ketukan (knocking) atau idle tidak stabil.",
                    relatedPids = listOf(CanonicalPid.IGNITION_ADVANCE, CanonicalPid.RPM)
                )
            )
        }

        // R5c: Misfire dari DTC (Current/Pending/Permanent)
        val specificMisfires = basket.dtcs.filter { Regex("""^P030[1-8]$""").matches(it.code) }
        val randomMisfire = basket.dtcs.any { it.code == "P0300" }
        val hasLean = findings.any { it.ruleCode == "R2" }

        if (specificMisfires.isNotEmpty()) {
            val codes = specificMisfires.map { it.code }.distinct().joinToString(", ")
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = "MISFIRE_CYL_SPECIFIC",
                    title = "Misfire Terdeteksi pada Silinder Spesifik ($codes)",
                    severity = Severity.KRITIS,
                    confidence = 0.91,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "Terdeteksi kode misfire silinder spesifik: $codes.",
                    physicalChecks = listOf(
                        "Periksa busi pada silinder terkait (celah, kerak, basah oli/bensin).",
                        "Lakukan uji tukar (swap test) koil dengan silinder sehat untuk melihat apakah misfire berpindah.",
                        "Jika tidak berpindah, periksa injektor silinder tersebut dan ukur kompresi."
                    ),
                    logicBasis = "Misfire terisolasi pada 1 silinder umumnya berasal dari komponen lokal silinder tersebut (busi, koil, injektor, atau kompresi).",
                    relatedPids = listOf(CanonicalPid.MISFIRE_COUNT, CanonicalPid.IGNITION_ADVANCE),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek soket koil & injektor silinder terkait, lalu lakukan swap test (tukar posisi koil dengan silinder sehat)."),
                        CostOrderedCheck(CostTier.MURAH, "Buka & cek celah/kondisi busi; ganti busi bila aus."),
                        CostOrderedCheck(CostTier.MENENGAH, "Uji kompresi silinder & semprotan injektor bila misfire tidak berpindah saat swap koil."),
                        CostOrderedCheck(CostTier.MAHAL, "Ganti koil pengapian hanya jika hasil swap test membuktikan misfire berpindah mengikuti koil.")
                    )
                )
            )
        } else if (randomMisfire || (misfireCount != null && misfireCount > 0)) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = if (hasLean) "MISFIRE_RANDOM_LEAN" else "MISFIRE_RANDOM",
                    title = if (hasLean) "Misfire Acak Akibat Campuran Kurus (P0300 + Lean)" else "Misfire Acak Banyak Silinder (P0300)",
                    severity = Severity.KRITIS,
                    confidence = 0.86,
                    system = EngineSystem.PENGAPIAN,
                    evidence = buildString {
                        if (randomMisfire) append("DTC P0300 aktif. ")
                        if (misfireCount != null && misfireCount > 0) append("Misfire counter ${misfireCount.toInt()}. ")
                        if (hasLean) append("Terkorelasi kuat dengan campuran kurus (R2).")
                    },
                    physicalChecks = if (hasLean) listOf(
                        "JANGAN ganti semua koil dulu! Atasi akar campuran kurus (kebocoran vakum atau tekanan pompa BBM).",
                        "Evaluasi ulang busi setelah Fuel Trim kembali normal."
                    ) else listOf(
                        "Periksa tekanan pompa BBM, kebocoran vakum, dan kondisi keempat busi.",
                        "Periksa suplai tegangan bersama koil & sensor CKP/CMP."
                    ),
                    logicBasis = "Misfire banyak silinder sekaligus lazimnya dipicu faktor bersama (campuran udara-BBM atau suplai bahan bakar/listrik bersama).",
                    relatedPids = listOf(CanonicalPid.MISFIRE_COUNT, CanonicalPid.STFT, CanonicalPid.LTFT),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek kebocoran vakum intake & soket suplai bersama koil."),
                        CostOrderedCheck(CostTier.MURAH, "Buka & cek kondisi keempat busi serta filter udara."),
                        CostOrderedCheck(CostTier.MENENGAH, "Ukur tekanan pompa bahan bakar (fuel pressure gauge) saat beban.")
                    )
                )
            )
        }

        // R5d (BARU): Deteksi Dini Misfire Mode 06 (sebelum Check Engine menyala!)
        val earlyMisfires = basket.mode06Results.filter {
            it.cylinderIndex != null && (it.value >= t.mode06MisfireWarnCount || !it.passed)
        }
        if (earlyMisfires.isNotEmpty()) {
            val desc = earlyMisfires.joinToString(", ") { "Silinder #${it.cylinderIndex} (${it.value.toInt()}x)" }
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = "MODE06_EARLY_MISFIRE",
                    title = "Peringatan Dini Mode 06: Misfire Terdeteksi Sebelum Check Engine Nyala",
                    severity = if (earlyMisfires.any { it.value >= 10 || !it.passed }) Severity.KRITIS else Severity.PERINGATAN,
                    confidence = 0.89,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "Data On-Board Monitoring (Mode 06) mencatat kegagalan pembakaran pada: $desc.",
                    physicalChecks = listOf(
                        "Prioritaskan pemeriksaan busi & karet boot koil pada silinder yang tercatat di Mode 06 ($desc).",
                        "Lakukan swap test koil sebelum misfire makin parah dan merusak katalisator."
                    ),
                    logicBasis = "ECU merekam hitungan misfire per silinder di Mode 06 jauh sebelum ambang batas menyalakan lampu Check Engine tercapai.",
                    relatedPids = listOf(CanonicalPid.MISFIRE_COUNT),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Inspeksi visual karet koil (cek retak/kebocoran percikan api) & soket pada $desc."),
                        CostOrderedCheck(CostTier.MURAH, "Cek/ganti busi pada silinder terkait ($desc)."),
                        CostOrderedCheck(CostTier.MENENGAH, "Swap test koil antar silinder lalu baca ulang Mode 06.")
                    )
                )
            )
        }
    }

    private fun evaluateRule6BatteryCrankingCharging(
        allLive: List<PidSample>,
        basket: EvidenceBasket,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>
    ) {
        // R6a: Cranking Voltage Drop & CKP Sync (BARU!)
        val minCrankV = basket.minCrankingVoltageV
        if (minCrankV != null && minCrankV < t.crankingBatteryMinV) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R6",
                    findingCode = "CRANKING_VOLTAGE_DROP",
                    title = "Tegangan Aki Anjlok Saat Starter (Cranking Drop)",
                    severity = Severity.PERINGATAN,
                    confidence = 0.93,
                    system = EngineSystem.LISTRIK,
                    evidence = "Tegangan turun hingga ${format2(minCrankV)} V saat distarter (batas sehat ≥ ${format1(t.crankingBatteryMinV)} V).",
                    physicalChecks = listOf(
                        "Lakukan battery load test / cek CCA aki; bersihkan kepala aki & kabel massa ke bodi/mesin.",
                        "Jika aki baru tetapi tetap drop, periksa arus tarik dinamo starter (starter berat)."
                    ),
                    logicBasis = "Penurunan tegangan di bawah ${format1(t.crankingBatteryMinV)} V saat cranking menandakan kapasitas CCA aki mulai lemah dan sering memicu error palsu ECM.",
                    relatedPids = listOf(CanonicalPid.BATTERY_VOLTAGE),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Bersihkan kerak putih pada kepala aki dan kencangkan kabel massa bodi/mesin."),
                        CostOrderedCheck(CostTier.MURAH, "Isi ulang (charge) aki & cek tinggi air aki (bila aki basah)."),
                        CostOrderedCheck(CostTier.MENENGAH, "Uji CCA dengan battery tester digital."),
                        CostOrderedCheck(CostTier.MAHAL, "Ganti aki jika CCA di bawah 65% spesifikasi.")
                    )
                )
            )
        }

        // Deteksi CKP tidak membaca RPM saat cranking
        val crankDur = basket.crankingDurationSec ?: 0.0
        val crankRpm = basket.crankingRpmMax
        if (crankDur >= 1.5 && crankRpm != null && crankRpm < 50.0) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R6",
                    findingCode = "NO_CKP_CRANKING_RPM",
                    title = "Tidak Ada Sinyal RPM (CKP) Saat Mesin Distarter",
                    severity = Severity.KRITIS,
                    confidence = 0.92,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "Terdeteksi beban starter selama ${format1(crankDur)} detik, namun RPM terbaca ${crankRpm.toInt()} RPM (seharusnya 180–260 RPM).",
                    physicalChecks = listOf(
                        "Periksa soket, kabel, dan celah sensor CKP (Crankshaft Position Sensor).",
                        "Periksa apakah sekering EFI utama & suplai ECM aktif saat posisi kunci START."
                    ),
                    logicBasis = "Tanpa sinyal putaran dari sensor CKP saat cranking, ECM tidak akan menyalakan pulsa pengapian maupun injektor.",
                    relatedPids = listOf(CanonicalPid.RPM, CanonicalPid.BATTERY_VOLTAGE),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek sekering EFI/IG2, soket sensor CKP, dan kabel di sekitar puli kruk as."),
                        CostOrderedCheck(CostTier.MENENGAH, "Ukur resistansi/sinyal AC atau Hall sensor CKP saat diputar."),
                        CostOrderedCheck(CostTier.MAHAL, "Ganti sensor CKP jika sinyal mati walau suplai & kabel utuh.")
                    )
                )
            )
        }

        // R6b: Tegangan KOEO & Pengisian Alternator
        val koeoBatt = latestValue(basket.koeoSamples, CanonicalPid.BATTERY_VOLTAGE)
        val runningBatt = basket.dynamicSamples.plus(basket.scrollSamples)
            .filter { it.pid == CanonicalPid.BATTERY_VOLTAGE }
            .minByOrNull { it.value }?.value
            ?: latestValue(allLive, CanonicalPid.BATTERY_VOLTAGE)
        val latestRpm = latestValue(allLive, CanonicalPid.RPM)

        if (koeoBatt != null && koeoBatt < t.koeoBatteryMinV) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R6",
                    findingCode = "BATTERY_LOW",
                    title = "Tegangan Aki Rendah Saat Kontak ON (KOEO)",
                    severity = Severity.PERINGATAN,
                    confidence = 0.90,
                    system = EngineSystem.LISTRIK,
                    evidence = "Tegangan aki KOEO terbaca ${format2(koeoBatt)} V (minimal sehat ${format1(t.koeoBatteryMinV)} V).",
                    physicalChecks = listOf("Cek kondisi aki, terminal, dan arus bocor (parasitic draw)."),
                    logicBasis = "Aki 12V sehat pada kondisi mesin mati seharusnya 12,2–12,7 V.",
                    relatedPids = listOf(CanonicalPid.BATTERY_VOLTAGE)
                )
            )
        }

        if (runningBatt != null && (latestRpm == null || latestRpm >= 400.0) &&
            (runningBatt < t.runningBatteryMinV || runningBatt > t.runningBatteryMaxV)
        ) {
            val overcharge = runningBatt > t.runningBatteryMaxV
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R6",
                    findingCode = "CHARGING_FAULT",
                    title = if (overcharge) "BAHAYA: Pengisian Alternator Overcharge" else "Tegangan Pengisian Alternator Lemah",
                    severity = if (overcharge) Severity.KRITIS else Severity.PERINGATAN,
                    confidence = 0.92,
                    system = EngineSystem.LISTRIK,
                    evidence = "Saat mesin hidup (termasuk beban AC/lampu), tegangan tercatat ${format2(runningBatt)} V (normal ${format1(t.runningBatteryMinV)}–${format1(t.runningBatteryMaxV)} V).",
                    physicalChecks = listOf(
                        "Periksa kekencangan drive belt alternator, soket B+, dan IC regulator alternator.",
                        "Ukur langsung di kutub aki untuk membedakan drop kabel vs alternator lemah."
                    ),
                    logicBasis = if (overcharge) "Tegangan > ${format1(t.runningBatteryMaxV)} V berbahaya bagi ECM dan aki." else "Tegangan < ${format1(t.runningBatteryMinV)} V menandakan pengisian tidak mencukupi beban listrik.",
                    relatedPids = listOf(CanonicalPid.BATTERY_VOLTAGE),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek kekencangan tali kipas (V-belt), kabel massa, & sekering ALT-S."),
                        CostOrderedCheck(CostTier.MENENGAH, "Ukur tegangan output langsung di terminal B+ alternator vs kutub aki."),
                        CostOrderedCheck(CostTier.MAHAL, "Servis carbon brush / ganti IC regulator atau unit alternator.")
                    )
                )
            )
        }
    }

    private fun evaluateRule7Triangulation(
        basket: EvidenceBasket,
        allLive: List<PidSample>,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>
    ) {
        if (basket.dtcs.isEmpty() || basket.freezeFrame.isEmpty()) return

        val ffStft = basket.freezeFrame.firstOrNull { it.pid == CanonicalPid.STFT }?.value
        val ffLtft = basket.freezeFrame.firstOrNull { it.pid == CanonicalPid.LTFT }?.value
        val ffRpm = basket.freezeFrame.firstOrNull { it.pid == CanonicalPid.RPM }?.value
        val ffSpeed = basket.freezeFrame.firstOrNull { it.pid == CanonicalPid.VEHICLE_SPEED }?.value
        val ffEct = basket.freezeFrame.firstOrNull { it.pid == CanonicalPid.ECT }?.value
        val ffTrim = if (ffStft != null || ffLtft != null) (ffStft ?: 0.0) + (ffLtft ?: 0.0) else null

        val matchedDynamicTrim = when {
            ffRpm != null && ffRpm <= t.idleRpmMax -> averageTotalTrimInRpmBand(basket.dynamicSamples, 300.0, t.idleRpmMax)
            ffRpm != null && ffRpm >= t.highRpmThreshold -> averageTotalTrimInRpmBand(basket.dynamicSamples, t.highRpmThreshold, 6000.0)
            else -> null
        }
        val liveStft = latestValue(allLive, CanonicalPid.STFT)
        val liveLtft = latestValue(allLive, CanonicalPid.LTFT)
        val liveTrim = matchedDynamicTrim ?: if (liveStft != null || liveLtft != null) (liveStft ?: 0.0) + (liveLtft ?: 0.0) else null

        val contextDesc = buildList {
            ffRpm?.let { add("RPM ${it.toInt()}") }
            ffSpeed?.let { add("Kecepatan ${it.toInt()} km/h") }
            ffEct?.let { add("ECT ${format1(it)} °C") }
        }.joinToString(", ").ifBlank { "kondisi Freeze Frame" }

        if (ffTrim != null && liveTrim != null) {
            val ffAbnormal = abs(ffTrim) > t.fuelTrimLeanLimitPct
            val liveAbnormal = abs(liveTrim) > t.fuelTrimLeanLimitPct
            if (ffAbnormal && !liveAbnormal) {
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R7",
                        findingCode = "INTERMITTENT_FAULT",
                        title = "Triangulasi: Gangguan Bersifat Intermiten (Kadang Muncul)",
                        severity = Severity.INFO,
                        confidence = 0.85,
                        system = EngineSystem.BBM,
                        evidence = "Saat DTC tercatat ($contextDesc), Total Fuel Trim ${signedPct(ffTrim)}, namun kini kembali normal (${signedPct(liveTrim)}).",
                        physicalChecks = listOf("Cek soket kendor/getas dan ulangi uji pada kondisi mendekati Freeze Frame ($contextDesc)."),
                        logicBasis = "Perbedaan mencolok antara Freeze Frame dan Live Data kini menandakan gangguan tidak permanen.",
                        relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.RPM)
                    )
                )
            } else if (ffAbnormal && liveAbnormal) {
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R7",
                        findingCode = "ACTIVE_FAULT_CONFIRMED",
                        title = "Triangulasi: Gangguan Terkonfirmasi Aktif & Konsisten",
                        severity = Severity.INFO,
                        confidence = 0.92,
                        system = EngineSystem.BBM,
                        evidence = "Freeze Frame ($contextDesc; Total Trim ${signedPct(ffTrim)}) selaras dengan Live Data terkini (${signedPct(liveTrim)}).",
                        physicalChecks = listOf("Gangguan sedang berlangsung aktif sehingga langsung bisa diverifikasi di bengkel."),
                        logicBasis = "Keselarasan DTC, Freeze Frame, dan Live Data terkini memastikan kerusakan sedang aktif.",
                        relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT)
                    )
                )
            }
        }
    }

    /**
     * R8 (BARU): Kewajaran Sensor Diam (KOEO Plausibility) — MAP vs BARO & TPS Sweep.
     */
    private fun evaluateRule8KoeoPlausibility(
        basket: EvidenceBasket,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>
    ) {
        if (basket.koeoSamples.isEmpty()) return
        val koeoMap = latestValue(basket.koeoSamples, CanonicalPid.MAP)
        val koeoBaro = latestValue(basket.koeoSamples, CanonicalPid.BARO) ?: 101.0

        if (koeoMap != null) {
            val diff = abs(koeoMap - koeoBaro)
            if (diff > t.maxMapBaroDiffKpa) {
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R8",
                        findingCode = "KOEO_MAP_BARO_MISMATCH",
                        title = "Sensor MAP Menyimpang Saat Mesin Mati (KOEO MAP vs BARO)",
                        severity = Severity.PERINGATAN,
                        confidence = 0.89,
                        system = EngineSystem.UDARA,
                        evidence = "Saat kontak ON mesin mati, MAP terbaca ${format1(koeoMap)} kPa sedangkan tekanan atmosfer BARO ${format1(koeoBaro)} kPa (selisih ${format1(diff)} kPa, batas ≤ ${format1(t.maxMapBaroDiffKpa)} kPa).",
                        physicalChecks = listOf(
                            "Cek lubang sensor MAP terhadap kotoran oli, cek tegangan 5V & ground sensor MAP.",
                            "Bandingkan dengan tekanan barometrik lokal ketinggian bengkel."
                        ),
                        logicBasis = "Ketika mesin mati tidak ada kevakuman intake sehingga tekanan MAP wajib sama dengan tekanan atmosfer (BARO).",
                        relatedPids = listOf(CanonicalPid.MAP, CanonicalPid.BARO),
                        costOrderedChecks = listOf(
                            CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek soket sensor MAP dan lubang vakum intake terhadap sumbatan."),
                            CostOrderedCheck(CostTier.MURAH, "Bersihkan ujung sensor MAP dengan contact/electronic cleaner."),
                            CostOrderedCheck(CostTier.MAHAL, "Ganti sensor MAP bila penyimpangan >7 kPa menetap meski suplai 5V normal.")
                        )
                    )
                )
            }
        }
    }

    /**
     * R9 (BARU): Kalkulator Efisiensi Volumetrik (VE%) dengan Guardrail Ketat WOT / Snap!
     */
    private fun evaluateRule9VolumetricEfficiency(
        basket: EvidenceBasket,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>,
        missingPrereqs: MutableList<String>
    ) {
        val peakVe = basket.peakVePercent ?: return
        val peakTps = basket.peakVeTpsPercent ?: 0.0
        val peakRpm = basket.peakVeRpm ?: 0.0

        // Guardrail fisika wajib: Jangan vonis VE% rendah saat idle / bukaan gas kecil!
        val validForEvaluation = peakTps >= t.minWotTpsForVePct || peakRpm >= t.minRpmForVe
        if (!validForEvaluation) {
            missingPrereqs.add("Aturan R9 (VE%): butuh geber singkat (Snap Throttle / TPS ≥ ${t.minWotTpsForVePct.toInt()}% atau RPM ≥ ${t.minRpmForVe.toInt()}) agar evaluasi Efisiensi Volumetrik valid.")
            return
        }

        if (peakVe < t.minHealthyVePct) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R9",
                    findingCode = "LOW_VOLUMETRIC_EFFICIENCY",
                    title = "Efisiensi Volumetrik (VE%) Rendah — Indikasi Napas Mesin Terhambat",
                    severity = Severity.KRITIS,
                    confidence = 0.87,
                    system = EngineSystem.UDARA,
                    evidence = "Saat bukaan gas besar (RPM ${peakRpm.toInt()}, TPS ${format1(peakTps)}%), Peak VE% mesin ${basket.vehicle.displacementCc} cc hanya mencapai ${format1(peakVe)}% (sehat ≥ ${format1(t.minHealthyVePct)}%).",
                    physicalChecks = listOf(
                        "Periksa filter udara terhadap penyumbatan berat atau saluran hisap tertekuk.",
                        "Periksa kebersihan sensor MAF (bila memakai MAF) agar tidak under-reporting.",
                        "Periksa potensi Catalytic Converter / knalpot mampet (ukur exhaust backpressure di lubang O2 hulu) atau timing mekanis/katup."
                    ),
                    logicBasis = "Efisiensi Volumetrik (VE%) membandingkan massa udara aktual yang masuk mesin dengan kapasitas teoritis ${basket.vehicle.displacementCc} cc. VE% anjlok pada RPM/bukaan gas tinggi menandakan mesin tidak bisa 'bernapas' lega.",
                    relatedPids = listOf(CanonicalPid.VOLUMETRIC_EFF, CanonicalPid.MAF, CanonicalPid.MAP, CanonicalPid.TPS),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Cek filter udara (coba lepas sementara untuk tes singkat), pastikan kapasitas CC profil mobil (${basket.vehicle.displacementCc} cc) sudah benar."),
                        CostOrderedCheck(CostTier.MURAH, "Bersihkan elemen sensor MAF / ganti filter udara yang buntu."),
                        CostOrderedCheck(CostTier.MENENGAH, "Ukur exhaust backpressure di lubang sensor O2 hulu (normal < 1,5 psi saat 2.500 RPM) untuk pastikan katalis mampet/tidak."),
                        CostOrderedCheck(CostTier.MAHAL, "Bersihkan/ganti catalytic converter mampet atau setel ulang timing mekanis bila terbukti bermasalah.")
                    )
                )
            )
        }
    }

    /**
     * R10 (BARU): Integritas ECU & Deteksi Manipulasi Reset (Mode Inspeksi Mobil Bekas).
     */
    private fun evaluateRule10EcuIntegrityAndInspection(
        basket: EvidenceBasket,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>
    ): InspectionReport? {
        val readiness = basket.readiness
        val pendingDtcs = basket.dtcs.filter { it.status == DtcStatus.PENDING }
        val permanentDtcs = basket.dtcs.filter { it.status == DtcStatus.PERMANENT }
        val currentDtcs = basket.dtcs.filter { it.status == DtcStatus.CURRENT }
        val mode06Issues = basket.mode06Results.filter { !it.passed || (it.cylinderIndex != null && it.value >= t.mode06MisfireWarnCount) }

        if (readiness == null && pendingDtcs.isEmpty() && permanentDtcs.isEmpty() && mode06Issues.isEmpty()) {
            return null
        }

        val redFlags = mutableListOf<String>()
        val greenFlags = mutableListOf<String>()

        val distClear = readiness?.distanceSinceClearKm
        val timeClear = readiness?.timeSinceClearMin
        val notReadyCount = readiness?.notReadyMonitors?.size ?: 0

        val recentlyCleared = (distClear != null && distClear < t.suspiciousResetMaxKm) ||
            (timeClear != null && timeClear < t.suspiciousResetMaxMin)

        if (recentlyCleared && notReadyCount >= 2) {
            val distStr = distClear?.let { "${it.toInt()} km" } ?: "-"
            val timeStr = timeClear?.let { "${it.toInt()} menit" } ?: "-"
            val flag = "ECU baru saja di-reset ($distStr / $timeStr yang lalu) dan $notReadyCount monitor emisi belum siap (Not Ready)!"
            redFlags.add(flag)
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R10",
                    findingCode = "SUSPICIOUS_RECENT_ECU_RESET",
                    title = "WASPADA: ECU Baru Di-Reset Sesaat Sebelum Pemeriksaan",
                    severity = Severity.KRITIS,
                    confidence = 0.95,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "Jarak sejak DTC dihapus hanya $distStr ($timeStr) dengan $notReadyCount monitor I/M belum selesai: ${readiness?.notReadyMonitors?.joinToString { it.name }}.",
                    physicalChecks = listOf(
                        "Jika sedang membeli mobil bekas, tanyakan riwayat perbaikan dan lakukan test drive minimal 20–30 km (berbagai kecepatan) lalu scan ulang.",
                        "Periksa kode Pending (Mode 07), Permanent (Mode 0A), dan Mode 06 yang sering menyembunyikan penyakit meski Check Engine mati."
                    ),
                    logicBasis = "Menghapus DTC memadamkan lampu Check Engine sementara dan mereset status I/M Readiness menjadi Not Ready sampai siklus uji berkendara selesai.",
                    relatedPids = listOf(CanonicalPid.DIST_SINCE_CLEAR, CanonicalPid.TIME_SINCE_CLEAR),
                    costOrderedChecks = listOf(
                        CostOrderedCheck(CostTier.RP_0_VISUAL, "Tahan keputusan transaksi mobil bekas sebelum test drive 20–30 km dan scan ulang seluruh monitor."),
                        CostOrderedCheck(CostTier.MENENGAH, "Lakukan inspeksi fisik menyeluruh pada sistem yang muncul di Pending/Permanent DTC atau Mode 06.")
                    )
                )
            )
        } else if (readiness != null && notReadyCount == 0 && readiness.supportedMonitors.isNotEmpty()) {
            greenFlags.add("Seluruh ${readiness.supportedMonitors.size} monitor emisi (I/M Readiness) berstatus SIAP (tidak baru di-reset).")
        }

        if (permanentDtcs.isNotEmpty()) {
            val codes = permanentDtcs.joinToString(", ") { "${it.code} (${it.description})" }
            redFlags.add("Ditemukan ${permanentDtcs.size} Permanent DTC (Mode 0A — tidak bisa dihapus scanner): $codes.")
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R10",
                    findingCode = "PERMANENT_DTC_PRESENT",
                    title = "Kode Permanen (Mode 0A) Masih Tersimpan di Memori ECU",
                    severity = Severity.KRITIS,
                    confidence = 0.94,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "Mode 0A mencatat kode permanen: ${permanentDtcs.joinToString(", ") { it.code }}. Kode ini hanya hilang sendiri setelah perbaikan berhasil & siklus uji selesai.",
                    physicalChecks = listOf(
                        "Jangan terpedaya walau lampu Check Engine mati — kode permanen membuktikan gangguan tersebut benar-benar pernah aktif baru-baru ini."
                    ),
                    logicBasis = "Standar OBD-II Mode 0A menyimpan kode kerusakan berat secara permanen agar tidak bisa disembunyikan hanya dengan menghapus DTC.",
                    relatedPids = listOf(CanonicalPid.DIST_SINCE_CLEAR)
                )
            )
        } else {
            greenFlags.add("0 Permanent DTC (Mode 0A bersih).")
        }

        if (pendingDtcs.isNotEmpty()) {
            redFlags.add("Ada ${pendingDtcs.size} Pending DTC (Mode 07 — calon error aktif): ${pendingDtcs.joinToString { it.code }}.")
        } else if (currentDtcs.isEmpty()) {
            greenFlags.add("0 Current DTC & 0 Pending DTC.")
        }

        if (currentDtcs.isNotEmpty()) {
            redFlags.add("Ada ${currentDtcs.size} DTC Aktif (Mode 03): ${currentDtcs.joinToString { it.code }}.")
        }

        if (mode06Issues.isNotEmpty()) {
            redFlags.add("Mode 06 mencatat anomali dini: ${mode06Issues.joinToString { "${it.label}=${it.value.toInt()}" }}.")
        } else if (basket.mode06Results.isNotEmpty()) {
            greenFlags.add("Monitor Mode 06 (Misfire per silinder) seluruhnya lolos dalam batas normal.")
        }

        if (distClear != null && distClear >= t.suspiciousResetMaxKm) {
            greenFlags.add("ECU tidak di-reset baru-baru ini (terakhir ${distClear.toInt()} km yang lalu).")
        }

        val hasCritical = findings.any { it.severity == Severity.KRITIS }
        val hasWarning = findings.any { it.severity == Severity.PERINGATAN }

        val verdict = when {
            redFlags.isNotEmpty() && (recentlyCleared || permanentDtcs.isNotEmpty() || hasCritical) ->
                InspectionVerdictLevel.WASPADA_MANIPULASI
            redFlags.isNotEmpty() || hasWarning || notReadyCount > 0 ->
                InspectionVerdictLevel.PERLU_PERHATIAN
            else -> InspectionVerdictLevel.LAYAK_BERSIH
        }

        val headline = when (verdict) {
            InspectionVerdictLevel.LAYAK_BERSIH ->
                "ECU bersih tanpa indikasi reset mendadak; seluruh monitor kesiapan & pemeriksaan utama berada dalam kondisi baik."
            InspectionVerdictLevel.PERLU_PERHATIAN ->
                "Ditemukan beberapa catatan teknis atau monitor belum siap sepenuhnya — disarankan cek fisik & uji jalan lanjutan."
            InspectionVerdictLevel.WASPADA_MANIPULASI ->
                "WASPADA! Terdeteksi tanda reset ECU baru-baru ini, kode permanen (Mode 0A), atau anomali mesin kritis yang perlu dibuktikan sebelum transaksi."
        }

        return InspectionReport(
            verdict = verdict,
            headline = headline,
            redFlags = redFlags,
            greenFlags = greenFlags,
            vinLocal = basket.vinLocal,
            readiness = readiness,
            pendingDtcs = pendingDtcs,
            permanentDtcs = permanentDtcs,
            mode06Issues = mode06Issues
        )
    }

    private fun averageTotalTrimInRpmBand(
        dynamicSamples: List<PidSample>,
        minRpm: Double,
        maxRpm: Double
    ): Double? {
        if (dynamicSamples.isEmpty()) return null
        val buckets = dynamicSamples.groupBy { it.timestampMs / 1000L }
        val totals = mutableListOf<Double>()
        for ((_, group) in buckets) {
            val rpm = group.firstOrNull { it.pid == CanonicalPid.RPM }?.value ?: continue
            if (rpm in minRpm..maxRpm) {
                val stft = group.firstOrNull { it.pid == CanonicalPid.STFT }?.value
                val ltft = group.firstOrNull { it.pid == CanonicalPid.LTFT }?.value
                if (stft != null || ltft != null) {
                    totals.add((stft ?: 0.0) + (ltft ?: 0.0))
                }
            }
        }
        return if (totals.isEmpty()) null else totals.average()
    }

    private fun latestValue(samples: List<PidSample>, pid: CanonicalPid): Double? =
        samples.filter { it.pid == pid }.maxByOrNull { it.timestampMs }?.value

    private fun valuesFor(samples: List<PidSample>, pid: CanonicalPid): List<Double> =
        samples.filter { it.pid == pid }.sortedBy { it.timestampMs }.map { it.value }

    private fun rangeOf(values: List<Double>): Double {
        if (values.size < 2) return 0.0
        return (values.maxOrNull() ?: 0.0) - (values.minOrNull() ?: 0.0)
    }

    private fun format1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun format2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun signedPct(v: Double): String = String.format(Locale.US, "%+.1f%%", v)
}
