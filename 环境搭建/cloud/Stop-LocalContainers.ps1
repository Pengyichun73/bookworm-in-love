$ErrorActionPreference = 'Stop'
& docker compose -f (Join-Path $PSScriptRoot 'compose.local.yaml') --profile observability stop
if ($LASTEXITCODE -ne 0) { throw '本机容器停止失败，请查看 Docker 输出。' }
