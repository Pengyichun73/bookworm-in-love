$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$pidPath = Join-Path $root 'frontend/.design/cloud-deployment/docker-stack/local-embedding.pid'
if (Test-Path -LiteralPath $pidPath) {
    $serviceId = [int](Get-Content -LiteralPath $pidPath -Raw)
    $process = Get-CimInstance Win32_Process -Filter "ProcessId=$serviceId"
    $script = Join-Path $PSScriptRoot 'server.py'
    if ($process -and $process.CommandLine.Contains($script)) {
        Stop-Process -Id $serviceId
        Write-Output 'Project local GPU embedding service stopped.'
    }
}
