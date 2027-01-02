$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$root = Split-Path -Parent $PSScriptRoot

Write-Host '================================================' -ForegroundColor Cyan
Write-Host '  真香外卖 Phase 3 图编排一键自测' -ForegroundColor Cyan
Write-Host '================================================' -ForegroundColor Cyan
Write-Host ''

# 1. 数据库
Write-Host '[1/6] 检查数据库 192.168.40.133:3306 ...' -NoNewline
$tcp = New-Object System.Net.Sockets.TcpClient
$dbOk = $false
try {
    $ar = $tcp.BeginConnect('192.168.40.133', 3306, $null, $null)
    if ($ar.AsyncWaitHandle.WaitOne(3000, $false) -and $tcp.Connected) { $dbOk = $true }
} catch {} finally { $tcp.Close() }
if (-not $dbOk) {
    Write-Host ' 失败' -ForegroundColor Red
    Write-Host '  数据库连不上，请先打开数据库，再重新双击本脚本。' -ForegroundColor Yellow
    exit 1
}
Write-Host ' 正常' -ForegroundColor Green

# 2. 检查 jar 与端口
$jar = Join-Path $root 'sky-take-out\sky-server\target\sky-server-1.0-SNAPSHOT.jar'
if (-not (Test-Path $jar)) {
    Write-Host '找不到 jar，请先在项目里完成 sky-server 编译打包。' -ForegroundColor Yellow
    exit 1
}
$busy = Get-NetTCPConnection -LocalPort 8082 -State Listen -ErrorAction SilentlyContinue
if ($busy) {
    Write-Host '8082 端口已被占用，请先关闭占用它的旧进程，再重新运行本脚本。' -ForegroundColor Yellow
    $busy | Select-Object LocalPort, OwningProcess | Format-Table
    exit 1
}

$envFile = Join-Path $root 'deploy\.env'
$apiLine = Get-Content $envFile -Encoding UTF8 | Where-Object { $_ -match '^AI_API_KEY=' } | Select-Object -First 1
if (-not $apiLine) {
    Write-Host 'deploy\.env 里没有 AI_API_KEY，无法调用模型。' -ForegroundColor Yellow
    exit 1
}
$env:DEEPSEEK_API_KEY = ($apiLine -split '=', 2)[1].Trim()

$logs = Join-Path $root 'logs'
if (-not (Test-Path $logs)) { New-Item -ItemType Directory -Path $logs | Out-Null }
$log = Join-Path $logs 'phase3_selftest.log'
$errLog = Join-Path $logs 'phase3_selftest.err.log'
$pidFile = Join-Path $logs 'phase3_selftest.pid'

Write-Host '[2/6] 启动 8082 图引擎（等约 25 秒）...' -NoNewline
$argsList = @(
    '-Duser.timezone=Asia/Shanghai',
    '-Dfile.encoding=UTF-8',
    '-jar', $jar,
    '--server.port=8082',
    '--spring.profiles.active=dev',
    '--sky.ai.workflow.engine=graph',
    '--sky.ai.workflow.max-iterations=2',
    '--sky.ai.workflow.tool-guard-mode=enforce'
)
$proc = Start-Process -FilePath 'D:\jdk17\bin\java.exe' -ArgumentList $argsList -RedirectStandardOutput $log -RedirectStandardError $errLog -PassThru -WindowStyle Hidden
$proc.Id | Set-Content $pidFile

$up = $false
for ($i = 0; $i -lt 70; $i++) {
    Start-Sleep -Seconds 1
    try {
        $h = Invoke-RestMethod -Uri 'http://127.0.0.1:8082/actuator/health' -TimeoutSec 2
        if ($h.status -eq 'UP') { $up = $true; break }
    } catch {}
}
if (-not $up) {
    Write-Host ' 失败' -ForegroundColor Red
    Write-Host '  启动失败，日志最后 30 行如下：' -ForegroundColor Yellow
    if (Test-Path $log) { Get-Content $log -Tail 30 -Encoding UTF8 }
    if (Test-Path $errLog) { Get-Content $errLog -Tail 10 -Encoding UTF8 }
    Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
    exit 1
}
Write-Host ' 成功' -ForegroundColor Green

