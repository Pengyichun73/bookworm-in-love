param([Parameter(Mandatory)][string]$WorkDirectory)

$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../..'))
$scriptPath = Join-Path $projectRoot '环境搭建/observability/Read-ProjectLogs.ps1'
$fixtureRoot = Join-Path $WorkDirectory 'search-fixtures'
[void][IO.Directory]::CreateDirectory($fixtureRoot)
$previousRoot = $env:TRACE_LOG_DIR
$env:TRACE_LOG_DIR = $fixtureRoot
$results = [Collections.Generic.List[object]]::new()
$traceOne = '0123456789abcdef0123456789abcdef'
$traceTwo = 'abcdef0123456789abcdef0123456789'
$encoding = [Text.UTF8Encoding]::new($false)

function Assert-Condition([bool]$Condition, [string]$Message) {
    if (-not $Condition) { throw $Message }
}

function Read-JsonRows {
    param([Parameter(Mandatory, ValueFromPipeline)][string]$Json)
    process {
        $parsed = ConvertFrom-Json -InputObject $Json
        foreach ($record in $parsed) { Write-Output $record }
    }
}

function Invoke-Case([string]$Id, [scriptblock]$Action) {
    try {
        & $Action
        $results.Add([pscustomobject]@{Id=$Id; Passed=$true; Detail=''})
        Write-Host "PASS $Id"
    } catch {
        $results.Add([pscustomobject]@{Id=$Id; Passed=$false; Detail=$_.Exception.Message})
        Write-Host "FAIL $Id $($_.Exception.Message)"
    }
}

function Write-Fixture([string]$ServiceName, [string]$Name, [object[]]$Entries) {
    $directory = Join-Path $fixtureRoot $ServiceName
    [void][IO.Directory]::CreateDirectory($directory)
    $lines = @($Entries | ForEach-Object { ConvertTo-Json -InputObject $_ -Compress -Depth 5 })
    [IO.File]::WriteAllLines((Join-Path $directory $Name), [string[]]$lines, $encoding)
}

function New-Entry([string]$Timestamp, [string]$ServiceName, [string]$LevelName, [string]$Trace, [string]$EventName, [string]$CategoryName = 'trace') {
    return @{timestamp=$Timestamp;service=$ServiceName;level=$LevelName;traceId=$Trace;event=$EventName;category=$CategoryName;message='synthetic 日志';eventId=[guid]::NewGuid().ToString()}
}

