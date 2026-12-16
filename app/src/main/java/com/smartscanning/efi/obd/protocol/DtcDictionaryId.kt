package com.smartscanning.efi.obd.protocol

import com.smartscanning.efi.core.model.EngineSystem

data class DtcInfo(
    val code: String,
    val titleId: String,
    val system: EngineSystem,
    val hintId: String
)

/**
 * FR-61: Kamus kode DTC OBD-II Mesin Bensin EFI berbahasa Indonesia bengkel.
 */
object DtcDictionaryId {

    private val entries: Map<String, DtcInfo> = listOf(
        // Udara & MAF / MAP / Throttle
        DtcInfo("P0100", "Gangguan Rangkaian Sensor MAF", EngineSystem.UDARA, "Cek soket, suplai 12V/5V, massa, dan kebersihan kawat MAF."),
        DtcInfo("P0101", "Rentang/Kinerja Sensor MAF Tidak Wajar", EngineSystem.UDARA, "Cek MAF kotor/terhalang, filter udara, dan kebocoran selang intake."),
        DtcInfo("P0102", "Tegangan Sensor MAF Terlalu Rendah", EngineSystem.UDARA, "Cek kabel putus, sekering suplai MAF, atau elemen sensor rusak."),
        DtcInfo("P0103", "Tegangan Sensor MAF Terlalu Tinggi", EngineSystem.UDARA, "Cek hubung singkat jalur sinyal MAF atau ground lepas."),
        DtcInfo("P0105", "Gangguan Rangkaian Sensor MAP/BARO", EngineSystem.UDARA, "Cek soket MAP dan selang vakum manifold."),
        DtcInfo("P0106", "Rentang/Kinerja Sensor MAP Tidak Wajar", EngineSystem.UDARA, "Cek kebocoran vakum, selang MAP tersumbat, atau MAP drift saat KOEO."),
        DtcInfo("P0107", "Tegangan Sensor MAP Terlalu Rendah", EngineSystem.UDARA, "Cek suplai 5V, kabel sinyal putus/short ke ground."),
        DtcInfo("P0108", "Tegangan Sensor MAP Terlalu Tinggi", EngineSystem.UDARA, "Cek selang vakum lepas atau kabel sinyal short ke +5V."),
        DtcInfo("P0110", "Gangguan Rangkaian Sensor Suhu Udara Masuk (IAT)", EngineSystem.UDARA, "Cek soket IAT (sering menyatu di rumah MAF)."),
        DtcInfo("P0112", "Tegangan Sensor IAT Terlalu Rendah (Suhu Tinggi Palsu)", EngineSystem.UDARA, "Cek short ke ground pada jalur IAT."),
        DtcInfo("P0113", "Tegangan Sensor IAT Terlalu Tinggi (Terbaca -40°C)", EngineSystem.UDARA, "Cek konektor IAT lepas atau kabel putus."),
        DtcInfo("P0120", "Gangguan Rangkaian Sensor Posisi Throttle (TPS A)", EngineSystem.UDARA, "Cek soket throttle body & jalur TPS."),
        DtcInfo("P0121", "Kinerja Sensor TPS Tidak Wajar", EngineSystem.UDARA, "Uji sweep pedal 0–100% dan bersihkan kerak throttle body."),
        DtcInfo("P0122", "Tegangan Sensor TPS Terlalu Rendah", EngineSystem.UDARA, "Cek suplai 5V dan jalur sinyal TPS."),
        DtcInfo("P0123", "Tegangan Sensor TPS Terlalu Tinggi", EngineSystem.UDARA, "Cek jalur massa TPS atau korsleting ke 5V."),
        DtcInfo("P0505", "Gangguan Sistem Kontrol Idle (ISC/IACV)", EngineSystem.UDARA, "Bersihkan katup ISC/throttle body dan cek kebocoran vakum."),
        DtcInfo("P0506", "Putaran Idle Lebih Rendah dari Target", EngineSystem.UDARA, "Bersihkan throttle body berkerak, cek busi/beban AC."),
        DtcInfo("P0507", "Putaran Idle Lebih Tinggi dari Target", EngineSystem.UDARA, "Cek kebocoran vakum intake, selang PCV, atau relearn throttle."),
        DtcInfo("P2101", "Gangguan Motor Penggerak Throttle Elektronik (ETC)", EngineSystem.UDARA, "Cek kerak macet di butterfly valve, sekering ETCS, dan soket TB."),
        DtcInfo("P2111", "Katup Throttle Elektronik Macet Terbuka", EngineSystem.UDARA, "Segera cek mekanisme katup gas terhadap kotoran/macet."),
        DtcInfo("P2119", "Kinerja Aktuator Throttle Body Tidak Sesuai", EngineSystem.UDARA, "Bersihkan throttle body lalu lakukan idle relearn."),
        DtcInfo("P2122", "Sinyal Sensor Pedal Gas (APP D) Terlalu Rendah", EngineSystem.UDARA, "Cek soket pedal gas elektronik dan suplai 5V."),
        DtcInfo("P2135", "Korelasi Tegangan TPS A/B Tidak Sinkron", EngineSystem.UDARA, "Cek soket throttle body, air masuk soket, atau sensor TPS aus."),

        // Pendingin / Suhu Mesin
        DtcInfo("P0115", "Gangguan Rangkaian Sensor Suhu Air Pendingin (ECT)", EngineSystem.PENDINGIN, "Cek soket dan kabel sensor ECT di rumah thermostat."),
        DtcInfo("P0116", "Rentang/Kinerja Sensor ECT Tidak Wajar", EngineSystem.PENDINGIN, "Bandingkan ECT vs IAT saat mesin dingin, cek thermostat."),
        DtcInfo("P0117", "Tegangan ECT Terlalu Rendah (Terbaca Panas Ekstrem)", EngineSystem.PENDINGIN, "Cek kabel short ke ground atau sensor ECT korslet."),
        DtcInfo("P0118", "Tegangan ECT Terlalu Tinggi (Terbaca -40°C)", EngineSystem.PENDINGIN, "Cek soket ECT terlepas atau kabel putus."),
        DtcInfo("P0125", "Suhu Pendingin Belum Cukup untuk Loop Tertutup", EngineSystem.PENDINGIN, "Cek thermostat macet terbuka atau pernah dilepas."),
        DtcInfo("P0128", "Suhu Kerja Mesin di Bawah Batas Thermostat", EngineSystem.PENDINGIN, "Indikasi kuat thermostat macet buka / tidak terpasang."),
        DtcInfo("P0217", "Kondisi Mesin Overheat Terdeteksi", EngineSystem.PENDINGIN, "STOP! Cek kipas radiator, air radiator, kebocoran, & thermostat."),

        // BBM, Fuel Trim, O2 / A-F Sensor & Katalis
        DtcInfo("P0130", "Gangguan Rangkaian Sensor O2/AF (Bank 1 Sensor 1)", EngineSystem.BBM, "Cek soket O2/AF hulu, kebocoran knalpot, dan kabel."),
        DtcInfo("P0131", "Tegangan Sensor O2 B1S1 Terlalu Rendah (Lean)", EngineSystem.BBM, "Verifikasi dulu STFT/LTFT sebelum mengganti sensor O2."),
        DtcInfo("P0132", "Tegangan Sensor O2 B1S1 Terlalu Tinggi (Rich)", EngineSystem.BBM, "Cek campuran terlalu kaya atau jalur sensor short ke +12V."),
        DtcInfo("P0133", "Respons Sensor O2 B1S1 Terlalu Lambat (Lazy)", EngineSystem.BBM, "Cek kebocoran knalpot depan atau elemen sensor O2 sudah menua."),
        DtcInfo("P0134", "Tidak Ada Aktivitas Sinyal Sensor O2 B1S1", EngineSystem.BBM, "Cek pemanas O2, sekering EFI, atau soket terputus."),
        DtcInfo("P0135", "Gangguan Pemanas (Heater) Sensor O2 B1S1", EngineSystem.BBM, "Ukur resistansi heater O2 (normal ~3–15 Ω) dan cek sekering."),
        DtcInfo("P0136", "Gangguan Rangkaian Sensor O2 Hilir (B1S2)", EngineSystem.BBM, "Cek kabel O2 belakang (sering tersangkut/putus di kolong)."),
        DtcInfo("P0138", "Tegangan Sensor O2 Hilir B1S2 Terlalu Tinggi", EngineSystem.BBM, "Cek korsleting kabel O2 belakang atau campuran kaya."),
        DtcInfo("P0141", "Gangguan Pemanas (Heater) Sensor O2 Hilir B1S2", EngineSystem.BBM, "Ukur tahanan heater O2 belakang & cek sekering heater."),
        DtcInfo("P0171", "Campuran Bahan Bakar Terlalu Kurus (System Too Lean B1)", EngineSystem.BBM, "Lakukan tes Idle vs 2500 RPM untuk pisahkan Vacuum Leak vs Fuel Pump/MAF."),
        DtcInfo("P0172", "Campuran Bahan Bakar Terlalu Kaya (System Too Rich B1)", EngineSystem.BBM, "Cek filter udara buntu, ECT ngaco dingin, injektor bocor, atau EVAP macet."),
        DtcInfo("P0174", "Campuran Bahan Bakar Terlalu Kurus (Bank 2)", EngineSystem.BBM, "Cek kebocoran vakum, MAF kotor, atau tekanan pompa BBM."),
        DtcInfo("P0175", "Campuran Bahan Bakar Terlalu Kaya (Bank 2)", EngineSystem.BBM, "Cek injektor bocor, tekanan BBM tinggi, atau filter udara."),
        DtcInfo("P0201", "Gangguan Rangkaian Injektor Silinder 1", EngineSystem.BBM, "Ukur resistansi injektor #1 (~11–14 Ω) dan cek pulsa/kabel."),
        DtcInfo("P0202", "Gangguan Rangkaian Injektor Silinder 2", EngineSystem.BBM, "Ukur resistansi injektor #2 dan cek soket kabel."),
        DtcInfo("P0203", "Gangguan Rangkaian Injektor Silinder 3", EngineSystem.BBM, "Ukur resistansi injektor #3 dan cek soket kabel."),
        DtcInfo("P0204", "Gangguan Rangkaian Injektor Silinder 4", EngineSystem.BBM, "Ukur resistansi injektor #4 dan cek soket kabel."),
        DtcInfo("P0420", "Efisiensi Katalisator di Bawah Ambang Batas (Bank 1)", EngineSystem.BBM, "Cek kebocoran knalpot, O2 B1S2, kondisi busi/BBM, baru cek katalis."),
        DtcInfo("P0441", "Aliran Sistem EVAP Purge Tidak Tepat", EngineSystem.BBM, "Cek katup VSV/EVAP purge dan selang tabung karbon."),
        DtcInfo("P0443", "Gangguan Rangkaian Katup EVAP Purge Control", EngineSystem.BBM, "Cek soket dan kumparan solenoid EVAP purge."),
        DtcInfo("P2195", "Sinyal Sensor A/F B1S1 Terkunci Kurus (Stuck Lean)", EngineSystem.BBM, "Cek kebocoran vakum besar, kebocoran knalpot, atau fuel pressure."),
        DtcInfo("P2196", "Sinyal Sensor A/F B1S1 Terkunci Kaya (Stuck Rich)", EngineSystem.BBM, "Cek injektor bocor, EVAP purge macet buka, atau A/F sensor."),

        // Pengapian, Misfire, CKP / CMP / VVT-i / Knock
        DtcInfo("P0300", "Misfire Acak / Banyak Silinder Terdeteksi", EngineSystem.PENGAPIAN, "Jangan ganti semua koil dulu! Cek campuran Lean, fuel pressure, dan busi."),
        DtcInfo("P0301", "Misfire Terdeteksi pada Silinder 1", EngineSystem.PENGAPIAN, "Cek busi #1, lakukan swap test koil #1 dengan silinder sehat."),
        DtcInfo("P0302", "Misfire Terdeteksi pada Silinder 2", EngineSystem.PENGAPIAN, "Cek busi #2, lakukan swap test koil #2 dengan silinder sehat."),
        DtcInfo("P0303", "Misfire Terdeteksi pada Silinder 3", EngineSystem.PENGAPIAN, "Cek busi #3, lakukan swap test koil #3, cek injektor & kompresi."),
        DtcInfo("P0304", "Misfire Terdeteksi pada Silinder 4", EngineSystem.PENGAPIAN, "Cek busi #4, lakukan swap test koil #4, cek injektor & kompresi."),
        DtcInfo("P0305", "Misfire Terdeteksi pada Silinder 5", EngineSystem.PENGAPIAN, "Cek busi #5 dan lakukan swap test koil #5."),
        DtcInfo("P0306", "Misfire Terdeteksi pada Silinder 6", EngineSystem.PENGAPIAN, "Cek busi #6 dan lakukan swap test koil #6."),
        DtcInfo("P0325", "Gangguan Rangkaian Knock Sensor 1", EngineSystem.PENGAPIAN, "Cek kabel knock sensor (sering digigit tikus) & momen baut."),
        DtcInfo("P0335", "Gangguan Rangkaian Sensor Posisi Kruk As (CKP)", EngineSystem.PENGAPIAN, "Cek RPM saat cranking! Periksa soket, kabel, & celah sensor CKP."),
        DtcInfo("P0336", "Kinerja/Rentang Sinyal Sensor CKP Tidak Wajar", EngineSystem.PENGAPIAN, "Cek gerigi puli CKP, serbuk besi pada sensor, atau rantai timing kendor."),
        DtcInfo("P0340", "Gangguan Rangkaian Sensor Posisi Noken As (CMP)", EngineSystem.PENGAPIAN, "Cek soket CMP, suplai tegangan, atau rantai timing melompat."),
        DtcInfo("P0341", "Kinerja/Sinkronisasi Sensor CMP Tidak Tepat", EngineSystem.PENGAPIAN, "Cek timing mekanis, ketegangan rantai timing, dan OCV VVT-i."),
        DtcInfo("P0351", "Gangguan Rangkaian Primer/Sekunder Koil A (#1)", EngineSystem.PENGAPIAN, "Cek soket koil #1, suplai IG+, dan tukar koil untuk verifikasi."),
        DtcInfo("P0352", "Gangguan Rangkaian Primer/Sekunder Koil B (#2)", EngineSystem.PENGAPIAN, "Cek soket koil #2 dan tukar koil untuk verifikasi."),
        DtcInfo("P0353", "Gangguan Rangkaian Primer/Sekunder Koil C (#3)", EngineSystem.PENGAPIAN, "Cek soket koil #3 dan tukar koil untuk verifikasi."),
        DtcInfo("P0354", "Gangguan Rangkaian Primer/Sekunder Koil D (#4)", EngineSystem.PENGAPIAN, "Cek soket koil #4 dan tukar koil untuk verifikasi."),
        DtcInfo("P0010", "Gangguan Rangkaian Aktuator Camshaft (OCV VVT-i Intake)", EngineSystem.PENGAPIAN, "Cek soket OCV, saringan oli VVT-i mampet, dan kerak oli mesin."),
        DtcInfo("P0011", "Timing Camshaft Intake Terlalu Maju (Over-Advanced)", EngineSystem.PENGAPIAN, "Cek kualitas oli mesin, saringan OCV tersumbat, atau OCV macet."),
        DtcInfo("P0012", "Timing Camshaft Intake Terlalu Mundur (Over-Retarded)", EngineSystem.PENGAPIAN, "Cek tekanan oli, saringan OCV, atau rantai timing melar."),
        DtcInfo("P0016", "Korelasi Posisi Kruk As & Noken As Tidak Sinkron", EngineSystem.PENGAPIAN, "Indikasi kuat rantai/sabuk timing melompat atau tensioner lemah!"),
        DtcInfo("P0500", "Gangguan Sensor Kecepatan Kendaraan (VSS)", EngineSystem.PENGAPIAN, "Cek sensor kecepatan di transmisi / sinyal ABS wheel speed."),

        // Kelistrikan & Sistem ECM
        DtcInfo("P0560", "Tegangan Sistem Kelistrikan Tidak Stabil", EngineSystem.LISTRIK, "Cek terminal aki, kabel massa, dan pengisian alternator."),
        DtcInfo("P0562", "Tegangan Sistem Kelistrikan Terlalu Rendah", EngineSystem.LISTRIK, "Uji aki saat starter & cek alternator/IC regulator."),
        DtcInfo("P0563", "Tegangan Sistem Kelistrikan Terlalu Tinggi (Overcharge)", EngineSystem.LISTRIK, "STOP! IC regulator alternator berisiko merusak ECM."),
        DtcInfo("P0606", "Kesalahan Internal Prosesor ECM/PCM", EngineSystem.LISTRIK, "Pastikan suplai listrik & ground ECM stabil sebelum vonis ECM."),
        DtcInfo("U0100", "Hilang Komunikasi dengan ECM/PCM (CAN Bus)", EngineSystem.LISTRIK, "Cek sekering EFI, relay utama, ground ECM, dan jalur CAN.")
    ).associateBy { it.code }

