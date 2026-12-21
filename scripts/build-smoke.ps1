param([Parameter(Mandatory=$true)][string]$Debian)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
if((Get-FileHash $Debian).Hash -ne "9ecb652be573c707bd41b8b97f2597c2edd52a5ca421b966f5c8fc8a118ba6ed"){throw "Debian SHA-256"}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$b="$sdk/build-tools/35.0.0"
$a="$sdk/platforms/android-35/android.jar"
function RunTool($tool){ & $tool @args; if($LASTEXITCODE){throw $tool} }
$dir="out/"+[guid]::NewGuid()
New-Item -Type Directory "$dir/classes","$dir/assets" | Out-Null
Copy-Item -LiteralPath $Debian -Destination "$dir/assets/fixture.tgz"
if(Test-Path .local/qemu-aarch64){
    if((Get-FileHash .local/qemu-aarch64).Hash -ne "D4AA1C68DA16EC83DE7517AAA976F536B8A0EB0B14AEA7F3FF1F093A7EBBCB4E"){throw "Translator checksum"}
    Copy-Item .local/qemu-aarch64 "$dir/assets/translate.bin"
}
RunTool javac -encoding UTF-8 --release 11 -classpath $a -d "$dir/classes" app/Main.java app/RuntimeProfile.java app/Images.java app/Rootfs.java app/GuestProbe.java app/Gsi.java app/GuestSession.java app/Terminal.java app/Desktop.java app/GuiTree.java app/Payload.java tests/android/Smoke.java tests/android/TerminalSmoke.java tests/android/DesktopSmoke.java
RunTool jar cf "$dir/test.jar" -C "$dir/classes" org/magicswitch/Smoke.class -C "$dir/classes" org/magicswitch/TerminalSmoke.class -C "$dir/classes" org/magicswitch/DesktopSmoke.class
RunTool "$b/d8.bat" --lib $a --min-api 29 --output $dir "$dir/test.jar"
RunTool "$b/aapt2.exe" link -I $a --manifest tests/android/AndroidManifest.xml -A "$dir/assets" -0 tgz -o "$dir/base.apk"
RunTool jar uf "$dir/base.apk" -C $dir classes.dex
RunTool "$b/zipalign.exe" -f 4 "$dir/base.apk" "$dir/aligned.apk"
RunTool "$b/apksigner.bat" sign --ks debug.jks --ks-pass pass:android --out out/Smoke.apk "$dir/aligned.apk"
RunTool "$b/apksigner.bat" verify --verbose out/Smoke.apk
