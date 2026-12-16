param(
    [ValidateRange(30, 3600)][int]$IntervalSeconds = 60,
    [ValidateRange(0.01, 24)][double]$MaxHours = 8
)

$ErrorActionPreference = 'Stop'
$scriptPath = Join-Path $PSScriptRoot 'Watch-C2Pending.py'
$existing = @(Get-CimInstance Win32_Process -Filter "Name = 'python.exe'" | Where-Object {
    $_.CommandLine -and $_.CommandLine.Contains($scriptPath) -and $_.CommandLine -match '\bwatch\b'
})
if ($existing.Count -gt 0) {
    Write-Output "本项目 C2 监视脚本已运行，PID=$($existing[0].ProcessId)；未重复启动。"
    return
}
$python = (Get-Command python -ErrorAction Stop).Source
$duration = $MaxHours.ToString([Globalization.CultureInfo]::InvariantCulture)
$process = Start-Process -FilePath $python -ArgumentList @('-X', 'utf8', ('"{0}"' -f $scriptPath), 'watch',
    '--interval-seconds', $IntervalSeconds, '--max-hours', $duration) -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -PassThru
Write-Output "C2 监视脚本已启动，PID=$($process.Id)。任务由既有 Java worker 消费；监视脚本不领任务、不切换配置。"
