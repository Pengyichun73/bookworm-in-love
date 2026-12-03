param(
    [ValidatePattern('^[a-zA-Z0-9.-]+$')]
    [string]$ServerAddress,
    [switch]$Foreground
)

$ErrorActionPreference = 'Stop'
$root = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$private = Join-Path $root 'frontend/.design'
$runtime = Join-Path $private 'cloud-deployment'
if (-not $ServerAddress) {
    $ServerAddress = (Get-Content -LiteralPath (Join-Path $runtime 'connection.json') -Raw -Encoding UTF8 | ConvertFrom-Json).serverAddress
}
if ($ServerAddress -notmatch '^[a-zA-Z0-9.-]+$') { throw '服务器地址格式错误。' }
$identity = Join-Path $private 'bookworm-edge-tunnel'
$knownHosts = Join-Path $private 'cloud-known-hosts'
foreach ($required in @($identity, $knownHosts)) {
    if (-not (Test-Path -LiteralPath $required)) { throw "缺少本地连接文件：$required" }
}
$pidFile = Join-Path $runtime 'public-tunnel.pid'
if (Test-Path -LiteralPath $pidFile) {
    $processId = [int](Get-Content -LiteralPath $pidFile -Raw)
    $existing = Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue
    if ($existing -and $existing.Name -eq 'ssh.exe' -and $existing.CommandLine -like '*bookworm-edge-tunnel*') {
        Write-Output "本项目反向通道进程已存在，PID=$processId；是否连通仍需检查日志和公网响应。"
        return
    }
}
foreach ($port in @(8500, 8581)) {
    if (-not (Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue)) {
        throw "本机服务端口 $port 尚未监听，请先启动 Java 服务。"
    }
}
$arguments = @('-N', '-T', '-o', 'BatchMode=yes', '-o', 'ExitOnForwardFailure=yes', '-o', 'StrictHostKeyChecking=yes', '-o', "UserKnownHostsFile=$knownHosts", '-o', 'ServerAliveInterval=20', '-o', 'ServerAliveCountMax=3', '-i', $identity, '-R', '127.0.0.1:18500:127.0.0.1:8500', '-R', '127.0.0.1:18581:127.0.0.1:8581', "bookworm-edge@$ServerAddress")
$ssh = (Get-Command ssh.exe).Source
if ($Foreground) {
    & $ssh @arguments
    if ($LASTEXITCODE -ne 0) { throw 'SSH 反向通道已退出，请查看连接错误。' }
    return
}
$argumentLine = ($arguments | ForEach-Object { '"' + $_.Replace('"', '\"') + '"' }) -join ' '
$process = Start-Process -FilePath $ssh -ArgumentList $argumentLine -WindowStyle Hidden -PassThru -RedirectStandardError (Join-Path $runtime 'public-tunnel.log')
Set-Content -LiteralPath $pidFile -Value $process.Id -Encoding ASCII
Write-Output "已提交反向通道启动，PID=$($process.Id)。这不代表公网或业务已经验证可用。"
