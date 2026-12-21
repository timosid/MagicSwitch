"""Check the exact local package boundary and forbid embedded distro images."""
import sys
import zipfile
from pathlib import Path

with zipfile.ZipFile(sys.argv[1]) as apk:
    if apk.testzip() is not None:
        raise ValueError("CRC")
    for lib in ("guest","gui","admin","desktop"):
        image=apk.read(f"lib/arm64-v8a/libms{lib}.so")
        if image[18:20]!=bytes((183,0)) or b"/data/user/0/org.magicswitch.local\0" not in image:
            raise ValueError(lib)
    if apk.read("assets/arm64.raw.sha")!=Path("app/lab/assets/arm64.raw.sha").read_bytes():
        raise ValueError("Weston digest")
    if any(n.endswith((".ms",".msraw",".tgz",".tar.gz")) for n in apk.namelist()):
        raise ValueError("unexpected bundled image")
print("LOCAL_APK_PASS")
