# Flutter toolchain for this app with EVERY cache on the F: drive (C: has no free space on the owner's machine).
# Usage from Frontend:  . .\scripts\flutter-env.ps1
# Override any location with the environment variables below before dot-sourcing.
$ErrorActionPreference = 'Stop'
$frontendRoot = Split-Path -Parent $PSScriptRoot
if (-not $env:MRBEAN_PROGRAMS) { $env:MRBEAN_PROGRAMS = 'F:\programs' }
if (-not $env:FLUTTER_ROOT) { $env:FLUTTER_ROOT = Join-Path $env:MRBEAN_PROGRAMS 'flutter' }
if (-not (Test-Path -LiteralPath (Join-Path $env:FLUTTER_ROOT 'bin\flutter.bat'))) { throw "Flutter not found at $env:FLUTTER_ROOT" }
$cache = Join-Path $env:MRBEAN_PROGRAMS 'flutter-cache'
$env:PUB_CACHE = Join-Path $cache 'pub'
$env:GRADLE_USER_HOME = Join-Path $cache 'gradle'
# Dart analysis server state (otherwise %LOCALAPPDATA%\.dartServer on C:).
$env:ANALYZER_STATE_LOCATION_OVERRIDE = Join-Path $cache 'dartServer'
# Mesh engine toolchain on F: (JDK 17, Android SDK with accepted licenses, adb keys already trusted by the test phones).
if (-not $env:MRBEAN_ENGINE) {
    $env:MRBEAN_ENGINE = @((Join-Path $frontendRoot '..\..\..\mesh_engine'), 'F:\projects\capstone\mrbean\mesh_engine') |
        Where-Object { Test-Path -LiteralPath (Join-Path $_ '.tooling\sdk') } | Select-Object -First 1
}
if (-not $env:MRBEAN_ENGINE) { throw 'Mesh engine toolchain not found; set MRBEAN_ENGINE.' }
$tooling = Join-Path (Resolve-Path -LiteralPath $env:MRBEAN_ENGINE).Path '.tooling'
$env:JAVA_HOME = (Get-ChildItem -Directory -LiteralPath $tooling | Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'bin\java.exe') } | Select-Object -First 1).FullName
$env:ANDROID_HOME = Join-Path $tooling 'sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:ANDROID_USER_HOME = Join-Path $tooling 'android-user'
foreach ($dir in $env:PUB_CACHE, $env:GRADLE_USER_HOME, $env:ANALYZER_STATE_LOCATION_OVERRIDE) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
$env:Path = "$env:FLUTTER_ROOT\bin;$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"
# Same IPv4 workaround as the engine build (this host stalls on Java's default address selection).
if ($env:JAVA_TOOL_OPTIONS -notlike '*java.net.preferIPv4Stack*') { $env:JAVA_TOOL_OPTIONS = "$env:JAVA_TOOL_OPTIONS -Djava.net.preferIPv4Stack=true".Trim() }
Write-Host "FLUTTER_ROOT=$env:FLUTTER_ROOT  PUB_CACHE=$env:PUB_CACHE  GRADLE_USER_HOME=$env:GRADLE_USER_HOME"
Write-Host "JAVA_HOME=$env:JAVA_HOME  ANDROID_HOME=$env:ANDROID_HOME"