$allOk = $true
try {
    # 3. 登录
    Write-Host '[3/6] 登录 demo 用户 ...' -NoNewline
    $loginBody = [Text.Encoding]::UTF8.GetBytes('{"username":"demo","password":"123456"}')
    $login = Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8082/user/user/login/password' -ContentType 'application/json; charset=utf-8' -Body $loginBody
    if ($login.code -ne 1 -or -not $login.data.token) { throw ("登录失败: " + ($login | ConvertTo-Json -Compress)) }
    $token = $login.data.token
    $headers = @{ authentication = $token }
    Write-Host ' 成功' -ForegroundColor Green

    # 4. 多 Agent 工作流
    Write-Host '[4/6] 调用多 Agent 工作流（约 5~10 秒）...' -NoNewline
    $collabBody = '{"message":"请结合我的订单、菜单和售后政策，给我一个简短建议"}'
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $resp = Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8082/user/agent/collab' -Headers $headers -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($collabBody)) -TimeoutSec 120
    $sw.Stop()
    $d = $resp.data
    $resp | ConvertTo-Json -Depth 10 | Set-Content (Join-Path $logs 'phase3_selftest_collab.json') -Encoding UTF8
    $collabOk = ($resp.code -eq 1 -and $d.status -eq 'SUCCEEDED' -and $d.failedCount -eq 0 -and $d.successCount -ge 1)
    if ($collabOk) { Write-Host ' 成功' -ForegroundColor Green } else { Write-Host ' 异常' -ForegroundColor Red; $allOk = $false }
    Write-Host ("      返回: status={0}, degraded={1}, 专家成功={2}, 专家失败={3}, 耗时={4:N1}秒" -f $d.status, $d.degraded, $d.successCount, $d.failedCount, $sw.Elapsed.TotalSeconds)
    Write-Host ("      规划: {0}" -f $d.plan)

    # 5. 普通问题路由
    Write-Host '[5/6] 检查普通问题是否仍走原路由 ...'
    $tests = @(
        @{ q = '你好'; wantRoute = 'DIRECT'; wantHandler = 'DirectHandler' },
        @{ q = '团购券怎么抢'; wantRoute = 'RAG'; wantHandler = 'ragAnswer' },
        @{ q = '帮我查一下最近一笔订单'; wantRoute = 'TOOL'; wantHandler = 'getLatestOrder' }
    )
    $routesOk = $true
    foreach ($t in $tests) {
        $b = @{ message = $t.q; storeId = 1 } | ConvertTo-Json -Compress
        $r = Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8082/user/ai/chat' -Headers $headers -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($b)) -TimeoutSec 60
        $ok = ($r.code -eq 1 -and $r.data.route -eq $t.wantRoute -and $r.data.handler -eq $t.wantHandler)
        if (-not $ok) { $routesOk = $false }
        Write-Host ("      {0} => route={1} handler={2}  {3}" -f $t.q, $r.data.route, $r.data.handler, $(if ($ok) { 'OK' } else { '不符合' }))
    }
    if (-not $routesOk) { $allOk = $false }

    # 6. 日志
    Write-Host '[6/6] 核对是否真的走了图引擎 ...' -NoNewline
    Start-Sleep -Milliseconds 300
    $logText = Get-Content $log -Raw -Encoding UTF8
    $graphDone = $logText -match 'graph workflow completed'
    $fallback = $logText -match 'fallback to custom'
    if ($graphDone -and -not $fallback) { Write-Host ' 正常' -ForegroundColor Green }
    else { Write-Host ' 异常' -ForegroundColor Red; $allOk = $false }
    Write-Host ("      图引擎完成标记={0}，发生回退={1}" -f $graphDone, $fallback)
}
catch {
    $allOk = $false
    Write-Host ("  测试过程出错：" + $_.Exception.Message) -ForegroundColor Red
}
finally {
    Write-Host ''
    Write-Host '正在关闭 8082 测试服务 ...' -NoNewline
    $conns = Get-NetTCPConnection -LocalPort 8082 -State Listen -ErrorAction SilentlyContinue
    if ($conns) {
        $conns | Select-Object -ExpandProperty OwningProcess -Unique | ForEach-Object { Stop-Process -Id $_ -Force -ErrorAction SilentlyContinue }
    } else {
        Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
    }
    Start-Sleep -Seconds 1
    $still = Get-NetTCPConnection -LocalPort 8082 -State Listen -ErrorAction SilentlyContinue
    if ($still) { Write-Host ' 未完全关闭，请手工结束占用 8082 的进程' -ForegroundColor Yellow }
    else { Write-Host ' 已关闭' -ForegroundColor Green }
}
Write-Host ''
if ($allOk) {
    Write-Host '================================================' -ForegroundColor Green
    Write-Host '  结论：Phase 3 图编排自测通过！' -ForegroundColor Green
    Write-Host '================================================' -ForegroundColor Green
} else {
    Write-Host '================================================' -ForegroundColor Yellow
    Write-Host '  结论：有检查项未通过，请把上面的结果发给助手。' -ForegroundColor Yellow
    Write-Host '================================================' -ForegroundColor Yellow
}
Write-Host ''
Write-Host "日志文件：$log"
Write-Host ("接口返回：" + (Join-Path $logs 'phase3_selftest_collab.json'))
