# Stops what start.ps1 started. MongoDB is left running unless -IncludeMongo is given.
param([switch]$IncludeMongo)
$ErrorActionPreference = 'Continue'
$state = Join-Path $PSScriptRoot '.run'
function Stop-Recorded([string]$file, [string]$processName, [string]$label) {
    $path = Join-Path $state $file
    if (-not (Test-Path -LiteralPath $path)) { "${label}: not started by start.ps1"; return }
    # The name check keeps a reused process id from killing something else.
    $process = Get-Process -Id ([int](Get-Content -LiteralPath $path)) -ErrorAction SilentlyContinue
    if ($process -and $process.ProcessName -eq $processName) { Stop-Process -Id $process.Id -Confirm:$false; "${label}: stopped" }
    else { "${label}: was not running" }
    Remove-Item -LiteralPath $path
}
Stop-Recorded 'server.pid' 'java' 'Server'
if ($IncludeMongo) { Stop-Recorded 'mongod.pid' 'mongod' 'MongoDB' }
if (Get-Command adb -ErrorAction SilentlyContinue) {
    adb devices | Select-String '^(\S+)\s+device$' | ForEach-Object { adb -s $_.Matches[0].Groups[1].Value reverse --remove-all | Out-Null }
}
