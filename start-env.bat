@echo off
setlocal
set "MYSQL_HOME=C:\Program Files\MySQL\MySQL Server 8.0"
set "BASE=D:\ai_delivery_platform\.local-mysql"
set "JAVA=D:\jdk17\bin\java.exe"
set "JAR=D:\ai_delivery_platform\sky-take-out\sky-server\target\sky-server-1.0-SNAPSHOT.jar"

netstat -ano | findstr /c:":3307" | findstr /i "LISTENING" >nul
if errorlevel 1 (
    echo [1/3] Starting local MySQL on 127.0.0.1:3307 ...
    powershell -NoProfile -Command "Start-Process -FilePath '%MYSQL_HOME%\bin\mysqld.exe' -ArgumentList '--defaults-file=%BASE%\my.ini' -WindowStyle Hidden"
    ping -n 7 127.0.0.1 >nul
) else (
    echo [1/3] MySQL 3307 is already running.
)

netstat -ano | findstr /c:":8080" | findstr /i "LISTENING" >nul
if errorlevel 1 (
    echo [2/3] Starting backend on 8080 ...
    powershell -NoProfile -Command "Start-Process -FilePath '%JAVA%' -ArgumentList '-Dfile.encoding=UTF-8','-jar','%JAR%' -WorkingDirectory 'D:\ai_delivery_platform\sky-take-out' -WindowStyle Hidden -RedirectStandardOutput '%BASE%\backend.out.log' -RedirectStandardError '%BASE%\backend.err.log'"
    ping -n 14 127.0.0.1 >nul
) else (
    echo [2/3] Backend 8080 is already running.
)

echo [3/3] Admin page: http://localhost/  (admin / 123456)
if /i "%~1"=="nobrowser" goto done
start "" "http://localhost/"
:done
endlocal