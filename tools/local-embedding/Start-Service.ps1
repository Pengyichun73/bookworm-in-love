param(
    [string]$Python = 'G:\my_envs\rag0521\python.exe',
    [string]$ModelPath = 'G:\models\huggingface\hub\models--BAAI--bge-large-zh-v1.5\snapshots\79e7739b6ab944e86d6171e44d24c997fc1e0116'
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$private = Join-Path $root 'frontend/.design/cloud-deployment/docker-stack'
$configPath = Join-Path $private 'local-embedding.json'
if (-not (Test-Path -LiteralPath $Python) -or -not (Test-Path -LiteralPath (Join-Path $ModelPath 'config.json'))) {
    throw 'Existing Python environment or local model snapshot is missing; nothing will be downloaded.'
}
New-Item -ItemType Directory -Force -Path $private | Out-Null
if (Test-Path -LiteralPath $configPath) {
    $config = Get-Content -LiteralPath $configPath -Raw | ConvertFrom-Json
} else {
    $bytes = [byte[]]::new(32)
    [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    $config = [ordered]@{
        'ai.embedding.local-enabled' = $true
        'ai.embedding.local-base-url' = 'http://host.docker.internal:18081/v1'
        'ai.embedding.local-model' = 'BAAI/bge-large-zh-v1.5'
        'ai.embedding.local-api-key' = [Convert]::ToBase64String($bytes)
        'ai.embedding.local-collection' = 'bookworm_bge_large_zh_v15'
        'ai.embedding.local-threshold' = 300
    }
    $config | ConvertTo-Json | Set-Content -LiteralPath $configPath -Encoding utf8
    $config = Get-Content -LiteralPath $configPath -Raw | ConvertFrom-Json
}
$headers = @{ Authorization = 'Bearer ' + $config.'ai.embedding.local-api-key' }
try {
    $health = Invoke-RestMethod http://127.0.0.1:18081/health -Headers $headers -TimeoutSec 2
    if ($health.device -like 'cuda*' -and $health.model -eq $config.'ai.embedding.local-model') {
        Write-Output 'Existing authenticated CUDA embedding service is ready.'
        return
    }
} catch { }
if (Get-NetTCPConnection -LocalPort 18081 -State Listen -ErrorAction SilentlyContinue) {
    throw 'Port 18081 is occupied by an unrecognized service; it will not be stopped.'
}
$oldToken = $env:BOOKWORM_EMBEDDING_TOKEN
$oldHub = $env:HF_HUB_OFFLINE
$oldTransformers = $env:TRANSFORMERS_OFFLINE
try {
    $env:BOOKWORM_EMBEDDING_TOKEN = $config.'ai.embedding.local-api-key'
    $env:HF_HUB_OFFLINE = '1'
    $env:TRANSFORMERS_OFFLINE = '1'
    $server = Join-Path $PSScriptRoot 'server.py'
    $process = Start-Process -FilePath $Python -ArgumentList @("`"$server`"", '--model-path', "`"$ModelPath`"", '--port', '18081', '--host', '0.0.0.0') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'local-embedding.stdout.log') -RedirectStandardError (Join-Path $private 'local-embedding.stderr.log')
    $process.Id | Set-Content -LiteralPath (Join-Path $private 'local-embedding.pid')
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        if ($process.HasExited) { throw 'Local embedding process exited; inspect its private log.' }
        try {
            $health = Invoke-RestMethod http://127.0.0.1:18081/health -Headers $headers -TimeoutSec 2
            if ($health.device -like 'cuda*' -and $health.model -eq $config.'ai.embedding.local-model') {
                Write-Output ('CUDA embedding ready: ' + $health.gpu)
                return
            }
        } catch { }
        Start-Sleep -Seconds 2
    }
    throw 'Local embedding startup timed out; inspect its private log before retrying.'
} finally {
    $env:BOOKWORM_EMBEDDING_TOKEN = $oldToken
    $env:HF_HUB_OFFLINE = $oldHub
    $env:TRANSFORMERS_OFFLINE = $oldTransformers
}
