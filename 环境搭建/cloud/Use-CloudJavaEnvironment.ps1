param(
    [Parameter(Mandatory)]
    [ValidateSet('server-gateway', 'service-user', 'service-album', 'service-search', 'service-order', 'service-account', 'service-dispatch', 'service-payment', 'service-live', 'service-ai')]
    [string]$Service
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Use-Java21.ps1')
. (Join-Path $PSScriptRoot 'Use-TurnstileEnvironment.ps1')
$projectRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$configPath = Join-Path $projectRoot "frontend/.design/cloud-deployment/java/$Service/spring-application.json"
$env:SPRING_APPLICATION_JSON = Get-Content -LiteralPath $configPath -Raw -Encoding UTF8
$env:TRACE_LOG_DIR = Join-Path $projectRoot 'tingshu-server/logs'
Write-Output "当前 PowerShell 会话已加载 $Service 的混合部署配置；未启动 Java，也未修改系统级环境变量。"
