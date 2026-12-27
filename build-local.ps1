[CmdletBinding()]
param(
    [string]$ToolRoot = (Join-Path (Split-Path -Parent $PSScriptRoot) 'audio-kit'),
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$gradle = Join-Path $PSScriptRoot 'gradlew.bat'
if (Test-Path -LiteralPath (Join-Path $ToolRoot 'gradle-8.11.1\bin\gradle.bat')) {
    $env:JAVA_HOME = Join-Path $ToolRoot 'java17'
    $env:ANDROID_HOME = Join-Path $ToolRoot 'sdk'
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
    $env:ANDROID_USER_HOME = Join-Path $ToolRoot 'android-user'
    $env:GRADLE_USER_HOME = Join-Path $ToolRoot 'gradlehome'
    $env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:PATH"
    $env:TEMP = Join-Path $ToolRoot 'temp'
    $env:TMP = $env:TEMP
    $gradle = Join-Path $ToolRoot 'gradle-8.11.1\bin\gradle.bat'
}
Push-Location -LiteralPath $PSScriptRoot
try {
    $tasks = @('--no-daemon', '--console', 'plain', ':core:test', ':app:lintDebug', ':app:assembleDebug', ':app:assembleRelease')
    if ($Offline) { $tasks += '--offline' }
    & $gradle @tasks
    if ($LASTEXITCODE -ne 0) { throw 'Gradle failed' }
} finally {
    Pop-Location
}
