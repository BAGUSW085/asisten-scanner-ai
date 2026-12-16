# Asisten Smart Scanning (Android — Kotlin & Jetpack Compose)

Aplikasi pendamping diagnostik mesin bensin **EFI** (*Floating Diagnostic Companion*) bergaya **Skeuomorphism — "Rekam Medis Mobil"** untuk perangkat **Samsung Galaxy A32** yang berjalan melayang di atas **Diagzone Pro 2 (Thinkdiag 2)**.

## Fitur Utama (Sesuai PRD v0.2)
- **Tombol Melayang Ringan (*Floating Stethoscope Overlay*):** Gelembung stetoskop, panel Keranjang Bukti 4 slot, dan strip tipis di tepi atas saat merekam (`Tangkap Scroll` & `Pantau Gerak 10 Detik`) tanpa mengganggu performa Diagzone Pro 2.
- **Lapisan Input Modular (Terpisah dari Core):**
  - **Rencana A (Utama):** `DiagzoneAccessibilityService` (allowlist paket scanner, ekstraksi DTC, Freeze Frame, Live Data Scroll deduplikasi, dan Pantau Gerak berstempel waktu).
  - **Rencana B (Cadangan):** `ScreenOcrFallback` (`MediaProjection` + Google ML Kit Text Recognition on-device).
  - **Input Suara & Manual:** `SpeechRecognizer` Bahasa Indonesia untuk keluhan + input/koreksi manual PID/DTC.
  - **Uji Fase 0 Built-in:** Menu diagnostik langsung di halaman Onboarding/Pengaturan untuk menguji keterbacaan teks layar Diagzone Pro 2.
- **Otak Diagnosa EFI Lokal (Offline, Deterministik):**
  - Kamus alias PID untuk Toyota, Daihatsu, Honda, Mitsubishi, Suzuki, Nissan + normalisasi satuan (`°F→°C`, `inHg/psi/mmHg→kPa`, `mV→V`).
  - Deteksi otomatis sensor **MAF vs MAP** dan **O2 Narrowband vs Wideband A/F Sensor Toyota (~3,3 V)**.
  - **7 Aturan EFI (R1–R7)** dengan ambang batas yang dapat dikalibrasi di Pengaturan.
  - **Indeks Bantu Kesehatan Mesin (0–100)** + pemetaan 5 sistem (`Udara`, `BBM`, `Pengapian`, `Pendingin`, `Listrik`), dibatasi maksimum 59 apabila ada temuan Kritis, dan menandai sistem tanpa data sebagai *Tidak dinilai*.
- **Lapisan AI Formal (Google Gemini Interactions API):**
  - Menggunakan `POST /v1/interactions` (`gemini-4-hydrogen`, `store = false`, hanya data teknis anonim tanpa plat/VIN).
  - Kunci API disimpan terenkripsi (`EncryptedSharedPreferences` AES-256).
  - Fallback otomatis ke laporan template Rule Engine offline jika tanpa internet atau kunci API belum diisi.
- **Visualisasi "Rekam Medis Mobil" (Skeuomorphism Terang / Gelap / Ikuti Sistem):**
  - Gauge Analog berbingkai logam, Radar 5 Sistem, Diagram Jalur Mesin (`Udara → BBM → Api → Buang`) interaktif, Grafik Pantau Gerak `RPM vs MAF/MAP/STFT`, Mode Belajar (Tips, Glosarium 12 PID, Mini-Kuis), Riwayat + Verifikasi Hasil Bongkar, Statistik Akurasi Bengkel, serta Ekspor CSV/JSON.

## Uji Fase 0 (Sebelum Uji di Mobil Nyata)
1. **Langsung di dalam APK:** Buka menu *Izin & Fase 0* → aktifkan *Uji Fase 0* → buka layar Live Data (mode daftar) di Diagzone Pro 2 → kembali ke APK untuk melihat jumlah teks dan PID yang terbaca.
2. **Atau via Kabel USB dari Laptop:** Jalankan `uji_fase0_diagzone.bat` saat Samsung A32 terhubung dengan USB Debugging aktif dan Diagzone Pro 2 terbuka di layar Live Data.
