@echo off
setlocal
cd /d "%~dp0"
py -3.13 -X utf8 manage.py uninstall %*
exit /b %errorlevel%
