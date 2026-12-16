@echo off
setlocal
set "JAVA_HOME=%LOCALAPPDATA%\SmartScanningToolchain\jdk17\jdk-17.0.21.1+2"
set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
set "ANDROID_SDK_ROOT=%ANDROID_HOME%"
set "GRADLE_OPTS=-Djavax.net.ssl.trustStoreType=Windows-ROOT"
set "PATH=%JAVA_HOME%\bin;%LOCALAPPDATA%\SmartScanningToolchain\gradle\gradle-8.11.1\bin;%PATH%"

echo ========================================================
echo  Build AGOS SCANNING (Unit Test + Debug APK)
echo ========================================================
cd /d "%~dp0"
if exist gradlew.bat (
    call gradlew.bat testDebugUnitTest assembleDebug --no-daemon -Dorg.gradle.jvmargs="-Xmx2048m -Dfile.encoding=UTF-8 -Djavax.net.ssl.trustStoreType=Windows-ROOT"
) else (
    call gradle testDebugUnitTest assembleDebug --no-daemon -Dorg.gradle.jvmargs="-Xmx2048m -Dfile.encoding=UTF-8 -Djavax.net.ssl.trustStoreType=Windows-ROOT"
)

if %ERRORLEVEL% EQU 0 (
    echo.
    echo [SUKSES] AGOS SCANNING APK siap di:
    echo %~dp0app\build\outputs\apk\debug\app-debug.apk
) else (
    echo.
    echo [GAGAL] Periksa log error di atas.
)
pause
