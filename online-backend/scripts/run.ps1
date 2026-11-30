# Starts the MRBEAN server with the settings in .env (see .env.example). Builds the jar first if needed.
# Usage from online-backend:  .\scripts\run.ps1 [-Rebuild]
param([switch]$Rebuild)
$ErrorActionPreference = 'Stop'
$backendRoot = Split-Path -Parent $PSScriptRoot
. "$PSScriptRoot\env.ps1"
$envFile = Join-Path $backendRoot '.env'
if (-not (Test-Path -LiteralPath $envFile)) { throw 'Missing .env: copy .env.example to .env and fill it in.' }
foreach ($line in Get-Content -LiteralPath $envFile) {
    if ($line -match '^\s*#' -or $line -notmatch '=') { continue }
    $name, $value = $line -split '=', 2
    Set-Item -Path "env:$($name.Trim())" -Value $value.Trim()
}
$jar = Join-Path $backendRoot 'target\mrbean-backend-0.0.1-SNAPSHOT.jar'
Push-Location $backendRoot
try {
    if ($Rebuild -or -not (Test-Path -LiteralPath $jar)) {
        cmd /c ".\mvnw.cmd -B -q -DskipTests package > `"$env:TEMP\mrbean-backend-build.txt`" 2>&1"
        if ($LASTEXITCODE -ne 0) { Get-Content "$env:TEMP\mrbean-backend-build.txt" -Tail 30; throw 'Build failed' }
    }
    Write-Host 'Laptop addresses phones can use (MRBEAN_PUBLIC_URL = http://ADDRESS:PORT/mrbean):'
    Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' } | ForEach-Object { Write-Host "  $($_.IPAddress) ($($_.InterfaceAlias))" }
    # Through cmd: Windows PowerShell 5.1 turns Java's "Picked up JAVA_TOOL_OPTIONS" stderr line into a terminating error.
    cmd /c "`"$env:JAVA_HOME\bin\java.exe`" -jar `"$jar`" 2>&1"
} finally { Pop-Location }
