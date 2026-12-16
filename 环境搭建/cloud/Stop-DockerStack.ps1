$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'Stop-KnowledgeMaintenance.ps1')
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$privateCompose = Join-Path $root 'frontend/.design/cloud-deployment/docker-stack/compose.json'
$arguments = @('compose', '-f', (Join-Path $PSScriptRoot 'compose.local.yaml'))
if (Test-Path -LiteralPath $privateCompose) { $arguments += @('-f', $privateCompose) }
& docker @arguments stop
if ($LASTEXITCODE -ne 0) { throw '部分项目容器未停止，请检查 Docker 状态。' }
& (Join-Path $root 'tools/local-embedding/Stop-Service.ps1')
Write-Output '本项目本机 Docker 栈已停止，镜像、数据卷和云端中间件保留。'
