param([string]$Serial="emulator-5572",[switch]$Graphics)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
if($Serial -notmatch '^emulator-[0-9]+$'){throw "Emulator required"}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$adb="$sdk/platform-tools/adb.exe"
$info=& $adb -s $Serial shell 'getprop ro.kernel.qemu; getprop ro.build.type; getprop ro.product.cpu.abi; getprop ro.build.version.sdk; pm path org.magicswitch'
if(($info[0..3] -join ',') -ne "1,userdebug,x86_64,35"){throw "Requires a dedicated x86_64 Android 15 userdebug AVD"}
if($info[4] -notmatch '^package:(/data/app/[a-zA-Z0-9_=+~-]+/org\.magicswitch-[a-zA-Z0-9_=+~-]+)/base\.apk$'){throw "Install MagicSwitch first"}
$helper=if($Graphics){"libmsgui.so"}else{"libmsguest.so"}
$native="$($Matches[1])/lib/x86_64/$helper"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$apk=[System.IO.Compression.ZipFile]::OpenRead("$PWD/MagicSwitch.apk")
try {
    $stream=$apk.GetEntry("lib/x86_64/$helper").Open()
    try {$expected=(Get-FileHash -InputStream $stream).Hash} finally {$stream.Dispose()}
} finally {$apk.Dispose()}
$actual=& $adb -s $Serial shell sha256sum $native
if($actual -notmatch "^$expected "){throw "Installed helper differs from the local build"}
Write-Host "Waiting for a single MagicSwitch session"
& $adb -s $Serial shell su 0 $native
# Closing the PTY master may deliver SIGHUP before group teardown.
if($LASTEXITCODE -eq 129){Write-Host "PTY closed (SIGHUP)"}
if($LASTEXITCODE -notin 0,129,137){throw "AVD helper exit $LASTEXITCODE"}
