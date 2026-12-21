param([string]$Fixtures=".local/fixtures")
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$classes="out/test-"+[guid]::NewGuid()
New-Item -ItemType Directory -Force $classes | Out-Null
javac -encoding UTF-8 --release 11 -d $classes app/ReturnPolicy.java tests/ReturnPolicyTest.java app/Endpoint.java tests/EndpointTest.java app/Images.java app/Rootfs.java app/GuestProbe.java app/Gsi.java tests/Test.java tests/RootfsTest.java tests/GuestProbeTest.java tests/GsiTest.java
if($LASTEXITCODE){throw "Compilation failed"}
foreach($test in "ReturnPolicyTest","EndpointTest","Test","RootfsTest","GuestProbeTest","GsiTest"){
    $extra=@()
    if($test -eq "GsiTest"){
        $sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
        if(Test-Path "$sdk/platform-tools/mke2fs.exe"){
            $env:MKE2FS_CONFIG="$sdk/platform-tools/mke2fs.conf"
            $image="$classes/blank.img"
            & "$sdk/platform-tools/mke2fs.exe" -q -t ext4 -I 256 -b 4096 -F $image 4096
            if($LASTEXITCODE){throw "mke2fs failed"}
            $extra=@($image)
        }
    }
    java -cp $classes "org.magicswitch.$test" "$Fixtures/debian.tar.gz" "$Fixtures/ubuntu.tar.gz" @extra
    if($LASTEXITCODE){throw "$test failed"}
}
