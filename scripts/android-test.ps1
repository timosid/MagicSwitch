param([string]$Serial="emulator-5572")
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
if($Serial -notmatch '^emulator-[0-9]+$'){throw "Emulator required"}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$adb="$sdk/platform-tools/adb.exe"
function Invoke-AvdCommand {
    $out=& $adb -s $Serial @args
    if($LASTEXITCODE){throw "adb command failed"}
    return $out
}
if((Invoke-AvdCommand shell getprop ro.kernel.qemu) -ne "1"){throw "Not a virtual device"}
if((Invoke-AvdCommand shell getprop ro.build.version.sdk) -ne "35"){throw "API 35 required"}
if((Invoke-AvdCommand shell getprop sys.boot_completed) -ne "1"){throw "AVD still booting"}
Invoke-AvdCommand shell getprop ro.build.version.release
Invoke-AvdCommand shell getprop ro.product.cpu.abi
Invoke-AvdCommand install -r MagicSwitch.apk
Invoke-AvdCommand install -r out/Smoke.apk
$result=Invoke-AvdCommand shell am instrument -w org.magicswitch.smoke/org.magicswitch.Smoke
$result
if(($result -join " ") -notmatch 'ANDROID_PASS'){throw "Instrumentation failed"}
Invoke-AvdCommand shell am start -W -n org.magicswitch/.Main
