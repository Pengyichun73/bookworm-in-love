param(
    [ValidatePattern('^[a-zA-Z0-9.-]+$')]
    [string]$ServerAddress,
    [switch]$Foreground
)

. (Join-Path $PSScriptRoot 'Bookworm-Cloud.ps1')
$projectRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$privateRoot = Join-Path $projectRoot 'frontend/.design'
$connectionPath = Join-Path $privateRoot 'cloud-deployment/connection.json'
$connection = & (Join-Path $PSScriptRoot 'Resolve-EcsConnection.ps1')
if ($ServerAddress -and $ServerAddress -ne $connection.serverAddress) { throw '指定地址与 ECS 当前公网 IP 不一致。' }
$ServerAddress = $connection.serverAddress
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
        $connected = $existing.CommandLine.Contains("bookworm-deploy@$ServerAddress") -and
            @(Get-NetTCPConnection -OwningProcess $processId -State Established -ErrorAction SilentlyContinue | Where-Object { $_.RemoteAddress -eq $ServerAddress -and $_.RemotePort -eq 22 }).Count -gt 0
        if ($connected) {
            try {
                $ready = Invoke-WebRequest -Uri 'http://127.0.0.1:19000/minio/health/ready' -TimeoutSec 3
                if ($ready.StatusCode -eq 200) { Write-Output "本项目通道可用，PID=$processId。"; return }
            } catch { }
        }
        Stop-Process -Id $processId
        Wait-Process -Id $processId -Timeout 10 -ErrorAction SilentlyContinue
    } elseif ($existing) {
        throw '隧道 PID 已被其他进程使用，未停止该进程。'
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
$arguments = @('-N', '-o', 'ExitOnForwardFailure=yes') + @(Get-BookwormSshOptions -Connection $connection)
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
$deadline = (Get-Date).AddSeconds(30)
do {
    if (-not (Get-Process -Id $process.Id -ErrorAction SilentlyContinue)) { throw 'SSH 通道进程已退出，请检查 tunnel.log；未关闭主机密钥校验。' }
    try {
        $ready = Invoke-WebRequest -Uri 'http://127.0.0.1:19000/minio/health/ready' -TimeoutSec 2
        if ($ready.StatusCode -eq 200) { Write-Output "本项目中间件通道已就绪，PID=$($process.Id)。"; return }
    } catch { }
    Start-Sleep -Seconds 1
} while ((Get-Date) -lt $deadline)
& (Join-Path $PSScriptRoot 'Stop-CloudTunnel.ps1')
throw 'SSH 通道未在规定时间内就绪，已停止本次通道。'
