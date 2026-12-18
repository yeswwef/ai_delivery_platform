$ErrorActionPreference = "Stop"
$scriptPath = Join-Path $PSScriptRoot "check-db.ps1"
$envFile = Join-Path (Split-Path $PSScriptRoot -Parent) "deploy\.env"
$dbHost = "192.168.40.133"; $dbPort = 3306
if (Test-Path $envFile) {
    foreach ($line in (Get-Content $envFile -Encoding UTF8)) {
        if ($line -match '^MYSQL_HOST=(.*)$') { $dbHost = $Matches[1].Trim() }
        if ($line -match '^MYSQL_PORT=(.*)$') { $dbPort = [int]$Matches[1].Trim() }
    }
}
$ok = $false
try {
    $client = New-Object System.Net.Sockets.TcpClient
    $iar = $client.BeginConnect($dbHost, $dbPort, $null, $null)
    if ($iar.AsyncWaitHandle.WaitOne(2500, $false)) { $client.EndConnect($iar); $ok = $true }
    $client.Close()
} catch { }
if (-not $ok) { Write-Host "[DB检查] 无法连接原数据库 ${dbHost}:${dbPort}，请确认那台 MySQL 已启动且网络可达。"; exit 1 }
Write-Host "[DB检查] OK ${dbHost}:${dbPort}"
exit 0
