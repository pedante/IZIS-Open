@echo off
setlocal
cd /d "%~dp0" || exit /b 1
chcp 65001 >nul
py -3.13 -V >nul 2>&1 && goto ready
choice /c 12 /n /m "1. English    2. 简体中文 "
set "IZIS_BOOT=%errorlevel%"
if "%IZIS_BOOT%"=="2" goto chinese
echo Python 3.13 is needed. Install it for your account with Windows Package Manager?
choice /m "Install Python"
goto install
:chinese
choice /m "需要 Python 3.13。通过 Windows 程序包管理器为当前用户安装吗？"
:install
if errorlevel 2 goto help
winget install -e --id Python.Python.3.13 --source winget --scope user
set "PATH=%LOCALAPPDATA%\Programs\Python\Launcher;%PATH%"
py -3.13 -V >nul 2>&1 && goto ready
:help
if "%IZIS_BOOT%"=="2" (echo 请安装 Python 3.13 x64 和 Python Launcher，再打开此文件。) else echo Install Python 3.13 x64 with Python Launcher for your account, then open this file again.
echo https://www.python.org/downloads/windows/
pause
exit /b 1
:ready
py -3.13 -X utf8 guided.py
set "RESULT=%errorlevel%"
pause
exit /b %RESULT%
