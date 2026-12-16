$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$private = Join-Path $root 'frontend/.design/cloud-deployment/ai-complete-acceptance'
foreach ($task in @('c1', 'c2')) {
    $directory = Join-Path $private $task
    if (Test-Path -LiteralPath $directory) {
        [IO.File]::WriteAllText((Join-Path $directory "${task}-run.stop"), '', [Text.UTF8Encoding]::new($false))
    }
}
for ($attempt = 0; $attempt -lt 90; $attempt++) {
    $running = @(Get-CimInstance Win32_Process -Filter "Name = 'python.exe'" | Where-Object {
        $_.CommandLine -and ($_.CommandLine.Contains('Run-C1Cleanup.py') -or $_.CommandLine.Contains('Run-C2Pending.py'))
    })
    if ($running.Count -eq 0) { break }
    Start-Sleep -Seconds 1
}
if ($running.Count -gt 0) { throw '知识维护任务尚未完成当前有界操作；为避免中断任务，项目服务未继续停止。' }
Write-Output '已通知本项目知识维护脚本停止；当前有界操作完成后退出，数据与进度保留。'
