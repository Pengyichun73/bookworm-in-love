param([switch]$SkipJava)

$ErrorActionPreference = 'Stop'
$root = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
& (Join-Path $PSScriptRoot 'Start-LocalContainers.ps1')
& (Join-Path $PSScriptRoot 'Start-CloudTunnel.ps1')
$deadline = (Get-Date).AddSeconds(20)
$ready = $false
while ((Get-Date) -lt $deadline) {
    try {
        $response = Invoke-WebRequest -Uri 'http://127.0.0.1:19000/minio/health/ready' -TimeoutSec 2
        if ($response.StatusCode -eq 200) { $ready = $true; break }
    } catch { }
    Start-Sleep -Seconds 1
}
if (-not $ready) { throw '云端中间件通道未就绪，请先手动启动云端容器并检查 tunnel.log。' }
if (-not $SkipJava) { & (Join-Path $PSScriptRoot 'Start-JavaServices.ps1') }
& (Join-Path $PSScriptRoot 'Start-C1Cleanup.ps1')
$vite = Join-Path $root 'frontend/node_modules/vite/bin/vite.js'
if (-not (Test-Path -LiteralPath $vite)) { throw '前端依赖未安装，请先在 frontend 执行 npm ci。' }
$listener = Get-NetTCPConnection -State Listen -LocalPort 5173 -ErrorAction SilentlyContinue
if ($listener) {
    $existing = Get-CimInstance Win32_Process -Filter "ProcessId = $($listener[0].OwningProcess)" -ErrorAction SilentlyContinue
    if ($existing -and $existing.Name -eq 'node.exe' -and $existing.CommandLine.Contains($vite)) {
        Write-Output '本项目前端已运行：http://127.0.0.1:5173'
        return
    }
    throw '端口 5173 已被其他进程占用，未停止该进程。'
}
$runtime = Join-Path $root 'frontend/.design/cloud-deployment/runtime'
New-Item -ItemType Directory -Path $runtime -Force | Out-Null
$arguments = @(('"' + $vite + '"'), '--host', '127.0.0.1', '--port', '5173', '--strictPort')
$process = Start-Process -FilePath (Get-Command node.exe).Source -ArgumentList $arguments -WorkingDirectory (Join-Path $root 'frontend') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime 'frontend.stdout.log') -RedirectStandardError (Join-Path $runtime 'frontend.stderr.log')
Set-Content -LiteralPath (Join-Path $runtime 'frontend.pid') -Value $process.Id -Encoding ASCII
Write-Output "本项目前端已提交启动，PID=$($process.Id)：http://127.0.0.1:5173"
