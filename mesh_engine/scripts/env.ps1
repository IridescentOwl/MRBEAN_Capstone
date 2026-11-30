$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$jdkFolder = Get-ChildItem -Directory -LiteralPath (Join-Path $repoRoot '.tooling') | Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'bin\java.exe') } | Select-Object -First 1
if (-not $jdkFolder) { throw 'Local JDK missing. Follow README toolchain setup.' }
$env:JAVA_HOME = $jdkFolder.FullName
$env:ANDROID_HOME = Join-Path $repoRoot '.tooling\sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:GRADLE_USER_HOME = Join-Path $repoRoot '.tooling\gradle-user-home'
$env:ANDROID_USER_HOME = Join-Path $repoRoot '.tooling\android-user'
$env:ANDROID_EMULATOR_HOME = $env:ANDROID_USER_HOME
$env:ANDROID_AVD_HOME = Join-Path $env:ANDROID_USER_HOME 'avd'
# This Windows host stalls on Java's default network address selection.
# Keep certificate verification enabled; prefer IPv4 for local build tools.
if ($env:JAVA_TOOL_OPTIONS -notlike '*java.net.preferIPv4Stack*') {
    $env:JAVA_TOOL_OPTIONS = "$env:JAVA_TOOL_OPTIONS -Djava.net.preferIPv4Stack=true".Trim()
}
if ($env:JAVA_TOOL_OPTIONS -notlike '*-Duser.home=*') {
    $javaUserDirectory = (Join-Path $repoRoot '.tooling\user-home').Replace('\','/')
    $env:JAVA_TOOL_OPTIONS += " `"-Duser.home=$javaUserDirectory`""
}
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\emulator;$env:Path"
