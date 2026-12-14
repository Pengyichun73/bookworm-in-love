param(
    [string]$BaseUrl = 'http://127.0.0.1:18081/v1',
    [string]$Model = 'BAAI/bge-large-zh-v1.5'
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
& (Join-Path $root '环境搭建/cloud/Use-Java21.ps1')
& mvn -f (Join-Path $root 'tingshu-server/pom.xml') -pl service/service-ai -am install '-DskipTests' --no-transfer-progress
if ($LASTEXITCODE -ne 0) { throw 'Reactor build failed' }
$folder = Join-Path $root 'frontend/.design/local-embedding-check'
New-Item -ItemType Directory -Force -Path $folder | Out-Null
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $root 'tingshu-server/service/service-ai/target/service-ai.jar'))
try {
    foreach ($entry in $archive.Entries) {
        if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $folder $entry.Name), $true)
        }
    }
} finally {
    $archive.Dispose()
}
$classes = Join-Path $root 'tingshu-server/service/service-ai/target/classes'
$previousKey = $env:AI_LOCAL_EMBEDDING_API_KEY
try {
    $configPath = Join-Path $root 'frontend/.design/cloud-deployment/docker-stack/local-embedding.json'
    if (Test-Path -LiteralPath $configPath) {
        $config = Get-Content -LiteralPath $configPath -Raw | ConvertFrom-Json
        $env:AI_LOCAL_EMBEDDING_API_KEY = $config.'ai.embedding.local-api-key'
    }
    & java -cp "$classes;$folder/*" com.peng.tingshu.ai.client.LocalEmbeddingSample $BaseUrl $Model
    if ($LASTEXITCODE -ne 0) { throw 'Local embedding sample failed' }
} finally {
    $env:AI_LOCAL_EMBEDDING_API_KEY = $previousKey
}
