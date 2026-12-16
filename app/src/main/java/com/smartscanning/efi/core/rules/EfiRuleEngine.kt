package com.smartscanning.efi.core.rules

import com.smartscanning.efi.core.model.AirSensorType
import com.smartscanning.efi.core.model.CanonicalPid
import com.smartscanning.efi.core.model.DiagnosticFinding
import com.smartscanning.efi.core.model.EngineCondition
import com.smartscanning.efi.core.model.EngineSystem
import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.O2SensorType
import com.smartscanning.efi.core.model.PidSample
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.model.RuleThresholds
import com.smartscanning.efi.core.model.Severity
import com.smartscanning.efi.core.pid.PidNormalizer
import kotlin.math.abs

/**
 * Mesin aturan deterministik EFI lokal (offline) — mengimplementasikan 7 aturan utama PRD v0.2 §5.6.
 */
object EfiRuleEngine {

    const val RULE_ENGINE_VERSION = "efi-rules-1.0.0"

    fun evaluate(
        basket: EvidenceBasket,
        thresholds: RuleThresholds = RuleThresholds()
    ): RuleEvaluationResult {
        val allLive = basket.scrollSamples + basket.dynamicSamples
        val airSensor = PidNormalizer.detectAirSensorType(allLive)
        val o2Sensor = PidNormalizer.detectO2SensorType(allLive)

        val findings = mutableListOf<DiagnosticFinding>()
        val missingPrereqs = mutableListOf<String>()
        val partialNotes = mutableListOf<String>()
        val assessedSystems = mutableSetOf<EngineSystem>()

        // Catat kelengkapan bukti parsial (FR-25)
        if (!basket.dtcChecked && basket.dtcs.isEmpty()) {
            partialNotes.add("Data DTC belum diperiksa atau ditandai; interpretasi hanya bersandar pada data yang tersedia.")
        }
        if (basket.scrollSamples.isEmpty() && basket.dynamicSamples.isEmpty()) {
            partialNotes.add("Belum ada data Live Data (Scroll maupun Pantau Gerak) yang masuk ke Keranjang Bukti.")
        } else if (basket.dynamicSamples.isEmpty()) {
            partialNotes.add("Mode Pantau Gerak (Idle → 2500 RPM) belum dilakukan; deteksi sensor beku (R1) dan pemisahan Vacuum Leak vs Suplai BBM (R2) belum dapat dipastikan.")
        }

        // Tentukan sistem mana saja yang benar-benar memiliki data (untuk skor "Tidak dinilai", §7.4)
        allLive.mapNotNull { it.pid?.system }.forEach { assessedSystems.add(it) }
        basket.freezeFrame.mapNotNull { it.pid?.system }.forEach { assessedSystems.add(it) }
        basket.dtcs.forEach { dtc ->
            when {
                dtc.code.startsWith("P017") -> {
                    assessedSystems.add(EngineSystem.UDARA)
                    assessedSystems.add(EngineSystem.BBM)
                }
                dtc.code.startsWith("P030") -> assessedSystems.add(EngineSystem.PENGAPIAN)
                dtc.code.startsWith("P011") || dtc.code.startsWith("P012") -> assessedSystems.add(EngineSystem.PENDINGIN)
                dtc.code.startsWith("P056") -> assessedSystems.add(EngineSystem.LISTRIK)
            }
        }

        // Hitung suhu kerja terkini (ECT)
        val latestEct = latestValue(allLive, CanonicalPid.ECT)
        val latestIat = latestValue(allLive, CanonicalPid.IAT)
        val isWarmEngine = when {
            latestEct != null -> latestEct >= thresholds.operatingTempMinC
            basket.vehicle.engineCondition == EngineCondition.IDLE_PANAS -> true
            else -> false
        }

        // ============================================================
        // R1: Deteksi Sensor Beku / Tidak Responsif (Kasus Daun di MAF!)
        // ============================================================
        evaluateRule1StuckSensors(basket.dynamicSamples, o2Sensor, isWarmEngine, thresholds, findings, missingPrereqs)

        // ============================================================
        // R2 & R3: Matriks Fuel Trim (Campuran Kurus & Campuran Kaya)
        // ============================================================
        evaluateRule2And3FuelTrim(allLive, basket.dynamicSamples, isWarmEngine, latestEct, thresholds, findings, missingPrereqs)

        // ============================================================
        // R4: Kewajaran Suhu (ECT vs IAT, Thermostat, Overheat)
        // ============================================================
        evaluateRule4Temperature(basket.vehicle.engineCondition, latestEct, latestIat, thresholds, findings)

        // ============================================================
        // R5: Beban Mesin, Pengapian & Misfire
        // ============================================================
        evaluateRule5LoadIgnitionMisfire(allLive, basket, thresholds, findings)

        // ============================================================
        // R6: Kesehatan Aki & Sistem Pengisian
        // ============================================================
        evaluateRule6BatteryCharging(allLive, basket.vehicle.engineCondition, thresholds, findings)

        // ============================================================
        // R7: Triangulasi DTC + Freeze Frame + Live Data
        // ============================================================
        evaluateRule7Triangulation(basket, allLive, thresholds, findings)

        return RuleEvaluationResult(
            ruleEngineVersion = RULE_ENGINE_VERSION,
            thresholdVersion = thresholds.version,
            detectedAirSensor = airSensor,
            detectedO2Sensor = o2Sensor,
            findings = findings.sortedWith(compareBy<DiagnosticFinding> { it.severity.ordinal }.thenByDescending { it.confidence }),
            missingPrerequisites = missingPrereqs.distinct(),
            partialEvidenceNotes = partialNotes.distinct(),
            assessedSystems = assessedSystems
        )
    }