    fun lookup(code: String): DtcInfo {
        val norm = code.uppercase().trim()
        entries[norm]?.let { return it }
        val guessedSystem = when {
            norm.startsWith("P010") || norm.startsWith("P012") || norm.startsWith("P21") -> EngineSystem.UDARA
            norm.startsWith("P011") || norm.startsWith("P0217") -> EngineSystem.PENDINGIN
            norm.startsWith("P013") || norm.startsWith("P014") || norm.startsWith("P017") || norm.startsWith("P020") || norm.startsWith("P042") -> EngineSystem.BBM
            norm.startsWith("P056") || norm.startsWith("U0") -> EngineSystem.LISTRIK
            else -> EngineSystem.PENGAPIAN
        }
        val genericTitle = when {
            norm.startsWith("P0") -> "Kode Kerusakan Standar Powertrain ($norm)"
            norm.startsWith("P1") -> "Kode Kerusakan Khusus Pabrikan ($norm)"
            norm.startsWith("P2") -> "Kode Kerusakan Powertrain Lanjutan ($norm)"
            norm.startsWith("U") -> "Kode Gangguan Komunikasi Jaringan ($norm)"
            else -> "Kode Kerusakan Terdeteksi ($norm)"
        }
        return DtcInfo(
            code = norm,
            titleId = genericTitle,
            system = guessedSystem,
            hintId = "Lakukan triangulasi dengan Freeze Frame dan Live Data untuk melacak sumber gangguan."
        )
    }

    fun describe(code: String): String = lookup(code).titleId
}
