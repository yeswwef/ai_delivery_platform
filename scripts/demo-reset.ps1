# 重置演示用户（demo/123456）的地址、购物车、AI 会话，并补齐 store 11 农大店菜单
# 数据库使用 deploy/.env 中的 MYSQL_HOST/MYSQL_PORT/MYSQL_USER/MYSQL_PASSWORD
# 用法: powershell -NoProfile -ExecutionPolicy Bypass -File scripts\demo-reset.ps1
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$sqlFile = Join-Path $root 'docs\sql\demo\01_demo_seed.sql'
if (-not (Test-Path $sqlFile)) { throw "缺少 SQL: $sqlFile" }
$envText = Get-Content (Join-Path $root 'deploy\.env') -Raw -Encoding UTF8
function EnvValue($key, $default) {
  $m = [regex]::Match($envText, "(?m)^" + [regex]::Escape($key) + "=(.*)$")
  if ($m.Success -and $m.Groups[1].Value.Trim()) { return $m.Groups[1].Value.Trim() }
  return $default
}
$dbHost = EnvValue 'MYSQL_HOST' '192.168.40.133'
$dbPort = EnvValue 'MYSQL_PORT' '3306'
$dbUser = EnvValue 'MYSQL_USER' 'root'
$dbPass = EnvValue 'MYSQL_PASSWORD' ''
$dbName = EnvValue 'MYSQL_DATABASE' 'sky_take_out'
if (-not $dbPass) { throw 'deploy/.env 里没有 MYSQL_PASSWORD' }
$mysqlCmd = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
if (-not (Test-Path $mysqlCmd)) { $mysqlCmd = 'mysql' }

$outFile = Join-Path $env:TEMP 'demo_reset_out.txt'
$errFile = Join-Path $env:TEMP 'demo_reset_err.txt'
$old = $env:MYSQL_PWD
$env:MYSQL_PWD = $dbPass
try {
  $p = Start-Process -FilePath $mysqlCmd -ArgumentList @('--protocol=TCP', ('--host=' + $dbHost), ('--port=' + $dbPort), ('--user=' + $dbUser), '--default-character-set=utf8mb4', $dbName) -RedirectStandardInput $sqlFile -RedirectStandardOutput $outFile -RedirectStandardError $errFile -NoNewWindow -Wait -PassThru
  $code = $p.ExitCode
} finally { $env:MYSQL_PWD = $old }
if ($code -ne 0) {
  if (Test-Path $errFile) { Get-Content $errFile -Encoding UTF8 | Select-Object -Last 20 }
  throw "demo 数据重置失败，退出码 $code"
}
Write-Host 'demo 数据已重置：demo/123456、默认地址、购物车清空、AI 会话清空、农大店(11)菜单已补齐。'
