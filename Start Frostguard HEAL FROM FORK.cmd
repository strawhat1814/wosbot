@echo off
setlocal
title Frostguard HEAL from FORK

set "REPO=%~dp0"
set "REPO=%REPO:~0,-1%"
if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"
if not exist "%JAVA_HOME%\bin\java.exe" set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"
set "PATH=%JAVA_HOME%\bin;%PATH%"

echo.
echo ========================================
echo  Frostguard HEAL FROM YOUR FORK
echo  Workspace: nightly\heal-only
echo  Profiles here only heal.
echo ========================================
echo.
echo Close the farming Frostguard first.
echo Title must say heal-only.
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

echo Starting heal-only Frostguard from fork source...
call "%REPO%\Launch-Frostguard-Heal-Fork.cmd"
echo.
echo Frostguard exited with code %ERRORLEVEL%.
pause
