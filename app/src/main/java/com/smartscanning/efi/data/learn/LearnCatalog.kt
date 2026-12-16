package com.smartscanning.efi.data.learn

import com.smartscanning.efi.core.model.CanonicalPid
import java.util.Calendar

data class DailyTip(
    val id: Int,
    val title: String,
    val body: String,
    val tag: String
)

data class PidGlossaryItem(
    val pid: CanonicalPid,
    val title: String,
    val meaning: String,
    val normalRange: String,
    val deviationCauses: String,
    val fieldExample: String
)

data class EfiQuizQuestion(
    val id: Int,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

/**
 * FR-64: Konten lokal Mode Belajar (Tips Harian, Glosarium PID, Mini-Kuis EFI).
 */
object LearnCatalog {

    val dailyTips: List<DailyTip> = listOf(
        DailyTip(
            1,
            "Membedakan Vacuum Leak vs Pompa BBM Lemah",
            "Jika Total Fuel Trim tinggi (+15% ke atas) saat idle namun turun mendekati 0% saat gas ditahan di 2500 RPM, arah kuatnya adalah kebocoran udara (vacuum leak), bukan pompa bahan bakar lemah.",
            "Fuel Trim"
        ),
        DailyTip(
            2,
            "0 DTC Bukan Berarti Mesin Sehat",
            "Sensor yang sinyalnya terkunci di dalam rentang tegangan dasar (seperti sensor MAF terhalang daun tipis) sering tidak memicu kode DTC. Selalu uji respon pergerakan angka saat RPM diubah.",
            "MAF / Live Data"
        ),
        DailyTip(
            3,
            "Wideband A/F Sensor Toyota Berbeda dari O2 Biasa",
            "Banyak mobil Toyota 2005+ memakai Air/Fuel Ratio Sensor (Wideband) dengan nilai stoikiometri sekitar 3,3 V—bukan berosilasi 0,1–0,9 V seperti O2 Narrowband konvensional.",
            "O2 / A-F Sensor"
        ),
        DailyTip(
            4,
            "Uji Kewajaran ECT vs IAT Saat Mesin Dingin",
            "Sebelum menyalakan mesin di pagi hari (KOEO), periksa suhu ECT dan IAT. Keduanya harus mendekati suhu ruang bengkel (selisih ≤ 8–10 °C). Jika ECT terbaca 85 °C saat mesin dingin, periksa sensor dan kabel ECT.",
            "Suhu Mesin"
        ),
        DailyTip(
            5,
            "Manfaatkan Freeze Frame Sebagai Rekaman CCTV",
            "Jangan langsung menghapus DTC sebelum mencatat Freeze Frame. Kecepatan, RPM, dan suhu pada Freeze Frame menunjukkan kondisi persis saat gangguan terjadi.",
            "Freeze Frame"
        ),
        DailyTip(
            6,
            "P0300 Acak Jangan Langsung Ganti Semua Koil",
            "Jika muncul P0300 (Random Misfire) disertai Fuel Trim positif tinggi (Lean), periksa dulu kebocoran vakum atau tekanan bahan bakar yang memengaruhi seluruh silinder.",
            "Misfire"
        ),
        DailyTip(
            7,
            "MAP Sensor Idle yang Tinggi",
            "Pada mesin bensin EFI sehat saat idle tanpa AC, tekanan absolut intake (MAP) umumnya 25–40 kPa. Jika di atas 48 kPa, curigai kebocoran vakum, timing mekanis melompat, atau kompresi lemah.",
            "MAP Sensor"
        ),
        DailyTip(
            8,
            "Tegangan Aki Lemah Memicu Error Palsu",
            "Tegangan aki di bawah 12,0 V saat kontak ON dapat menyebabkan drop tegangan saat starter sehingga memunculkan berbagai kode error komunikasi atau sensor palsu.",
            "Kelistrikan"
        )
    )

    fun tipOfToday(): DailyTip {
        val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        return dailyTips[day % dailyTips.size]
    }

    val glossary: List<PidGlossaryItem> = listOf(
        PidGlossaryItem(
            pid = CanonicalPid.MAF,
            title = "MAF (Mass Air Flow)",
            meaning = "Mengukur massa udara aktual (gram/detik) yang masuk ke dalam mesin agar ECM menghitung durasi semprotan bahan bakar secara presisi.",
            normalRange = "Idle mesin 1.3–2.0L: ~1,5 – 3,5 g/s (kurang lebih setara kapasitas liter mesin); naik mulus saat digas hingga 8–15+ g/s di 2500 RPM.",
            deviationCauses = "Kawat panas kotor/berminyak, terhalang benda asing (daun/serpihan filter), kebocoran selang setelah MAF, atau sensor rusak.",
            fieldExample = "Kasus nyata: mesin hidup 3 detik lalu mati tanpa DTC karena daun tipis menempel pada MAF sehingga angka terkunci di 2,10 g/s."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.MAP,
            title = "MAP (Intake Manifold Absolute Pressure)",
            meaning = "Mengukur tekanan absolut di dalam intake manifold (kPa) untuk menghitung beban dan massa udara pada sistem Speed-Density.",
            normalRange = "KOEO: ~98–101 kPa (tekanan atmosfer). Idle sehat (AC mati): ~25–40 kPa. Naik cepat saat digas mendadak.",
            deviationCauses = "Nilai tinggi saat idle (>48 kPa): kebocoran vakum, selang MAP pecah, katup bocor, timing melompat, atau knalpot buntu.",
            fieldExample = "Banyak digunakan pada Avanza/Xenia generasi awal, Brio, Mobilio, Calya/Sigra."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.STFT,
            title = "STFT (Short Term Fuel Trim)",
            meaning = "Koreksi cepat ECM (dalam %) terhadap durasi injektor berdasarkan sinyal sensor O2/AF secara real-time.",
            normalRange = "-10% hingga +10% (ideal dekat 0% pada suhu kerja).",
            deviationCauses = "Positif tinggi (> +10%): campuran kurus (kebocoran vakum, tekanan BBM rendah, MAF kotor). Negatif (< -10%): campuran kaya (injektor bocor, filter udara mampet, ECT error).",
            fieldExample = "Saat menyemprotkan cairan pembersih di selang vakum yang bocor, STFT akan seketika turun drastis ke arah negatif."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.LTFT,
            title = "LTFT (Long Term Fuel Trim)",
            meaning = "Koreksi jangka panjang yang dipelajari dan disimpan di memori ECM dari kecenderungan STFT sebelumnya.",
            normalRange = "-10% hingga +10%. Total Fuel Trim = STFT + LTFT idealnya di dalam ±10%.",
            deviationCauses = "LTFT tinggi kronis menandakan masalah campuran telah berlangsung lama. Nilai > ±20–25% biasanya memicu DTC P0171 (Lean) atau P0172 (Rich).",
            fieldExample = "Gunakan perbandingan Total Trim saat Idle vs 2500 RPM untuk membedakan kebocoran vakum dari kekurangan suplai BBM."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.O2_B1S1,
            title = "O2 Sensor B1S1 (Narrowband)",
            meaning = "Sensor oksigen sebelum katalisator yang mendeteksi kondisi campuran kaya (>0,45 V) atau kurus (<0,45 V).",
            normalRange = "Pada suhu kerja (loop tertutup): berosilasi cepat naik-turun antara 0,1 V hingga 0,8 V.",
            deviationCauses = "Sinyal datar terus menerus: sensor O2 lemah/rusak, pemanas putus, atau campuran sedang mentok kurus/kaya ekstrem.",
            fieldExample = "Jangan langsung mengganti O2 sensor hanya karena tegangannya rendah—periksa dulu apakah mesin memang benar-benar Lean."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.AF_B1S1,
            title = "A/F Sensor B1S1 (Wideband Toyota)",
            meaning = "Sensor rasio udara-bahan bakar pita lebar (umum pada Toyota 2005+) yang mengukur AFR secara linier, bukan sekadar saklar kaya/kurus.",
            normalRange = "Stoikiometri (λ = 1,0): sekitar 3,2–3,3 V (stabil, tidak berosilasi liar). > 3,3 V = Kurus (Lean); < 3,3 V = Kaya (Rich).",
            deviationCauses = "Tegangan tertahan tinggi (> 3,5 V) menandakan kelebihan oksigen (Lean/misfire); tertahan rendah (< 3,0 V) menandakan campuran kaya.",
            fieldExample = "Pada Innova dan Yaris, angka stabil di 3,28 V adalah kondisi NORMAL, bukan sensor macet."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.ECT,
            title = "ECT (Engine Coolant Temperature)",
            meaning = "Mengukur suhu air pendingin mesin sebagai acuan utama pengayaan start dingin, pengaturan idle, dan kerja kipas radiator.",
            normalRange = "Dingin (KOEO): ~25–35 °C (mendekati IAT). Suhu kerja normal: 80–98 °C.",
            deviationCauses = "Terbaca -40 °C (rangkaian terbuka), terbaca panas saat dingin (hubung singkat), atau tidak pernah naik di atas 75 °C (thermostat macet buka/dilepas).",
            fieldExample = "Thermostat yang dilepas membuat ECT tertahan di 65–70 °C sehingga konsumsi BBM lebih boros."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.IAT,
            title = "IAT (Intake Air Temperature)",
            meaning = "Mengukur suhu udara yang masuk ke mesin guna mengoreksi kerapatan massa udara.",
            normalRange = "Dingin (KOEO): mendekati suhu ruang (±5 °C dari ECT). Mesin panas: 35–60 °C tergantung panas ruang mesin.",
            deviationCauses = "Sensor kotor/terputus atau kesalahan kabel; dipakai berpasangan dengan ECT untuk uji kewajaran suhu pagi hari.",
            fieldExample = "Sering menyatu di dalam rumah sensor MAF pada mobil Toyota."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.TPS,
            title = "TPS (Throttle Position Sensor)",
            meaning = "Melaporkan sudut bukaan katup gas kepada ECM untuk penyesuaian pengayaan akselerasi dan kontrol idle.",
            normalRange = "Idle: ~10–18% (bervariasi per pabrikan); terbuka penuh (WOT): ~75–95%, naik halus tanpa loncatan.",
            deviationCauses = "Kotoran kerak di throttle body membuat sudut idle membesar (>20%); jalur potensiometer/Hall rusak menyebabkan jeda respons gas.",
            fieldExample = "Jika TPS naik mulus saat pedal ditekan namun MAF tidak bergerak, indikasi kuat mengarah ke sensor MAF."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.CALC_LOAD,
            title = "Calculated Engine Load",
            meaning = "Persentase beban mesin yang dihitung ECM dari aliran udara aktual dibanding kapasitas aliran maksimum pada RPM tersebut.",
            normalRange = "Idle suhu kerja (AC mati): ~15–30%. Naik saat AC menyala atau kendaraan berakselerasi.",
            deviationCauses = "Load idle tinggi (>38%) tanpa beban: kebocoran vakum, throttle sangat kotor, hambatan knalpot/katalis, atau timing mekanis bergeser.",
            fieldExample = "Berguna sebagai indikator cepat apakah mesin sedang bekerja terlalu keras di kondisi diam."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.IGNITION_ADVANCE,
            title = "Ignition Timing Advance",
            meaning = "Sudut pemajuan pengapian sebelum Titik Mati Atas (°BTDC) yang dikontrol oleh ECM.",
            normalRange = "Idle stabil: umumnya 5°–15° BTDC; maju halus saat putaran naik.",
            deviationCauses = "Sudut terlalu mundur (mendekati 0°/negatif): ketukan (knocking), bahan bakar oktan rendah, knock sensor, atau timing mekanis melompat.",
            fieldExample = "Timing yang melompat-lompat liar saat idle sering berkaitan dengan upaya ECM menstabilkan putaran mesin yang pincang."
        ),
        PidGlossaryItem(
            pid = CanonicalPid.BATTERY_VOLTAGE,
            title = "Battery / IG Voltage",
            meaning = "Tegangan sistem kelistrikan yang diterima oleh ECM.",
            normalRange = "KOEO (mesin mati): 12,2–12,7 V. Mesin hidup: 13,5–14,5 V.",
            deviationCauses = "< 12,0 V (KOEO): aki lemah/terminal korosi. < 13,0 V (hidup): alternator/belt bermasalah. > 15,0 V: IC regulator overcharge (berbahaya bagi ECM).",
            fieldExample = "Selalu periksa tegangan sebelum menganalisis banyak kode DTC yang muncul bersamaan."
        )
    )

    val quizzes: List<EfiQuizQuestion> = listOf(
        EfiQuizQuestion(
            id = 1,
            question = "Pada mesin EFI suhu kerja, Total Fuel Trim saat idle tercatat +22%, namun ketika gas ditahan di 2500 RPM turun menjadi +2%. Arah pemeriksaan utama adalah:",
            options = listOf(
                "Pompa bahan bakar melemah",
                "Kebocoran vakum (vacuum leak) pada intake",
                "Injektor bocor (menetes)",
                "Thermostat macet tertutup"
            ),
            correctIndex = 1,
            explanation = "Kevakuman tertinggi terjadi saat idle sehingga kebocoran udara liar sangat dominan. Saat 2500 RPM aliran udara utama jauh lebih besar sehingga efek kebocoran mengecil dan trim membaik."
        ),
        EfiQuizQuestion(
            id = 2,
            question = "Mesin hidup 3 detik lalu mati tanpa kode DTC. Saat dipantau, RPM berubah dari 800 ke 2400 RPM tetapi nilai MAF diam di 2,10 g/s. Kesimpulan paling logis adalah:",
            options = listOf(
                "ECM pasti rusak",
                "Sensor MAF tidak responsif (terhalang kotoran/benda asing atau gangguan sinyal)",
                "Alternator overcharge",
                "Katalisator tersumbat"
            ),
            correctIndex = 1,
            explanation = "Kenaikan RPM wajib diikuti peningkatan massa udara (MAF). Sinyal MAF yang diam di dalam rentang dasar tidak selalu memicu DTC namun mengganggu kalkulasi BBM."
        ),
        EfiQuizQuestion(
            id = 3,
            question = "Pada Toyota Innova bensin (Wideband A/F Sensor B1S1), angka tegangan terbaca stabil di 3,28 V saat suhu kerja. Apa artinya?",
            options = listOf(
                "Sensor O2 rusak karena tidak naik-turun 0,1–0,9 V",
                "Campuran sangat kaya",
                "Normal mendekati campuran stoikiometri (λ ≈ 1,0)",
                "Kabel sensor terputus"
            ),
            correctIndex = 2,
            explanation = "Wideband A/F Sensor Toyota memiliki titik stoikiometri di sekitar 3,2–3,3 V dan memang bekerja stabil, bukan berosilasi seperti Narrowband O2."
        ),
        EfiQuizQuestion(
            id = 4,
            question = "Di pagi hari sebelum mesin dinyalakan (KOEO), IAT terbaca 29 °C sedangkan ECT terbaca 86 °C. Apa indikasi utamanya?",
            options = listOf(
                "Mesin langsung overheat",
                "Ketidakwajaran sensor ECT atau rangkaian kabelnya",
                "Kebocoran selang vakum booster rem",
                "Tekanan kompresi lemah"
            ),
            correctIndex = 1,
            explanation = "Pada kondisi mesin dingin lama mati, ECT dan IAT harus mendekati suhu lingkungan (selisih ≤ 10 °C). Bacaan panas palsu membuat pengayaan start dingin gagal sehingga mesin susah hidup."
        ),
        EfiQuizQuestion(
            id = 5,
            question = "Freeze Frame pada DTC P0171 mencatat Total Trim +24% di 750 RPM, tetapi pada Live Data saat ini di bengkel Total Trim stabil di +1%. Kondisi ini menunjukkan:",
            options = listOf(
                "Gangguan bersifat intermiten (kadang muncul, kadang normal)",
                "Kerusakan permanen pada pompa bensin",
                "Scanner rusak",
                "Mesin pasti memerlukan turun mesin"
            ),
            correctIndex = 0,
            explanation = "Triangulasi Freeze Frame yang menyimpang dengan Live Data kini yang normal menandakan gangguan tidak permanen—perlu pemeriksaan soket/kabel kendor atau simulasi kondisi Freeze Frame."
        )
    )
}
