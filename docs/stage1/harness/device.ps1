# Stage 1 phone check: throw-away app org.mrbean.stage1 -> USB (adb reverse) -> isolated server + mongod.
param([string]$Run)
$ErrorActionPreference='Continue'
$w='F:\projects\capstone\mrbean\_stage1_verify'; . "$w\env-engine.ps1"
$H="$w\repo\mesh_engine"
Set-Location $H
cmd /c ".\gradlew.bat --no-daemon :harness:assembleDebug :harness:assembleDebugAndroidTest > $Run\device-build.log 2>&1"
if($LASTEXITCODE -ne 0){ throw 'build failed' }
$pkg='org.mrbean.stage1'
adb install -t harness\build\outputs\apk\debug\harness-debug.apk
adb install -t harness\build\outputs\apk\androidTest\debug\harness-debug-androidTest.apk
foreach($p in 'ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','BLUETOOTH_SCAN','BLUETOOTH_CONNECT','BLUETOOTH_ADVERTISE','NEARBY_WIFI_DEVICES','POST_NOTIFICATIONS'){ adb shell pm grant $pkg "android.permission.$p" 2>$null }
$token=[guid]::NewGuid().ToString('N'); $adminPw="T-$([guid]::NewGuid())"
$env:MONGODB_URI='mongodb://127.0.0.1:27018/mrbean_stage1_device'; $env:PORT='8090'; $env:BIND_ADDRESS='127.0.0.1'
$env:JWT_SECRET=[guid]::NewGuid().ToString()+[guid]::NewGuid(); $env:MRBEAN_KEY_DIR="$Run\keys"; $env:MRBEAN_UPLOAD_TOKEN=$token
$env:MRBEAN_PUBLIC_URL='http://127.0.0.1:8090/mrbean'; $env:MRBEAN_ADMIN_EMAIL='admin@stage1.test'; $env:MRBEAN_ADMIN_PHONE='+910000000001'; $env:MRBEAN_ADMIN_PASSWORD=$adminPw; $env:MRBEAN_ADMIN_NAME='Stage1 Admin'
New-Item -ItemType Directory -Force "$Run\mongo-device" | Out-Null
$mongo=Start-Process 'F:\programs\mongodb\7.0.14\bin\mongod.exe' -PassThru -WindowStyle Hidden -ArgumentList "--dbpath $Run\mongo-device --port 27018 --bind_ip 127.0.0.1 --logpath $Run\mongod-device.log"
$jar="$w\repo\online-backend\target\mrbean-backend-0.0.1-SNAPSHOT.jar"
function Start-Backend($n){ $p=Start-Process "$env:JAVA_HOME\bin\java.exe" -PassThru -WindowStyle Hidden -ArgumentList "-jar `"$jar`"" -RedirectStandardOutput "$Run\device-server-$n.log" -RedirectStandardError "$Run\device-server-$n.err"
  for($i=0;$i -lt 90;$i++){ Start-Sleep 1; if(Get-NetTCPConnection -LocalPort 8090 -State Listen -EA SilentlyContinue){ Start-Sleep 3; return $p } }; throw 'server did not start' }
function Invoke-Phase($name){ "---- phase $name"
  adb shell am instrument -w -r -e class org.mrbean.harness.Stage1DeviceTest -e phase $name -e url http://127.0.0.1:8090/mrbean -e token $token "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | Tee-Object "$Run\device-$name.txt" | Select-String '^(before-start|after-sos|offline-after|stopped)|^OK|FAILURES|AssertionError|^Time|INSTRUMENTATION_STATUS: stack|shortMsg' | ForEach-Object Line
  "last wait status: " + (Select-String "$Run\device-$name.txt" -Pattern '^waiting-upload' | Select-Object -Last 1).Line }
function Get-Api($path){ $login=Invoke-RestMethod -Method Post http://127.0.0.1:8090/api/auth/login -ContentType application/json -Body (@{identifier='admin@stage1.test';password=$adminPw}|ConvertTo-Json); (Invoke-RestMethod "http://127.0.0.1:8090/api/rescuer/$path" -Headers @{Authorization="Bearer $($login.data.token)"}).data }
$server=$null
try {
  adb reverse tcp:8090 tcp:8090
  $server=Start-Backend 1
  Invoke-Phase online
  "server stats: $((Get-Api stats)|ConvertTo-Json -Compress)"
  Stop-Process -Id $server.Id -Confirm:$false; Start-Sleep 2
  Invoke-Phase offline
  $server=Start-Backend 2
  Invoke-Phase recover
  "server stats: $((Get-Api stats)|ConvertTo-Json -Compress)"
  # Location presence only; coordinates are not printed.
  Get-Api survivors | ForEach-Object { "survivor battery=$($_.batteryPercent) charging=$($_.charging) locationState=$($_.locationState) hasFix=$($null -ne $_.latitude) accuracyM=$($_.accuracyMeters) sosTotal=$($_.sosTotal) observations=$($_.observationCount) lastSequence=$($_.lastSequence)" }
  "SOS events on server: $(@(Get-Api sos).Count)"
} finally {
  adb reverse --remove tcp:8090
  if($server){ Stop-Process -Id $server.Id -Confirm:$false -EA SilentlyContinue }
  Stop-Process -Id $mongo.Id -Confirm:$false
  adb uninstall "$pkg.test"; adb uninstall $pkg
}