    private fun evaluateRule1StuckSensors(
        dynamicSamples: List<PidSample>,
        o2Sensor: O2SensorType,
        isWarmEngine: Boolean,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>,
        missingPrereqs: MutableList<String>
    ) {
        if (dynamicSamples.isEmpty()) return

        val timestamps = dynamicSamples.map { it.timestampMs }
        val durationSec = ((timestamps.maxOrNull() ?: 0L) - (timestamps.minOrNull() ?: 0L)) / 1000.0
        if (durationSec < t.minDynamicDurationSec) {
            missingPrereqs.add("Aturan R1 (Sensor Beku): durasi Pantau Gerak baru ${format1(durationSec)} detik (minimal ${format1(t.minDynamicDurationSec)} detik).")
            return
        }

        val rpmVals = valuesFor(dynamicSamples, CanonicalPid.RPM)
        val tpsVals = valuesFor(dynamicSamples, CanonicalPid.TPS)
        val mafVals = valuesFor(dynamicSamples, CanonicalPid.MAF)
        val mapVals = valuesFor(dynamicSamples, CanonicalPid.MAP)

        val deltaRpm = rangeOf(rpmVals)
        val deltaTps = rangeOf(tpsVals)
        val engineExcited = deltaRpm >= t.stuckRpmDeltaMin || deltaTps >= t.stuckTpsDeltaMin

        // R1a: MAF Stuck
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
                        confidence = 0.95,
                        system = EngineSystem.UDARA,
                        evidence = "Nilai MAF statis di sekitar ${format2(stuckVal)} g/s (ΔMAF = ${format2(deltaMaf)} g/s) saat putaran mesin berubah ${minRpm}→${maxRpm} RPM (ΔRPM = ${deltaRpm.toInt()}).",
                        physicalChecks = listOf(
                            "Periksa elemen kawat panas (hot-wire) sensor MAF terhadap kotoran, oli, atau benda asing (misalnya serpihan daun/debu) yang menghalangi aliran udara.",
                            "Periksa kekencangan konektor, pin soket, tegangan suplai, dan jalur massa sensor MAF.",
                            "Periksa potensi kebocoran besar pada selang udara (intake duct) antara sensor MAF dan throttle body."
                        ),
                        logicBasis = "Berdasarkan prinsip kontinuitas aliran udara EFI, perubahan putaran mesin (≥ ${t.stuckRpmDeltaMin.toInt()} RPM) atau bukaan throttle wajib diikuti perubahan massa udara pada MAF. Nilai statis meski 0 DTC menunjukkan sinyal terkunci di dalam rentang tegangan dasar.",
                        relatedPids = listOf(CanonicalPid.MAF, CanonicalPid.RPM, CanonicalPid.TPS)
                    )
                )
            }
        }

        // R1b: MAP Stuck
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
                        confidence = 0.90,
                        system = EngineSystem.UDARA,
                        evidence = "Nilai MAP bertahan di ${format1(stuckVal)} kPa (ΔMAP = ${format1(deltaMap)} kPa) saat RPM/TPS berubah signifikan.",
                        physicalChecks = listOf(
                            "Periksa selang vakum menuju sensor MAP (terlepas, pecah, atau tersumbat).",
                            "Periksa konektor, suplai 5V, massa, dan sinyal keluar sensor MAP.",
                            "Periksa kebocoran besar pada intake manifold."
                        ),
                        logicBasis = "Tekanan absolut intake manifold (MAP) harus merespons perubahan bukaan throttle dan putaran mesin.",
                        relatedPids = listOf(CanonicalPid.MAP, CanonicalPid.RPM, CanonicalPid.TPS)
                    )
                )
            }
        }

        // R1c: O2 Narrowband Flatline (hanya bila terdeteksi Narrowband, bukan Wideband A/F Toyota!)
        if (o2Sensor == O2SensorType.NARROWBAND && isWarmEngine) {
            val o2Vals = valuesFor(dynamicSamples, CanonicalPid.O2_B1S1)
            if (o2Vals.size >= 4) {
                val deltaO2 = rangeOf(o2Vals)
                if (deltaO2 <= t.o2NarrowbandFlatlineDeltaMax) {
                    findings.add(
                        DiagnosticFinding(
                            ruleCode = "R1",
                            findingCode = "SENSOR_STUCK_O2",
                            title = "Sinyal O2 Sensor B1S1 (Narrowband) Datar / Lamban",
                            severity = Severity.PERINGATAN,
                            confidence = 0.80,
                            system = EngineSystem.BBM,
                            evidence = "Tegangan O2 B1S1 nyaris datar di ${format2(o2Vals.average())} V (Δ = ${format2(deltaO2)} V) selama ≥ ${format1(t.minDynamicDurationSec)} detik pada suhu kerja.",
                            physicalChecks = listOf(
                                "Periksa apakah campuran BBM sedang ekstrem kurus/kaya (verifikasi bersama STFT/LTFT sebelum mengganti sensor O2).",
                                "Periksa soket dan rangkaian pemanas (heater) O2 Sensor Bank 1 Sensor 1.",
                                "Uji respons sensor O2 dengan penambahan/pengurangan udara sesaat untuk memastikan sensor masih bereaksi."
                            ),
                            logicBasis = "Pada suhu kerja dan loop tertutup, O2 Narrowband yang sehat seharusnya berosilasi aktif antara ~0,1 V hingga ~0,8 V.",
                            relatedPids = listOf(CanonicalPid.O2_B1S1, CanonicalPid.STFT, CanonicalPid.ECT)
                        )
                    )
                }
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
            missingPrereqs.add("Aturan R2/R3 (Fuel Trim): mesin belum mencapai suhu kerja (ECT $ectInfo, minimal ${format1(t.operatingTempMinC)} °C) sehingga loop tertutup belum dapat dipastikan.")
            return
        }

        // Pisahkan trim pada Idle vs 2500 RPM dari data dinamis (jika tersedia)
        val idleTrim = averageTotalTrimInRpmBand(dynamicSamples, 300.0, t.idleRpmMax)
        val highRpmTrim = averageTotalTrimInRpmBand(dynamicSamples, t.highRpmThreshold, 6000.0)

        val fallbackTotalTrim = (stftVals.firstOrNull() ?: 0.0) + (ltftVals.firstOrNull() ?: 0.0)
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
                            title = "Indikasi Kuat Kebocoran Vakum (Vacuum Leak)",
                            severity = Severity.PERINGATAN,
                            confidence = 0.92,
                            system = EngineSystem.UDARA,
                            evidence = "Total Fuel Trim saat idle tinggi (${signedPct(idleTrim)}), namun turun signifikan menjadi ${signedPct(highRpmTrim)} saat putaran dinaikkan ke ≥ ${t.highRpmThreshold.toInt()} RPM (penurunan ${format1(trimDrop)} poin).",
                            physicalChecks = listOf(
                                "Periksa seluruh selang vakum (selang PCV, selang booster rem, selang EVAP) terhadap keretakan, getas, atau sambungan terlepas.",
                                "Periksa kerapatan gasket intake manifold serta karet saluran udara setelah sensor MAF.",
                                "Lakukan uji titik kebocoran dengan pemantauan penurunan STFT pada scanner secara langsung."
                            ),
                            logicBasis = "Pada putaran idle kevakuman intake paling tinggi sehingga persentase udara liar sangat besar. Saat RPM naik ke ~2500 RPM, aliran udara utama meningkat drastis sehingga rasio kebocoran mengecil dan Fuel Trim kembali mendekati 0%.",
                            relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.RPM, CanonicalPid.MAF)
                        )
                    )
                } else {
                    findings.add(
                        DiagnosticFinding(
                            ruleCode = "R2",
                            findingCode = "FUEL_DELIVERY_OR_MAF_SUSPECT",
                            title = "Indikasi Kekurangan Suplai Bahan Bakar atau MAF Under-Reading",
                            severity = Severity.PERINGATAN,
                            confidence = 0.88,
                            system = EngineSystem.BBM,
                            evidence = "Total Fuel Trim tetap tinggi atau meningkat pada putaran tinggi (Idle: ${signedPct(idleTrim)}, ≥ ${t.highRpmThreshold.toInt()} RPM: ${signedPct(highRpmTrim)}).",
                            physicalChecks = listOf(
                                "Ukur tekanan bahan bakar (fuel pressure gauge) saat idle dan saat akselerasi untuk memeriksa pompa BBM dan regulator.",
                                "Periksa kebersihan saringan bahan bakar (fuel filter) dan kondisi semprotan injektor.",
                                "Periksa kebersihan elemen sensor MAF (MAF kotor cenderung membaca aliran udara lebih rendah dari aktual)."
                            ),
                            logicBasis = "Kebocoran vakum cenderung membaik pada putaran tinggi; jika campuran tetap kurus atau makin kurus pada beban/RPM tinggi, arah kerusakan menguat pada suplai bahan bakar atau pembacaan MAF yang terlalu rendah.",
                            relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.RPM, CanonicalPid.MAF)
                        )
                    )
                }
            } else {
                // Belum ada pembanding 2500 RPM (bukti parsial)
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R2",
                        findingCode = "LEAN_CONDITION_UNDIFFERENTIATED",
                        title = "Campuran Bahan Bakar Kurus (Lean) Terdeteksi",
                        severity = Severity.PERINGATAN,
                        confidence = 0.72,
                        system = EngineSystem.BBM,
                        evidence = "Total Fuel Trim (STFT + LTFT) tercatat ${signedPct(effectiveIdleTrim)} (melebihi ambang +${format1(t.fuelTrimLeanLimitPct)}%). Data pembanding pada 2500 RPM belum tersedia.",
                        physicalChecks = listOf(
                            "Lakukan Mode Pantau Gerak (Idle → tahan 2500 RPM) agar sistem dapat membedakan kebocoran vakum vs suplai BBM.",
                            "Periksa awal selang vakum intake dan kondisi saringan udara/MAF.",
                            "Jika gejala makin parah saat beban berat/menanjak, prioritaskan pemeriksaan tekanan pompa BBM."
                        ),
                        logicBasis = "Fuel Trim positif berlebih menandakan ECM terus menambah durasi semprotan bahan bakar karena campuran terdeteksi terlalu banyak udara atau kekurangan BBM.",
                        relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT)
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
                    evidence = "Total Fuel Trim (STFT + LTFT) negatif konsisten pada ${signedPct(effectiveIdleTrim)} (melewati batas ${format1(t.fuelTrimRichLimitPct)}%).",
                    physicalChecks = listOf(
                        "Periksa kondisi saringan udara (air filter) terhadap penyumbatan berat.",
                        "Verifikasi kewajaran bacaan sensor ECT (sensor ECT yang membaca dingin palsu memicu pengayaan BBM).",
                        "Periksa potensi injektor bocor (menetes), tekanan BBM berlebih, atau katup EVAP purge macet terbuka."
                    ),
                    logicBasis = "Fuel Trim negatif konsisten menunjukkan ECM terus mengurangi semprotan bahan bakar untuk mengompensasi kelebihan bahan bakar atau kekurangan aliran udara.",
                    relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT, CanonicalPid.ECT)
                )
            )
        }
    }

    private fun evaluateRule4Temperature(
        condition: EngineCondition,
        ect: Double?,
        iat: Double?,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>
    ) {
        if (ect == null) return

        // R4a: Kewajaran suhu saat mesin dingin
        if (condition == EngineCondition.DINGIN_KOEO && iat != null) {
            val diff = abs(ect - iat)
            if (diff > t.coldEctIatDiffMaxC) {
                findings.add(
                    DiagnosticFinding(
                        ruleCode = "R4",
                        findingCode = "ECT_PLAUSIBILITY",
                        title = "Ketidakwajaran Pembacaan Suhu Mesin Dingin (ECT vs IAT)",
                        severity = Severity.KRITIS,
                        confidence = 0.90,
                        system = EngineSystem.PENDINGIN,
                        evidence = "Pada kondisi mesin dingin, ECT terbaca ${format1(ect)} °C sedangkan IAT ${format1(iat)} °C (selisih ${format1(diff)} °C, ambang ≤ ${format1(t.coldEctIatDiffMaxC)} °C).",
                        physicalChecks = listOf(
                            "Periksa tahanan (resistansi) sensor ECT menggunakan multimeter dan bandingkan dengan suhu aktual mesin.",
                            "Periksa kabel dan soket sensor ECT terhadap rangkaian terbuka (terbaca -40 °C) atau hubung singkat (terbaca panas palsu).",
                            "Periksa pula sensor IAT apabila suhu ruang lebih mendekati angka ECT."
                        ),
                        logicBasis = "Pada mesin dingin yang sudah lama mati (KOEO), suhu air pendingin (ECT) dan suhu udara masuk (IAT) secara fisika harus mendekati suhu lingkungan.",
                        relatedPids = listOf(CanonicalPid.ECT, CanonicalPid.IAT)
                    )
                )
            }
        }

        // R4b: Overheat
        if (ect >= t.overheatMinC) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R4",
                    findingCode = "OVERHEAT_RISK",
                    title = "Risiko Panas Berlebih (Overheat) Terdeteksi",
                    severity = Severity.KRITIS,
                    confidence = 0.95,
                    system = EngineSystem.PENDINGIN,
                    evidence = "Suhu air pendingin (ECT) mencapai ${format1(ect)} °C (melewati ambang ${format1(t.overheatMinC)} °C).",
                    physicalChecks = listOf(
                        "Segera periksa kerja kipas radiator (motor fan, relay, dan sensor suhu pemicu).",
                        "Periksa volume air pendingin, kebocoran sistem pendingin, dan kemungkinan udara terjebak (angin palsu).",
                        "Periksa kerja thermostat (macet tertutup), sirkulasi pompa air, dan kebersihan kisi radiator."
                    ),
                    logicBasis = "Suhu pendingin di atas ${format1(t.overheatMinC)} °C berisiko menyebabkan kerusakan gasket kepala silinder dan komponen mekanis.",
                    relatedPids = listOf(CanonicalPid.ECT)
                )
            )
        } else if (condition == EngineCondition.IDLE_PANAS && ect < t.operatingTempMinC) {
            // R4c: Suhu kerja terlalu rendah (Thermostat)
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R4",
                    findingCode = "THERMOSTAT_SUSPECT",
                    title = "Suhu Kerja Mesin Terlalu Rendah (Indikasi Thermostat)",
                    severity = Severity.PERINGATAN,
                    confidence = 0.78,
                    system = EngineSystem.PENDINGIN,
                    evidence = "Pada kondisi suhu kerja, ECT hanya mencapai ${format1(ect)} °C (di bawah ambang normal ${format1(t.operatingTempMinC)} °C).",
                    physicalChecks = listOf(
                        "Periksa keberadaan dan kerja thermostat (sering macet terbuka atau pernah dilepas).",
                        "Pastikan kipas radiator tidak berputar terus-menerus sejak mesin dingin.",
                        "Verifikasi akurasi sensor ECT dengan termometer inframerah pada rumah thermostat."
                    ),
                    logicBasis = "Mesin yang gagal mencapai suhu kerja normal cenderung mempertahankan pengayaan BBM sehingga konsumsi bahan bakar menjadi boros.",
                    relatedPids = listOf(CanonicalPid.ECT)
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

        // R5a: Beban mesin / MAP terlalu tinggi saat idle
        if (isAtIdle && ((calcLoad != null && calcLoad > t.highCalcLoadIdlePct) || (mapVal != null && mapVal > t.highMapIdleKpa))) {
            val parts = mutableListOf<String>()
            if (calcLoad != null && calcLoad > t.highCalcLoadIdlePct) parts.add("Calc Load = ${format1(calcLoad)}% (> ${format1(t.highCalcLoadIdlePct)}%)")
            if (mapVal != null && mapVal > t.highMapIdleKpa) parts.add("MAP Idle = ${format1(mapVal)} kPa (> ${format1(t.highMapIdleKpa)} kPa)")
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = "HIGH_LOAD_IDLE",
                    title = "Beban Mesin atau Tekanan Intake Tinggi Saat Idle",
                    severity = Severity.PERINGATAN,
                    confidence = 0.80,
                    system = EngineSystem.UDARA,
                    evidence = "Saat idle (${rpmVal.toInt()} RPM) tercatat ${parts.joinToString(", ")}.",
                    physicalChecks = listOf(
                        "Pastikan pengujian dilakukan dengan AC dan beban listrik berat dalam kondisi mati.",
                        "Periksa kebocoran vakum pada intake manifold dan kebersihan throttle body.",
                        "Periksa saluran gas buang / katalisator terhadap hambatan, serta tanda timing mekanis (rantai/sabuk) atau kompresi silinder."
                    ),
                    logicBasis = "Mesin EFI sehat pada putaran idle tanpa beban umumnya memiliki kevakuman kuat (MAP 25–40 kPa) dan beban terhitung 15–30%.",
                    relatedPids = listOf(CanonicalPid.CALC_LOAD, CanonicalPid.MAP, CanonicalPid.RPM)
                )
            )
        }

        // R5b: Timing pengapian menyimpang saat idle
        if (isAtIdle && timing != null && (timing < t.minNormalTimingIdleDeg || timing > t.maxNormalTimingIdleDeg)) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = "IGNITION_TIMING_ANOMALY",
                    title = "Sudut Pengapian (Ignition Advance) Menyimpang Saat Idle",
                    severity = Severity.INFO,
                    confidence = 0.70,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "Ignition Advance saat idle terbaca ${format1(timing)} °BTDC (rentang umum ${format1(t.minNormalTimingIdleDeg)}–${format1(t.maxNormalTimingIdleDeg)} °BTDC).",
                    physicalChecks = listOf(
                        "Periksa celah dan kondisi busi serta kualitas bahan bakar (oktan terlalu rendah memicu retardasi pengapian oleh knock sensor).",
                        "Periksa posisi tanda timing mekanis dan sensor CKP/CMP."
                    ),
                    logicBasis = "ECM memundurkan atau memajukan sudut pengapian secara ekstrem ketika mengompensasi ketukan (knocking), ketidakstabilan idle, atau penyimpangan mekanis.",
                    relatedPids = listOf(CanonicalPid.IGNITION_ADVANCE, CanonicalPid.RPM)
                )
            )
        }

        // R5c: Misfire silinder spesifik vs acak (P0300 vs P0301-P0304)
        val specificMisfires = basket.dtcs.filter { Regex("""^P030[1-8]$""").matches(it.code) }
        val randomMisfire = basket.dtcs.any { it.code == "P0300" }
        val hasLean = findings.any { it.ruleCode == "R2" }

        if (specificMisfires.isNotEmpty()) {
            val codes = specificMisfires.joinToString(", ") { it.code }
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = "MISFIRE_CYL_SPECIFIC",
                    title = "Kegagalan Pembakaran (Misfire) pada Silinder Spesifik ($codes)",
                    severity = Severity.KRITIS,
                    confidence = 0.90,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "Terdeteksi kode misfire silinder tertentu: $codes" +
                        (misfireCount?.let { " (Misfire counter: ${it.toInt()})" } ?: "."),
                    physicalChecks = listOf(
                        "Periksa kondisi busi pada silinder terkait (elektroda aus, basah bensin/oli, isolator retak).",
                        "Lakukan uji tukar (swap test) koil pengapian dengan silinder sehat untuk memastikan apakah misfire ikut berpindah.",
                        "Jika tidak berpindah, periksa semprotan/resistansi injektor silinder tersebut dan lakukan uji kompresi silinder."
                    ),
                    logicBasis = "Misfire yang terisolasi pada satu silinder umumnya disebabkan oleh komponen per-silinder (busi, koil, injektor, atau kompresi mekanis silinder tersebut).",
                    relatedPids = listOf(CanonicalPid.MISFIRE_COUNT, CanonicalPid.IGNITION_ADVANCE)
                )
            )
        } else if (randomMisfire || (misfireCount != null && misfireCount > 0)) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R5",
                    findingCode = if (hasLean) "MISFIRE_RANDOM_LEAN" else "MISFIRE_RANDOM",
                    title = if (hasLean) "Misfire Acak Disertai Campuran Kurus (P0300 + Lean)" else "Kegagalan Pembakaran Acak (Random Misfire)",
                    severity = Severity.KRITIS,
                    confidence = 0.85,
                    system = EngineSystem.PENGAPIAN,
                    evidence = buildString {
                        if (randomMisfire) append("DTC P0300 (Random/Multiple Cylinder Misfire) aktif. ")
                        if (misfireCount != null && misfireCount > 0) append("Misfire counter tercatat ${misfireCount.toInt()}. ")
                        if (hasLean) append("Terkorelasi langsung dengan campuran kurus (R2).")
                    },
                    physicalChecks = if (hasLean) listOf(
                        "Jangan langsung mengganti seluruh koil; prioritaskan penanganan penyebab campuran kurus (kebocoran vakum atau tekanan pompa BBM).",
                        "Setelah campuran BBM normal, evaluasi ulang busi dan koil."
                    ) else listOf(
                        "Periksa tekanan suplai bahan bakar dan kebocoran vakum yang memengaruhi seluruh silinder.",
                        "Periksa kondisi keempat busi, suplai tegangan koil bersama, serta sensor CKP/CMP."
                    ),
                    logicBasis = "Misfire acak di banyak silinder sekaligus biasanya bersumber dari faktor bersama (campuran udara-BBM, tekanan bahan bakar, atau suplai listrik pengapian).",
                    relatedPids = listOf(CanonicalPid.MISFIRE_COUNT, CanonicalPid.STFT, CanonicalPid.LTFT)
                )
            )
        }
    }

    private fun evaluateRule6BatteryCharging(
        allLive: List<PidSample>,
        condition: EngineCondition,
        t: RuleThresholds,
        findings: MutableList<DiagnosticFinding>
    ) {
        val batt = latestValue(allLive, CanonicalPid.BATTERY_VOLTAGE) ?: return
        val rpm = latestValue(allLive, CanonicalPid.RPM)
        val isEngineOff = condition == EngineCondition.DINGIN_KOEO || (rpm != null && rpm < 100.0)

        if (isEngineOff && batt < t.koeoBatteryMinV) {
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R6",
                    findingCode = "BATTERY_LOW",
                    title = "Tegangan Aki Rendah Saat Mesin Mati (KOEO)",
                    severity = Severity.PERINGATAN,
                    confidence = 0.90,
                    system = EngineSystem.LISTRIK,
                    evidence = "Tegangan aki terbaca ${format2(batt)} V pada kondisi KOEO (ambang minimal ${format1(t.koeoBatteryMinV)} V).",
                    physicalChecks = listOf(
                        "Lakukan uji beban (load test) dan pengisian aki; bersihkan terminal serta kabel massa mesin/bodi.",
                        "Perhatikan bahwa tegangan drop saat starter sering memicu kode error palsu pada sensor."
                    ),
                    logicBasis = "Aki 12V sehat pada kondisi mesin mati seharusnya berada pada 12,2–12,7 V.",
                    relatedPids = listOf(CanonicalPid.BATTERY_VOLTAGE)
                )
            )
        } else if (!isEngineOff && (batt < t.runningBatteryMinV || batt > t.runningBatteryMaxV)) {
            val overcharge = batt > t.runningBatteryMaxV
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R6",
                    findingCode = "CHARGING_FAULT",
                    title = if (overcharge) "Tegangan Pengisian Berlebih (Overcharge)" else "Tegangan Pengisian Alternator Rendah",
                    severity = if (overcharge) Severity.KRITIS else Severity.PERINGATAN,
                    confidence = 0.92,
                    system = EngineSystem.LISTRIK,
                    evidence = "Saat mesin hidup tegangan terbaca ${format2(batt)} V (rentang normal ${format1(t.runningBatteryMinV)}–${format1(t.runningBatteryMaxV)} V).",
                    physicalChecks = listOf(
                        "Periksa alternator, IC regulator, dan kekencangan sabuk penggerak (drive belt).",
                        "Periksa tegangan langsung pada kutub aki dan terminal B+ alternator untuk mendeteksi jatuh tegangan kabel."
                    ),
                    logicBasis = if (overcharge) {
                        "Tegangan di atas ${format1(t.runningBatteryMaxV)} V berpotensi merusak ECM dan komponen elektronik kendaraan."
                    } else {
                        "Tegangan di bawah ${format1(t.runningBatteryMinV)} V menandakan sistem pengisian tidak mengisi aki secara optimal."
                    },
                    relatedPids = listOf(CanonicalPid.BATTERY_VOLTAGE)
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

        // Bandingkan Freeze Frame dengan Live Data pada kondisi RPM yang setara (bukan sampel terakhir 2500 RPM semata)
        val matchedDynamicTrim = when {
            ffRpm != null && ffRpm <= t.idleRpmMax -> averageTotalTrimInRpmBand(basket.dynamicSamples, 300.0, t.idleRpmMax)
            ffRpm != null && ffRpm >= t.highRpmThreshold -> averageTotalTrimInRpmBand(basket.dynamicSamples, t.highRpmThreshold, 6000.0)
            else -> null
        }
        val scrollStft = latestValue(basket.scrollSamples, CanonicalPid.STFT)
        val scrollLtft = latestValue(basket.scrollSamples, CanonicalPid.LTFT)
        val scrollTrim = if (scrollStft != null || scrollLtft != null) (scrollStft ?: 0.0) + (scrollLtft ?: 0.0) else null
        val fallbackStft = latestValue(allLive, CanonicalPid.STFT)
        val fallbackLtft = latestValue(allLive, CanonicalPid.LTFT)
        val fallbackTrim = if (fallbackStft != null || fallbackLtft != null) (fallbackStft ?: 0.0) + (fallbackLtft ?: 0.0) else null

        val liveTrim = matchedDynamicTrim ?: scrollTrim ?: fallbackTrim

        val contextDesc = buildList {
            ffRpm?.let { add("RPM ${it.toInt()}") }
            ffSpeed?.let { add("Kecepatan ${it.toInt()} km/h") }
            ffEct?.let { add("ECT ${format1(it)} °C") }
        }.joinToString(", ").ifBlank { "kondisi tercatat pada Freeze Frame" }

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
                        evidence = "Saat DTC tercatat ($contextDesc), Total Fuel Trim mencapai ${signedPct(ffTrim)}, namun pada Live Data saat ini kembali normal (${signedPct(liveTrim)}).",
                        physicalChecks = listOf(
                            "Lakukan uji jalan atau simulasi ulang pada kondisi mendekati Freeze Frame ($contextDesc).",
                            "Periksa konektor sensor, kabel getas, atau sambungan selang yang hanya terbuka saat mesin berguncang/panas."
                        ),
                        logicBasis = "Perbedaan mencolok antara Freeze Frame yang menyimpang dan Live Data kini yang normal menandakan gangguan tidak permanen.",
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
                        evidence = "Kondisi Freeze Frame ($contextDesc; Total Trim ${signedPct(ffTrim)}) selaras dengan Live Data saat ini (${signedPct(liveTrim)}).",
                        physicalChecks = listOf(
                            "Gangguan sedang berlangsung secara aktif sehingga verifikasi fisik dan pengukuran langsung dapat segera dilakukan di bengkel."
                        ),
                        logicBasis = "Keselarasan antara DTC, Freeze Frame, dan Live Data terkini memastikan kerusakan bersifat permanen/aktif.",
                        relatedPids = listOf(CanonicalPid.STFT, CanonicalPid.LTFT)
                    )
                )
            }
        } else {
            val dtcCodes = basket.dtcs.joinToString(", ") { it.code }
            findings.add(
                DiagnosticFinding(
                    ruleCode = "R7",
                    findingCode = "FREEZE_FRAME_CONTEXT",
                    title = "Konteks Kejadian Freeze Frame ($dtcCodes)",
                    severity = Severity.INFO,
                    confidence = 0.75,
                    system = EngineSystem.PENGAPIAN,
                    evidence = "DTC $dtcCodes tercatat pada kondisi: $contextDesc.",
                    physicalChecks = listOf(
                        "Gunakan parameter Freeze Frame ($contextDesc) sebagai acuan kondisi saat melakukan pengujian ulang di bengkel."
                    ),
                    logicBasis = "Freeze Frame merekam kondisi operasional mesin tepat ketika ECM pertama kali mendeteksi penyimpangan.",
                    relatedPids = listOf(CanonicalPid.RPM, CanonicalPid.ECT)
                )
            )
        }
    }

    /**
     * Menghitung rata-rata Total Fuel Trim (STFT + LTFT) pada jendela waktu saat RPM berada di rentang tertentu.
     */
    private fun averageTotalTrimInRpmBand(
        dynamicSamples: List<PidSample>,
        minRpm: Double,
        maxRpm: Double
    ): Double? {
        if (dynamicSamples.isEmpty()) return null
        // Kelompokkan sampel per bucket 1 detik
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

    private fun signedPct(v: Double): String =
        (if (v >= 0) "+" else "") + format1(v) + "%"

    private fun format1(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
    private fun format2(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)
}
