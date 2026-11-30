# Integration: builds the mesh engine AAR and the on-phone account manager jar, and copies them plus the PUBLIC
# trust assets into the Flutter app's Android project (system-architecture.md section 2).
# Usage:  .\scripts\export-for-flutter.ps1 [-Frontend F:\path\to\MRBEAN_Capstone\Frontend]
# Never copies private keys: only lab/issuer-public.der, recipient-public.der, ingest-public.der.
param([string]$Frontend = '')
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\env.ps1"
if (-not $Frontend) { $Frontend = Join-Path (Split-Path -Parent $repoRoot) 'Repo\MRBEAN_Capstone\Frontend' }
$app = Join-Path $Frontend 'android\app'
if (-not (Test-Path -LiteralPath (Join-Path $app 'build.gradle.kts'))) { throw "Flutter Android app not found at $app (pass -Frontend)" }
Push-Location $repoRoot
try {
    $log = Join-Path $env:TEMP 'mrbean-export-flutter.txt'
    cmd /c ".\gradlew.bat --no-daemon :engine:assembleRelease :client:jar > `"$log`" 2>&1"
    if ($LASTEXITCODE -ne 0) { Get-Content $log -Tail 30; throw 'Engine/client build failed' }
    $libs = Join-Path $app 'libs'
    $assets = Join-Path $app 'src\main\assets\lab'
    New-Item -ItemType Directory -Force -Path $libs, $assets | Out-Null
    Copy-Item -Force -LiteralPath 'engine\build\outputs\aar\engine-release.aar' -Destination (Join-Path $libs 'mrbean-engine.aar')
    Copy-Item -Force -LiteralPath 'client\build\libs\mrbean-client.jar' -Destination (Join-Path $libs 'mrbean-client.jar')
    foreach ($name in 'issuer-public.der', 'recipient-public.der', 'ingest-public.der') {
        Copy-Item -Force -LiteralPath (Join-Path 'harness\src\debug\assets\lab' $name) -Destination (Join-Path $assets $name)
    }
    if (Get-ChildItem -LiteralPath $assets -Filter '*private*') { throw 'A private key reached the app assets; remove it now.' }
    Get-ChildItem -LiteralPath $libs, $assets | ForEach-Object { "{0,-28} {1,9} bytes  sha256={2}" -f $_.Name, $_.Length, (Get-FileHash -Algorithm SHA256 -LiteralPath $_.FullName).Hash.ToLower().Substring(0, 16) }
} finally { Pop-Location }
