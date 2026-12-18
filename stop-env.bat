@echo off
setlocal EnableExtensions
cd /d "%~dp0"
if /i "%~1"=="volumes" goto :volumes

docker info >nul 2>&1
if not errorlevel 1 (
  echo [docker] 停止并删除容器（保留数据卷；不影响原 MySQL 数据库）...
  docker compose -f "deploy\docker-compose.yml" down --remove-orphans
  if errorlevel 1 echo [docker] down 失败，可忽略或手动执行 docker compose -f deploy\docker-compose.yml down
) else (
  echo [docker] Docker 引擎未运行，跳过容器清理
)

echo [local] 停止本机 nginx / 后端 8080 / MySQL 3307 ...
taskkill /f /im nginx.exe >nul 2>&1
powershell -NoProfile -Command "Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }" >nul 2>&1
"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqladmin.exe" --host=127.0.0.1 --port=3307 --user=root --password=1234 shutdown >nul 2>&1
echo Done. 数据卷已保留；如需清空 Docker 数据请运行: stop-env.bat volumes
exit /b 0

:volumes
docker info >nul 2>&1
if errorlevel 1 (
  echo [ERROR] Docker 引擎未运行，无法清理数据卷
  exit /b 1
)
echo [docker] 停止并删除容器与数据卷（清空 Redis/Qdrant/上传文件；不影响原 MySQL 数据库）...
docker compose -f "deploy\docker-compose.yml" down -v
echo Done.
exit /b 0
