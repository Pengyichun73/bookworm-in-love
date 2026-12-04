param([Parameter(Mandatory)][object]$Connection)

$ErrorActionPreference = 'Stop'
$workbench = (Get-Command workbench.exe -ErrorAction Stop).Source
$output = & $workbench exec --instance-id $Connection.instanceId --region $Connection.region --command 'sudo -n docker compose -f /opt/bookworm-middleware/cloud/compose.yaml up -d --no-build --pull never' --timeout 90 --output json
if ($LASTEXITCODE -ne 0) { throw '现有 Workbench 管理通道执行失败，未扩大 SSH 账号权限。' }
$result = $output | ConvertFrom-Json
if ($result.exit_code -ne 0) { throw '云端中间件启动失败，请检查 Workbench 权限与云端状态。' }
Write-Output '本项目云端中间件已提交启动，未修改共享服务或数据卷。'
