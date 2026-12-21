param([string]$Report)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$dir="out/probe-tests"
New-Item -ItemType Directory -Force $dir | Out-Null
javac --release 11 -encoding UTF-8 -d $dir app/probe/Policy.java devices/honor/ALI-NX1/AliNx1.java tests/ProbeTest.java
if($LASTEXITCODE){throw "Probe compilation failed"}
$extra=@()
if($Report){$extra=@($Report)}
java -cp $dir org.magicswitch.probe.ProbeTest @extra
if($LASTEXITCODE){throw "Probe policy failed"}
