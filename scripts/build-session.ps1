param([switch]$Sign)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$b="$sdk/build-tools/35.0.0"
$a="$sdk/platforms/android-35/android.jar"
function RunTool($tool){ & $tool @args; if($LASTEXITCODE){throw $tool} }
$dir="out/"+[guid]::NewGuid()
New-Item -Type Directory "$dir/classes" | Out-Null
RunTool javac -encoding UTF-8 --release 11 -classpath $a -d "$dir/classes" app/session/SessionLab.java app/session/Worker.java app/session/Panel.java app/session/Preflight.java devices/honor/ALI-NX1/AliNx1.java
RunTool jar cf "$dir/code.jar" -C "$dir/classes" .
RunTool "$b/d8.bat" --lib $a --min-api 29 --output $dir "$dir/code.jar"
RunTool "$b/aapt2.exe" link -I $a --manifest app/session/AndroidManifest.xml -o "$dir/base.apk"
& ./scripts/session-test.ps1 -BuildOnly
New-Item -ItemType Directory "$dir/assets" | Out-Null
Copy-Item out/session/init "$dir/assets/session-init-arm64"
& ./scripts/display-build.ps1
Copy-Item out/display/ramfb.elf "$dir/assets/ramfb-virt.elf"
RunTool jar uf "$dir/base.apk" -C $dir classes.dex -C $dir assets
$apk="out/MagicSwitch-SessionLab-0.5.8.apk"
RunTool "$b/zipalign.exe" -P 16 -f 4 "$dir/base.apk" "$dir/aligned.apk"
if($Sign){
    if(!$env:MS_SESSION_KEY -or !$env:MS_SESSION_PASSWORD){throw "Missing signing key or password"}
    RunTool "$b/apksigner.bat" sign --ks $env:MS_SESSION_KEY --ks-pass env:MS_SESSION_PASSWORD --out $apk "$dir/aligned.apk"
    RunTool "$b/apksigner.bat" verify --verbose --print-certs $apk
}else{
    $apk="out/session-unsigned.apk"
    Copy-Item "$dir/aligned.apk" $apk -Force
}
