@echo off
rem Heal-only fork start. Uses a separate workspace so farming profiles stay untouched.
cd /d "%~dp0"

set "FG_WS=%USERPROFILE%\.frostguard\workspaces\nightly\heal-only"
set "FG_SOURCE=%USERPROFILE%\.frostguard\workspaces\nightly\default-repaired"
set "FROSTGUARD_WORKSPACE=%FG_WS%"
set "FROSTGUARD_CHANNEL=nightly"
set "FROSTGUARD_HEAL_ONLY=true"

tasklist /FI "IMAGENAME eq Frostguard Nightly.exe" 2>nul | find /I "Frostguard Nightly.exe" >nul
if not errorlevel 1 (
  echo Nightly is still running. Close it before launching the heal-only fork.
  exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "if (Get-CimInstance Win32_Process -ErrorAction SilentlyContinue |" ^
  " Where-Object { $_.Name -match '^java(w)?\.exe$' -and $_.CommandLine -match 'frostguard.workspace=.*default-repaired' }) { exit 2 }"
if errorlevel 2 (
  echo Farming Frostguard is still running. Close Start Frostguard FROM FORK first.
  echo The heal-only app and the farming app share the same emulators.
  exit /b 1
)

call mvnw.cmd javafx:run ^
  "-Dfrostguard.run.workspace=%FG_WS%" ^
  "-Dfrostguard.run.channel=nightly" ^
  "-Dfrostguard.run.heal.only=true" ^
  "-Dfrostguard.run.heal.source=%FG_SOURCE%" ^
  %*
exit /b %ERRORLEVEL%
