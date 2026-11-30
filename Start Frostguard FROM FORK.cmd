@echo off
setlocal
title Frostguard (fork daily-driver)

set "REPO=C:\Users\Panagiotis\Documents\wos\wosbot"
set "JAVA_HOME=C:\Users\Panagiotis\Documents\wos\.tools\jdk-21.0.12.1+1"
set "PATH=%JAVA_HOME%\bin;%PATH%"
set "WORKSPACE=C:\Users\Panagiotis\.frostguard\workspaces\nightly\default"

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
