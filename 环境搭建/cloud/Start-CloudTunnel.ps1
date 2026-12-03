param(
    [ValidatePattern('^[a-zA-Z0-9.-]+$')]
    [string]$ServerAddress,
    [switch]$Foreground
)

$ErrorActionPreference = 'Stop'
$projectRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$privateRoot = Join-Path $projectRoot 'frontend/.design'
$connectionPath = Join-Path $privateRoot 'cloud-deployment/connection.json'
if (-not $ServerAddress) {
    $connection = Get-Content -LiteralPath $connectionPath -Raw -Encoding UTF8 | ConvertFrom-Json
    $ServerAddress = $connection.serverAddress
}
if ($ServerAddress -notmatch '^[a-zA-Z0-9.-]+$') { throw '服务器地址格式错误。' }
$identity = Join-Path $privateRoot 'bookworm-cloud-tunnel'
$knownHosts = Join-Path $privateRoot 'cloud-known-hosts'
foreach ($requiredPath in @($identity, $knownHosts)) {
    if (-not (Test-Path -LiteralPath $requiredPath)) { throw "缺少本地连接文件：$requiredPath" }
}
$pidPath = Join-Path $privateRoot 'cloud-deployment/tunnel.pid'
if (Test-Path -LiteralPath $pidPath) {
    $processId = [int](Get-Content -LiteralPath $pidPath -Raw)
    $existing = Get-CimInstance Win32_Process -Filter "ProcessId = $processId" -ErrorAction SilentlyContinue
    if ($existing -and $existing.Name -eq 'ssh.exe' -and $existing.CommandLine -like '*bookworm-cloud-tunnel*') {
        Write-Output "本项目隧道进程已存在，PID=$processId。"
        return
    }
}
$ports = @{
    13307 = 3307; 16379 = 6379; 27018 = 27017; 15673 = 5672; 25672 = 15672
    18848 = 8848; 19848 = 9848; 18091 = 8091; 17091 = 7091; 19000 = 29100; 19001 = 29101
}
foreach ($localPort in $ports.Keys) {
    if (Get-NetTCPConnection -State Listen -LocalPort $localPort -ErrorAction SilentlyContinue) {
        throw "本机端口 $localPort 已被占用，未启动新隧道。"
    }
}
$arguments = @('-N', '-o', 'BatchMode=yes', '-o', 'ExitOnForwardFailure=yes', '-o', 'StrictHostKeyChecking=yes', '-o', "UserKnownHostsFile=$knownHosts", '-o', 'ServerAliveInterval=20', '-o', 'ServerAliveCountMax=3', '-i', $identity)
foreach ($localPort in $ports.Keys) {
    $arguments += @('-L', "127.0.0.1:${localPort}:127.0.0.1:$($ports[$localPort])")
}
$arguments += "bookworm-deploy@$ServerAddress"
$ssh = (Get-Command ssh.exe).Source
if ($Foreground) {
    & $ssh @arguments
    if ($LASTEXITCODE -ne 0) { throw 'SSH 隧道已退出，请查看连接错误。' }
    return
}
$argumentLine = ($arguments | ForEach-Object { '"' + $_.Replace('"', '\"') + '"' }) -join ' '
$process = Start-Process -FilePath $ssh -ArgumentList $argumentLine -WindowStyle Hidden -PassThru -RedirectStandardError (Join-Path $privateRoot 'cloud-deployment/tunnel.log')
Set-Content -LiteralPath $pidPath -Value $process.Id -Encoding ASCII
Write-Output "已提交隧道启动，PID=$($process.Id)。启动结果请查看 frontend/.design/cloud-deployment/tunnel.log。"
