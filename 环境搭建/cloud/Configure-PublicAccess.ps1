param([switch]$Verify, [switch]$Harden)

$ErrorActionPreference = 'Stop'
if ($Verify -and $Harden) { throw 'Verify 和 Harden 不能同时使用。' }
$previous = @{}
foreach ($name in @('HTTP_PROXY', 'HTTPS_PROXY', 'NO_PROXY')) {
    $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
try {
    $settings = Get-ItemProperty -LiteralPath 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings'
    if ($settings.ProxyEnable -eq 1 -and $settings.ProxyServer) {
        $proxies = @{}
        if ($settings.ProxyServer.Contains('=')) {
            foreach ($entry in ($settings.ProxyServer -split ';')) {
                $pair = $entry -split '=', 2
                if ($pair.Count -eq 2) { $proxies[$pair[0]] = $pair[1] }
            }
        } else {
            $proxies.http = $settings.ProxyServer
            $proxies.https = $settings.ProxyServer
        }
        if (-not $env:HTTP_PROXY -and $proxies.http) { $env:HTTP_PROXY = "http://$($proxies.http)" }
        if (-not $env:HTTPS_PROXY -and $proxies.https) { $env:HTTPS_PROXY = "http://$($proxies.https)" }
    }
    $env:NO_PROXY = (@($env:NO_PROXY, '127.0.0.1', 'localhost', '::1') | Where-Object { $_ }) -join ','
    $entry = if ($Verify) { 'public-access/acceptance.mjs' } elseif ($Harden) { 'public-access/hardening.mjs' } else { 'public-access/configure.mjs' }
    & node --use-env-proxy (Join-Path $PSScriptRoot $entry)
    if ($LASTEXITCODE -ne 0) { throw '公网配置未完成，请根据具体错误恢复执行，不要重复创建资源。' }
} finally {
    foreach ($name in $previous.Keys) { [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process') }
}
