@echo off
setlocal
cd /d "%~dp0" || exit /b 1
py -3.13 -V >nul 2>&1
if errorlevel 1 (
    echo Install Python 3.13 x64 with the Python Launcher for your account, then open this file again.
    echo https://www.python.org/downloads/windows/
    choice /m "Open the official Python download page"
    if not errorlevel 2 start "" "https://www.python.org/downloads/windows/"
    exit /b 1
)
py -3.13 -X utf8 guided.py
set "RESULT=%errorlevel%"
pause
exit /b %RESULT%
