$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$path = Join-Path $root 'tingshu-server/logs/service-ai/gpu-backfill-status.json'
if (-not (Test-Path -LiteralPath $path)) { throw 'No fast-backfill status snapshot yet; check service-ai container logs.' }
$status = Get-Content -LiteralPath $path -Raw | ConvertFrom-Json
Write-Output "State: $($status.state); updated: $($status.updatedAt)"
if ($status.sourceKind) { Write-Output "Scope: $($status.sourceKind); scan complete: $($status.scanComplete)" }
Write-Output "This run: $($status.completedThisRun) sources, $($status.chunksThisRun) chunks; local GPU only."
$status.counts | Sort-Object source_kind,state | Format-Table source_kind,state,count -AutoSize
