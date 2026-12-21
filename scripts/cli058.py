"""Prepare only. No ADB or automatic execution."""
import hashlib,tarfile
from pathlib import Path
src=Path(".local/fixtures/debian.tar.gz")
if hashlib.sha256(src.read_bytes()).hexdigest()!="9ecb652be573c707bd41b8b97f2597c2edd52a5ca421b966f5c8fc8a118ba6ed":
    raise ValueError("Debian digest")
with tarfile.open(src) as archive:
    for name in ("bin/dash","lib/aarch64-linux-gnu/ld-linux-aarch64.so.1","lib/aarch64-linux-gnu/libc.so.6","lib/os-release"):
        entry=archive.getmember("usr/"+name)
        if not entry.isfile():raise ValueError(name)
        target=Path("out/cli058/root")/("etc/os-release" if name.endswith("release") else name.replace("aarch64-linux-gnu/ld-","ld-"))
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_bytes(archive.extractfile(entry).read())
