param([switch]$StopContainers)

$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'Stop-KnowledgeMaintenance.ps1')
$root = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
& (Join-Path $PSScriptRoot 'Stop-PublicAccess.ps1')
$pidFile = Join-Path $root 'frontend/.design/cloud-deployment/runtime/frontend.pid'
if (Test-Path -LiteralPath $pidFile) {
    $processId = [int](Get-Content -LiteralPath $pidFile -Raw)
    $process = Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue
    $vite = Join-Path $root 'frontend/node_modules/vite/bin/vite.js'
    if ($process) {
        if ($process.Name -ne 'node.exe' -or -not $process.CommandLine.Contains($vite)) { throw '前端 PID 已被其他进程使用，未停止。' }
        Stop-Process -Id $processId
    }
    Remove-Item -LiteralPath $pidFile
}
& (Join-Path $PSScriptRoot 'Stop-JavaServices.ps1')
& (Join-Path $PSScriptRoot 'Stop-CloudTunnel.ps1')
if ($StopContainers) { & (Join-Path $PSScriptRoot 'Stop-LocalContainers.ps1') }
Write-Output '本地前后端和数据库通道已停止；云端容器及数据保留。'
