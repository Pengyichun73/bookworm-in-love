param([Parameter(Mandatory)][string]$WorkDirectory)

$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../..'))
$traceId = [guid]::NewGuid().ToString('N')
$request = [ordered]@{Endpoint='http://127.0.0.1:8500/api/user/auth/oauth/providers';TraceId=$traceId;HttpStatus=$null;BusinessCode=$null;HeaderTrace=$null;BodyTrace=$null;Failure=$null}
try {
    $response = Invoke-WebRequest -Uri $request.Endpoint -Headers @{'X-Trace-Id'=$traceId} -TimeoutSec 8
    $body = ConvertFrom-Json -InputObject $response.Content
    $request.HttpStatus = [int]$response.StatusCode
    $request.BusinessCode = $body.code
    $request.HeaderTrace = @($response.Headers['X-Trace-Id']) -join ','
    $request.BodyTrace = $body.traceId
} catch {
    $request.Failure = $_.Exception.GetType().Name
}
$events = [Collections.Generic.List[object]]::new()
foreach ($service in @('server-gateway','service-user')) {
    $path = Join-Path $root "tingshu-server/logs/$service/app.log"
    if (-not (Test-Path -LiteralPath $path)) { continue }
    foreach ($line in Get-Content -LiteralPath $path -Encoding UTF8 -Tail 2000) {
        if ($line.IndexOf($traceId, [StringComparison]::OrdinalIgnoreCase) -lt 0) { continue }
        try {
            $entry = ConvertFrom-Json -InputObject $line -ErrorAction Stop
            if ($entry.traceId -ne $traceId) { continue }
            $events.Add([pscustomobject]@{Service=$entry.service;Event=$entry.event;TraceId=$entry.traceId;Level=$entry.level;HttpStatus=$entry.httpStatus;BusinessCode=$entry.businessCode})
        } catch { }
    }
}
$aliases = foreach ($category in @('trace','audit')) {
    $exists = $false
    $status = $null
    try {
        Invoke-RestMethod -Method Get -Uri "http://127.0.0.1:19200/_alias/bookworm-$category-write" -TimeoutSec 5 | Out-Null
        $exists = $true
        $status = 200
    } catch {
        $status = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 'transport_error' }
    }
    [pscustomobject]@{Category=$category;Exists=$exists;Status=$status}
}
$packaged = foreach ($module in @('server-gateway','service/service-user')) {
    $name = ($module -split '/')[-1]
    $jar = Join-Path $root "tingshu-server/$module/target/$name.jar"
    if (-not (Test-Path -LiteralPath $jar)) { continue }
    $outer = [IO.Compression.ZipFile]::OpenRead($jar)
    try {
        $library = @($outer.Entries | Where-Object FullName -like 'BOOT-INF/lib/common-util-*.jar')[0]
        if (-not $library) { continue }
        $buffer = [IO.MemoryStream]::new()
        $source = $library.Open()
        try { $source.CopyTo($buffer) } finally { $source.Dispose() }
        $buffer.Position = 0
        $nested = [IO.Compression.ZipArchive]::new($buffer,[IO.Compression.ZipArchiveMode]::Read)
        try {
            $class = $nested.GetEntry('com/peng/tingshu/common/trace/LogRedactor.class')
            $stream = $class.Open()
            $sha = [Security.Cryptography.SHA256]::Create()
            try { $packagedHash = [Convert]::ToHexString($sha.ComputeHash($stream)) } finally { $sha.Dispose(); $stream.Dispose() }
            $compiled = Join-Path $root 'tingshu-server/common/common-util/target/classes/com/peng/tingshu/common/trace/LogRedactor.class'
            [pscustomobject]@{Service=$name;Class='LogRedactor';MatchesCurrentCompilation=($packagedHash -eq (Get-FileHash -LiteralPath $compiled -Algorithm SHA256).Hash)}
        } finally { $nested.Dispose(); $buffer.Dispose() }
    } finally { $outer.Dispose() }
}
$containers = @(& docker ps --filter 'label=com.docker.compose.project=bookworm-local' --format '{{.Names}}')
$report = [ordered]@{Timestamp=[datetimeoffset]::Now.ToString('o');Request=$request;CorrelatedEvents=@($events);LogAliases=@($aliases);PackagedClasses=@($packaged);LocalContainers=$containers;Mutations='Only synthetic GET request access logs; no business writes or service restart'}
[IO.File]::WriteAllText((Join-Path $WorkDirectory 'runtime-observation.json'),(ConvertTo-Json -InputObject $report -Depth 7),[Text.UTF8Encoding]::new($false))
$report | ConvertTo-Json -Depth 7
