param([string]$Destination=".local/fixtures",[switch]$Bench)
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
New-Item -ItemType Directory -Force $Destination | Out-Null
function Get-VerifiedFile($url,$path,$sha){
    if((Test-Path -LiteralPath $path) -and (Get-FileHash -LiteralPath $path).Hash -eq $sha){return}
    if(Test-Path -LiteralPath $path){throw "Existing file has different SHA-256: $path"}
    $tmp="$path.$([Guid]::NewGuid()).part"
    curl.exe --fail --location --silent --show-error --retry 2 --proto "=https" --output $tmp $url
    if($LASTEXITCODE -or (Get-FileHash -LiteralPath $tmp).Hash -ne $sha){throw "Download or checksum failed: $url"}
    Move-Item -LiteralPath $tmp -Destination $path
}
Get-VerifiedFile "https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/c6456e3451089a15330de6fa33c75d47fa1ef247/trixie/slim/oci/blobs/rootfs.tar.gz" "$Destination/debian.tar.gz" "9ecb652be573c707bd41b8b97f2597c2edd52a5ca421b966f5c8fc8a118ba6ed"
Get-VerifiedFile "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz" "$Destination/ubuntu.tar.gz" "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2"
if($Bench){
    New-Item -ItemType Directory -Force .local | Out-Null
    Get-VerifiedFile "https://deb.debian.org/debian/dists/trixie/main/installer-arm64/current/images/netboot/debian-installer/arm64/linux" ".local/linux" "0c57da85c644612106cba32d3528151c73b752ad72eb0f20b898f677406e5e65"
    Get-VerifiedFile "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jre_aarch64_linux_hotspot_17.0.21.1_2.tar.gz" ".local/jre.tgz" "ed968eb2cde06ba38c3d957956cab7faced9181aaeebed4904f89e2e6efa8d11"
}
