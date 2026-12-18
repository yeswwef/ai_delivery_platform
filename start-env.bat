@echo off
setlocal EnableExtensions EnableDelayedExpansion
cd /d "%~dp0"
set "MODE=%~1"
if "%MODE%"=="" set "MODE=docker"
set "NOBROWSER=0"
if /i "%~2"=="nobrowser" set "NOBROWSER=1"
if /i "%MODE%"=="nobrowser" (set "MODE=docker" & set "NOBROWSER=1")

if /i "%MODE%"=="docker" goto :docker
if /i "%MODE%"=="local" goto :local

echo 用法: start-env.bat [docker^|local] [nobrowser]
echo   docker  默认：Docker Desktop 起全栈（用户端/商家端/平台端 + AI，数据库用原有 MySQL）
echo   local   本机模式：本机 MySQL 3307 + jar 8080 + 本机 nginx 80
exit /b 1

:docker
docker info >nul 2>&1
if errorlevel 1 (
  echo [ERROR] Docker 引擎未运行：请先打开 Docker Desktop，等左下角显示 Engine running 后再运行。
  goto :fail
)
if not exist "deploy\.env" (
  copy /y "deploy\.env.example" "deploy\.env" >nul
  echo [首次使用] 已生成 deploy\.env，但 AI_API_KEY 还是占位值。
  echo 请编辑 deploy\.env 填入 AI_API_KEY 后重新运行 start-env.bat。
  goto :fail
)
echo [0/3] 检查原数据库连接（deploy\.env 中的 MYSQL_HOST/MYSQL_PORT）...
powershell -NoProfile -ExecutionPolicy Bypass -File "scripts\check-db.ps1"
if errorlevel 1 goto :fail
echo [1/3] 启动 Docker 容器（使用已构建镜像，约 10-30 秒）...
docker compose -f "deploy\docker-compose.yml" up -d --remove-orphans
if errorlevel 1 goto :fail
echo [2/3] 等待后端健康检查...
set "TRIES=0"
:wait_health
set "STATUS=starting"
for /f "delims=" %%S in ('docker inspect -f "{{.State.Health.Status}}" zhenxiang-app-1 2^>nul') do set "STATUS=%%S"
if /i "%STATUS%"=="healthy" goto :ready
if /i "%STATUS%"=="unhealthy" (
  echo [ERROR] app 容器不健康，请运行以下命令查看日志：
  echo   docker compose -f deploy\docker-compose.yml logs app --tail 100
  goto :fail
)
set /a TRIES+=1
if !TRIES! GEQ 60 (
  echo [WARN] 等待超时，继续执行（稍后刷新页面重试）。
  goto :ready
)
ping -n 2 127.0.0.1 >nul
goto :wait_health

:ready
echo [3/3] 已就绪：
echo   用户端 H5:   http://localhost/user/
echo   商家端后台:  http://localhost/
echo   平台管理端:  http://localhost/platform/
echo   健康检查:    http://localhost/api/actuator/health
echo   AI 运营台:   http://localhost/ops.html
echo   PC 手机壳页: http://localhost/user/static/pc.html
echo   数据库:      原 MySQL（deploy\.env 指定，默认 192.168.40.133:3306）
echo   容器:        redis / qdrant / app / nginx（不启动 mysql 容器）
echo 提示: 不要直接打开 http://localhost/static/pc.html（那是商家端，会白屏）
echo 停止服务: stop-env.bat
if "%NOBROWSER%"=="0" (
  start "" "http://localhost/user/static/pc.html"
  start "" "http://localhost/"
  start "" "http://localhost/platform/"
)
exit /b 0

:local
set "MYSQL_HOME=C:\Program Files\MySQL\MySQL Server 8.0"
set "BASE=D:\ai_delivery_platform\.local-mysql"
set "JAVA=D:\jdk17\bin\java.exe"
set "JAR=D:\ai_delivery_platform\sky-take-out\sky-server\target\sky-server-1.0-SNAPSHOT.jar"
set "NGINX_DIR=D:\ai_delivery_platform\fly_takeout\nginx-1.20.2"

netstat -ano | findstr /c:":3307" | findstr /i "LISTENING" >nul
if errorlevel 1 (
  echo [1/4] 启动本机 MySQL(3307) ...
  powershell -NoProfile -Command "Start-Process -FilePath '%MYSQL_HOME%\bin\mysqld.exe' -ArgumentList '--defaults-file=%BASE%\my.ini' -WindowStyle Hidden"
  ping -n 7 127.0.0.1 >nul
) else ( echo [1/4] MySQL 3307 已在运行 )
netstat -ano | findstr /c:":8080" | findstr /i "LISTENING" >nul
if errorlevel 1 (
  echo [2/4] 启动后端 8080 ...
  powershell -NoProfile -Command "Start-Process -FilePath '%JAVA%' -ArgumentList '-Dfile.encoding=UTF-8','-jar','%JAR%' -WorkingDirectory 'D:\ai_delivery_platform\sky-take-out' -WindowStyle Hidden -RedirectStandardOutput '%BASE%\backend.out.log' -RedirectStandardError '%BASE%\backend.err.log'"
  ping -n 14 127.0.0.1 >nul
) else ( echo [2/4] 后端 8080 已在运行 )
netstat -ano | findstr /c:":80 " | findstr /i "LISTENING" >nul
if errorlevel 1 (
  echo [3/4] 启动本机 nginx(80) ...
  start "" /D "%NGINX_DIR%" "%NGINX_DIR%\nginx.exe"
  ping -n 2 127.0.0.1 >nul
) else ( echo [3/4] 80 端口已被占用（如本机 nginx 已启动则忽略） )
echo [4/4] 已就绪：
echo   用户端 H5:   http://localhost/user/
echo   商家端后台:  http://localhost/
echo   平台管理端:  http://localhost/platform/
echo   AI 运营台:   http://localhost/ops.html
echo   PC 手机壳页: http://localhost/user/static/pc.html
echo 停止服务: stop-env.bat
if "%NOBROWSER%"=="0" (
  start "" "http://localhost/"
  start "" "http://localhost/platform/"
  start "" "http://localhost/user/static/pc.html"
)
exit /b 0

:fail
if "%NOBROWSER%"=="0" pause
exit /b 1
