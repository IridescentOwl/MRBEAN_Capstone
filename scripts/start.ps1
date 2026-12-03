# Starts MongoDB (if needed) and the MRBEAN server in the background, with the settings in online-backend\.env.
# The address given to phones is worked out now, so a changed laptop IP needs no .env edit.
#   .\scripts\start.ps1              phones reach the laptop over Wi-Fi
#   .\scripts\start.ps1 -Usb         phones reach it over the USB cable (adb reverse); no Wi-Fi or firewall needed
# Stop with .\scripts\stop.ps1. See docs\RUNNING.md.
param(
    [switch]$Usb,
    [switch]$Rebuild,
    [string]$Address = '',
    [string]$EnvFile = '',
    [string]$Mongod = 'F:\programs\mongodb\7.0.14\bin\mongod.exe',
    [string]$MongoData = 'F:\programs\mongodb\data'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root 'online-backend'
$state = Join-Path $PSScriptRoot '.run'
New-Item -ItemType Directory -Force $state | Out-Null
if (-not $EnvFile) { $EnvFile = Join-Path $backend '.env' }
if (-not (Test-Path -LiteralPath $EnvFile)) { throw "Missing $EnvFile. Copy online-backend\.env.example to .env and fill it in." }

foreach ($line in Get-Content -LiteralPath $EnvFile) {
    if ($line -match '^\s*#' -or $line -notmatch '=') { continue }
    $name, $value = $line -split '=', 2
    Set-Item -Path "env:$($name.Trim())" -Value $value.Trim()
}
foreach ($required in 'JWT_SECRET', 'MRBEAN_KEY_DIR', 'MRBEAN_UPLOAD_TOKEN') {
    if (-not [Environment]::GetEnvironmentVariable($required)) { throw "$required is empty in $EnvFile" }
}
if (-not (Test-Path -LiteralPath (Join-Path $env:MRBEAN_KEY_DIR 'recipient-private.der'))) { throw "No server keys in MRBEAN_KEY_DIR ($env:MRBEAN_KEY_DIR)" }
$port = if ($env:PORT) { [int]$env:PORT } else { 8080 }
function Test-Listening([int]$p) { [bool](Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue) }
if (Test-Listening $port) { throw "Port $port is already in use. Run .\scripts\stop.ps1, or close the other server." }

# MongoDB: only started here when the URI is local and nothing is listening on its port.
if ($env:MONGODB_URI -match '^mongodb://(localhost|127\.0\.0\.1)(:(\d+))?(/|$)') {
    $mongoPort = if ($Matches[3]) { [int]$Matches[3] } else { 27017 }
    if (Test-Listening $mongoPort) { "MongoDB already running on port $mongoPort" }
    else {
        if (-not (Test-Path -LiteralPath $Mongod)) { throw "mongod not found at $Mongod (pass -Mongod)" }
        New-Item -ItemType Directory -Force $MongoData | Out-Null
        $mongo = Start-Process $Mongod -PassThru -WindowStyle Hidden -ArgumentList "--dbpath `"$MongoData`" --port $mongoPort --bind_ip 127.0.0.1 --logpath `"$state\mongod.log`" --logappend"
        Set-Content (Join-Path $state 'mongod.pid') $mongo.Id
        for ($i = 0; $i -lt 60 -and -not (Test-Listening $mongoPort); $i++) { Start-Sleep 1 }
        if (-not (Test-Listening $mongoPort)) { throw "MongoDB did not start; see $state\mongod.log" }
        "MongoDB started on 127.0.0.1:$mongoPort"
    }
}

. (Join-Path $backend 'scripts\env.ps1')
$jar = Join-Path $backend 'target\mrbean-backend-0.0.1-SNAPSHOT.jar'
if ($Rebuild -or -not (Test-Path -LiteralPath $jar)) {
    'Building the server...'
    Push-Location $backend
    try {
        cmd /c ".\mvnw.cmd -B -q -DskipTests package > `"$state\server-build.log`" 2>&1"
        if ($LASTEXITCODE -ne 0) { Get-Content "$state\server-build.log" -Tail 30; throw 'Server build failed' }
    } finally { Pop-Location }
}

if ($Usb) {
    $Address = '127.0.0.1'
} elseif (-not $Address) {
    $candidates = @(Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
        $_.IPAddress -notmatch '^(127|169\.254)\.' -and $_.InterfaceAlias -notmatch 'WARP|vEthernet|Loopback|VirtualBox|VMware'
    })
    $best = @($candidates | Where-Object { $_.InterfaceAlias -match 'Wi-?Fi|WLAN' }) + $candidates | Select-Object -First 1
    if (-not $best) { throw 'No network address found. Connect to Wi-Fi, pass -Address, or use -Usb.' }
    $Address = $best.IPAddress
}
$env:MRBEAN_PUBLIC_URL = "http://${Address}:$port/mrbean"

$server = Start-Process "$env:JAVA_HOME\bin\java.exe" -PassThru -WindowStyle Hidden -WorkingDirectory $backend `
    -ArgumentList "-jar `"$jar`"" -RedirectStandardOutput "$state\server.log" -RedirectStandardError "$state\server.err"
Set-Content (Join-Path $state 'server.pid') $server.Id
for ($i = 0; $i -lt 120 -and -not (Test-Listening $port); $i++) {
    if ($server.HasExited) { break }
    Start-Sleep 1
}
if (-not (Test-Listening $port)) { Get-Content "$state\server.log" -Tail 30; throw "Server did not start; see $state\server.log" }

if ($Usb) {
    $ErrorActionPreference = 'Continue'
    $serials = @(adb devices | Select-String '^(\S+)\s+device$' | ForEach-Object { $_.Matches[0].Groups[1].Value })
    if (-not $serials) { Write-Warning 'No phone on USB. Plug one in and run start.ps1 -Usb again after stop.ps1.' }
    foreach ($s in $serials) {
        adb -s $s reverse "tcp:$port" "tcp:$port" | Out-Null
        if ($LASTEXITCODE -eq 0) { "USB forwarding set for $s" } else { Write-Warning "USB forwarding failed for $s" }
    }
}

''
"Server is running. In the app, tap 'Server' on the login screen and enter:"
"    http://${Address}:$port"
if (-not $Usb) {
    "If a phone cannot reach it: same Wi-Fi? Windows firewall open for TCP ${port}? Otherwise use -Usb."
}
"Log: $state\server.log"
