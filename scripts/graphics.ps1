$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
New-Item -ItemType Directory -Force out,.local | Out-Null
$src=".local/weston-src.tar.xz"
if(!(Test-Path $src)){curl.exe -fsSL --retry 2 https://deb.debian.org/debian/pool/main/w/weston/weston_14.0.2.orig.tar.xz -o $src}
if((Get-FileHash $src).Hash -ne "B47216B3530DA76D02A3A1ACBF1846A9CD41D24CAA86448F9C46F78F20B6E0AC"){throw "Weston source"}
tar.exe -xf $src -C .local
if($LASTEXITCODE){throw "tar"}
python scripts/gui_deps.py
if($LASTEXITCODE){throw "dependencies"}
./scripts/module.ps1 amd64
./scripts/module.ps1 arm64
python scripts/gui_pack.py
if($LASTEXITCODE){throw "GUI payload"}
foreach($arch in "amd64","arm64"){Copy-Item "out/gui-$arch.ms" "out/gui-assets/$arch.ms"}
