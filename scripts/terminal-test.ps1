param([string]$Serial="emulator-5572",[switch]$Install,[switch]$Graphics)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
if($Serial -notmatch '^emulator-[0-9]+$'){throw "Emulator required"}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$adb="$sdk/platform-tools/adb.exe"
$info=& $adb -s $Serial shell 'getprop ro.kernel.qemu; getprop ro.build.type; getprop ro.product.cpu.abi; getprop ro.build.version.sdk; getprop sys.boot_completed'
if($LASTEXITCODE -or ($info -join ',') -ne '1,userdebug,x86_64,35,1'){
    throw "Requires a booted, dedicated Android 15 x86_64 userdebug AVD"
}
if($Install){
    foreach($apk in 'MagicSwitch.apk','out/Smoke.apk'){
        & $adb -s $Serial install --no-incremental -r $apk
        if($LASTEXITCODE){throw "Installation failed for $apk"}
    }
}
$helper=$null
$pass=$false
$name=if($Graphics){"Desktop"}else{"Terminal"}
$log="out/$name-$Serial.log"
try{
    & $adb -s $Serial shell am instrument -w org.magicswitch.smoke/org.magicswitch.${name}Smoke |
        Tee-Object -FilePath $log | ForEach-Object {
            Write-Host $_
            if($_ -match '^(TERMINAL|DESKTOP)_OPEN(_2)?$'){
                if($helper){
                    if(!(Wait-Job $helper -Timeout 90)){throw "First helper still running"}
                    Receive-Job $helper
                    if($helper.State -ne "Completed"){throw "First helper failed"}
                    Remove-Job $helper
                }
                $helper=Start-Job -ScriptBlock {
                    param($script,$device,$gui)
                    & $script -Serial $device -Graphics:$gui
                } -ArgumentList "$PWD/scripts/avd-session.ps1",$Serial,$Graphics.IsPresent
            }
            if($_ -match '^(TERMINAL|DESKTOP)_PASS\s*$'){$pass=$true}
        }
    if($LASTEXITCODE -or !$helper -or !$pass){throw "$name test failed. See $log"}
    if(!(Wait-Job $helper -Timeout 90)){throw "Helper still running after stop"}
    Receive-Job $helper
    if($helper.State -ne "Completed"){throw "Helper failed"}
}finally{
    if($helper){Remove-Job $helper -Force}
}
