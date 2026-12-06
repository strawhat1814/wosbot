@echo off
setlocal
title Frostguard (fork daily-driver)

set "REPO=%~dp0"
set "REPO=%REPO:~0,-1%"
if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"
if not exist "%JAVA_HOME%\bin\java.exe" set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"
set "PATH=%JAVA_HOME%\bin;%PATH%"
set "WORKSPACE=%USERPROFILE%\.frostguard\workspaces\nightly\default-repaired"

echo.
echo Quit Frostguard Nightly first if it is using this workspace.
echo Repo:      %REPO%
echo Branch:    local/daily-driver
echo Workspace: %WORKSPACE%
echo.

cd /d "%REPO%" || (
  echo ERROR: repo not found: %REPO%
  pause
  exit /b 1
)

if not exist "%JAVA_HOME%\bin\java.exe" (
  echo ERROR: JDK not found: %JAVA_HOME%
  echo Install Temurin 21 or set JAVA_HOME, then retry.
  pause
  exit /b 1
)

echo Restarting Telegram watcher so it matches this bot session...
rem Packaged Nightly watcher and any prior fork watcher must not both poll Telegram.
taskkill /F /IM FrostguardNightlyWatcher.exe >nul 2>&1
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "Get-CimInstance Win32_Process -ErrorAction SilentlyContinue |" ^
  " Where-Object { $_.Name -match '^java(w)?\.exe$' -and $_.CommandLine -match 'TelegramWatcher' -and $_.CommandLine -match [regex]::Escape('%WORKSPACE%') } |" ^
  " ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }"
del /f /q "%WORKSPACE%\watcher\watcher.lock" >nul 2>&1

call "%REPO%\Start-Frostguard-Fork-Watcher.cmd"
if errorlevel 1 (
  echo.
  echo ERROR: could not start the fork Telegram watcher.
  echo Fix the watcher build/launcher, then run this script again.
  pause
  exit /b 1
)
echo Watcher start requested. Give it a couple of seconds, then use /wstatus in Telegram.
echo.

echo Starting Frostguard from fork source...
call .\mvnw.cmd javafx:run "-Dfrostguard.run.workspace=%WORKSPACE%" "-Dfrostguard.run.channel=nightly"
echo.
echo Frostguard exited with code %ERRORLEVEL%.
pause
