$ErrorActionPreference = 'Stop'
$root = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$pidFile = Join-Path $root 'frontend/.design/cloud-deployment/public-tunnel.pid'
if (-not (Test-Path -LiteralPath $pidFile)) { Write-Output '没有本项目反向通道 PID 记录。'; return }
$processId = [int](Get-Content -LiteralPath $pidFile -Raw)
$process = Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue
if ($process) {
    if ($process.Name -ne 'ssh.exe' -or $process.CommandLine -notlike '*bookworm-edge-tunnel*') {
        throw 'PID 已被其他进程使用，未停止该进程。'
    }
    Stop-Process -Id $processId
}
Remove-Item -LiteralPath $pidFile
Write-Output '本项目反向通道已停止，公网业务入口将无法到达本机 Java。'
