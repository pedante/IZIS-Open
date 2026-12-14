@echo off
setlocal
if not defined KIVY_GL_BACKEND set "KIVY_GL_BACKEND=angle_sdl2"
cd /d "%~dp0" || exit /b 1
if not exist ".venv\Scripts\python.exe" (echo Run install.bat first. & exit /b 1)
".venv\Scripts\python.exe" -X utf8 manage.py run %*
exit /b %errorlevel%
