param([string]$arch="amd64",[switch]$Desktop)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$triple=if($arch -eq "arm64"){"aarch64-linux-gnu"}else{"x86_64-linux-gnu"}
$ndk=if($env:ANDROID_NDK_HOME){$env:ANDROID_NDK_HOME}elseif($env:ANDROID_HOME){"$env:ANDROID_HOME/ndk/27.2.12479018"}else{"$pwd/.local/sdk/ndk/27.2.12479018"}
$inc="$pwd/.local/headers-$arch/usr/include"
$flags=@()
$output="out/surface-$arch.so"
if($Desktop){$flags+='-DMS_XFCE';$output="out/desktop.so"}
& "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" "--target=$triple" -fuse-ld=lld -nostdlib -fPIC -shared -O2 -Wall -Werror "-I$inc" "-I$inc/$triple" "-I$inc/libweston-14" "-I$inc/pixman-1" -I.local/weston-14.0.2/libweston @flags graphics/surface.c -o $output
if($LASTEXITCODE){throw "module"}
