# Rebuilds the mesh engine's pure-Java core (engine change E8) and the app-side client (mesh_engine/client) and
# installs both into this project's local Maven repository (engine-lib/). The server verifies, decrypts and signs
# with the engine's exact code; the client jar is used only by tests (the phone's AccountManager against this server).
# Run after every engine change:  .\scripts\update-engine-core.ps1 [-Engine F:\path\to\mesh_engine]
param([string]$Engine = '')
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\env.ps1" -Engine $Engine
if (-not $script:engineRoot) { throw 'Mesh engine checkout not found; pass -Engine.' }
$backendRoot = Split-Path -Parent $PSScriptRoot
$log = Join-Path $env:TEMP 'mrbean-engine-core.txt'
# Separate process: the engine's env.ps1 changes JAVA_TOOL_OPTIONS (user.home) which must not leak into Maven.
$engineBuild = "Set-Location -LiteralPath '$($script:engineRoot)'; . .\scripts\env.ps1; cmd /c '.\gradlew.bat --no-daemon :engine:engineCoreJar :client:jar > `"$log`" 2>&1'; exit `$LASTEXITCODE"
powershell -NoProfile -ExecutionPolicy Bypass -Command $engineBuild
if ($LASTEXITCODE -ne 0) { Get-Content $log -Tail 30; throw 'engineCoreJar failed' }
$jar = Join-Path $script:engineRoot 'engine\build\core\mrbean-engine-core.jar'
Push-Location $backendRoot
try {
    cmd /c ".\mvnw.cmd -q install:install-file -Dfile=`"$jar`" -DgroupId=org.mrbean -DartifactId=mrbean-engine-core -Dversion=0.11.1 -Dpackaging=jar -DlocalRepositoryPath=engine-lib > `"$log`" 2>&1"
    if ($LASTEXITCODE -ne 0) { Get-Content $log -Tail 30; throw 'install-file failed' }
    $client = Join-Path $script:engineRoot 'client/build/libs/mrbean-client.jar'
    cmd /c ".\mvnw.cmd -q install:install-file -Dfile=`"$client`" -DgroupId=org.mrbean -DartifactId=mrbean-client -Dversion=0.11.1 -Dpackaging=jar -DlocalRepositoryPath=engine-lib > `"$log`" 2>&1"
    if ($LASTEXITCODE -ne 0) { Get-Content $log -Tail 30; throw 'install-file (client) failed' }
    Get-ChildItem -Recurse -Filter _remote.repositories -LiteralPath (Join-Path $backendRoot 'engine-lib') | Remove-Item -Force
    # Maven copies file-repository artifacts into ~/.m2 once and never re-reads the same version: drop that copy.
    $cached = Join-Path $backendRoot '.tooling\m2\org\mrbean'
    if (Test-Path -LiteralPath $cached) { Remove-Item -Recurse -Force -LiteralPath $cached }
    $hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $jar).Hash.ToLower()
    Set-Content -Encoding utf8 -LiteralPath (Join-Path $backendRoot 'engine-lib\SOURCE.txt') -Value "mrbean-engine-core and mrbean-client 0.11.1 built from $($script:engineRoot) on $(Get-Date -Format s)`nengine-core sha256=$hash`nclient sha256=$((Get-FileHash -Algorithm SHA256 -LiteralPath $client).Hash.ToLower())"
    Write-Host "Installed engine core $hash into engine-lib/"
} finally { Pop-Location }
