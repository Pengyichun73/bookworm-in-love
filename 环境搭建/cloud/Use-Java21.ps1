param([string]$JavaHome = $env:BOOKWORM_JAVA_HOME)

$ErrorActionPreference = 'Stop'
if (-not $JavaHome) {
    $candidates = @($env:JAVA_HOME, 'G:\JDK\JDK21\zulu21.48.17-ca-jdk21.0.10-win_x64')
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path -LiteralPath (Join-Path $candidate 'release'))) {
            if ((Get-Content -LiteralPath (Join-Path $candidate 'release') -Raw) -match 'JAVA_VERSION="21\.') {
                $JavaHome = $candidate
                break
            }
        }
    }
}
if (-not $JavaHome -or -not (Test-Path -LiteralPath (Join-Path $JavaHome 'bin/javac.exe'))) {
    throw '未找到 JDK 21，请设置 BOOKWORM_JAVA_HOME 或传入 -JavaHome。'
}
if ((Get-Content -LiteralPath (Join-Path $JavaHome 'release') -Raw) -notmatch 'JAVA_VERSION="21\.') {
    throw '所选 JAVA_HOME 不是 JDK 21。'
}
$env:JAVA_HOME = [System.IO.Path]::GetFullPath($JavaHome)
$env:Path = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:Path
Write-Output "当前会话使用 JDK 21：$env:JAVA_HOME"
