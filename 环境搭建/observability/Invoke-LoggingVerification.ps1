param(
    [switch]$SkipCompile,
    [string]$MavenRepository
)

$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$outputRoot = Join-Path $projectRoot 'temp/logging-verification'
$workDirectory = Join-Path $outputRoot ((Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
[void][IO.Directory]::CreateDirectory($workDirectory)
$encoding = [Text.UTF8Encoding]::new($false)
$previousJavaHome = $env:JAVA_HOME
$previousPath = $env:Path
$previousDirectory = Get-Location
$outcomes = [Collections.Generic.List[object]]::new()

function Write-RunOutput([string]$Name, [object[]]$Lines) {
    [IO.File]::WriteAllLines((Join-Path $workDirectory $Name), [string[]]$Lines, $encoding)
    if ($Name -eq 'java-output.log') {
        $summaryLines = @($Lines | Where-Object { [string]$_ -match '^(PASS |FAIL |Java cases=)' })
        if ($summaryLines.Count -eq 0) { $Lines | Select-Object -Last 15 | ForEach-Object { Write-Host $_ } }
        else { $summaryLines | ForEach-Object { Write-Host $_ } }
    } elseif ($Name -eq 'frontend-results.tap') {
        $Lines | Where-Object { [string]$_ -match '^(not ok|# (tests|pass|fail|skipped|duration))' } | ForEach-Object { Write-Host $_ }
    } else {
        $Lines | ForEach-Object { Write-Host $_ }
    }
}

try {
    . (Join-Path $projectRoot '环境搭建/cloud/Use-Java21.ps1') | Out-Host
    if (-not $SkipCompile) {
        Set-Location (Join-Path $projectRoot 'tingshu-server')
        $build = @(& mvn -o '-Dmaven.test.skip=true' '-DskipTests=true' -pl 'common/rabbit-util,service/service-account,server-gateway' -am compile 2>&1)
        $buildExit = $LASTEXITCODE
        [IO.File]::WriteAllLines((Join-Path $workDirectory 'compile.log'), [string[]]$build, $encoding)
        if ($buildExit -ne 0) { $build | Select-Object -Last 25 | Out-Host; throw 'Java 离线编译失败，未执行旧字节码。' }
        Write-Host 'Java 离线编译成功，未执行 Maven 现有业务测试。'
    }
    Set-Location $projectRoot
    $modulePaths = @('common/common-util', 'model', 'common/service-util', 'common/rabbit-util', 'server-gateway', 'service/service-account',
        'service-client/service-account-client', 'service-client/service-album-client', 'service-client/service-order-client',
        'service-client/service-user-client', 'service-client/service-search-client')
    $classPaths = [Collections.Generic.List[string]]::new()
    $projectArtifacts = @{}
    foreach ($module in $modulePaths) {
        $classes = Join-Path $projectRoot "tingshu-server/$module/target/classes"
        if (-not (Test-Path -LiteralPath $classes -PathType Container)) { throw "缺少编译目录：$module" }
        $classPaths.Add($classes)
        $projectArtifacts[($module -split '/')[-1]] = $true
    }
    if (-not $MavenRepository) {
        $MavenRepository = Join-Path $env:USERPROFILE '.m2/repository'
        $mavenRoot = Split-Path (Split-Path (Get-Command mvn -ErrorAction Stop).Source)
        foreach ($settingsPath in @((Join-Path $mavenRoot 'conf/settings.xml'), (Join-Path $env:USERPROFILE '.m2/settings.xml'))) {
            if (Test-Path -LiteralPath $settingsPath) {
                [xml]$settings = Get-Content -LiteralPath $settingsPath -Raw -Encoding UTF8
                $repositoryNode = $settings.SelectSingleNode('//*[local-name()="localRepository"]')
                if ($repositoryNode -and -not [string]::IsNullOrWhiteSpace($repositoryNode.InnerText)) {
                    $MavenRepository = $repositoryNode.InnerText.Replace('${user.home}', $env:USERPROFILE)
                }
            }
        }
    }
    $cachedByName = @{}
    if (Get-Command rg -ErrorAction SilentlyContinue) {
        $cachedJars = @(& rg --files --no-ignore -g '*.jar' $MavenRepository)
        if ($LASTEXITCODE -gt 1) { throw 'Maven 缓存目录无法读取。' }
    } else {
        $cachedJars = @(Get-ChildItem -LiteralPath $MavenRepository -Filter '*.jar' -Recurse -File | Select-Object -ExpandProperty FullName)
    }
    foreach ($jarPath in $cachedJars) {
        $name = [IO.Path]::GetFileName($jarPath)
        if (-not $cachedByName.ContainsKey($name)) { $cachedByName[$name] = $jarPath }
        elseif ($cachedByName[$name] -ne $jarPath) { throw "Maven 缓存存在重名依赖，需先明确来源：$name" }
    }
    $selectedArtifacts = @{}
    foreach ($module in @('server-gateway', 'service/service-account')) {
        $artifact = ($module -split '/')[-1]
        $jarPath = Join-Path $projectRoot "tingshu-server/$module/target/$artifact.jar"
        if (-not (Test-Path -LiteralPath $jarPath)) { throw "缺少既有运行依赖清单：$artifact.jar；本脚本不会下载或重新打包。" }
        $archive = [IO.Compression.ZipFile]::OpenRead($jarPath)
        try {
            foreach ($entry in $archive.Entries) {
                if ($entry.FullName -notlike 'BOOT-INF/lib/*.jar') { continue }
                $name = $entry.Name
                $artifactName = [regex]::Match($name, '^(.+)-\d.+\.jar$').Groups[1].Value
                if (-not $artifactName) { throw "无法识别依赖：$name" }
                if ($projectArtifacts.ContainsKey($artifactName)) { continue }
                if ($selectedArtifacts.ContainsKey($name)) { continue }
                if ($cachedByName.ContainsKey($name)) {
                    $classPaths.Add($cachedByName[$name])
                } else {
                    $dependencyDirectory = Join-Path $workDirectory 'existing-dependencies'
                    [void][IO.Directory]::CreateDirectory($dependencyDirectory)
                    $dependencyPath = Join-Path $dependencyDirectory ([IO.Path]::GetFileName($name))
                    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $dependencyPath)
                    $classPaths.Add($dependencyPath)
                    Write-Host "复用既有 JAR 中的依赖：$name"
                }
                $selectedArtifacts[$name] = $true
            }
        } finally { $archive.Dispose() }
    }
    $classpathValue = $classPaths -join ';'
    if ($classpathValue.Length -gt 28000) { throw '验证 classpath 超出当前 Windows 命令行预算，请使用较短的本机 Maven 仓库路径。' }
    [IO.File]::WriteAllText((Join-Path $workDirectory 'classpath.txt'), $classpathValue, $encoding)
    $javaSource = Join-Path $PSScriptRoot 'verification/LoggingVerification.java'
    $javaOutput = @(& (Join-Path $env:JAVA_HOME 'bin/java.exe') '-Dfile.encoding=UTF-8' '-classpath' $classpathValue $javaSource $projectRoot $workDirectory 2>&1)
    $javaExit = $LASTEXITCODE
    Write-RunOutput 'java-output.log' $javaOutput
    $outcomes.Add([pscustomobject]@{Suite='Java logging';ExitCode=$javaExit;Report='java-results.json'})
    $shellPath = (Get-Process -Id $PID).Path
    $searchOutput = @(& $shellPath -NoProfile -File (Join-Path $PSScriptRoot 'verification/Verify-LogSearch.ps1') -WorkDirectory $workDirectory 2>&1)
    $searchExit = $LASTEXITCODE
    Write-RunOutput 'search-output.log' $searchOutput
    $outcomes.Add([pscustomobject]@{Suite='PowerShell log search';ExitCode=$searchExit;Report='search-results.json'})
    $legacyShell = Join-Path $env:WINDIR 'System32/WindowsPowerShell/v1.0/powershell.exe'
    if ($PSVersionTable.PSVersion.Major -gt 5 -and (Test-Path -LiteralPath $legacyShell)) {
        $legacyDirectory = Join-Path $workDirectory 'windows-powershell'
        [void][IO.Directory]::CreateDirectory($legacyDirectory)
        $legacyOutput = @(& $legacyShell -NoProfile -File (Join-Path $PSScriptRoot 'verification/Verify-LogSearch.ps1') -WorkDirectory $legacyDirectory 2>&1)
        $legacyExit = $LASTEXITCODE
        Write-RunOutput 'windows-powershell-output.log' $legacyOutput
        $outcomes.Add([pscustomobject]@{Suite='Windows PowerShell log search';ExitCode=$legacyExit;Report='windows-powershell/search-results.json'})
    }
    $nodeOutput = @(& node --test --test-reporter=tap (Join-Path $projectRoot 'frontend/verification/logging-errors.test.mjs') 2>&1)
    $nodeExit = $LASTEXITCODE
    Write-RunOutput 'frontend-results.tap' $nodeOutput
    $outcomes.Add([pscustomobject]@{Suite='Frontend errors';ExitCode=$nodeExit;Report='frontend-results.tap'})
    $report = [ordered]@{Timestamp=[datetimeoffset]::Now.ToString('o');Directory=$workDirectory;Suites=@($outcomes);FailedSuites=@($outcomes | Where-Object ExitCode -ne 0).Count}
    $json = ConvertTo-Json -InputObject $report -Depth 6
    [IO.File]::WriteAllText((Join-Path $workDirectory 'summary.json'), $json, $encoding)
    [IO.File]::WriteAllText((Join-Path $outputRoot 'latest.json'), $json, $encoding)
    Write-Host "验证证据：$workDirectory"
} finally {
    Set-Location $previousDirectory
    $env:JAVA_HOME = $previousJavaHome
    $env:Path = $previousPath
}
if (@($outcomes | Where-Object ExitCode -ne 0).Count -gt 0) { exit 1 }
