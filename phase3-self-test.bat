@echo off
chcp 65001 >nul
powershell -NoProfile -ExecutionPolicy Bypass -File "D:\ai_delivery_platform\scripts\phase3-self-test.ps1"
echo.
pause
