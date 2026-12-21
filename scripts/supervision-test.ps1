param([string]$Serial="emulator-5574",[switch]$BuildOnly,[switch]$Resources,
      [ValidateSet("arm64-v8a","x86_64")][string]$Abi="x86_64",
      [ValidateRange(1,20)][int]$Repeat=1)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
if($Serial -cnotmatch '^emulator-[0-9]+\z'){throw "Emulator required"}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$ndk=if($env:ANDROID_NDK_HOME){$env:ANDROID_NDK_HOME}else{"$sdk/ndk/27.2.12479018"}
$hostTag=if($IsWindows){"windows-x86_64"}elseif($IsLinux){"linux-x86_64"}else{throw "Windows or Linux x86_64 NDK required"}
$suffix=if($IsWindows){".exe"}else{""}
New-Item -ItemType Directory -Force out | Out-Null
$suite=if($Resources){"resources"}else{"supervision"}
$source=if($Resources){"tests/ResourceBench.c"}else{"tests/SupervisionBench.c"}
$abis=if($BuildOnly){"arm64-v8a","x86_64"}else{$Abi}
foreach($targetAbi in $abis){
    $arch=if($targetAbi -ceq "arm64-v8a"){"aarch64"}else{"x86_64"}
    $binary="out/ms-$suite-$arch"
    & "$ndk/toolchains/llvm/prebuilt/$hostTag/bin/clang$suffix" "--target=$arch-linux-android29" -std=c17 -O2 -Wall -Wextra -Werror -Wshadow -Wformat=2 -Wstrict-prototypes -fPIE -pie $source -o $binary
    if($LASTEXITCODE){throw "NDK failed for $arch"}
    $header=[IO.File]::ReadAllBytes((Resolve-Path $binary).ProviderPath)
    $machine=if($arch -ceq "aarch64"){183}else{62}
    if($header.Length -lt 64 -or [BitConverter]::ToString($header,0,6) -cne "7F-45-4C-46-02-01" -or
        [BitConverter]::ToUInt16($header,18) -ne $machine){throw "ELF mismatch for $targetAbi"}
    Write-Host "$($suite.ToUpperInvariant())_BUILD_PASS $targetAbi"
}
if($BuildOnly){return}
function Invoke-BenchAdb {
    & "$sdk/platform-tools/adb$suffix" -s $Serial @args
    if($LASTEXITCODE){throw "AVD command failed"}
}
$info=Invoke-BenchAdb shell 'getprop ro.kernel.qemu;getprop ro.build.type;getprop ro.product.cpu.abi;getprop ro.build.version.sdk;getprop sys.boot_completed;id -u;getenforce'
if(($info -join ',') -cne "1,userdebug,$Abi,35,1,2000,Enforcing"){throw "Dedicated AOSP API 35 $Abi AVD with unprivileged shell required"}
$before=Invoke-BenchAdb shell 'pidof system_server; getenforce'
if($before.Count -ne 2 -or $before[0] -notmatch '^[1-9][0-9]+$' -or $before[1] -cne "Enforcing"){throw "Missing baseline"}
$remote="/data/local/tmp/ms-$suite-"+[guid]::NewGuid().ToString("N")
try{
    Invoke-BenchAdb push $binary $remote
    if((Invoke-BenchAdb shell sha256sum $remote) -notmatch "^$((Get-FileHash $binary).Hash) "){throw "Binary mismatch"}
    Invoke-BenchAdb shell chmod 0700 $remote
    $expected=@(
        "TREE_PASS stop reaped=3 sentinel=alive"
        "TREE_PASS controller_crash reaped=3 sentinel=alive"
        "TREE_PASS leader_exit reaped=3 sentinel=alive"
        "TREE_PASS guard_crash reaped=3 sentinel=alive"
        "TREE_PASS leader_stopped reaped=3 sentinel=alive"
        "START_CANCEL eof isolated_child=1 group_signal=0"
        "START_CANCEL timeout isolated_child=1 group_signal=0"
        "WRITER_LEAK pidfd_exit=1 eof_before_close=0 eof_after_close=1"
        "LIMIT_CONFIRMED double_loss leader_exit=1 survivors=2 harness_reaped=3"
        "FIXED_WORKERS double_loss survivors=0 fork_denied=3 harness_reaped=3"
        "HARNESS_CLEAN children=0 fd_delta=0"
    )
    if($Resources){
        $expected=@(
            "FSIZE EFBIG per_file=8 files=2 directory_quota=NO"
            "NOFILE EMFILE existing_pipe=usable"
            "NPROC EAGAIN fork_denied=1"
            "AS ENOMEM one_page_denied=1"
            "RESOURCES_CLEAN parent_limits=unchanged sibling=ok children=0"
        )
    }
    $result=foreach($run in 1..$Repeat){
        $sample=Invoke-BenchAdb shell $remote
        if(($sample -join "`n") -cne ($expected -join "`n")){throw "Unexpected $suite results"}
        if(Compare-Object $before (Invoke-BenchAdb shell 'pidof system_server; getenforce')){throw "AVD state changed"}
        "RUN $run"
        $sample
    }
}finally{
    Invoke-BenchAdb shell rm -f $remote
}
$reportFile=if($Abi -ceq "arm64-v8a"){"out/$suite-avd-arm64.txt"}else{"out/$suite-avd.txt"}
@("AOSP_API35 $Abi userdebug uid=2000 SELinux=Enforcing",$result,"SYSTEM_SERVER_PID_UNCHANGED SELINUX_UNCHANGED") |
    ForEach-Object {$_} | Tee-Object -FilePath $reportFile
