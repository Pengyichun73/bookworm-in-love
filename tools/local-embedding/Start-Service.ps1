param(
    [string]$Python = 'G:\my_envs\rag0521\python.exe',
    [string]$ModelPath = 'G:\models\huggingface\hub\models--BAAI--bge-large-zh-v1.5\snapshots\79e7739b6ab944e86d6171e44d24c997fc1e0116',
    [switch]$Restart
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
$server = Join-Path $PSScriptRoot 'server.py'
$serverHash = (Get-FileHash -LiteralPath $server -Algorithm SHA256).Hash.ToLowerInvariant()
$settings = [ordered]@{
    BOOKWORM_EMBEDDING_MICROBATCH_ENABLED = $false
    BOOKWORM_EMBEDDING_MICROBATCH_MAX_BATCH = 8
    BOOKWORM_EMBEDDING_MICROBATCH_WAIT_MS = 6
    BOOKWORM_EMBEDDING_MICROBATCH_MAX_PENDING = 128
    BOOKWORM_EMBEDDING_LENGTH_BUCKETING_ENABLED = $false
    BOOKWORM_EMBEDDING_LENGTH_MAX_BUCKETS = 8
    BOOKWORM_EMBEDDING_LENGTH_MAX_GAP = 64
    BOOKWORM_EMBEDDING_LENGTH_MAX_WAIT_MS = 50
}
$bounds = @{
    BOOKWORM_EMBEDDING_MICROBATCH_MAX_BATCH = @(1, 8)
    BOOKWORM_EMBEDDING_MICROBATCH_WAIT_MS = @(1, 20)
    BOOKWORM_EMBEDDING_MICROBATCH_MAX_PENDING = @(8, 512)
    BOOKWORM_EMBEDDING_LENGTH_MAX_BUCKETS = @(1, 16)
    BOOKWORM_EMBEDDING_LENGTH_MAX_GAP = @(32, 512)
    BOOKWORM_EMBEDDING_LENGTH_MAX_WAIT_MS = @(1, 1000)
}
$settingsPath = Join-Path $private 'embedding-scheduler.json'
if (Test-Path -LiteralPath $settingsPath) {
    $overrides = Get-Content -LiteralPath $settingsPath -Raw -Encoding UTF8 | ConvertFrom-Json
    foreach ($property in $overrides.PSObject.Properties) {
        if (-not $settings.Contains($property.Name)) { throw "Unknown embedding setting: $($property.Name)" }
        if ($property.Name.EndsWith('_ENABLED')) {
            if ($property.Value -isnot [bool]) { throw "Expected boolean: $($property.Name)" }
        } else {
            $range = $bounds[$property.Name]
            if (($property.Value -isnot [int] -and $property.Value -isnot [long]) -or $property.Value -lt $range[0] -or $property.Value -gt $range[1]) { throw "Invalid embedding limit: $($property.Name)" }
        }
        $settings[$property.Name] = $property.Value
    }
}
if ($settings.BOOKWORM_EMBEDDING_LENGTH_BUCKETING_ENABLED -and -not $settings.BOOKWORM_EMBEDDING_MICROBATCH_ENABLED) { throw 'Length bucketing requires microbatching.' }
if ($settings.BOOKWORM_EMBEDDING_LENGTH_MAX_BUCKETS * $settings.BOOKWORM_EMBEDDING_LENGTH_MAX_GAP -lt 512) { throw 'Length buckets must cover 512 tokens.' }
$fingerprintText = $serverHash + "`n" + $ModelPath + "`n" + ($settings | ConvertTo-Json -Compress)
$fingerprint = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($fingerprintText))).ToLowerInvariant()
$ready = $false
try {
    $health = Invoke-RestMethod http://127.0.0.1:18081/health -Headers $headers -TimeoutSec 2
    if ($health.device -like 'cuda*' -and $health.model -eq $config.'ai.embedding.local-model') {
        $ready = $true
    }
} catch { }
if ($ready -and -not $Restart -and $health.runtimeFingerprint -eq $fingerprint -and $health.serverSha256 -eq $serverHash) {
    Write-Output 'Existing authenticated CUDA embedding service matches the requested source and settings.'
    return
}
if ($ready) {
    $pidPath = Join-Path $private 'local-embedding.pid'
    if (-not (Test-Path -LiteralPath $pidPath)) { throw 'Embedding PID record is missing; refusing to stop a process.' }
    $recordedPid = [int](Get-Content -LiteralPath $pidPath -Raw).Trim()
    $existing = Get-CimInstance Win32_Process -Filter "ProcessId=$recordedPid"
    $listeners = @(Get-NetTCPConnection -LocalPort 18081 -State Listen -ErrorAction SilentlyContinue)
    if (-not $existing -or $existing.ExecutablePath -ne $Python -or -not $existing.CommandLine.Contains($server) -or $listeners.Count -eq 0 -or @($listeners | Where-Object OwningProcess -ne $recordedPid).Count -gt 0) { throw 'Embedding process identity does not match; nothing was stopped.' }
    Stop-Process -Id $recordedPid -ErrorAction Stop
    Wait-Process -Id $recordedPid -Timeout 10 -ErrorAction SilentlyContinue
    for ($attempt = 0; $attempt -lt 20; $attempt++) {
        if (-not (Get-NetTCPConnection -LocalPort 18081 -State Listen -ErrorAction SilentlyContinue)) { break }
        Start-Sleep -Milliseconds 250
    }
}
if (Get-NetTCPConnection -LocalPort 18081 -State Listen -ErrorAction SilentlyContinue) {
    throw 'Port 18081 is occupied by an unrecognized service; it will not be stopped.'
}
$oldToken = $env:BOOKWORM_EMBEDDING_TOKEN
$oldHub = $env:HF_HUB_OFFLINE
$oldTransformers = $env:TRANSFORMERS_OFFLINE
$previousSettings = @{}
foreach ($key in @($settings.Keys) + @('BOOKWORM_EMBEDDING_RUNTIME_FINGERPRINT')) { $previousSettings[$key] = [Environment]::GetEnvironmentVariable($key, 'Process') }
try {
    $env:BOOKWORM_EMBEDDING_TOKEN = $config.'ai.embedding.local-api-key'
    $env:HF_HUB_OFFLINE = '1'
    $env:TRANSFORMERS_OFFLINE = '1'
    foreach ($key in $settings.Keys) { [Environment]::SetEnvironmentVariable($key, $settings[$key].ToString().ToLowerInvariant(), 'Process') }
    $env:BOOKWORM_EMBEDDING_RUNTIME_FINGERPRINT = $fingerprint
    $process = Start-Process -FilePath $Python -ArgumentList @("`"$server`"", '--model-path', "`"$ModelPath`"", '--port', '18081', '--host', '0.0.0.0') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'local-embedding.stdout.log') -RedirectStandardError (Join-Path $private 'local-embedding.stderr.log')
    $process.Id | Set-Content -LiteralPath (Join-Path $private 'local-embedding.pid')
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        if ($process.HasExited) { throw 'Local embedding process exited; inspect its private log.' }
        try {
            $health = Invoke-RestMethod http://127.0.0.1:18081/health -Headers $headers -TimeoutSec 2
            if ($health.device -like 'cuda*' -and $health.model -eq $config.'ai.embedding.local-model' -and $health.runtimeFingerprint -eq $fingerprint -and $health.serverSha256 -eq $serverHash) {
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
    foreach ($key in $previousSettings.Keys) { [Environment]::SetEnvironmentVariable($key, $previousSettings[$key], 'Process') }
}
