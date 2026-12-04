$ErrorActionPreference = 'Stop'

function Get-BookwormHubUrl {
    $configPath = Join-Path $env:USERPROFILE '.codex/config.toml'
    $config = Get-Content -LiteralPath $configPath -Raw -Encoding UTF8
    $section = [regex]::Match($config, '(?ms)^\[mcp_servers\.magpie\]\s*\r?\n(?<body>.*?)(?=^\[|\z)')
    $urlMatch = [regex]::Match($section.Groups['body'].Value, '(?m)^url\s*=\s*["''](?<url>[^"'']+)["'']')
    $hubUri = $null
    if (-not [uri]::TryCreate($urlMatch.Groups['url'].Value, [UriKind]::Absolute, [ref]$hubUri) -or
        -not $hubUri.IsLoopback -or $hubUri.Scheme -notin @('http', 'https')) {
        throw '当前 Codex 配置未包含有效的本机 Magpie Hub 地址。'
    }
    return $hubUri.AbsoluteUri
}

function Invoke-BookwormHub {
    param([string]$Method, [hashtable]$Parameters)
    $request = @{ jsonrpc = '2.0'; id = [guid]::NewGuid().ToString(); method = $Method; params = $Parameters }
    $response = Invoke-WebRequest -Uri (Get-BookwormHubUrl) -Method Post -ContentType 'application/json; charset=utf-8' -Headers @{ Accept = 'application/json, text/event-stream' } -Body ([Text.Encoding]::UTF8.GetBytes(($request | ConvertTo-Json -Depth 100 -Compress))) -TimeoutSec 45
    $body = $response.Content.Trim()
    if ($body.StartsWith('{')) {
        $envelope = $body | ConvertFrom-Json -Depth 100
    } else {
        $envelope = $null
        foreach ($line in ($body -split '\r?\n')) {
            if ($line.StartsWith('data:')) {
                $candidate = $line.Substring(5).Trim() | ConvertFrom-Json -Depth 100
                if ($candidate.id -eq $request.id) { $envelope = $candidate; break }
            }
        }
    }
    if (-not $envelope -or $envelope.error) { throw 'Magpie Hub 未返回有效结果，请检查托管连接。' }
    return $envelope.result
}

function Invoke-BookwormTool {
    param([string]$Name, [hashtable]$Arguments)
    $result = Invoke-BookwormHub -Method 'tools/call' -Parameters @{ name = $Name; arguments = $Arguments }
    for ($depth = 0; $depth -lt 5; $depth++) {
        if ($result.isError) { throw "托管工具 $Name 执行失败，请检查 Magpie 中的连接状态。" }
        if ($result.content) {
            $text = (@($result.content | Where-Object type -eq 'text' | ForEach-Object text) -join "`n").Trim()
            if (-not $text.StartsWith('{') -and -not $text.StartsWith('[')) { throw "托管工具 $Name 未返回 JSON。" }
            $result = $text | ConvertFrom-Json -Depth 100
            continue
        }
        if ($result.error -or ($result.code -and $result.code -ne 0)) { throw "托管工具 $Name 返回错误，未使用缓存地址。" }
        return $result
    }
    throw '托管工具响应嵌套超出预期。'
}

function Get-BookwormAliyunTool {
    $listing = Invoke-BookwormHub -Method 'tools/list' -Parameters @{}
    $matches = @($listing.tools | Where-Object { $_.name -match '(^|__)AlibabaCloud___CallCLI$' })
    if ($matches.Count -ne 1) { throw '没有发现唯一的 Alibaba Cloud CallCLI 托管工具。' }
    return $matches[0].name
}

function Save-BookwormPrivateJson {
    param([string]$Path, [object]$Value)
    $temporary = "$Path.$([guid]::NewGuid().ToString('N')).tmp"
    try {
        [IO.File]::WriteAllText($temporary, ($Value | ConvertTo-Json -Depth 50), [Text.UTF8Encoding]::new($false))
        [IO.File]::Move($temporary, $Path, $true)
    } finally {
        if (Test-Path -LiteralPath $temporary) { Remove-Item -LiteralPath $temporary }
    }
}

function Get-BookwormSshOptions {
    param([object]$Connection)
    $privateDirectory = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../frontend/.design'))
    $knownHosts = Join-Path $privateDirectory 'cloud-known-hosts'
    $identity = Join-Path $privateDirectory 'bookworm-cloud-tunnel'
    $hostAlias = "bookworm-ecs-$($Connection.instanceId)"
    foreach ($required in @($knownHosts, $identity)) {
        if (-not (Test-Path -LiteralPath $required)) { throw "缺少可信 SSH 连接文件：$required" }
    }
    $entries = @(Get-Content -LiteralPath $knownHosts -Encoding UTF8)
    $aliasEntries = @($entries | Where-Object { ($_ -split '\s+')[0] -eq $hostAlias })
    if ($aliasEntries.Count -eq 0) {
        $snapshotPath = Join-Path $privateDirectory 'cloud-deployment/public-access/snapshots/connection.json'
        if (-not (Test-Path -LiteralPath $snapshotPath)) { throw '缺少原始连接快照，不能自动迁移主机密钥。' }
        $original = Get-Content -LiteralPath $snapshotPath -Raw -Encoding UTF8 | ConvertFrom-Json
        if ($original.instanceId -ne $Connection.instanceId) { throw '原始主机密钥与实例标识不匹配。' }
        $trustedEntries = @($entries | Where-Object { ($_ -split '\s+')[0] -eq $original.serverAddress })
        if ($trustedEntries.Count -eq 0) { throw '没有找到原地址对应的已信任主机密钥。' }
        $additional = @($trustedEntries | ForEach-Object { $fields = $_ -split '\s+'; "$hostAlias $($fields[1]) $($fields[2])" })
        [IO.File]::WriteAllLines($knownHosts, ($entries + $additional), [Text.UTF8Encoding]::new($false))
    }
    return @('-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=yes', '-o', "UserKnownHostsFile=$knownHosts", '-o', "HostKeyAlias=$hostAlias", '-o', 'ConnectTimeout=10', '-o', 'ServerAliveInterval=20', '-o', 'ServerAliveCountMax=3', '-i', $identity)
}
