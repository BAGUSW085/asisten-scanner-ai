@echo off
echo ====================================================================
echo  FASE 0 - UJI KETERBACAAN LAYAR DIAGZONE PRO 2 (SAMSUNG GALAXY A32)
echo ====================================================================
echo.
echo Pastikan:
echo  1. Samsung A32 terhubung via kabel USB dengan USB Debugging aktif.
echo  2. Aplikasi Diagzone Pro 2 sedang terbuka pada layar Live Data (mode daftar).
echo.
pause

set ADB_EXE=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe
if not exist "%ADB_EXE%" set ADB_EXE=adb

echo [1/3] Memeriksa perangkat terhubung...
"%ADB_EXE%" devices
echo.

echo [2/3] Uji 1 - Screenshot layar Diagzone Pro 2 (uji FLAG_SECURE)...
"%ADB_EXE%" shell screencap -p /sdcard/fase0_diagzone_screen.png
"%ADB_EXE%" pull /sdcard/fase0_diagzone_screen.png "%~dp0fase0_diagzone_screen.png"
echo.

echo [3/3] Uji 2 - Dump pohon teks UI (uji Accessibility Service)...
"%ADB_EXE%" shell uiautomator dump /sdcard/diagzone.xml
"%ADB_EXE%" pull /sdcard/diagzone.xml "%~dp0diagzone.xml"
echo.

echo ====================================================================
echo Selesai! Periksa dua file hasil di folder proyek ini:
echo  - fase0_diagzone_screen.png  (jika tidak hitam -> jalur OCR layak)
echo  - diagzone.xml               (jika berisi teks PID -> jalur Accessibility layak)
echo ====================================================================
pause
