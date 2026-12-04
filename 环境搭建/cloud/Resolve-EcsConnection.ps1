param(
    [switch]$StartIfStopped,
    [ValidateRange(10, 600)][int]$TimeoutSeconds = 300
)

. (Join-Path $PSScriptRoot 'Bookworm-Cloud.ps1')
$connectionPath = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../frontend/.design/cloud-deployment/connection.json'))
$connection = Get-Content -LiteralPath $connectionPath -Raw -Encoding UTF8 | ConvertFrom-Json
if ($connection.instanceId -ne 'i-f8zdkt01e78n6tgww1al' -or $connection.region -ne 'cn-heyuan') {
    throw '连接配置不是本项目已授权的河源 ECS 实例。'
}
$toolName = Get-BookwormAliyunTool
$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
$startRequested = $false
do {
    $command = 'aliyun ecs describe-instances --biz-region-id cn-heyuan --instance-ids ''["i-f8zdkt01e78n6tgww1al"]'' --region cn-heyuan'
    $result = Invoke-BookwormTool -Name $toolName -Arguments @{ command = $command; x_output_jmespath_filter = 'Instances.Instance[].{InstanceId:InstanceId,RegionId:RegionId,Status:Status,PublicIpAddress:PublicIpAddress,OperationLocks:OperationLocks}' }
    $instances = @($result)
    if ($instances.Count -ne 1 -or $instances[0].InstanceId -ne $connection.instanceId -or $instances[0].RegionId -ne $connection.region) {
        throw '阿里云响应未准确匹配目标实例，未使用缓存地址。'
    }
    $instance = $instances[0]
    if (@($instance.OperationLocks.LockReason).Count -gt 0) { throw 'ECS 存在资源锁定，未尝试强制启动。' }
    if ($instance.Status -eq 'Stopped') {
        if (-not $StartIfStopped) { throw 'ECS 已停止；请先启动实例，或使用 Start-PublicAccess.ps1。' }
        if (-not $startRequested) {
            $null = Invoke-BookwormTool -Name $toolName -Arguments @{ command = 'aliyun ecs start-instance --instance-id i-f8zdkt01e78n6tgww1al --region cn-heyuan' }
            $startRequested = $true
            Write-Host '已请求启动现有 ECS，等待运行及公网 IP 分配。'
        }
    } elseif ($instance.Status -eq 'Running') {
        $addresses = @($instance.PublicIpAddress.IpAddress)
        if ($addresses.Count -eq 1) {
            $address = $null
            if (-not [Net.IPAddress]::TryParse($addresses[0], [ref]$address) -or $address.AddressFamily -ne [Net.Sockets.AddressFamily]::InterNetwork) { throw 'ECS 返回的公网 IPv4 格式错误。' }
            $octets = $address.GetAddressBytes()
            if ($octets[0] -in @(0, 10, 127) -or $octets[0] -ge 224 -or
                ($octets[0] -eq 169 -and $octets[1] -eq 254) -or
                ($octets[0] -eq 172 -and $octets[1] -ge 16 -and $octets[1] -le 31) -or
                ($octets[0] -eq 192 -and $octets[1] -eq 168) -or
                ($octets[0] -eq 100 -and $octets[1] -ge 64 -and $octets[1] -le 127)) { throw 'ECS 未返回可接受的公网 IPv4。' }
            $connection | Add-Member -NotePropertyName serverAddress -NotePropertyValue $address.ToString() -Force
            $connection | Add-Member -NotePropertyName addressResolvedAt -NotePropertyValue ([DateTime]::UtcNow.ToString('o')) -Force
            Save-BookwormPrivateJson -Path $connectionPath -Value $connection
            return $connection
        }
    } elseif ($instance.Status -ne 'Starting') {
        throw "ECS 当前状态为 $($instance.Status)，未强制操作。"
    }
    Start-Sleep -Seconds 5
} while ((Get-Date) -lt $deadline)
throw '等待 ECS 运行及分配公网 IP 超时，未申请 EIP 或使用旧地址。'
