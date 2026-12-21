$ErrorActionPreference="Stop"
Set-Location $PSScriptRoot
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$b="$sdk/build-tools/35.0.0"
$a="$sdk/platforms/android-35/android.jar"
function RunTool($tool){ & $tool @args; if($LASTEXITCODE){throw $tool} }
$dir="out/"+[guid]::NewGuid()
New-Item -Type Directory "$dir/classes" | Out-Null
RunTool javac -encoding UTF-8 --release 11 -classpath $a -d "$dir/classes" app/Main.java app/RuntimeProfile.java app/Images.java app/Rootfs.java app/GuestProbe.java app/Gsi.java app/GuestSession.java app/Terminal.java app/Desktop.java app/GuiTree.java app/Payload.java
RunTool jar cf "$dir/code.jar" -C "$dir/classes" .
RunTool "$b/d8.bat" --lib $a --min-api 29 --output $dir "$dir/code.jar"
& ./scripts/graphics.ps1
RunTool "$b/aapt2.exe" link -A out/gui-assets -0 ms -I $a --manifest app/AndroidManifest.xml -o "$dir/base.apk"
& ./scripts/native.ps1 $dir
RunTool jar uf "$dir/base.apk" -C $dir classes.dex -C $dir lib
RunTool "$b/zipalign.exe" -f 4 "$dir/base.apk" "$dir/aligned.apk"
if(!(Test-Path debug.jks)){RunTool keytool -genkeypair -keystore debug.jks -storepass android -keypass android -alias debug -keyalg RSA -validity 3650 -dname CN=MagicSwitch}
RunTool "$b/apksigner.bat" sign --ks debug.jks --ks-pass pass:android --out MagicSwitch.apk "$dir/aligned.apk"
RunTool "$b/apksigner.bat" verify --verbose MagicSwitch.apk
