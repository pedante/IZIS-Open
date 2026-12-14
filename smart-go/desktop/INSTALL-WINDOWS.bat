@echo off
setlocal
cd /d "%~dp0" || exit /b 1
py -3.13 -V >nul 2>&1
if errorlevel 1 (
    choice /m "Install Python 3.13 for this account with winget"
    if not errorlevel 2 winget install -e --id Python.Python.3.13 --source winget --scope user
    set "PATH=%LOCALAPPDATA%\Programs\Python\Launcher;%PATH%"
)
py -3.13 -V >nul 2>&1
if errorlevel 1 (
    echo Install Python 3.13 x64 with Launcher from https://www.python.org/downloads/windows/
    pause
    exit /b 1
)
py -3.13 -X utf8 guided.py
set "RESULT=%errorlevel%"
pause
exit /b %RESULT%
