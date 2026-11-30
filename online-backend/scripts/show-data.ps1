# Prints what the server holds, as a rescuer sees it, for demos. Logs in with the bootstrap admin from .env
# (the password is never printed). Usage:  .\scripts\show-data.ps1 [-What survivors|sos|heatmap|stats|users|all]
param([ValidateSet('survivors', 'sos', 'heatmap', 'stats', 'users', 'all')][string]$What = 'all', [string]$Server = 'http://127.0.0.1:8080')
$ErrorActionPreference = 'Stop'
$cfg = @{}
foreach ($line in Get-Content -LiteralPath (Join-Path (Split-Path -Parent $PSScriptRoot) '.env')) {
    if ($line -match '^\s*#' -or $line -notmatch '=') { continue }
    $name, $value = $line -split '=', 2
    $cfg[$name.Trim()] = $value.Trim()
}
$login = Invoke-RestMethod -Method Post -Uri "$Server/api/auth/login" -ContentType 'application/json' -Body (@{ identifier = $cfg['MRBEAN_ADMIN_EMAIL']; password = $cfg['MRBEAN_ADMIN_PASSWORD'] } | ConvertTo-Json)
$headers = @{ Authorization = "Bearer $($login.data.token)" }
$paths = [ordered]@{ stats = '/api/rescuer/stats'; sos = '/api/rescuer/sos'; survivors = '/api/rescuer/survivors'; heatmap = '/api/rescuer/heatmap'; users = '/api/admin/users' }
foreach ($key in $paths.Keys) {
    if ($What -ne 'all' -and $What -ne $key) { continue }
    Write-Host "`n===== $key ($($paths[$key])) =====" -ForegroundColor Cyan
    (Invoke-RestMethod -Uri "$Server$($paths[$key])" -Headers $headers).data | ConvertTo-Json -Depth 8
}
