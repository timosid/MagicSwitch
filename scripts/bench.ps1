param(
    [string]$Fixtures=".local/fixtures",
    [switch]$Posix,
    [switch]$Interactive,
    [string]$Qemu=".local/qemu/qemu-system-aarch64.exe",
    [string]$Kernel=".local/linux"
)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
function Invoke-CheckedProgram($program) {
    & $program @args
    if($LASTEXITCODE -ne 0){throw "$program failed with $LASTEXITCODE"}
}
$classes="out/bench-"+[guid]::NewGuid()
New-Item -ItemType Directory -Force $classes | Out-Null
Invoke-CheckedProgram javac -encoding UTF-8 --release 11 -d $classes app/Images.java app/Rootfs.java tests/Bench.java tests/PosixTest.java
$inputs=@("$Fixtures/debian.tar.gz","out/initrd")
if($Posix){
    if((Get-FileHash .local/jre.tgz).Hash -ne "ed968eb2cde06ba38c3d957956cab7faced9181aaeebed4904f89e2e6efa8d11"){throw "JRE checksum"}
    if((Get-FileHash "$Fixtures/ubuntu.tar.gz").Hash -ne "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2"){throw "Ubuntu checksum"}
    Invoke-CheckedProgram jar cf out/tests.jar -C $classes org
    $inputs+=@("$Fixtures/ubuntu.tar.gz",".local/jre.tgz","out/tests.jar")
}
Invoke-CheckedProgram java -cp $classes org.magicswitch.Bench @inputs
$options=@("--qemu",$Qemu,"--kernel",$Kernel)
if($Interactive){$options+="--interactive"}
Invoke-CheckedProgram python scripts/bench.py @options
