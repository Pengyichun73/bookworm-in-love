param([switch]$SkipBuild, [ValidateSet('all', 'transcript')][string]$SourceKind = 'all')

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
Set-Location $root
& (Join-Path $PSScriptRoot 'Start-Service.ps1')
if (-not $SkipBuild) {
    & (Join-Path $root '环境搭建/cloud/Use-Java21.ps1')
    $buildLog = Join-Path $root 'frontend/.design/local-embedding-check/backfill-build.log'
    & mvn -f tingshu-server/pom.xml -pl service/service-ai -am package '-Dmaven.test.skip=true' --no-transfer-progress *> $buildLog
    if ($LASTEXITCODE -ne 0) { throw "Build failed; see $buildLog" }
}
$private = Join-Path $root 'frontend/.design/cloud-deployment/docker-stack'
$featuresPath = Join-Path $private 'features.json'
$features = Get-Content -LiteralPath $featuresPath -Raw | ConvertFrom-Json -AsHashtable
$features['ai.ingestion.enabled'] = $false
$features['ai.ingestion.events-enabled'] = $false
$features['ai.ingestion.local-batch-enabled'] = $true
$features['ai.embedding.local-only'] = $true
$features['ai.ingestion.local-batch-source-kind'] = $SourceKind
$features | ConvertTo-Json | Set-Content -LiteralPath $featuresPath -Encoding utf8
& python (Join-Path $root '环境搭建/cloud/Prepare-DockerStack.py')
if ($LASTEXITCODE -ne 0) { throw 'Configuration preparation failed' }
$compose = @('compose', '-f', '环境搭建/cloud/compose.local.yaml', '-f', 'frontend/.design/cloud-deployment/docker-stack/compose.json')
& docker @compose build service-ai
if ($LASTEXITCODE -ne 0) { throw 'AI image build failed' }
$startedAt = [DateTimeOffset]::UtcNow.ToString('o')
& docker @compose up -d --no-deps --no-build --pull never --wait --wait-timeout 180 service-ai
if ($LASTEXITCODE -ne 0) { throw 'AI startup failed' }
for ($attempt = 0; $attempt -lt 120; $attempt++) {
    $logs = (& docker logs --since $startedAt bookworm-local-service-ai-1 2>&1) -join "`n"
    if ($logs -match 'GPU_BACKFILL_SUCCESS count=10 receipt=') {
        Write-Output 'First 10 sources activated after local Qdrant point-ID and payload verification.'
        break
    }
    if ($logs -match 'GPU_BACKFILL_FINISHED') {
        Write-Output 'Backfill reached its terminal state before 10 nonempty sources; inspect status for failures or already indexed sources.'
        break
    }
    if ($attempt -eq 119) { throw 'First-10 acceptance timed out; batch may still be running; inspect logs before restarting.' }
    Start-Sleep -Seconds 5
}
Write-Output "Local-only GPU backfill scope: $SourceKind; see status for running or terminal state; no remote embedding fallback."
Write-Output 'Progress: docker logs --since 30m bookworm-local-service-ai-1 2>&1 | Select-String GPU_BACKFILL'
