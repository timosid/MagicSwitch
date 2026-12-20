param([string]$Fixtures=".local/fixtures")
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$classes="out/test-"+[guid]::NewGuid()
New-Item -ItemType Directory -Force $classes | Out-Null
javac -encoding UTF-8 --release 11 -d $classes app/Images.java app/Rootfs.java tests/Test.java tests/RootfsTest.java
if($LASTEXITCODE){throw "Compilation failed"}
foreach($test in "Test","RootfsTest"){
    java -cp $classes "org.magicswitch.$test" "$Fixtures/debian.tar.gz" "$Fixtures/ubuntu.tar.gz"
    if($LASTEXITCODE){throw "$test failed"}
}
