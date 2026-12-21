param([switch]$CheckOnly)
# Start only the dedicated, local API 35 ARM64 test AVD. No guest or su.
$ErrorActionPreference="Stop"
if(!$IsWindows){throw "Use PowerShell 7 on Windows x86_64"}
$repo=(Resolve-Path "$PSScriptRoot/..").ProviderPath
$sdk=(Resolve-Path $(if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$repo/.local/sdk"})).ProviderPath
$base="$repo/.local/avd"
$avd="ArmApi35"
$root="$sdk/emulator"
$engine=(Resolve-Path "$root/qemu/windows-x86_64/qemu-system-aarch64-headless.exe").ProviderPath
$image="$sdk/system-images/android-35/default/arm64-v8a"
$props=Get-Content -LiteralPath "$image/source.properties" -Raw | ConvertFrom-StringData
if($props.'AndroidVersion.ApiLevel' -cne "35" -or $props.'SystemImage.Abi' -cne "arm64-v8a" -or
    $props.'SystemImage.TagId' -cne "default"){throw "AOSP API 35 arm64-v8a image required"}
foreach($name in "kernel-ranchu","system.img","vendor.img","ramdisk.img"){
    if(!(Test-Path -LiteralPath "$image/$name" -PathType Leaf)){throw "Missing $name"}
}
$version=Get-Content -LiteralPath "$root/source.properties" -Raw | ConvertFrom-StringData
if($props.'Pkg.Revision' -ne "2" -or $version.'Pkg.Revision' -ne "37.3.10"){
    Write-Warning "Image revision or emulator differs from the experimental configuration."
}
$dir=[IO.Path]::GetFullPath("$base/$avd.avd")
$index="$base/$avd.ini"
$settings=@"
AvdId = ArmApi35
abi.type = arm64-v8a
hw.cpu.arch = arm64
hw.cpu.ncore = 1
hw.ramSize = 2048
hw.lcd.width = 480
hw.lcd.height = 854
hw.lcd.density = 200
hw.keyboard = yes
disk.dataPartition.size = 6442450944
image.sysdir.1 = system-images\android-35\default\arm64-v8a\
tag.id = default
tag.display = Default
vm.heapSize = 256
"@
$exists=(Test-Path -LiteralPath $dir) -or (Test-Path -LiteralPath $index)
if($exists){
    $expected=@("path=$dir","target=android-35")
    $current=Get-Content -LiteralPath $index
    $config=Get-Content -LiteralPath "$dir/config.ini"
    if(($current -join "`n") -cne ($expected -join "`n") -or
       ($config -join "`n") -cne ($settings.Trim() -replace "`r`n","`n")){
        throw "Existing AVD does not match the test configuration. No changes were made."
    }
}
Write-Host "ARM_AVD_CONFIG API=35 abi=arm64-v8a image=$($props.'Pkg.Revision') emulator=$($version.'Pkg.Revision')"
if($CheckOnly){return}
foreach($port in 5578,5579){
    $probe=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,$port)
    try{$probe.ExclusiveAddressUse=$true;$probe.Start()}finally{$probe.Stop()}
}
if(!$exists){
    New-Item -ItemType Directory -Path $dir | Out-Null
    Set-Content -LiteralPath "$dir/config.ini" -Encoding utf8 -Value $settings
    Set-Content -LiteralPath $index -Encoding utf8 -Value "path=$dir","target=android-35"
}
$logs=New-Item -ItemType Directory -Path "$repo/out/arm-avd-$([guid]::NewGuid().ToString('N'))"
$saved=@{}
foreach($key in "ANDROID_HOME","ANDROID_SDK_ROOT","ANDROID_AVD_HOME","ANDROID_EMULATOR_LAUNCHER_DIR","PATH"){
    $saved[$key]=[Environment]::GetEnvironmentVariable($key,"Process")
}
try{
    $env:ANDROID_HOME=$sdk
    $env:ANDROID_SDK_ROOT=$sdk
    $env:ANDROID_AVD_HOME=[IO.Path]::GetFullPath($base)
    $env:ANDROID_EMULATOR_LAUNCHER_DIR=$root
    $env:PATH="$root;$root/lib64;$root/lib64/qt/lib;$root/lib64/gles_swiftshader;$sdk/platform-tools;$env:PATH"
    $options=@("-avd",$avd,"-port","5578","-accel","off","-no-window","-no-snapshot","-no-boot-anim",
        "-no-audio","-gpu","swiftshader_indirect","-feature","-Vulkan,-VirtioSndCard","-cores","1",
        "-show-kernel","-qemu","-machine","type=virt","-cpu","cortex-a57","-singlestep",
        "-no-reboot","-icount","shift=3,align=off,sleep=on")
    $proc=Start-Process -WindowStyle Hidden -FilePath $engine -ArgumentList $options -PassThru `
        -RedirectStandardOutput "$($logs.FullName)/boot.log" -RedirectStandardError "$($logs.FullName)/boot.err"
    if($proc.WaitForExit(3000)){throw "AVD stopped. See the private log directory $($logs.FullName)"}
    Write-Host "ARM_AVD_STARTING emulator-5578 pid=$($proc.Id) logs=$($logs.FullName)"
}finally{
    foreach($key in $saved.Keys){[Environment]::SetEnvironmentVariable($key,$saved[$key],"Process")}
}
