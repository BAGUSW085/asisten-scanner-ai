@echo off
setlocal
set "ADB_EXE=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
set "APK_PATH=%~dp0app\build\outputs\apk\debug\app-debug.apk"

echo ========================================================
echo  Install AGOS SCANNING ke HP Android (USB Debugging)
echo ========================================================
if not exist "%APK_PATH%" (
    echo [ERROR] File APK belum ditemukan: %APK_PATH%
    echo Jalankan build_apk.bat terlebih dahulu.
    pause
    exit /b 1
)

echo Memeriksa perangkat USB (pastikan USB Debugging aktif)...
"%ADB_EXE%" devices
echo.
echo Menginstall AGOS SCANNING APK ke perangkat...
"%ADB_EXE%" install -r "%APK_PATH%"
echo.
if %ERRORLEVEL% EQU 0 (
    echo [SUKSES] AGOS SCANNING berhasil terpasang di HP!
) else (
    echo [INFO] Jika tidak memakai kabel USB, cukup salin file berikut ke HP lalu buka untuk install:
    echo %APK_PATH%
)
pause
