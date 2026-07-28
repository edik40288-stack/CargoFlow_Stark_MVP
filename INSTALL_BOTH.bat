@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\platform.ps1" -Mode install
if errorlevel 1 (
  echo.
  echo [ERROR] Operation failed. Read the exact error above.
  pause
  exit /b 1
)
endlocal
