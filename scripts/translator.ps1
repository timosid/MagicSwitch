# One-time fixture for the isolated x86_64 AVD. This is not a VM image.
$ErrorActionPreference="Stop"
Set-Location "$PSScriptRoot/.."
New-Item -ItemType Directory -Force .local | Out-Null
if(!(Test-Path .local/user.deb)){
    curl.exe --proto "=https" -fsSL --retry 2 "https://deb.debian.org/debian/pool/main/q/qemu/qemu-user_10.0.13+ds-0+deb13u1+b1_amd64.deb" -o .local/user.deb
}
if((Get-FileHash .local/user.deb).Hash -ne "CEFC7DCD60F40603CCE1BC5B94E8B931EEA34F0E07B7E61FEC450ED62E2641BA"){throw "Debian package checksum"}
if(!(Test-Path .local/qemu-aarch64)){
    python -c "import subprocess,tarfile,io,pathlib; data=subprocess.check_output(['tar','-xOf','.local/user.deb','data.tar.xz']); t=tarfile.open(fileobj=io.BytesIO(data)); pathlib.Path('.local/qemu-aarch64').write_bytes(t.extractfile('./usr/bin/qemu-aarch64').read())"
}
if((Get-FileHash .local/qemu-aarch64).Hash -ne "D4AA1C68DA16EC83DE7517AAA976F536B8A0EB0B14AEA7F3FF1F093A7EBBCB4E"){throw "Translator checksum"}
