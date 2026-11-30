param([int]$Port=8080, [string]$Token='', [int]$RejectEvery=0, [int]$DropResponseEvery=0, [switch]$Decrypt)
# TEST_ONLY Phase 10 lab ingest endpoint on this laptop. Not the deployed MRBEAN backend (I3 OPEN).
$ErrorActionPreference='Stop'
. "$PSScriptRoot\env.ps1"
Push-Location $repoRoot
try {
    if(-not (Test-Path -LiteralPath '.tooling\lab-authority\ingest-private.der')) { & .\scripts\lab-authority.ps1 initialize }
    & .\gradlew.bat --no-daemon :engine:compileDebugJavaWithJavac
    if($LASTEXITCODE -ne 0) { throw 'Engine compilation failed' }
    $classDirectory=Join-Path $repoRoot 'engine\build\intermediates\javac\debug\compileDebugJavaWithJavac\classes'
    $toolDirectory=Join-Path $repoRoot '.tooling\lab-tool'
    New-Item -ItemType Directory -Force -Path $toolDirectory | Out-Null
    & "$env:JAVA_HOME\bin\javac.exe" -cp $classDirectory -d $toolDirectory tools\LabIngestServer.java
    if($LASTEXITCODE -ne 0) { throw 'Lab ingest server compilation failed' }
    $arguments=@('-cp',"$classDirectory;$toolDirectory",'LabIngestServer',$repoRoot,'--port',$Port)
    if($Token) { $arguments+=@('--token',$Token) }
    if($RejectEvery -gt 0) { $arguments+=@('--reject-every',$RejectEvery) }
    if($DropResponseEvery -gt 0) { $arguments+=@('--drop-response-every',$DropResponseEvery) }
    if($Decrypt) { $arguments+=@('--decrypt') }
    Write-Host 'Laptop LAN addresses (use one in the phone URL http://ADDRESS:PORT/mrbean):'
    Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' } | ForEach-Object { Write-Host "  $($_.IPAddress) ($($_.InterfaceAlias))" }
    & "$env:JAVA_HOME\bin\java.exe" @arguments
} finally { Pop-Location }
