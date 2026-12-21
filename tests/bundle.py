"""Verify the signed build's two offline desktop bundles without executing guest code."""
import gzip
import hashlib
import io
import struct
import zipfile
from pathlib import PurePosixPath
def require(ok, msg):
    if not ok:
        raise ValueError(msg)
def verify(apk, arch, abi, machine):
    data = apk.read("assets/"+arch+".ms")
    require(hashlib.sha256(data).hexdigest()==apk.read("assets/"+arch+".sha").decode(), "checksum")
    bundle = io.BytesIO(gzip.decompress(data))
    magic, count = struct.unpack(">II", bundle.read(8))
    require(magic==0x4d533035 and 0<count<=4096, "header")
    files = set()
    size = 0
    for _ in range(count):
        name = bundle.read(int.from_bytes(bundle.read(2),"big")).decode("ascii")
        path = PurePosixPath(name)
        require(not path.is_absolute() and ".." not in path.parts and str(path)==name and
                name not in files and "\\" not in name and not name.startswith("tmp/"), name)
        files.add(name)
        length = int.from_bytes(bundle.read(4),"big")
        size += length
        require(size<=160*1024**2, "expansion limit")
        blob = bundle.read(length)
        require(len(blob)==length, "short file")
        if name in ("surface.so","bin/sh","usr/bin/weston","usr/bin/weston-editor","usr/libexec/weston-desktop-shell"):
            require(blob[:6]==b"\x7fELF\x02\x01" and int.from_bytes(blob[18:20],"little")==machine, name)
    require(not bundle.read(1), "trailing bytes")
    require({"surface.so","bin/sh","usr/bin/weston","usr/bin/weston-editor","usr/libexec/weston-desktop-shell",
             "weston.ini","launch","dev/null"}<=files,"missing graphics files")
    for lib in ("libmsgui.so","libmsguest.so"):
        helper=apk.read("lib/"+abi+"/"+lib)
        require(helper[:4]==b"\x7fELF" and int.from_bytes(helper[18:20],"little")==machine,lib)
    print("BUNDLE_PASS",abi,count,size)
with zipfile.ZipFile("MagicSwitch.apk") as apk:
    require(apk.testzip() is None,"zip CRC")
    verify(apk,"arm64","arm64-v8a",183)
    verify(apk,"amd64","x86_64",62)
