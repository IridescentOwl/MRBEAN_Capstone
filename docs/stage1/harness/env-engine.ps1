$t='F:\projects\capstone\mrbean\mesh_engine\.tooling'
$env:JAVA_HOME=(Get-ChildItem -Directory $t -Filter 'zulu*')[0].FullName
$env:ANDROID_HOME="$t\sdk"; $env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:GRADLE_USER_HOME="$t\gradle-user-home"; $env:ANDROID_USER_HOME="$t\android-user"
$env:JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true `"-Duser.home=$($t.Replace('\','/'))/user-home`""
$env:Path="$env:JAVA_HOME\bin;$env:Path"
