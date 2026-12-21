@echo off
cd /d "%~dp0"
pwsh -NoProfile -ExecutionPolicy Bypass -File "%~dp0dev-compare.ps1"
if errorlevel 1 powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0dev-compare.ps1"
pause
