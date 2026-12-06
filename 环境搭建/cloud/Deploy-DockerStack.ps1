$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
. (Join-Path $PSScriptRoot 'Use-Java21.ps1')
& mvn -f (Join-Path $root 'tingshu-server/pom.xml') clean package '-Dmaven.test.skip=true' '-DskipTests'
if ($LASTEXITCODE -ne 0) { throw 'Java 打包失败，未更换运行中的应用。' }
& (Join-Path $PSScriptRoot 'Start-DockerStack.ps1') -Build
