param(
    [ValidatePattern('^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}$')][string]$Service,
    [ValidatePattern('^[a-fA-F0-9]{32}$')][string]$TraceId,
    [ValidateSet('TRACE', 'DEBUG', 'INFO', 'WARN', 'ERROR')][string[]]$Level,
    [ValidatePattern('^[a-zA-Z0-9_.-]{1,128}$')][string]$Event,
    [ValidateSet('all', 'trace', 'audit')][string]$Category = 'all',
    [datetimeoffset]$Since,
    [datetimeoffset]$Until,
    [ValidateRange(1, 10000)][int]$Tail = 50,
    [switch]$SummaryOnly,
    [switch]$AsJson
)

$ErrorActionPreference = 'Stop'
$jsonOptions = @{ ErrorAction = 'Stop' }
if ((Get-Command ConvertFrom-Json).Parameters.ContainsKey('DateKind')) { $jsonOptions.DateKind = 'String' }
$hasSince = $PSBoundParameters.ContainsKey('Since')
$hasUntil = $PSBoundParameters.ContainsKey('Until')
if ($hasSince -and $hasUntil -and $Since -gt $Until) { throw 'Since 不能晚于 Until。' }
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$logRoot = Join-Path $projectRoot 'tingshu-server/logs'
if (-not [string]::IsNullOrWhiteSpace($env:TRACE_LOG_DIR)) {
    $logRoot = if ([IO.Path]::IsPathRooted($env:TRACE_LOG_DIR)) {
        $env:TRACE_LOG_DIR
    } else {
        Join-Path (Get-Location).ProviderPath $env:TRACE_LOG_DIR
    }
}
$logRoot = [IO.Path]::GetFullPath($logRoot)
if (-not (Test-Path -LiteralPath $logRoot -PathType Container)) {
    Write-Warning '日志目录尚未生成；请核对 Java 的 TRACE_LOG_DIR。'
    return
}
if ((Get-Item -LiteralPath $logRoot).Attributes -band [IO.FileAttributes]::ReparsePoint) {
    throw '不读取作为符号链接或目录联接的日志根目录。'
}
$directories = @(Get-ChildItem -LiteralPath $logRoot -Directory | Where-Object {
    -not ($_.Attributes -band [IO.FileAttributes]::ReparsePoint) -and (-not $Service -or $_.Name -eq $Service)
})
$files = [Collections.Generic.List[IO.FileInfo]]::new()
$summaries = foreach ($directory in $directories) {
    $serviceFiles = @(Get-ChildItem -LiteralPath $directory.FullName -File | Where-Object {
        -not ($_.Attributes -band [IO.FileAttributes]::ReparsePoint) -and
        $_.Name -match '^(app|audit)(\.\d{4}-\d{2}-\d{2}\.\d+)?\.log$'
    })
    [long]$appBytes = 0
    [long]$auditBytes = 0
    foreach ($file in $serviceFiles) {
        $isAudit = $file.Name.StartsWith('audit.', [StringComparison]::Ordinal)
        if ($isAudit) { $auditBytes += $file.Length } else { $appBytes += $file.Length }
        if (($Category -eq 'all' -or ($Category -eq 'audit') -eq $isAudit) -and
                (-not $hasSince -or $file.LastWriteTimeUtc -ge $Since.UtcDateTime)) {
            $files.Add($file)
        }
    }
    [pscustomobject]@{
        Service = $directory.Name
        AppMiB = [math]::Round($appBytes / 1MB, 2)
        AuditMiB = [math]::Round($auditBytes / 1MB, 2)
        TotalMiB = [math]::Round(($appBytes + $auditBytes) / 1MB, 2)
        Files = $serviceFiles.Count
    }
}
if ($SummaryOnly) {
    if ($AsJson) { ConvertTo-Json -InputObject @($summaries) -Depth 4 } else { $summaries }
    return
}
Write-Information ("日志容量快照（MiB）：`n" + ($summaries | Format-Table -AutoSize | Out-String)) -InformationAction Continue
$recentRecords = [Collections.Generic.SortedList[string, object]]::new([StringComparer]::Ordinal)
[long]$sequence = 0
[long]$invalidLines = 0
[long]$matchedLines = 0
$unreadableFiles = 0
foreach ($file in $files) {
    $stream = $null
    $reader = $null
    try {
        $stream = [IO.FileStream]::new($file.FullName, [IO.FileMode]::Open, [IO.FileAccess]::Read,
            ([IO.FileShare]::ReadWrite -bor [IO.FileShare]::Delete))
        $reader = [IO.StreamReader]::new($stream, [Text.Encoding]::UTF8, $true)
        [long]$lineNumber = 0
        while ($null -ne ($line = $reader.ReadLine())) {
            $lineNumber++
            if ([string]::IsNullOrWhiteSpace($line)) { continue }
            if ($TraceId -and $line.IndexOf($TraceId, [StringComparison]::OrdinalIgnoreCase) -lt 0) { continue }
            try {
                $entry = ConvertFrom-Json -InputObject $line @jsonOptions
                $timestamp = [datetimeoffset]::MinValue
                if (-not $entry -or -not [datetimeoffset]::TryParse([string]$entry.timestamp,
                        [Globalization.CultureInfo]::InvariantCulture, [Globalization.DateTimeStyles]::AssumeUniversal,
                        [ref]$timestamp)) {
                    $invalidLines++
                    continue
                }
            } catch {
                $invalidLines++
                continue
            }
            if ($TraceId -and $entry.traceId -ne $TraceId) { continue }
            if ($Level -and $Level -notcontains $entry.level) { continue }
            if ($Event -and $entry.event -cne $Event) { continue }
            if ($hasSince -and $timestamp -lt $Since) { continue }
            if ($hasUntil -and $timestamp -gt $Until) { continue }
            $matchedLines++
            $sequence++
            $key = $timestamp.UtcDateTime.Ticks.ToString('D19', [Globalization.CultureInfo]::InvariantCulture) +
                $sequence.ToString('D19', [Globalization.CultureInfo]::InvariantCulture)
            $recentRecords.Add($key, [pscustomobject][ordered]@{
                Timestamp = $timestamp.ToUniversalTime().ToString('o')
                Service = $entry.service
                Level = $entry.level
                Category = $entry.category
                Event = $entry.event
                TraceId = $entry.traceId
                Action = $entry.action
                ResourceId = $entry.resourceId
                Result = $entry.result
                TransactionPhase = $entry.transactionPhase
                DurationMs = $entry.durationMs
                Message = $entry.message
                Exception = $entry.exception
                File = $file.FullName
                Line = $lineNumber
            })
            if ($recentRecords.Count -gt $Tail) { $recentRecords.RemoveAt(0) }
        }
    } catch [IO.IOException] {
        $unreadableFiles++
    } catch [UnauthorizedAccessException] {
        $unreadableFiles++
    } finally {
        if ($null -ne $reader) { $reader.Dispose() } elseif ($null -ne $stream) { $stream.Dispose() }
    }
}
if ($invalidLines -gt 0) { Write-Warning "解析范围内跳过了 $invalidLines 条坏行或未写完的行；未输出原始内容。" }
if ($unreadableFiles -gt 0) { Write-Warning "$unreadableFiles 个文件不可读或在检索期间发生轮转，请按需重新查询。" }
Write-Information "扫描 $($files.Count) 个文件，命中 $matchedLines 条，返回最近 $($recentRecords.Count) 条。" -InformationAction Continue
$output = @(for ($index = $recentRecords.Count - 1; $index -ge 0; $index--) { $recentRecords.Values[$index] })
if ($AsJson) { ConvertTo-Json -InputObject $output -Depth 5 } else { $output }
