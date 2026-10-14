@echo off
rem Builds BaseCamp and installs it for this user in %LOCALAPPDATA%\Programs\BaseCamp, with Start menu and desktop
rem shortcuts. Needs JDK 17 (JAVA_HOME). Only needed once: after that, update from the app (Settings, App updates).
cd /d "%~dp0"
rem Build first, so a failed build leaves the running app alone.
echo Building BaseCamp (this takes a minute)...
call gradlew.bat createDistributable --no-daemon --console=plain -q || goto :fail
echo Closing BaseCamp (or the old ToDoDesk) if it is running...
taskkill /im BaseCamp.exe >nul 2>&1
taskkill /im ToDoDesk.exe >nul 2>&1
timeout /t 2 /nobreak >nul
taskkill /im BaseCamp.exe /f >nul 2>&1
taskkill /im ToDoDesk.exe /f >nul 2>&1
echo Installing...
powershell -NoProfile -ExecutionPolicy Bypass -File "src\main\resources\install.ps1" -Source "build\compose\binaries\main\app\BaseCamp" -Launch || goto :fail
echo Done. BaseCamp is in the Start menu and on the desktop.
timeout /t 5 >nul
exit /b 0
:fail
echo.
echo Install failed. See the messages above and %LOCALAPPDATA%\BaseCamp\install.log.
pause
exit /b 1
