@echo off
setlocal
cd /d "%~dp0"
set "NEWENV="
if exist ".venv\Scripts\python.exe" goto install
if exist ".venv" (echo Incomplete .venv - check your folder first. & exit /b 1)
py -3.13 -m venv .venv || (echo Install Python 3.13 with Python Launcher. & exit /b 1)
set "NEWENV=--new-env"
:install
".venv\Scripts\python.exe" -X utf8 manage.py install %NEWENV% %*
exit /b %errorlevel%
