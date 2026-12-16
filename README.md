# AGOS SCANNING — APK Scanner Mesin Bensin EFI Murni (ELM327 / vLinker & Simulator)

Aplikasi scanner diagnostik mesin bensin **EFI** Android (Kotlin & Jetpack Compose) bergaya **Neumorphism (Soft UI — Terang Soft Pearl & Gelap Soft Gunmetal)** yang bekerja **100% langsung dengan Bluetooth ELM327 / vLinker** dan dilengkapi **Simulator ECU 6 Skenario** agar dapat langsung diuji penuh di HP sebelum dongle fisik tiba.

## 6 Fitur Pembeda Utama
1. **Mode "Dokter Memeriksa" (4 Tahap + Panduan Suara TTS Bahasa Indonesia):** Memandu pengujian KOEO (`ECT vs IAT`, `MAP vs BARO`), Cranking (`Drop Aki < 9,6V` & `Sinyal CKP`), Idle Panas + Beban AC/Alternator, hingga Tahan 2.500 RPM & Geber Singkat (*Snap Throttle*) + Safety Interlock (`VSS > 3 km/h`).
2. **Kalkulator Efisiensi Volumetrik (VE%) Real-Time:** Rumus fisika *Ideal Gas Law* berbasis kapasitas CC mobil dengan *guardrail* ketat WOT/Snap untuk mendeteksi knalpot/katalis mampet, filter udara buntu, atau MAF kotor parah.
3. **Mode "Inspeksi Mobil Bekas" (Anti-Tipu Reset ECU):** Membaca jarak & waktu sejak DTC dihapus (`PID 01 31` & `01 4E`), status *I/M Readiness* (`01 01`), **Mode 06 Misfire Dini per Silinder**, **Mode 07 Pending DTC**, **Mode 0A Permanent DTC**, dan **Mode 09 VIN lokal**.
4. **Kartu Rekam Medis Before–After Servis (1-Klik WhatsApp):** Merender kartu PNG & PDF beridentitas bengkel Anda untuk dikirim langsung ke WhatsApp pelanggan.
5. **Otak Diagnosa EFI v2.0 (10 Aturan R1–R10 Offline) + AI Checklist Biaya (Rp 0 → Mahal) + Memori Bengkel:** Menggabungkan keluhan suara mekanik, aturan deterministik offline, verifikasi hasil bongkar, dan opsional narasi Gemini AI.
6. **Indonesia-First & ELM327 Auto-Doctor:** 16 preset mobil populer Indonesia, kamus DTC Bahasa Indonesia, serta deteksi kualitas chip dongle otomatis (Tier A STN/vLinker, Tier B ELM327 v1.5 PIC18F25K80, Tier C Safe Mode).

## Cara Build & Install APK
1. Jalankan `build_apk.bat` untuk menjalankan seluruh unit test dan menyusun `app/build/outputs/apk/debug/app-debug.apk`.
2. Jalankan `install_ke_samsung_a32.bat` (dengan USB Debugging aktif) atau salin `app-debug.apk` langsung ke HP Android Anda.
