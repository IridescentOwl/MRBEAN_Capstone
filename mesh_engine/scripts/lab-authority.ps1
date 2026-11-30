param([ValidateSet('initialize','issue')] [string]$Mode='initialize', [string]$DevicePublicKey, [string]$OutputGrant)
$ErrorActionPreference='Stop'
. "$PSScriptRoot\env.ps1"
Push-Location $repoRoot
try {
    & .\gradlew.bat --no-daemon :engine:compileDebugJavaWithJavac
    if($LASTEXITCODE -ne 0) { throw 'Engine compilation failed' }
    $classDirectory=Join-Path $repoRoot 'engine\build\intermediates\javac\debug\compileDebugJavaWithJavac\classes'
    $toolDirectory=Join-Path $repoRoot '.tooling\lab-tool'
    New-Item -ItemType Directory -Force -Path $toolDirectory | Out-Null
    & "$env:JAVA_HOME\bin\javac.exe" -cp $classDirectory -d $toolDirectory tools\LabAuthorityTool.java
    if($LASTEXITCODE -ne 0) { throw 'Lab tool compilation failed' }
    $arguments=@('-cp',"$classDirectory;$toolDirectory",'LabAuthorityTool',$Mode,$repoRoot)
    if($Mode -eq 'issue') {
        if(-not $DevicePublicKey -or -not $OutputGrant) { throw 'Supply -DevicePublicKey and -OutputGrant; use only a lab rescuer device public key' }
        $arguments+=@($DevicePublicKey,$OutputGrant)
    }
    & "$env:JAVA_HOME\bin\java.exe" @arguments
    if($LASTEXITCODE -ne 0) { throw 'Lab provisioning failed' }
} finally { Pop-Location }
