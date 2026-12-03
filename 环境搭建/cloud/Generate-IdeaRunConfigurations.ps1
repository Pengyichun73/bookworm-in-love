param([switch]$Refresh)

$ErrorActionPreference = 'Stop'
$root = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$directory = Join-Path $root 'tingshu-server/.run'
New-Item -ItemType Directory -Path $directory -Force | Out-Null
$applications = @{
    'server-gateway' = 'com.peng.tingshu.ServerGatewayApplication'
    'service-user' = 'com.peng.tingshu.ServiceUserApplication'
    'service-album' = 'com.peng.tingshu.ServiceAlbumApplication'
    'service-search' = 'com.peng.tingshu.ServiceSearchApplication'
    'service-order' = 'com.peng.tingshu.ServiceOrderApplication'
    'service-account' = 'com.peng.tingshu.ServiceAccountApplication'
    'service-dispatch' = 'com.peng.tingshu.ServiceDispatchApplication'
    'service-payment' = 'com.peng.tingshu.ServicePaymentApplication'
    'service-live' = 'com.peng.tingshu.live.ServiceLiveApplication'
    'service-ai' = 'com.peng.tingshu.ai.ServiceAiApplication'
}
foreach ($service in $applications.Keys) {
    $path = Join-Path $directory "bookworm-$service.run.xml"
    if ((Test-Path -LiteralPath $path) -and -not $Refresh) { Write-Output "保留已有配置：$service"; continue }
    $document = [xml]'<component name="ProjectRunConfigurationManager"><configuration default="false" type="Application" factoryName="Application" /></component>'
    $configuration = $document.component.configuration
    $configuration.SetAttribute('name', "Bookworm $service (cloud)")
    $module = $document.CreateElement('module')
    $module.SetAttribute('name', $service)
    [void]$configuration.AppendChild($module)
    $options = @{
        'MAIN_CLASS_NAME' = $applications[$service]
        'ALTERNATIVE_JRE_PATH_ENABLED' = 'true'
        'ALTERNATIVE_JRE_PATH' = 'zulu-21'
        'WORKING_DIRECTORY' = '$PROJECT_DIR$'
        'VM_PARAMETERS' = '-Xms128m -Xmx384m -Dfile.encoding=UTF-8 -Dspring.cloud.nacos.server-addr=127.0.0.1:18848 -Dspring.config.additional-location=file:$PROJECT_DIR$/../frontend/.design/cloud-deployment/java/' + $service + '/ -DTRACE_LOG_DIR=$PROJECT_DIR$/logs'
    }
    foreach ($name in $options.Keys) {
        $option = $document.CreateElement('option')
        $option.SetAttribute('name', $name)
        $option.SetAttribute('value', $options[$name])
        [void]$configuration.AppendChild($option)
    }
    $shorten = $document.CreateElement('shortenClasspath')
    $shorten.SetAttribute('name', 'ARGS_FILE')
    [void]$configuration.AppendChild($shorten)
    $method = $document.CreateElement('method')
    $method.SetAttribute('v', '2')
    $build = $document.CreateElement('option')
    $build.SetAttribute('name', 'Make')
    $build.SetAttribute('enabled', 'true')
    [void]$method.AppendChild($build)
    [void]$configuration.AppendChild($method)
    $writerSettings = [System.Xml.XmlWriterSettings]::new()
    $writerSettings.Indent = $true
    $writerSettings.OmitXmlDeclaration = $true
    $writerSettings.Encoding = [System.Text.UTF8Encoding]::new($false)
    $writer = [System.Xml.XmlWriter]::Create($path, $writerSettings)
    try { $document.Save($writer) } finally { $writer.Dispose() }
    Write-Output "已生成 IDEA 配置：$service"
}
