param([string]$Apk,[switch]$BuildOnly)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$ndk=if($env:ANDROID_NDK_HOME){$env:ANDROID_NDK_HOME}elseif($env:ANDROID_HOME){"$env:ANDROID_HOME/ndk/27.2.12479018"}else{"$PWD/.local/sdk/ndk/27.2.12479018"}
New-Item -ItemType Directory -Force out/session | Out-Null
& "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" --target=aarch64-linux-android29 -static -O2 -Wall -Wextra -Werror native/session.c -o out/session/init
if($LASTEXITCODE){throw "NDK"}
if($BuildOnly){return}
if($Apk){
    $zip=[IO.Compression.ZipFile]::OpenRead((Resolve-Path $Apk).Path)
    try{
        $entry=$zip.GetEntry("assets/session-init-arm64")
        if(!$entry -or $entry.Length -ne (Get-Item out/session/init).Length){throw "Asset size"}
        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,"$PWD/out/session/from-apk",$true)
        if((Get-FileHash out/session/init).Hash -ne (Get-FileHash out/session/from-apk).Hash){throw "Asset mismatch"}
        Copy-Item out/session/from-apk out/session/init -Force
    }finally{$zip.Dispose()}
}
javac --release 11 -encoding UTF-8 -d out/session app/Rootfs.java app/Images.java tests/Bench.java tests/NativeBench.java
if($LASTEXITCODE){throw "Java"}
java -cp out/session org.magicswitch.NativeBench session
if($LASTEXITCODE){throw "CPIO"}
python scripts/session-test.py
if($LASTEXITCODE){throw "Session failed"}
