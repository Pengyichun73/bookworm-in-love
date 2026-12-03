param(
    [ValidateSet('server-gateway', 'service-user', 'service-album', 'service-search', 'service-order', 'service-account', 'service-dispatch', 'service-payment', 'service-live', 'service-ai')]
    [string[]]$Services = @('server-gateway', 'service-dispatch', 'service-ai', 'service-live', 'service-payment', 'service-order', 'service-search', 'service-account', 'service-album', 'service-user')
)

$ErrorActionPreference = 'Stop'
$root = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$runtime = Join-Path $root 'frontend/.design/cloud-deployment/runtime'
foreach ($service in $Services) {
    $pidFile = Join-Path $runtime "$service.pid"
    if (-not (Test-Path -LiteralPath $pidFile)) { continue }
    $processId = [int](Get-Content -LiteralPath $pidFile -Raw)
    $process = Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue
    if (-not $process) { continue }
    $module = if ($service -eq 'server-gateway') { $service } else { "service/$service" }
    $jar = Join-Path $root "tingshu-server/$module/target/$service.jar"
    if ($process.Name -ne 'java.exe' -or -not $process.CommandLine.Contains($jar)) {
        throw "PID $processId 不属于本项目 $service，未停止该进程。"
    }
    Stop-Process -Id $processId
    Write-Output "$service 已停止，数据保留。"
}