try {
    Write-Fixture 'service-one' 'app.log' @(
        (New-Entry '2026-12-03T08:00:00.100Z' 'service-one' 'INFO' $traceOne 'http_access'),
        (New-Entry '2026-12-03T08:00:00.900Z' 'service-one' 'WARN' $traceOne 'http_access')
    )
    Write-Fixture 'service-two' 'app.log' @(
        (New-Entry '2026-12-03T16:00:00.500+08:00' 'service-two' 'ERROR' $traceTwo 'mq_consume')
    )
    Write-Fixture 'service-one' 'audit.log' @(
        (New-Entry '2026-12-03T08:00:01.000Z' 'service-one' 'INFO' $traceOne 'business_audit' 'audit')
    )
    Invoke-Case 'SEARCH-01: global recent records preserve fractional ordering and timezone' {
        $rows = @(& $scriptPath -Category trace -Tail 2 -AsJson 6>$null | Read-JsonRows)
        Assert-Condition ($rows.Count -eq 2) ("最近记录数量错误：实际=$($rows.Count)，类型=$($rows[0].GetType().FullName)")
        Assert-Condition ($rows[0].Service -eq 'service-one' -and $rows[0].Level -eq 'WARN') '全局最近记录排序错误'
        Assert-Condition ($rows[1].Service -eq 'service-two') '不同时区记录未按同一 UTC 时刻排序'
        Assert-Condition (([datetimeoffset]$rows[0].Timestamp) -eq ([datetimeoffset]'2026-12-03T08:00:00.900Z')) '毫秒精度丢失'
    }
    Invoke-Case 'SEARCH-02: fractional since filter' {
        $rows = @(& $scriptPath -Category trace -Since ([datetimeoffset]'2026-12-03T08:00:00.800Z') -AsJson 6>$null | Read-JsonRows)
        Assert-Condition ($rows.Count -eq 1 -and $rows[0].Level -eq 'WARN') '毫秒时间下界过滤错误'
    }
    Invoke-Case 'SEARCH-03: upper time bound' {
        $rows = @(& $scriptPath -Category trace -Until ([datetimeoffset]'2026-12-03T08:00:00.500Z') -AsJson 6>$null | Read-JsonRows)
        Assert-Condition ($rows.Count -eq 2 -and @($rows | Where-Object Level -eq 'WARN').Count -eq 0) '时间上界过滤错误'
    }
    Invoke-Case 'SEARCH-04: service and trace filter' {
        $rows = @(& $scriptPath -Service service-one -TraceId ($traceOne.ToUpperInvariant()) -Category trace -AsJson 6>$null | Read-JsonRows)
        Assert-Condition ($rows.Count -eq 2 -and @($rows | Where-Object Service -ne 'service-one').Count -eq 0) '服务/追溯号过滤错误'
    }
    Invoke-Case 'SEARCH-05: level and event filter' {
        $rows = @(& $scriptPath -Level ERROR -Event mq_consume -AsJson 6>$null | Read-JsonRows)
        Assert-Condition ($rows.Count -eq 1 -and $rows[0].TraceId -eq $traceTwo) '等级/事件过滤错误'
    }
    Invoke-Case 'SEARCH-06: audit category isolation' {
        $rows = @(& $scriptPath -Category audit -AsJson 6>$null | Read-JsonRows)
        Assert-Condition ($rows.Count -eq 1 -and $rows[0].Category -eq 'audit') '审计类别未隔离'
    }
    Invoke-Case 'SEARCH-07: summary does not parse bodies' {
        Write-Fixture 'service-empty' 'app.log' @()
        $rows = @(& $scriptPath -SummaryOnly -AsJson | Read-JsonRows)
        Assert-Condition ($rows.Count -eq 3) '容量摘要遗漏空服务目录'
        Assert-Condition (@($rows | Where-Object Service -eq 'service-one')[0].Files -eq 2) '摘要文件计数错误'
    }
    Invoke-Case 'SEARCH-08: malformed records and partial lines are skipped without leaking raw text' {
        $path = Join-Path $fixtureRoot 'service-one/app.log'
        [IO.File]::AppendAllText($path, "`n{bad synthetic-private`n" + '{"timestamp":', $encoding)
        $captured = @(& $scriptPath -Service service-one -Category trace -AsJson 3>&1 6>$null)
        $warnings = @($captured | Where-Object { $_ -is [Management.Automation.WarningRecord] })
        $json = ($captured | Where-Object { $_ -is [string] }) -join "`n"
        $rows = @(Read-JsonRows -Json $json)
        Assert-Condition ($rows.Count -eq 2 -and $warnings.Count -gt 0) '坏行处理未保留正常记录或未提示'
        Assert-Condition ((($warnings | Out-String) -notlike '*synthetic-private*')) '原始坏行泄漏到诊断'
    }
    Invoke-Case 'SEARCH-09: input files remain unchanged during a query' {
        $path = Join-Path $fixtureRoot 'service-one/app.log'
        $before = (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
        & $scriptPath -Service service-one -AsJson 3>$null 6>$null | Out-Null
        Assert-Condition ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -eq $before) '检索修改了输入文件'
    }
    Invoke-Case 'SEARCH-10: no matches serialize as an empty array' {
        $json = & $scriptPath -Event does_not_exist -AsJson 3>$null 6>$null
        $rows = @(Read-JsonRows -Json $json)
        Assert-Condition ($json.Trim().StartsWith('[') -and $rows.Count -eq 0) ("无匹配项不是 JSON 空数组：实际=$json")
    }
    Invoke-Case 'SEARCH-11: invalid trace is rejected' {
        $rejected = $false
        try { & $scriptPath -TraceId 'bad-id' 6>$null | Out-Null } catch { $rejected = $true }
        Assert-Condition $rejected '非法追溯号未拒绝'
    }
    Invoke-Case 'SEARCH-12: reversed time range is rejected' {
        $rejected = $false
        try { & $scriptPath -Since ([datetimeoffset]'2026-12-04T00:00:00Z') -Until ([datetimeoffset]'2026-12-03T00:00:00Z') 6>$null | Out-Null } catch { $rejected = $true }
        Assert-Condition $rejected '反向时间范围未拒绝'
    }
    Invoke-Case 'SEARCH-13: shared active file remains readable' {
        $path = Join-Path $fixtureRoot 'service-two/app.log'
        $writer = [IO.FileStream]::new($path, [IO.FileMode]::Open, [IO.FileAccess]::Write, [IO.FileShare]::ReadWrite)
        try {
            $rows = @(& $scriptPath -Service service-two -AsJson 6>$null | Read-JsonRows)
            Assert-Condition ($rows.Count -eq 1) '活跃共享文件不可读'
        } finally { $writer.Dispose() }
    }
    Invoke-Case 'SEARCH-14: directory junction is not followed' {
        $outside = Join-Path $WorkDirectory 'outside-fixture'
        [void][IO.Directory]::CreateDirectory($outside)
        [IO.File]::WriteAllText((Join-Path $outside 'app.log'), (ConvertTo-Json (New-Entry '2026-12-03T09:00:00Z' 'outside' 'ERROR' $traceOne 'external') -Compress), $encoding)
        [void](New-Item -ItemType Junction -Path (Join-Path $fixtureRoot 'service-linked') -Target $outside)
        $rows = @(& $scriptPath -Event external -AsJson 3>$null 6>$null | Read-JsonRows)
        Assert-Condition ($rows.Count -eq 0) '越过目录联接读取了外部内容'
    }
    Invoke-Case 'SEARCH-15: root junction is rejected' {
        $junction = Join-Path $WorkDirectory 'linked-root'
        [void](New-Item -ItemType Junction -Path $junction -Target $fixtureRoot)
        $env:TRACE_LOG_DIR = $junction
        $rejected = $false
        try { & $scriptPath -SummaryOnly | Out-Null } catch { $rejected = $true }
        finally { $env:TRACE_LOG_DIR = $fixtureRoot }
        Assert-Condition $rejected '根目录联接未拒绝'
    }
    Invoke-Case 'SEARCH-16: missing directory gives a bounded warning' {
        $env:TRACE_LOG_DIR = Join-Path $WorkDirectory 'missing'
        try { $captured = @(& $scriptPath -SummaryOnly 3>&1) }
        finally { $env:TRACE_LOG_DIR = $fixtureRoot }
        $warnings = @($captured | Where-Object { $_ -is [Management.Automation.WarningRecord] })
        $rows = @($captured | Where-Object { $_ -isnot [Management.Automation.WarningRecord] })
        Assert-Condition ($rows.Count -eq 0 -and $warnings.Count -eq 1) '缺失目录处理错误'
    }
} finally {
    $env:TRACE_LOG_DIR = $previousRoot
}
$failed = @($results | Where-Object { -not $_.Passed }).Count
$report = [ordered]@{Suite='PowerShell log search';PowerShell=$PSVersionTable.PSVersion.ToString();Total=$results.Count;Failed=$failed;Cases=@($results)}
[IO.File]::WriteAllText((Join-Path $WorkDirectory 'search-results.json'), (ConvertTo-Json -InputObject $report -Depth 7), $encoding)
if ($failed -gt 0) { exit 1 }
