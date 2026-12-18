# 构建骑手端 H5 并复制到 nginx 静态目录 html/rider
# 用法: pwsh -File scripts\build-rider-h5.ps1
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$input = Join-Path $root 'rider-app'
$output = Join-Path $input 'unpackage\dist\build\h5'
$hbx = 'D:\HBuilderX\plugins'
$cliDir = Join-Path $hbx 'uniapp-cli'
$node = Join-Path $hbx 'node\node.exe'
if (-not (Test-Path $node)) { throw "未找到 HBuilderX 自带 node: $node" }
if (-not (Test-Path (Join-Path $cliDir 'bin\uniapp-cli.js'))) { throw "未找到 uniapp-cli: $cliDir" }

Write-Host '[1/3] 清理旧产物...'
if (Test-Path $output) { Remove-Item $output -Recurse -Force }

$manifestPath = Join-Path $input 'manifest.json'
$manifestOrig = Get-Content $manifestPath -Raw -Encoding UTF8
$manifestDeploy = [regex]::Replace($manifestOrig, '("base"\s*:\s*")[^"]*(")', '${1}/rider/${2}')
[System.IO.File]::WriteAllText($manifestPath, $manifestDeploy, (New-Object System.Text.UTF8Encoding($false)))
Write-Host '[2/3] 构建 H5 (uni-app)...'
$env:UNI_PLATFORM = 'h5'
$env:UNI_INPUT_DIR = $input
$env:UNI_OUTPUT_DIR = $output
$env:NODE_ENV = 'production'
$env:UNI_HBUILDERX_PLUGINS = $hbx
$env:VUE_CLI_CONTEXT = $cliDir
Push-Location $cliDir
try { & $node (Join-Path $cliDir 'bin\uniapp-cli.js') } finally { Pop-Location }
[System.IO.File]::WriteAllText($manifestPath, $manifestOrig, (New-Object System.Text.UTF8Encoding($false)))
if ($LASTEXITCODE -ne 0) { throw "H5 构建失败，退出码 $LASTEXITCODE" }
if (-not (Test-Path (Join-Path $output 'index.html'))) { throw "构建产物缺少 index.html: $output" }

Write-Host '[3/3] 复制到 nginx html/rider...'
$dest = Join-Path $root 'fly_takeout\nginx-1.20.2\html\rider'
if (Test-Path $dest) { Remove-Item $dest -Recurse -Force }
New-Item -ItemType Directory -Force -Path $dest | Out-Null
Copy-Item (Join-Path $output '*') $dest -Recurse -Force
Write-Host "完成: $dest (manifest h5.router.base 须为 /rider/)"
