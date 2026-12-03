# Installs the app on every phone connected by USB (or only -Serial).
#   .\scripts\install.ps1            install the APK already built
#   .\scripts\install.ps1 -Build     build the APK first
#   .\scripts\install.ps1 -Engine    rebuild the engine library from mesh_engine, then the APK
# It never uninstalls anything. It stops the old test harness on each phone (data kept), because two mesh engines on
# one phone compete for Bluetooth; -KeepHarness leaves it running.
param(
    [switch]$Build,
    [switch]$Engine,
    [switch]$KeepHarness,
    [string[]]$Serial = @(),
    [string]$Flutter = '',
    [string]$EngineTooling = 'F:\projects\capstone\mrbean\mesh_engine\.tooling'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$app = Join-Path $root 'Frontend'
$apk = Join-Path $app 'build\app\outputs\flutter-apk\app-debug.apk'
$package = 'com.example.mrbean_disaster_management'

if ($Engine) {
    $jdk = Get-ChildItem -Directory -LiteralPath $EngineTooling -Filter 'zulu*' | Select-Object -First 1
    if (-not $jdk) { throw "No JDK under $EngineTooling (pass -EngineTooling)" }
    $env:JAVA_HOME = $jdk.FullName
    $env:ANDROID_HOME = Join-Path $EngineTooling 'sdk'
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
    $env:ANDROID_USER_HOME = Join-Path $EngineTooling 'android-user'
    $env:JAVA_TOOL_OPTIONS = '-Djava.net.preferIPv4Stack=true'
    $savedGradle = $env:GRADLE_USER_HOME
    $env:GRADLE_USER_HOME = Join-Path $EngineTooling 'gradle-user-home'
    Push-Location (Join-Path $root 'mesh_engine')
    try {
        'Building the engine library...'
        cmd /c ".\gradlew.bat --no-daemon -q :engine:assembleRelease :client:jar 2>&1"
        if ($LASTEXITCODE -ne 0) { throw 'Engine build failed' }
        $main = Join-Path $app 'android\app'
        Copy-Item -Force 'engine\build\outputs\aar\engine-release.aar' (Join-Path $main 'libs\mrbean-engine.aar')
        Copy-Item -Force 'client\build\libs\mrbean-client.jar' (Join-Path $main 'libs\mrbean-client.jar')
        # Public keys only.
        foreach ($name in 'issuer-public.der', 'recipient-public.der', 'ingest-public.der') {
            Copy-Item -Force "harness\src\debug\assets\lab\$name" (Join-Path $main "src\main\assets\lab\$name")
        }
    } finally { Pop-Location; $env:GRADLE_USER_HOME = $savedGradle }
    $Build = $true
}

if ($Build -or -not (Test-Path -LiteralPath $apk)) {
    if (-not $Flutter) {
        $found = Get-Command flutter -ErrorAction SilentlyContinue
        $Flutter = if ($found) { $found.Source } else { 'F:\programs\flutter\bin\flutter.bat' }
    }
    if (-not (Test-Path -LiteralPath $Flutter)) { throw 'Flutter not found; pass -Flutter <path to flutter.bat>' }
    # Keep caches off a small C: drive when this machine has the F: cache folder.
    if (Test-Path 'F:\programs\flutter-cache') {
        if (-not $env:PUB_CACHE) { $env:PUB_CACHE = 'F:\programs\flutter-cache\pub' }
        $env:GRADLE_USER_HOME = 'F:\programs\flutter-cache\gradle'
    }
    $env:JAVA_TOOL_OPTIONS = '-Djava.net.preferIPv4Stack=true'
    Push-Location $app
    try {
        'Building the app (several minutes the first time)...'
        cmd /c "`"$Flutter`" build apk --debug 2>&1"
        if ($LASTEXITCODE -ne 0) { throw 'App build failed. If it was a network error, run the script again.' }
    } finally { Pop-Location }
}

$ErrorActionPreference = 'Continue'
if (-not $Serial) { $Serial = @(adb devices | Select-String '^(\S+)\s+device$' | ForEach-Object { $_.Matches[0].Groups[1].Value }) }
if (-not $Serial) { throw 'No phone found. Plug it in, enable USB debugging and accept the prompt.' }
$failed = 0
foreach ($s in $Serial) {
    $model = adb -s $s shell getprop ro.product.model
    if (-not $KeepHarness) { adb -s $s shell am force-stop org.mrbean.harness }
    $output = (cmd /c "adb -s $s install -r -t `"$apk`" 2>&1") -join "`n"
    if ($output -match 'Success') { "$model ($s): installed" }
    else {
        $failed++
        if ($output -match 'UPDATE_INCOMPATIBLE') {
            Write-Warning "$model ($s): an app signed with another key is installed. Uninstalling it erases its data; if that is fine: adb -s $s uninstall $package"
        } else { Write-Warning "$model ($s): install failed`n$output" }
    }
}
if ($failed) { exit 1 }
