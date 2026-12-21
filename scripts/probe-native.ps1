param([Parameter(Mandatory=$true)][string]$Output)
$ErrorActionPreference="Stop"
$ndk=if($env:ANDROID_NDK_HOME){$env:ANDROID_NDK_HOME}elseif($env:ANDROID_HOME){"$env:ANDROID_HOME/ndk/27.2.12479018"}else{"$PWD/.local/sdk/ndk/27.2.12479018"}
foreach($abi in "arm64-v8a","x86_64"){
    $target=if($abi -eq "arm64-v8a"){"aarch64"}else{"x86_64"}
    New-Item -ItemType Directory -Force "$Output/lib/$abi" | Out-Null
    & "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" "--target=$target-linux-android29" -std=c17 -O2 -Wall -Wextra -Werror -fPIE -pie "-Wl,-z,max-page-size=16384,-z,now,-z,relro" native/probe.c -lz -o "$Output/lib/$abi/libmsprobe.so"
    if($LASTEXITCODE){throw "NDK failed"}
}
