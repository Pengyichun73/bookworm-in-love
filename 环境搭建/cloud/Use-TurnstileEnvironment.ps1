param([string[]]$AllowedHostnames)

$turnstileRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$turnstileEnvPath = Join-Path $turnstileRoot 'frontend/.design/cloud-deployment/.env'
if (Test-Path -LiteralPath $turnstileEnvPath) {
    foreach ($turnstileLine in Get-Content -LiteralPath $turnstileEnvPath -Encoding UTF8) {
        if ($turnstileLine -match '^\s*(TURNSTILE_SECRET|TURNSTILE_HOSTNAMES)\s*=(.*)$') {
            $turnstileName = $matches[1]
            $turnstileValue = $matches[2].Trim().Trim('"').Trim("'")
            if (-not [Environment]::GetEnvironmentVariable($turnstileName, 'Process')) {
                [Environment]::SetEnvironmentVariable($turnstileName, $turnstileValue, 'Process')
            }
        }
    }
}
if ($AllowedHostnames.Count -gt 0) {
    $turnstileAllowed = @($AllowedHostnames | ForEach-Object { $_.Trim().ToLowerInvariant() } | Select-Object -Unique)
    if (@($turnstileAllowed | Where-Object { $_ -notmatch '^(?:localhost|[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?)$' }).Count -gt 0) {
        throw 'Turnstile 白名单必须是明确的主机名，不包含协议、路径或通配符。'
    }
    $env:TURNSTILE_HOSTNAMES = $turnstileAllowed -join ','
} elseif (-not $env:TURNSTILE_HOSTNAMES) {
    $env:TURNSTILE_HOSTNAMES = 'localhost,127.0.0.1'
}
