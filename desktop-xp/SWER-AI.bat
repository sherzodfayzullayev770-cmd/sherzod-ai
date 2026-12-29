@echo off
cd /d "%~dp0"
python swer_ai.py
if errorlevel 9009 if exist "C:\Python34\python.exe" "C:\Python34\python.exe" swer_ai.py
if errorlevel 9009 echo Python topilmadi. Python 3.4.4 ni ornating: https://www.python.org/downloads/release/python-344/
pause
