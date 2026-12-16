param([switch]$Build)

$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$private = Join-Path $root 'frontend/.design/cloud-deployment'
. (Join-Path $PSScriptRoot 'Bookworm-Cloud.ps1')
$manifest = Get-Content -LiteralPath (Join-Path $private 'public-access/deployment.json') -Raw -Encoding UTF8 | ConvertFrom-Json
if (-not $manifest.ready -or $manifest.zoneStatus -ne 'active') { throw '受邀公网入口尚未配置就绪，未启动容器。' }
docker info --format '{{.OSType}}' | Out-Null
if ($LASTEXITCODE -ne 0) { throw '请先启动 Docker Desktop 的 Linux 容器引擎。' }
$legacyPorts = @(8500, 8511, 18521, 18531, 18541, 18551, 18561, 18571, 18591, 13307)
$conflicts = @(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $_.LocalPort -in $legacyPorts })
$dockerRunning = @(docker ps --filter 'label=com.docker.compose.project=bookworm-local' --filter 'label=com.docker.compose.service=ssh-tunnel' -q)
if ($conflicts.Count -gt 0 -and $dockerRunning.Count -eq 0) { throw '旧宿主机服务或其他进程占用项目端口，请先停止旧模式；未自动终止未知进程。' }
$connection = & (Join-Path $PSScriptRoot 'Resolve-EcsConnection.ps1') -StartIfStopped
& (Join-Path $PSScriptRoot 'Start-CloudMiddleware.ps1') -Connection $connection
$null = Get-BookwormSshOptions -Connection $connection
$oldSecret = $env:TURNSTILE_SECRET
$oldHosts = $env:TURNSTILE_HOSTNAMES
try {
    $localEmbedding = Join-Path $private 'docker-stack/local-embedding.json'
    if (Test-Path -LiteralPath $localEmbedding) {
        $localConfig = Get-Content -LiteralPath $localEmbedding -Raw | ConvertFrom-Json
        if ($localConfig.'ai.embedding.local-enabled' -eq $true) {
            & (Join-Path $root 'tools/local-embedding/Start-Service.ps1')
        }
    }
    . (Join-Path $PSScriptRoot 'Use-TurnstileEnvironment.ps1') -AllowedHostnames @('listen.takagihub.online', 'localhost', '127.0.0.1')
    python (Join-Path $PSScriptRoot 'Prepare-DockerStack.py')
    if ($LASTEXITCODE -ne 0) { throw '私有 Docker 配置生成失败。' }
    $arguments = @('compose', '-f', (Join-Path $PSScriptRoot 'compose.local.yaml'), '-f', (Join-Path $private 'docker-stack/compose.json'))
    & docker @arguments config --quiet
    if ($LASTEXITCODE -ne 0) { throw 'Compose 配置校验失败。' }
    if ($Build) {
        & docker @arguments build
        if ($LASTEXITCODE -ne 0) { throw '应用镜像构建失败，未启动新版本。' }
    } else {
        $services = (Get-Content -LiteralPath (Join-Path $private 'docker-stack/compose.json') -Raw | ConvertFrom-Json).services
        $shared = @($services.PSObject.Properties | Where-Object { $_.Value.network_mode -eq 'service:ssh-tunnel' } | ForEach-Object { $_.Name })
        $running = @(& docker @arguments ps --status running --services)
        if ($LASTEXITCODE -ne 0) { throw '无法读取本项目容器运行状态。' }
        $dependents = @($shared | Where-Object { $_ -in $running })
        if ($dependents.Count -gt 0) {
            $staleNetwork = 'ssh-tunnel' -notin $running
            if (-not $staleNetwork) {
                $tunnelNet = & docker @arguments exec -T ssh-tunnel readlink /proc/self/ns/net
                if ($LASTEXITCODE -ne 0 -or -not $tunnelNet) { throw '无法确认 SSH 隧道网络。' }
                foreach ($dependent in $dependents) {
                    if ($dependent -eq 'cloudflared') { continue }
                    $serviceNet = & docker @arguments exec -T $dependent readlink /proc/self/ns/net
                    if ($LASTEXITCODE -ne 0 -or -not $serviceNet) { throw "无法确认 $dependent 的网络。" }
                    if ($serviceNet -ne $tunnelNet) { $staleNetwork = $true; break }
                }
            }
            if ($staleNetwork) {
                Write-Output 'SSH 隧道已停止或共享网络失效，正在让依赖服务按启动顺序重新加入隧道网络。'
                & docker @arguments stop @dependents
                if ($LASTEXITCODE -ne 0) { throw '未能停止使用旧隧道网络的服务。' }
            }
        }
    }
    $upArguments = @('up', '-d', '--no-build', '--pull', 'never', '--wait', '--wait-timeout', '360')
    if ($Build) { $upArguments += '--force-recreate' }
    & docker @arguments @upArguments
    if ($LASTEXITCODE -ne 0) { throw '容器尚未全部就绪，请检查 docker compose ps/logs；未标记发布成功。' }
    foreach ($service in @('server-gateway', 'service-user', 'service-account', 'service-album', 'service-search', 'service-order', 'service-payment', 'service-dispatch', 'service-ai')) {
        $registered = $false
        for ($attempt = 0; $attempt -lt 12; $attempt++) {
            $response = & docker @arguments exec -T ssh-tunnel curl -fsS --max-time 3 "http://127.0.0.1:18848/nacos/v1/ns/instance/list?serviceName=$service&healthyOnly=true" 2>$null
            if ($LASTEXITCODE -eq 0) {
                try {
                    $instances = $response | ConvertFrom-Json
                    if (@($instances.hosts | Where-Object { $_.healthy -and $_.ip -eq '127.0.0.1' }).Count -gt 0) { $registered = $true; break }
                } catch { }
            }
            Start-Sleep -Seconds 2
        }
        if (-not $registered) { throw "$service 未健康注册到 Nacos，未标记整栈启动成功。" }
    }
    $connected = $false
    for ($attempt = 0; $attempt -lt 15; $attempt++) {
        & docker @arguments exec -T ssh-tunnel curl -fsS --max-time 3 http://127.0.0.1:18751/ready 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { $connected = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $connected) { throw 'Java 容器已启动，但 Cloudflare Tunnel 未就绪，请检查连接器日志。' }
    & (Join-Path $PSScriptRoot 'Start-C1Cleanup.ps1')
    Write-Output 'Docker 应用栈已启动，网关 http://127.0.0.1:8500；公网业务仍受 Access 与业务账号保护。'
} finally {
    $env:TURNSTILE_SECRET = $oldSecret
    $env:TURNSTILE_HOSTNAMES = $oldHosts
}
