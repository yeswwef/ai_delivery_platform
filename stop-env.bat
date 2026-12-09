@echo off
setlocal
echo [1/2] Stopping backend on port 8080 ...
powershell -NoProfile -Command "Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }"
echo [2/2] Stopping local MySQL on port 3307 ...
"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqladmin.exe" --host=127.0.0.1 --port=3307 --user=root --password=1234 shutdown >nul 2>&1
ping -n 4 127.0.0.1 >nul
echo Done.
endlocal