param([string]$Serial="emulator-5574",[switch]$BuildOnly)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
if($Serial -cnotmatch '^emulator-[0-9]+\z'){throw "Emulator required"}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$ndk=if($env:ANDROID_NDK_HOME){$env:ANDROID_NDK_HOME}else{"$sdk/ndk/27.2.12479018"}
New-Item -ItemType Directory -Force out | Out-Null
$binary="out/ms-supervision-bench"
& "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" --target=x86_64-linux-android29 -std=c17 -O2 -Wall -Wextra -Werror -fPIE -pie tests/SupervisionBench.c -o $binary
if($LASTEXITCODE){throw "NDK failed"}
if($BuildOnly){return}
function Invoke-BenchAdb {
    & "$sdk/platform-tools/adb.exe" -s $Serial @args
    if($LASTEXITCODE){throw "AVD command failed"}
}
$info=Invoke-BenchAdb shell 'getprop ro.kernel.qemu;getprop ro.build.type;getprop ro.product.cpu.abi;getprop ro.build.version.sdk;getprop sys.boot_completed;id -u;getenforce'
if(($info -join ',') -cne '1,userdebug,x86_64,35,1,2000,Enforcing'){throw "Dedicated AOSP API 35 AVD with unprivileged shell required"}
$before=Invoke-BenchAdb shell 'pidof system_server; getenforce'
if($before.Count -ne 2 -or $before[0] -notmatch '^[1-9][0-9]+$' -or $before[1] -cne "Enforcing"){throw "Missing baseline"}
$remote="/data/local/tmp/ms-supervision-"+[guid]::NewGuid().ToString("N")
try{
    Invoke-BenchAdb push $binary $remote
    if((Invoke-BenchAdb shell sha256sum $remote) -notmatch "^$((Get-FileHash $binary).Hash) "){throw "Binary mismatch"}
    Invoke-BenchAdb shell chmod 0700 $remote
    $result=Invoke-BenchAdb shell $remote
    foreach($case in "stop","controller_crash","leader_exit","guard_crash"){
        if("TREE_PASS $case reaped=3 sentinel=alive" -cnotin $result){throw "Missing $case"}
    }
    if($result.Count -ne 4){throw "Unexpected output"}
    if(Compare-Object $before (Invoke-BenchAdb shell 'pidof system_server; getenforce')){throw "AVD state changed"}
}finally{
    Invoke-BenchAdb shell rm -f $remote
}
@("AOSP_API35 x86_64 userdebug uid=2000 SELinux=Enforcing",$result,"SYSTEM_SERVER_PID_UNCHANGED SELINUX_UNCHANGED") |
    ForEach-Object {$_} | Tee-Object -FilePath out/supervision-avd.txt
