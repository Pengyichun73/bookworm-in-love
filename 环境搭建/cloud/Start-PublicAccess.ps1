param(
    [switch]$VerifySetup,
    [ValidateSet('auto', 'http2', 'quic')][string]$TunnelProtocol = 'http2'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Bookworm-Cloud.ps1')
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$runtime = Join-Path $root 'frontend/.design/cloud-deployment/public-access'
$manifestPath = Join-Path $runtime 'deployment.json'
if (-not (Test-Path -LiteralPath $manifestPath)) { throw '公网资源尚未配置完成，请先完成 DNS、Access 和部署设置。' }
$manifest = Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8 | ConvertFrom-Json
if ($manifest.zoneStatus -ne 'active' -or (-not $manifest.ready -and -not ($VerifySetup -and $manifest.infrastructureConfigured))) { throw '公网资源未达到开放条件，未启动实例或入口。' }
$connection = & (Join-Path $PSScriptRoot 'Resolve-EcsConnection.ps1') -StartIfStopped
& (Join-Path $PSScriptRoot 'Start-LocalContainers.ps1')
& (Join-Path $PSScriptRoot 'Start-CloudMiddleware.ps1') -Connection $connection
& (Join-Path $PSScriptRoot 'Start-CloudTunnel.ps1')
& (Join-Path $PSScriptRoot 'Start-JavaServices.ps1') -TurnstileHostnames @('listen.takagihub.online')
$originScript = Join-Path $PSScriptRoot 'public-access/origin.mjs'
$cloudflared = Join-Path $runtime 'cloudflared.exe'
$tokenPath = Join-Path $runtime 'tunnel-token.txt'
foreach ($required in @($cloudflared, $tokenPath)) {
    if (-not (Test-Path -LiteralPath $required)) { throw '缺少已配置的 Tunnel 连接器或令牌文件。' }
}
$startedProcesses = [Collections.Generic.List[object]]::new()
function Start-BookwormPublicProcess([string]$Name, [string]$Executable, [string[]]$Arguments, [string]$Identity) {
    $pidFile = Join-Path $runtime "$Name.pid"
    $existing = $null
    if (Test-Path -LiteralPath $pidFile) {
        $existingId = [int](Get-Content -LiteralPath $pidFile -Raw)
        $existing = Get-CimInstance Win32_Process -Filter "ProcessId = $existingId" -ErrorAction SilentlyContinue
        if ($existing) {
            if ($existing.ExecutablePath -ne $Executable -or -not $existing.CommandLine.Contains($Identity)) { throw "$Name PID 已被其他进程使用。" }
        }
    }
    if (-not $existing) {
        $matches = @(Get-CimInstance Win32_Process -Filter "Name = '$([IO.Path]::GetFileName($Executable))'" | Where-Object { $_.ExecutablePath -eq $Executable -and $_.CommandLine -and $_.CommandLine.Contains($Identity) })
        if ($matches.Count -gt 1) { throw "$Name 存在多个本项目进程，请先显式关闭公网入口。" }
        if ($matches.Count -eq 1) { $existing = $matches[0] }
    }
    if ($existing) {
        $compatible = @($Arguments | Where-Object { -not $existing.CommandLine.Contains($_) }).Count -eq 0
        if ($compatible) {
            Set-Content -LiteralPath $pidFile -Value $existing.ProcessId -Encoding ASCII
            return
        }
        Stop-Process -Id $existing.ProcessId
        Wait-Process -Id $existing.ProcessId -Timeout 10 -ErrorAction SilentlyContinue
    }
    $argumentLine = ($Arguments | ForEach-Object { '"' + $_.Replace('"', '\"') + '"' }) -join ' '
    $process = Start-Process -FilePath $Executable -ArgumentList $argumentLine -WorkingDirectory $root -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime "$Name.stdout.log") -RedirectStandardError (Join-Path $runtime "$Name.stderr.log")
    $startedProcesses.Add(@{ Id = $process.Id; Executable = $Executable; Identity = $Identity; PidFile = $pidFile })
    try {
        Set-Content -LiteralPath $pidFile -Value $process.Id -Encoding ASCII
    } catch {
        Stop-Process -Id $process.Id -ErrorAction SilentlyContinue
        throw
    }
}
try {
    $listener = Get-NetTCPConnection -LocalPort 18750 -State Listen -ErrorAction SilentlyContinue
    $originPid = Join-Path $runtime 'origin.pid'
    if ($listener) {
        $owner = Get-CimInstance Win32_Process -Filter "ProcessId = $($listener[0].OwningProcess)"
        if ($owner.ExecutablePath -ne (Get-Command node.exe).Source -or -not $owner.CommandLine.Contains($originScript)) { throw '源站端口被其他进程占用。' }
    }
    Start-BookwormPublicProcess 'origin' (Get-Command node.exe).Source @($originScript) $originScript
    $deadline = (Get-Date).AddSeconds(10)
    while (-not (Get-NetTCPConnection -LocalPort 18750 -State Listen -ErrorAction SilentlyContinue)) {
        if ((Get-Date) -gt $deadline) { throw '受限源站未就绪。' }
        Start-Sleep -Milliseconds 300
    }
    Start-BookwormPublicProcess 'cloudflared' $cloudflared @('tunnel', '--no-autoupdate', '--protocol', $TunnelProtocol, '--metrics', '127.0.0.1:18751', 'run', '--token-file', $tokenPath) $tokenPath
    $connectorId = [int](Get-Content -LiteralPath (Join-Path $runtime 'cloudflared.pid') -Raw)
    $deadline = (Get-Date).AddSeconds(45)
    do {
        if (-not (Get-Process -Id $connectorId -ErrorAction SilentlyContinue)) { throw 'Tunnel 连接器已退出，请检查私有日志。' }
        $metrics = Get-NetTCPConnection -LocalPort 18751 -State Listen -OwningProcess $connectorId -ErrorAction SilentlyContinue
        if ($metrics) {
            try {
                $ready = Invoke-WebRequest -Uri 'http://127.0.0.1:18751/ready' -TimeoutSec 2
                if ($ready.StatusCode -eq 200) {
                    & (Join-Path $PSScriptRoot 'Start-C1Cleanup.ps1')
                    Write-Output '本项目 Tunnel 已连接；受邀入口：https://listen.takagihub.online'
                    return
                }
            } catch { }
        }
        Start-Sleep -Seconds 1
    } while ((Get-Date) -lt $deadline)
    throw 'Tunnel 未在规定时间内建立连接。'
} catch {
    foreach ($started in $startedProcesses) {
        $process = Get-CimInstance Win32_Process -Filter "ProcessId = $($started.Id)" -ErrorAction SilentlyContinue
        if ($process -and $process.ExecutablePath -eq $started.Executable -and $process.CommandLine.Contains($started.Identity)) {
            Stop-Process -Id $started.Id
        }
        if (Test-Path -LiteralPath $started.PidFile) { Remove-Item -LiteralPath $started.PidFile }
    }
    throw
}
