$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
$ndk=if($env:ANDROID_NDK_HOME){$env:ANDROID_NDK_HOME}elseif($env:ANDROID_HOME){"$env:ANDROID_HOME/ndk/27.2.12479018"}else{"$PWD/.local/sdk/ndk/27.2.12479018"}
New-Item -ItemType Directory -Force out/display | Out-Null
& "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" --target=aarch64-none-elf -nostdlib -ffreestanding -mgeneral-regs-only -O2 -Wall -Werror "-Wl,-Ttext=0x40080000" "-Wl,-e,_start" native/ramfb.c -o out/display/ramfb.elf
if($LASTEXITCODE){throw "ramfb build"}
