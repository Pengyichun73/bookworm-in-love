param(
    [string]$ElasticsearchUrl = 'http://127.0.0.1:9200'
)

$ErrorActionPreference = 'Stop'
$baseUrl = $ElasticsearchUrl.TrimEnd('/')
foreach ($category in @('trace', 'audit')) {
    $prefix = "bookworm-$category"
    $days = if ($category -eq 'audit') { 180 } else { 7 }
    $policy = @{
        policy = @{
            phases = @{
                hot = @{ actions = @{ rollover = @{ max_age = '1d'; max_primary_shard_size = '5gb' } } }
                delete = @{ min_age = "${days}d"; actions = @{ delete = @{} } }
            }
        }
    } | ConvertTo-Json -Depth 12
    Invoke-RestMethod -Method Put -Uri "$baseUrl/_ilm/policy/$prefix-policy" -ContentType 'application/json' -Body $policy | Out-Null
    $properties = @{}
    foreach ($field in @('eventId', 'traceId', 'service', 'category', 'level', 'userId', 'action', 'resourceType',
            'resourceId', 'result', 'event', 'method', 'messageId', 'queue', 'roomId', 'connectionId', 'businessCode',
            'decision', 'amount', 'mapperId', 'requestUri', 'clientIp', 'reason', 'thread', 'logger', 'transactionPhase')) {
        $properties[$field] = @{ type = 'keyword'; ignore_above = 512 }
    }
    $properties['timestamp'] = @{ type = 'date' }
    $properties['@timestamp'] = @{ type = 'date' }
    $properties['durationMs'] = @{ type = 'long' }
    $properties['httpStatus'] = @{ type = 'integer' }
    $properties['message'] = @{ type = 'text' }
    $properties['exception'] = @{ type = 'text'; index = $false }
    $template = @{
        index_patterns = @("$prefix-*")
        priority = 200
        template = @{
            settings = @{
                number_of_shards = 1; number_of_replicas = 0
                'index.lifecycle.name' = "$prefix-policy"
                'index.lifecycle.rollover_alias' = "$prefix-write"
            }
            mappings = @{ dynamic = $false; properties = $properties }
        }
    } | ConvertTo-Json -Depth 12
    Invoke-RestMethod -Method Put -Uri "$baseUrl/_index_template/$prefix" -ContentType 'application/json' -Body $template | Out-Null
    $aliasExists = $false
    try {
        Invoke-RestMethod -Method Get -Uri "$baseUrl/_alias/$prefix-write" | Out-Null
        $aliasExists = $true
    } catch {
        if ([int]$_.Exception.Response.StatusCode -ne 404) { throw }
    }
    if (-not $aliasExists) {
        $bootstrap = @{ aliases = @{ "$prefix-write" = @{ is_write_index = $true } } } | ConvertTo-Json -Depth 5
        Invoke-RestMethod -Method Put -Uri "$baseUrl/$prefix-000001" -ContentType 'application/json' -Body $bootstrap | Out-Null
    }
    Write-Host "$prefix lifecycle and write alias configured"
}
