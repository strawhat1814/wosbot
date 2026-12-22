@echo off
rem Telegram /launch and non-interactive fork start.
rem Do not kill the Telegram watcher from this script.
cd /d "%~dp0"

set "FG_WS=%USERPROFILE%\.frostguard\workspaces\nightly\default-repaired"
set "FROSTGUARD_WORKSPACE=%FG_WS%"
set "FROSTGUARD_CHANNEL=nightly"

tasklist /FI "IMAGENAME eq Frostguard Nightly.exe" 2>nul | find /I "Frostguard Nightly.exe" >nul
if not errorlevel 1 (
  echo Nightly is still running. Close it before launching the fork.
  exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "if (Get-CimInstance Win32_Process -ErrorAction SilentlyContinue |" ^
  " Where-Object { $_.Name -match '^java(w)?\.exe$' -and $_.CommandLine -match 'frostguard.workspace=.*heal-only' }) { exit 2 }"
if errorlevel 2 (
  echo Heal-only Frostguard is still running. Close it before launching the farming fork.
  exit /b 1
)

rem /launch calls this script, so never kill an already-running watcher.
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "if (Get-CimInstance Win32_Process -ErrorAction SilentlyContinue |" ^
  " Where-Object { $_.Name -match '^java(w)?\.exe$' -and $_.CommandLine -match 'TelegramWatcher' -and $_.CommandLine -match [regex]::Escape('%FG_WS%') }) { exit 0 } else { exit 3 }"
if errorlevel 3 (
  echo Telegram watcher is not running. Starting it...
  call "%~dp0Start-Frostguard-Fork-Watcher.cmd"
  if errorlevel 1 (
    echo ERROR: could not start the Telegram watcher.
    exit /b 1
  )
) else (
  echo Telegram watcher is already running.
)

call mvnw.cmd javafx:run ^
  "-Dfrostguard.run.workspace=%FG_WS%" ^
  "-Dfrostguard.run.channel=nightly" ^
  %*
exit /b %ERRORLEVEL%
