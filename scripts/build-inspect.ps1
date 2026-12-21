param([switch]$Sign)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$b="$sdk/build-tools/35.0.0"
$a="$sdk/platforms/android-35/android.jar"
function RunTool($tool){ & $tool @args; if($LASTEXITCODE){throw $tool} }
$dir="out/"+[guid]::NewGuid()
New-Item -Type Directory "$dir/classes" | Out-Null
RunTool javac -encoding UTF-8 --release 11 -classpath $a -d "$dir/classes" app/Main.java app/inspect/RuntimeProfile.java app/Images.java app/Rootfs.java app/GuestProbe.java app/Gsi.java
RunTool jar cf "$dir/code.jar" -C "$dir/classes" .
RunTool "$b/d8.bat" --lib $a --min-api 29 --output $dir "$dir/code.jar"
RunTool "$b/aapt2.exe" link -I $a --manifest app/inspect/AndroidManifest.xml -o "$dir/base.apk"
RunTool jar uf "$dir/base.apk" -C $dir classes.dex
$apk="out/MagicSwitch-Inspect-0.5.1.apk"
RunTool "$b/zipalign.exe" -f 4 "$dir/base.apk" "$dir/aligned.apk"
if($Sign){
    if(!$env:MS_INSPECT_KEY -or !$env:MS_INSPECT_PASSWORD){throw "Missing signing key or password"}
    RunTool "$b/apksigner.bat" sign --ks $env:MS_INSPECT_KEY --ks-pass env:MS_INSPECT_PASSWORD --out $apk "$dir/aligned.apk"
    RunTool "$b/apksigner.bat" verify --verbose --print-certs $apk
}else{
    $apk="out/inspect-unsigned.apk"
    Copy-Item "$dir/aligned.apk" $apk -Force
}
RunTool python tests/inspect_apk.py $apk "$b/aapt2.exe"
