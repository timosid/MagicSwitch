param([switch]$Sign)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$PWD/.local/sdk"}
$b="$sdk/build-tools/35.0.0"
$a="$sdk/platforms/android-35/android.jar"
function RunTool($tool){ & $tool @args; if($LASTEXITCODE){throw $tool} }
$dir="out/"+[guid]::NewGuid()
New-Item -Type Directory "$dir/classes" | Out-Null
RunTool javac -encoding UTF-8 --release 11 -classpath $a -d "$dir/classes" app/Main.java app/RuntimeProfile.java app/Images.java app/Rootfs.java app/GuestProbe.java app/Gsi.java app/GuestSession.java app/Terminal.java app/Desktop.java app/XfceService.java app/GpuDisplay.java app/DirectLayer.java app/ReturnPolicy.java app/Tunnel.java app/Endpoint.java app/GuiTree.java app/Payload.java
RunTool jar cf "$dir/code.jar" -C "$dir/classes" .
RunTool "$b/d8.bat" --lib $a --min-api 29 --output $dir "$dir/code.jar"
RunTool "$b/aapt2.exe" link -A app/lab/assets -I $a --manifest app/local/AndroidManifest.xml -o "$dir/base.apk"
$ndk=if($env:ANDROID_NDK_HOME){$env:ANDROID_NDK_HOME}else{"$sdk/ndk/27.2.12479018"}
$lib="$dir/lib/arm64-v8a"
New-Item -ItemType Directory "$lib" | Out-Null
if(!(Test-Path .local/headers-arm64/usr/include/libweston-14)){& ./scripts/graphics.ps1}
& ./scripts/module.ps1 arm64 -Desktop
RunTool python scripts/embed-desktop.py
foreach($name in 'guest','gui','admin','desktop'){
    $flags=@()
    if($name -eq 'gui'){$flags+='-DMS_GRAPHICS'}
    $source=if($name -eq "desktop"){"native/desktop.c"}elseif($name -eq "admin"){"native/admin.c"}else{"native/local.c"}
    RunTool "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" --target=aarch64-linux-android29 -Iout -std=c17 -O2 -Wall -Wextra -Werror -fPIE -pie "-Wl,-z,max-page-size=16384,-z,now,-z,relro" @flags $source -o "$lib/libms$name.so"
}
RunTool jar uf "$dir/base.apk" -C $dir classes.dex -C $dir lib
$apk="out/MagicSwitch-Local-0.6.5.apk"
RunTool "$b/zipalign.exe" -P 16 -f 4 "$dir/base.apk" "$dir/aligned.apk"
if($Sign){
    if(!$env:MS_SESSION_KEY -or !$env:MS_SESSION_PASSWORD){throw "Missing signing key or password"}
    RunTool "$b/apksigner.bat" sign --ks $env:MS_SESSION_KEY --ks-pass env:MS_SESSION_PASSWORD --out $apk "$dir/aligned.apk"
    RunTool "$b/apksigner.bat" verify --verbose --print-certs $apk
}else{
    $apk="out/local-unsigned.apk"
    Copy-Item "$dir/aligned.apk" $apk -Force
}
