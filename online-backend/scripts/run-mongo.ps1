# Starts the local MongoDB 7.0.14 for the MRBEAN server, entirely on the F: drive (no service, no C: data).
# Binary F:\programs\mongodb\7.0.14\bin\mongod.exe, data F:\programs\mongodb\data, log F:\programs\mongodb\logs.
# Listens on 127.0.0.1 only: phones talk to the Spring server, never to MongoDB. Stop with Ctrl+C.
param([string]$Root = 'F:\programs\mongodb', [int]$Port = 27017)
$ErrorActionPreference = 'Stop'
$mongod = Join-Path $Root '7.0.14\bin\mongod.exe'
if (-not (Test-Path -LiteralPath $mongod)) { throw "mongod not found at $mongod" }
$data = Join-Path $Root 'data'
$logs = Join-Path $Root 'logs'
New-Item -ItemType Directory -Force -Path $data, $logs | Out-Null
Write-Host "MongoDB on 127.0.0.1:$Port  data=$data  log=$logs\mongod.log"
& $mongod --dbpath $data --port $Port --bind_ip 127.0.0.1 --logpath (Join-Path $logs 'mongod.log') --logappend
