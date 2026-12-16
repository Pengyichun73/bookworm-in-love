$ErrorActionPreference = 'Stop'
$scriptPath = Join-Path $PSScriptRoot 'Run-C2Pending.py'
$existing = @(Get-CimInstance Win32_Process -Filter "Name = 'python.exe'" | Where-Object {
    $_.CommandLine -and $_.CommandLine.Contains($scriptPath)
})
if ($existing.Count -gt 0) { Write-Output "C2 runner already running PID=$($existing[0].ProcessId)"; return }
$python = (Get-Command python).Source
$logs = Join-Path $PSScriptRoot '../../frontend/.design/cloud-deployment/ai-complete-acceptance/c2'
New-Item -ItemType Directory -Path $logs -Force | Out-Null
$process = Start-Process -FilePath $python -ArgumentList @('-X','utf8',('"{0}"' -f $scriptPath)) -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $logs 'runner.stdout.log') -RedirectStandardError (Join-Path $logs 'runner.stderr.log')
Write-Output "C2 runner started PID=$($process.Id)"
