# Stage 1 gate 1C runner. Needs: <root>\repo (clone, engine already built), local toolchain, mongod.
# Uses an isolated mongod on port 27018 with a fresh data folder and throw-away keys.
$ErrorActionPreference = 'Continue'
$w = 'F:\projects\capstone\mrbean\_stage1_verify'
$repo = "$w\repo"
$bt = 'F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend\.tooling'
. "$w\env-engine.ps1"
$env:MAVEN_USER_HOME = "$bt\m2home"
$run = "$w\run-$(Get-Date -Format yyyyMMdd-HHmmss)"
New-Item -ItemType Directory -Force "$run\mongo", "$run\keys", "$run\classes" | Out-Null

Set-Location "$repo\online-backend"
cmd /c ".\mvnw.cmd -B -q -Dmaven.repo.local=$bt\m2 -DskipTests package > $run\package.log 2>&1"
if ($LASTEXITCODE -ne 0) { throw "package failed" }
$jar = "$repo\online-backend\target\mrbean-backend-0.0.1-SNAPSHOT.jar"

$core = "$repo\mesh_engine\engine\build\core\mrbean-engine-core.jar"
$client = "$repo\mesh_engine\client\build\libs\mrbean-client.jar"
$deps = Get-ChildItem "$bt\m2\org\json\json", "$bt\m2\org\xerial\sqlite-jdbc", "$bt\m2\org\mongodb", "$bt\m2\org\slf4j\slf4j-api" -Recurse -Filter *.jar | ForEach-Object FullName
$cp = (@($core, $client) + $deps) -join ';'

# Throw-away TEST_ONLY keys (same format as LabAuthorityTool writes).
Set-Content -Encoding ascii "$run\classes\MakeKeys.java" @'
import org.mrbean.engine.security.Crypto; import java.nio.file.*;
public class MakeKeys { public static void main(String[] a) throws Exception { for(String n:new String[]{"issuer","recipient","ingest"}) { java.security.KeyPair p=Crypto.rsa(); Files.write(Paths.get(a[0],n+"-private.der"),p.getPrivate().getEncoded()); Files.write(Paths.get(a[0],n+"-public.der"),p.getPublic().getEncoded()); } } }
'@
& "$env:JAVA_HOME\bin\javac.exe" -d "$run\classes" -cp $cp "$run\classes\MakeKeys.java" "$repo\mesh_engine\engine\src\test\java\org\mrbean\engine\storage\JdbcDatabase.java" "$w\it\Stage1Integration.java"
if ($LASTEXITCODE -ne 0) { throw "javac failed" }
& "$env:JAVA_HOME\bin\java.exe" -cp "$run\classes;$cp" MakeKeys "$run\keys"

$mongo = Start-Process 'F:\programs\mongodb\7.0.14\bin\mongod.exe' -PassThru -WindowStyle Hidden -ArgumentList "--dbpath $run\mongo --port 27018 --bind_ip 127.0.0.1 --logpath $run\mongod.log"
try {
    $env:MONGO_PORT = '27018'
    cmd /c "`"$env:JAVA_HOME\bin\java.exe`" -cp `"$run\classes;$cp`" Stage1Integration $jar $run\keys $run\work > $run\result.txt 2> $run\result.err"
    "exit $LASTEXITCODE  results: $run\result.txt"
    Get-Content "$run\result.txt"
    Get-Content "$run\result.err" | Select-String -NotMatch 'JAVA_TOOL_OPTIONS|SLF4J' | Select-Object -First 20
} finally { Stop-Process -Id $mongo.Id -Confirm:$false }
