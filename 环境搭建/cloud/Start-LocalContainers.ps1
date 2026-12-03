param([switch]$Observability)

$ErrorActionPreference = 'Stop'
$composePath = Join-Path $PSScriptRoot 'compose.local.yaml'
$arguments = @('compose', '-f', $composePath)
if ($Observability) { $arguments += @('--profile', 'observability') }
& docker @arguments up -d --no-build --pull never
if ($LASTEXITCODE -ne 0) { throw '本机容器启动失败，请检查 Docker Desktop 状态和镜像是否已准备。' }
