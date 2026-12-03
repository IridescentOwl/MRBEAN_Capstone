# Isolated lab server for phone tests: fresh database folder, random secrets, loopback only (use `adb reverse`).
# Needs the built backend jar and the lab keys that match the public keys in the app.
# Usage: .\lab-server.ps1 -Run <empty folder> -Keys <lab-authority folder> [-Stop]
param(
    [Parameter(Mandatory = $true)][string]$Run,
    [string]$Keys,
    [string]$Jar = (Join-Path $PSScriptRoot '..\..\online-backend\target\mrbean-backend-0.0.1-SNAPSHOT.jar'),
    [string]$Java = 'java',
    [string]$Mongod = 'F:\programs\mongodb\7.0.14\bin\mongod.exe',
    [switch]$Stop
)
$ErrorActionPreference = 'Stop'
if ($Stop) {
    Get-Content (Join-Path $Run 'pids.txt') | ForEach-Object { Stop-Process -Id $_ -Confirm:$false -ErrorAction SilentlyContinue }
    return
}
if (-not $Keys) { throw 'Pass -Keys' }
New-Item -ItemType Directory -Force (Join-Path $Run 'mongo') | Out-Null
$adminPassword = "T-$([guid]::NewGuid())"
$env:MONGODB_URI = 'mongodb://127.0.0.1:27018/mrbean_stage2_lab'
$env:PORT = '8090'; $env:BIND_ADDRESS = '127.0.0.1'
$env:JWT_SECRET = "$([guid]::NewGuid())$([guid]::NewGuid())"
$env:MRBEAN_KEY_DIR = $Keys
$env:MRBEAN_UPLOAD_TOKEN = [guid]::NewGuid().ToString('N')
$env:MRBEAN_PUBLIC_URL = 'http://127.0.0.1:8090/mrbean'
$env:MRBEAN_ADMIN_EMAIL = 'admin@lab.test'; $env:MRBEAN_ADMIN_PHONE = '+910000000001'
$env:MRBEAN_ADMIN_PASSWORD = $adminPassword; $env:MRBEAN_ADMIN_NAME = 'Lab Admin'
Set-Content -Encoding ascii (Join-Path $Run 'admin.txt') $adminPassword
$mongo = Start-Process $Mongod -PassThru -WindowStyle Hidden -ArgumentList "--dbpath `"$Run\mongo`" --port 27018 --bind_ip 127.0.0.1 --logpath `"$Run\mongod.log`""
$server = Start-Process $Java -PassThru -WindowStyle Hidden -ArgumentList "-jar `"$((Resolve-Path $Jar).Path)`"" -RedirectStandardOutput "$Run\server.log" -RedirectStandardError "$Run\server.err"
Set-Content (Join-Path $Run 'pids.txt') @($server.Id, $mongo.Id)
for ($i = 0; $i -lt 90; $i++) {
    Start-Sleep 1
    if (Get-NetTCPConnection -LocalPort 8090 -State Listen -ErrorAction SilentlyContinue) { 'server listening on 127.0.0.1:8090'; return }
}
throw "server did not start; see $Run\server.err"
