$ErrorActionPreference = 'Stop'
$projectRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$pidPath = Join-Path $projectRoot 'frontend/.design/cloud-deployment/tunnel.pid'
if (-not (Test-Path -LiteralPath $pidPath)) { Write-Output '没有本项目隧道 PID 记录。'; return }
$processId = [int](Get-Content -LiteralPath $pidPath -Raw)
$process = Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue
if ($process) {
    if ($process.Name -ne 'ssh.exe' -or $process.CommandLine -notlike '*bookworm-cloud-tunnel*') {
        throw 'PID 已被其他进程使用，未停止该进程。'
    }
    Stop-Process -Id $processId
}
Remove-Item -LiteralPath $pidPath
Write-Output '本项目隧道已停止。'
