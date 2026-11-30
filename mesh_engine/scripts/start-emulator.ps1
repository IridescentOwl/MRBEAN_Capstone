param([switch]$Software, [switch]$Headless)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\env.ps1"
if (-not (Test-Path -LiteralPath "$env:ANDROID_AVD_HOME\MRBEAN_API_35.ini")) { throw 'MRBEAN_API_35 AVD missing. Follow README.' }
$emulatorArguments = @('-avd','MRBEAN_API_35','-no-snapshot','-no-boot-anim','-gpu','swiftshader','-memory','1536','-no-metrics')
if ($Software) { $emulatorArguments += @('-accel','off'); $env:ANDROID_I_WANT_MY_TCG = 'yes' }
if ($Headless) { $emulatorArguments += '-no-window' }
Start-Process -FilePath "$env:ANDROID_HOME\emulator\emulator.exe" -ArgumentList $emulatorArguments -WindowStyle Hidden -RedirectStandardOutput "$repoRoot\docs\evidence\phase-00-emulator-stdout.txt" -RedirectStandardError "$repoRoot\docs\evidence\phase-00-emulator-stderr.txt"
Write-Output 'Emulator process launched; this does not confirm boot. Check adb devices and sys.boot_completed before installation. Software mode failed on the initial host; use a working accelerator or physical phone if it exits.'
