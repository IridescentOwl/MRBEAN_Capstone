$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\env.ps1"
Push-Location $repoRoot
try {
    & .\scripts\lab-authority.ps1 initialize
    & .\gradlew.bat --no-daemon :engine:testDebugUnitTest :harness:assembleDebug :harness:assembleDebugAndroidTest :harness:lintDebug
    if ($LASTEXITCODE -ne 0) { throw "Build/check failed: $LASTEXITCODE" }
    New-Item -ItemType Directory -Force -Path artifacts | Out-Null
    Copy-Item -LiteralPath 'harness\build\outputs\apk\debug\harness-debug.apk' -Destination 'artifacts\mrbean-foundations-debug.apk'
} finally { Pop-Location }
