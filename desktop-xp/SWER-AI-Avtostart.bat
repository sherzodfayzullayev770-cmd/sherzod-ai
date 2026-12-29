@echo off
cd /d "%~dp0"
set "BR="
if not defined BR if exist "C:\Program Files\Supermium\supermium.exe" set "BR=C:\Program Files\Supermium\supermium.exe"
if not defined BR if exist "C:\Program Files\Supermium\Application\supermium.exe" set "BR=C:\Program Files\Supermium\Application\supermium.exe"
if not defined BR if exist "C:\Supermium\supermium.exe" set "BR=C:\Supermium\supermium.exe"
if not defined BR if exist "C:\Program Files\Google\Chrome\Application\chrome.exe" set "BR=C:\Program Files\Google\Chrome\Application\chrome.exe"
if not defined BR if exist "C:\Program Files (x86)\Google\Chrome\Application\chrome.exe" set "BR=C:\Program Files (x86)\Google\Chrome\Application\chrome.exe"
if defined BR (
  start "" "%BR%" "%~dp0SWER-AI.html"
) else (
  start "" "%~dp0SWER-AI.html"
)
