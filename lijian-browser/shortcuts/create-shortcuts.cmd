@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0create-shortcuts.ps1" %*
if errorlevel 1 (
  echo.
  echo Shortcut generation failed. Check config.json and try again.
  pause
  exit /b 1
)
echo.
echo Shortcuts created.
pause
