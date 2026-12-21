param([string]$Serial="emulator-5574",[ValidateSet("arm64-v8a","x86_64")][string]$Abi="x86_64")
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
if($Serial -cnotmatch '^emulator-[0-9]+\z'){throw "Emulator required"}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$adb=if($IsWindows){"$sdk/platform-tools/adb.exe"}else{"$sdk/platform-tools/adb"}
$apk="out/MagicSwitch-RootProbe-0.5.3.apk"
function Invoke-ProbeAdb {
    & $adb -s $Serial @args
    if($LASTEXITCODE){throw "AVD command failed"}
}
function Read-ProbeHost {
    Invoke-ProbeAdb shell 'getenforce; getprop ro.boot.veritymode; pidof system_server; cat /proc/self/mounts' |
        Where-Object {$_ -match '^(Enforcing|Permissive|enforcing|logging|[0-9]+$|[^ ]+ /(system|system_ext|vendor|product|odm|metadata|data)? )'}
}
$info=Invoke-ProbeAdb shell 'getprop ro.kernel.qemu;getprop ro.build.type;getprop ro.product.cpu.abi;getprop ro.build.version.sdk;getprop sys.boot_completed;id -u'
if(($info -join ',') -cne "1,userdebug,$Abi,35,1,2000"){throw "Dedicated booted AOSP API 35 $Abi userdebug AVD with unprivileged shell required"}
$nativeDir=if($Abi -ceq "arm64-v8a"){"arm64"}else{"x86_64"}
$reportFile=if($Abi -ceq "arm64-v8a"){"out/probe-avd-arm64.txt"}else{"out/probe-avd.txt"}
Write-Host "PROBE_AVD API35 userdebug $Abi"
$before=Read-ProbeHost
if("Enforcing" -cnotin $before -or $before.Count -lt 5 -or !($before -match '^[1-9][0-9]+$')){throw "Missing baseline"}
Invoke-ProbeAdb install --no-incremental -r $apk
$line=Invoke-ProbeAdb shell pm path org.magicswitch.probe
if($line -notmatch '^package:(/data/app/[a-zA-Z0-9_=+~-]+/org\.magicswitch\.probe-[a-zA-Z0-9_=+~-]+)/base\.apk$'){throw "Unknown install path"}
$base=$Matches[1]
$native="$base/lib/$nativeDir/libmsprobe.so"
if((Invoke-ProbeAdb shell sha256sum "$base/base.apk") -notmatch "^$((Get-FileHash $apk).Hash) "){throw "APK mismatch"}
$zip=[System.IO.Compression.ZipFile]::OpenRead("$PWD/$apk")
try {
    $stream=$zip.GetEntry("lib/$Abi/libmsprobe.so").Open()
    try {$digest=(Get-FileHash -InputStream $stream).Hash} finally {$stream.Dispose()}
} finally {$zip.Dispose()}
if((Invoke-ProbeAdb shell sha256sum $native) -notmatch "^$digest "){throw "Helper mismatch"}
Invoke-ProbeAdb shell am start -W -n org.magicswitch.probe/.Probe
Start-Sleep 8
$appPid=Invoke-ProbeAdb shell pidof org.magicswitch.probe
if($appPid -notmatch '^[0-9]+$'){throw "Probe activity exited after launch"}
$ready=$false
for($attempt=0;$attempt -lt 12;$attempt++){
    $startup=Invoke-ProbeAdb shell dumpsys activity org.magicswitch.probe/.Probe ms-preflight |
        ForEach-Object {$_.Trim()} | Where-Object {$_ -like 'MS_PREFLIGHT *'}
    if('MS_PREFLIGHT step=READY' -in $startup){$ready=$true;break}
    if('MS_PREFLIGHT result=BLOCKED' -in $startup){break}
    Start-Sleep 2
}
$startup | Write-Host
if(!$ready -or 'MS_PREFLIGHT storage_check=PASS' -notin $startup -or
   'MS_PREFLIGHT root=NOT_REQUESTED' -notin $startup -or 'MS_PREFLIGHT revision=4' -notin $startup -or
   'MS_PREFLIGHT result=NOT_TESTED' -notin $startup){
    throw "App preflight did not finish safely"
}
& $adb -s $Serial shell $native
if($LASTEXITCODE -ne 77){throw "Expected explicit rejection of non-root helper invocation"}
Write-Host "NON_ROOT_DENIED"
$report=Invoke-ProbeAdb shell su 0 $native
$report | Tee-Object $reportFile
if((Invoke-ProbeAdb shell pidof org.magicswitch.probe) -ne $appPid){throw "Probe process changed"}
Write-Host "PROBE_APP_ALIVE"
$after=Read-ProbeHost
if(Compare-Object $before $after){throw "Host state changed"}
if((Invoke-ProbeAdb shell 'ps -A | grep -E "libmsprobe|libmsguest|libmsgui|ms-translate|weston" || echo CLEAN') -ne 'CLEAN'){throw "Unexpected process"}
Write-Host "HOST_UNCHANGED NO_GUEST_PROCESS"
if($report[0] -cne "MS_PROBE_053" -or $report[-1] -cne "MS_PROBE_END" -or
   "uid=0" -cnotin $report -or "selinux=ENFORCING" -cnotin $report){throw "Incomplete report"}
foreach($ns in 'pid','ipc'){
    if(@($report -cmatch "^$ns=(PASS|KERNEL_DISABLED|ERR_[1-9][0-9]{0,3})$").Count -ne 1){
        throw "Missing or ambiguous $ns result"
    }
}
foreach($k in 'mnt','net','uts','chroot','nnp','drop','paths','seccomp','signal_filter','unix_filter','pidfd_open','pidfd_signal0','child_mnt','pipe_eof','pidfd_exit','child_reap'){
    if("$k=PASS" -cnotin $report){throw "Blocked check $k"}
}
if("pid=PASS" -cnotin $report -or "ipc=PASS" -cnotin $report){
    Write-Host "ISOLATION_BLOCKED PID_OR_IPC_UNCONFIRMED"
}
Write-Host "AVD_DIAGNOSTIC_COMPLETED"
