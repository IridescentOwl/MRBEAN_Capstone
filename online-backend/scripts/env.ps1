# Selects a JDK 17+ for the backend build. Uses JAVA_HOME when it already points at JDK 17+, otherwise the mesh engine's
# project-local JDK (mesh_engine\.tooling\zulu17...). Usage from online-backend:  . .\scripts\env.ps1
param([string]$Engine = '')
$ErrorActionPreference = 'Stop'
$backendRoot = Split-Path -Parent $PSScriptRoot
if (-not $Engine) {
    $candidates = @((Join-Path $backendRoot '..\mesh_engine'), 'F:\projects\capstone\mrbean\mesh_engine')
    # Needs an engine with the integration API (E1) and its local toolchain; a stale copy without them is skipped.
    $Engine = $candidates | Where-Object { (Test-Path -LiteralPath (Join-Path $_ 'engine\src\main\java\org\mrbean\engine\MeshApi.java')) -and (Test-Path -LiteralPath (Join-Path $_ '.tooling')) } | Select-Object -First 1
}
$script:engineRoot = if ($Engine) { (Resolve-Path -LiteralPath $Engine).Path } else { $null }
function Test-Jdk17([string]$homeDir) {
    if (-not $homeDir -or -not (Test-Path -LiteralPath (Join-Path $homeDir 'bin\java.exe'))) { return $false }
    $release = Join-Path $homeDir 'release'
    if (-not (Test-Path -LiteralPath $release)) { return $false }
    $line = Select-String -LiteralPath $release -Pattern '^JAVA_VERSION="(\d+)' | Select-Object -First 1
    return $line -and [int]$line.Matches[0].Groups[1].Value -ge 17
}
if (-not (Test-Jdk17 $env:JAVA_HOME)) {
    $jdk = $null
    if ($script:engineRoot) { $jdk = Get-ChildItem -Directory -LiteralPath (Join-Path $script:engineRoot '.tooling') -ErrorAction SilentlyContinue | Where-Object { Test-Jdk17 $_.FullName } | Select-Object -First 1 }
    if (-not $jdk) { throw 'No JDK 17+ found. Set JAVA_HOME to a JDK 17 or newer.' }
    $env:JAVA_HOME = $jdk.FullName
}
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
# Keep build caches off C: (owner's C: drive is full): Maven repository and the test-only embedded MongoDB
# download live in the git-ignored .tooling folder of this project.
$tooling = Join-Path $backendRoot '.tooling'
$env:MAVEN_ARGS = "-Dmaven.repo.local=$(Join-Path $tooling 'm2')"
$env:EMBEDDED_MONGO_ARTIFACTS = Join-Path $tooling 'embedmongo'
# The Maven wrapper's own Maven download (otherwise ~/.m2/wrapper).
$env:MAVEN_USER_HOME = Join-Path $tooling 'm2home'
# This Windows host stalls on Java's default network address selection (same workaround as the engine build).
if ($env:JAVA_TOOL_OPTIONS -notlike '*java.net.preferIPv4Stack*') { $env:JAVA_TOOL_OPTIONS = "$env:JAVA_TOOL_OPTIONS -Djava.net.preferIPv4Stack=true".Trim() }
Write-Host "JAVA_HOME=$env:JAVA_HOME  engine=$script:engineRoot"
