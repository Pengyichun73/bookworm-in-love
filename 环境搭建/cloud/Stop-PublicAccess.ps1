$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$runtime = Join-Path $root 'frontend/.design/cloud-deployment/public-access'
$identities = @{
    cloudflared = @{ Name = 'cloudflared.exe'; Executable = (Join-Path $runtime 'cloudflared.exe'); Match = (Join-Path $runtime 'tunnel-token.txt') }
    origin = @{ Name = 'node.exe'; Executable = (Get-Command node.exe).Source; Match = (Join-Path $PSScriptRoot 'public-access/origin.mjs') }
}
foreach ($name in @('cloudflared', 'origin')) {
    $pidPath = Join-Path $runtime "$name.pid"
    $identity = $identities[$name]
    if (Test-Path -LiteralPath $pidPath) {
        $processId = [int](Get-Content -LiteralPath $pidPath -Raw)
        $recorded = Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue
        if ($recorded -and ($recorded.ExecutablePath -ne $identity.Executable -or -not $recorded.CommandLine.Contains($identity.Match))) { throw "$name PID 已被其他进程使用，未停止。" }
    }
    $owned = @(Get-CimInstance Win32_Process -Filter "Name = '$($identity.Name)'" | Where-Object { $_.ExecutablePath -eq $identity.Executable -and $_.CommandLine -and $_.CommandLine.Contains($identity.Match) })
    foreach ($process in $owned) {
        Stop-Process -Id $process.ProcessId
        Wait-Process -Id $process.ProcessId -Timeout 10 -ErrorAction SilentlyContinue
    }
    $remaining = @(Get-CimInstance Win32_Process -Filter "Name = '$($identity.Name)'" | Where-Object { $_.ExecutablePath -eq $identity.Executable -and $_.CommandLine -and $_.CommandLine.Contains($identity.Match) })
    if ($remaining.Count -gt 0) { throw "$name 仍在运行，无法确认公网入口关闭。" }
    if (Test-Path -LiteralPath $pidPath) { Remove-Item -LiteralPath $pidPath }
}
Write-Output '本项目公网入口已关闭；Java、中间件和 ECS 保持原状，不自动停机。'
