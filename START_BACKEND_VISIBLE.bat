@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\platform.ps1" -Mode backend
if errorlevel 1 (
  echo.
  echo [ERROR] Backend launch failed. Read the exact error above.
  pause
  exit /b 1
)
echo.
echo [OK] Backend is running at http://127.0.0.1:8000
pause
endlocal
