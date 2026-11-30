# Gives an account a role (RESCUER, SURVIVOR or ADMIN) using the bootstrap admin from .env.
# Usage:  .\scripts\set-role.ps1 -Email rescuer@example.com [-Role RESCUER] [-Server http://127.0.0.1:8080]
# The phone then presses "Refresh role from server" (debug app) / calls refresh() to get or lose offline access.
param([Parameter(Mandatory = $true)][string]$Email, [ValidateSet('RESCUER', 'SURVIVOR', 'ADMIN')][string]$Role = 'RESCUER', [string]$Server = 'http://127.0.0.1:8080')
$ErrorActionPreference = 'Stop'
$cfg = @{}
foreach ($line in Get-Content -LiteralPath (Join-Path (Split-Path -Parent $PSScriptRoot) '.env')) {
    if ($line -match '^\s*#' -or $line -notmatch '=') { continue }
    $name, $value = $line -split '=', 2
    $cfg[$name.Trim()] = $value.Trim()
}
$login = Invoke-RestMethod -Method Post -Uri "$Server/api/auth/login" -ContentType 'application/json' -Body (@{ identifier = $cfg['MRBEAN_ADMIN_EMAIL']; password = $cfg['MRBEAN_ADMIN_PASSWORD'] } | ConvertTo-Json)
$headers = @{ Authorization = "Bearer $($login.data.token)" }
$user = (Invoke-RestMethod -Uri "$Server/api/admin/users" -Headers $headers).data | Where-Object { $_.email -eq $Email.Trim().ToLower() }
if (-not $user) { throw "No account with email $Email (register it from the phone first)." }
$result = Invoke-RestMethod -Method Put -Uri "$Server/api/admin/users/$($user.id)/role" -Headers $headers -ContentType 'application/json' -Body (@{ role = $Role } | ConvertTo-Json)
Write-Host "$($result.data.email) is now $($result.data.role). On that phone press 'Refresh role from server'."
