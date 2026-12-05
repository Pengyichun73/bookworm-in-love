param(
    [ValidateSet('server-gateway', 'service-user', 'service-album', 'service-search', 'service-order', 'service-account', 'service-dispatch', 'service-payment', 'service-live', 'service-ai')]
    [string[]]$Services = @('service-user', 'service-album', 'service-account', 'service-search', 'service-order', 'service-payment', 'service-ai', 'service-dispatch', 'server-gateway'),
    [ValidateRange(10, 600)]
    [int]$StartupTimeoutSeconds = 90,
    [string[]]$TurnstileHostnames
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Use-Java21.ps1')
$root = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$privateRoot = Join-Path $root 'frontend/.design/cloud-deployment'
$runtime = Join-Path $privateRoot 'runtime'
New-Item -ItemType Directory -Path $runtime -Force | Out-Null
$ports = @{
    'server-gateway' = 8500; 'service-user' = 8511; 'service-account' = 8521
    'service-album' = 8531; 'service-search' = 8541; 'service-order' = 8551
    'service-payment' = 8561; 'service-dispatch' = 8571; 'service-live' = 8581; 'service-ai' = 8591
}
function Wait-ServiceReady([string]$ServiceName, [int]$ServiceProcessId) {
    $deadline = (Get-Date).AddSeconds($StartupTimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        if (-not (Get-Process -Id $ServiceProcessId -ErrorAction SilentlyContinue)) {
            throw "$ServiceName 启动进程已退出，请检查 runtime 中的日志。"
        }
        $listening = Get-NetTCPConnection -State Listen -LocalPort $ports[$ServiceName] -OwningProcess $ServiceProcessId -ErrorAction SilentlyContinue
        if ($listening) {
            try {
                $registration = Invoke-RestMethod -Uri "http://127.0.0.1:18848/nacos/v1/ns/instance/list?serviceName=$ServiceName&healthyOnly=true" -TimeoutSec 3
                $healthy = @($registration.hosts | Where-Object { $_.healthy -and $_.port -eq $ports[$ServiceName] })
                if ($healthy.Count -gt 0) { Write-Output "$ServiceName 已监听并注册到 Nacos。"; return }
            } catch { }
        }
        Start-Sleep -Seconds 1
    }
    throw "$ServiceName 在 $StartupTimeoutSeconds 秒内未就绪，后续服务未继续启动。"
}
$previousSettings = $env:SPRING_APPLICATION_JSON
$previousLogs = $env:TRACE_LOG_DIR
$previousTurnstileSecret = $env:TURNSTILE_SECRET
$previousTurnstileHostnames = $env:TURNSTILE_HOSTNAMES
try {
    . (Join-Path $PSScriptRoot 'Use-TurnstileEnvironment.ps1') -AllowedHostnames $TurnstileHostnames
    foreach ($service in $Services) {
        $settingsPath = Join-Path $privateRoot "java/$service/spring-application.json"
        $serviceSettings = Get-Content -LiteralPath $settingsPath -Raw -Encoding UTF8 | ConvertFrom-Json -AsHashtable
        if ($serviceSettings.ContainsKey('server.port')) {
            $servicePort = [int]$serviceSettings['server.port']
            if ($servicePort -lt 1024 -or $servicePort -gt 65535) { throw "$service 的本地端口配置无效。" }
            $ports[$service] = $servicePort
        }
        $module = if ($service -eq 'server-gateway') { $service } else { "service/$service" }
        $jar = Join-Path $root "tingshu-server/$module/target/$service.jar"
        if (-not (Test-Path -LiteralPath $jar)) { throw "缺少构建产物：$jar，请先使用 JDK 21 构建。" }
        $pidFile = Join-Path $runtime "$service.pid"
        if (Test-Path -LiteralPath $pidFile) {
            $processId = [int](Get-Content -LiteralPath $pidFile -Raw)
            $existing = Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue
            if ($existing -and $existing.Name -eq 'java.exe' -and $existing.CommandLine.Contains($jar)) {
                Write-Output "$service 已有进程：$processId"
                Wait-ServiceReady $service $processId
                continue
            }
        }
        $env:SPRING_APPLICATION_JSON = Get-Content -LiteralPath $settingsPath -Raw -Encoding UTF8
        $env:TRACE_LOG_DIR = Join-Path $root 'tingshu-server/logs'
        $process = Start-Process -FilePath (Join-Path $env:JAVA_HOME 'bin/java.exe') -ArgumentList @('-Xms128m', '-Xmx384m', '-Dfile.encoding=UTF-8', '-jar', ('"' + $jar + '"')) -WorkingDirectory (Join-Path $root 'tingshu-server') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtime "$service.stdout.log") -RedirectStandardError (Join-Path $runtime "$service.stderr.log")
        Set-Content -LiteralPath $pidFile -Value $process.Id -Encoding ASCII
        Write-Output "$service 已提交启动，PID=$($process.Id)；启动结果见私有 runtime 日志。"
        Wait-ServiceReady $service $process.Id
    }
} finally {
    $env:SPRING_APPLICATION_JSON = $previousSettings
    $env:TRACE_LOG_DIR = $previousLogs
    $env:TURNSTILE_SECRET = $previousTurnstileSecret
    $env:TURNSTILE_HOSTNAMES = $previousTurnstileHostnames
}
