$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$ndk=if($env:ANDROID_NDK_HOME){$env:ANDROID_NDK_HOME}elseif($env:ANDROID_HOME){"$env:ANDROID_HOME/ndk/27.2.12479018"}else{"$PWD/.local/sdk/ndk/27.2.12479018"}
New-Item -ItemType Directory -Force out/armtest | Out-Null
& "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" --target=aarch64-linux-android29 -static -DMS_ARM_BENCH -O2 native/guest.c -o out/native-test
if($LASTEXITCODE){throw "NDK"}
javac --release 11 -encoding UTF-8 -d out/armtest app/Rootfs.java app/Images.java tests/Bench.java tests/NativeBench.java
if($LASTEXITCODE){throw "Java"}
java -cp out/armtest org.magicswitch.NativeBench
if($LASTEXITCODE){throw "CPIO"}
python scripts/bench.py --chroot
if($LASTEXITCODE){throw "CLI"}
