@echo off
REM Build the BFL Warehouse app and install + launch it on every connected PDA.
REM Usage: double-click, or run "deploy-to-pda.bat" (add "nobuild" to skip the build).
setlocal enabledelayedexpansion
cd /d "%~dp0"

set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
set "APK=%~dp0app\build\outputs\apk\debug\app-debug.apk"
set "PKG=com.bflgroup.bflwh"

if not exist "%ADB%" (
  echo adb not found at %ADB%
  goto :fail
)

if /i not "%~1"=="nobuild" (
  echo === Building APK ===
  call "%~dp0gradlew.bat" :app:assembleDebug || goto :fail
)

if not exist "%APK%" (
  echo APK not found: %APK%
  goto :fail
)

set COUNT=0
for /f "skip=1 tokens=1,2" %%a in ('"%ADB%" devices') do (
  if "%%b"=="device" (
    set /a COUNT+=1
    echo.
    echo === Installing on %%a ===
    "%ADB%" -s %%a install -r "%APK%" || echo   ** install failed on %%a
    "%ADB%" -s %%a shell am force-stop %PKG%
    "%ADB%" -s %%a shell monkey -p %PKG% -c android.intent.category.LAUNCHER 1 >nul 2>&1
    echo   launched on %%a
  )
)

if %COUNT%==0 (
  echo No PDA connected. Plug in via USB and allow USB debugging, or connect over Wi-Fi.
  goto :fail
)

echo.
echo Done: deployed to %COUNT% device(s).
pause
exit /b 0

:fail
echo.
echo Deploy FAILED.
pause
exit /b 1
