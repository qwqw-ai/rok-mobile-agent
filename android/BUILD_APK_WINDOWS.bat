@echo off
setlocal
chcp 65001 >nul
cd /d "%~dp0"
echo ======================================
echo RoK Mobile Agent 0.1 - Android APK build
 echo ======================================

if "%ANDROID_HOME%"=="" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not exist "%ANDROID_HOME%\platforms\android-35\android.jar" (
    echo Android SDK Platform 35 not found.
    echo Install Android Studio and add SDK Platform 35 in SDK Manager.
    echo Expected path: "%ANDROID_HOME%\platforms\android-35\android.jar"
    pause
    exit /b 1
)
if "%JAVA_HOME%"=="" if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"
if not "%JAVA_HOME%"=="" set "PATH=%JAVA_HOME%\bin;%PATH%"
where java.exe >nul 2>&1
if errorlevel 1 (
    echo Java / JDK not found. Install Android Studio JDK 17+.
    pause
    exit /b 1
)
set "GRADLE_HOME=%~dp0.tools\gradle-8.11.1"
if not exist "%GRADLE_HOME%\bin\gradle.bat" (
    echo Downloading official Gradle 8.11.1, around 140 MB...
    if not exist ".tools" mkdir ".tools"
    powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; Invoke-WebRequest -Uri 'https://services.gradle.org/distributions/gradle-8.11.1-bin.zip' -OutFile '.tools\gradle.zip'; Expand-Archive -Path '.tools\gradle.zip' -DestinationPath '.tools' -Force; Remove-Item '.tools\gradle.zip'"
    if errorlevel 1 (
        echo Gradle download failed. Check Internet connection.
        pause
        exit /b 1
    )
)
call "%GRADLE_HOME%\bin\gradle.bat" --no-daemon assembleDebug
if errorlevel 1 (
    echo Build failed. Copy the error log for diagnostics.
    pause
    exit /b 1
)
if not exist "app\build\outputs\apk\debug\app-debug.apk" (
    echo Output APK is missing.
    pause
    exit /b 1
)
copy /Y "app\build\outputs\apk\debug\app-debug.apk" "RoK_Mobile_Agent_0_1.apk" >nul
echo.
echo SUCCESS: "%~dp0RoK_Mobile_Agent_0_1.apk"
echo Transfer this file to the Android phone to install.
pause
