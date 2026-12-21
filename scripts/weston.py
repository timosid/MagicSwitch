"""Run Weston in a separate disposable ARM64 chroot and verify two rendered frames."""
import base64, hashlib, io, pathlib, subprocess, sys, threading
from PIL import Image, ImageChops
P=pathlib.Path
deb=P(".local/fixtures/debian.tar.gz")
kernel=P(".local/linux")
def verify(path,expected):
    if hashlib.sha256(path.read_bytes()).hexdigest()!=expected:
        raise ValueError(path)
verify(deb,"9ecb652be573c707bd41b8b97f2597c2edd52a5ca421b966f5c8fc8a118ba6ed")
verify(kernel,"0c57da85c644612106cba32d3528151c73b752ad72eb0f20b898f677406e5e65")
P("out").mkdir(exist_ok=True)
xfce="--xfce" in sys.argv
suite="xfce" if xfce else "weston"
if "--cached" not in sys.argv:
    subprocess.run([sys.executable,"scripts/"+suite+"-pack.py"],check=True)
with open("out/weston-initrd","wb") as out:
    def write(data):
        out.write(data)
        out.write(bytes(-len(data)%4))
    def entry(name,mode,data):
        header=(out.tell()+1,mode,0,0,1,0,len(data),0,0,0,0,len(name)+1,0)
        write(b"070701"+b"".join(b"%08x"%x for x in header)+name.encode()+b"\0")
        write(data)
    for name in ("bin","lib","usr","usr/bin","usr/sbin","usr/lib","usr/lib/aarch64-linux-gnu","dev","etc","tmp"):
        entry(name,0o40755,b"")
    # Minimal outer userspace. Keep the two root trees independent.
    import tarfile
    with tarfile.open(deb) as t:
        for name in ("bin/sh","bin/cat","bin/mkdir","bin/tar","bin/gzip","bin/mknod","bin/chmod","bin/cp","bin/base64","bin/sleep","usr/sbin/chroot","lib/ld-linux-aarch64.so.1"):
            source="usr/"+name if not name.startswith("usr/") else name
            if name=="bin/sh":source="usr/bin/dash"
            entry(name,0o100755,t.extractfile(source).read())
        entry("lib/aarch64-linux-gnu",0o40755,b"")
        for m in t:
            if m.name.startswith("usr/lib/aarch64-linux-gnu/") and m.name.count("/")==3 and ".so" in m.name and (m.isfile() or m.issym()):
                entry(m.name[4:],0o100755,t.extractfile(m).read())
    for name,src in (("init","init"),("run-demo","demo")):
        entry(name,0o100755,P("tests/"+suite+"-"+src+".sh").read_text().encode())
    entry("deb.tgz",0o100600,deb.read_bytes())
    entry("weston.tar",0o100600,P("out/"+suite+".tar").read_bytes())
    entry("TRAILER!!!",0,b"")
cmd=[".local/qemu/qemu-system-aarch64.exe","-machine","virt","-cpu","cortex-a72","-accel","tcg","-m","2048","-nodefaults","-display","none","-nic","none","-monitor","none","-serial","stdio","-no-reboot","-kernel",str(kernel),"-initrd","out/weston-initrd","-append","console=ttyAMA0 rdinit=/init panic=1 quiet"]
frames=[]
windows=set()
with subprocess.Popen(cmd,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL) as vm:
    timer=threading.Timer(480,vm.kill)
    timer.start()
    try:
        for line in vm.stdout:
            if line.strip()==b"MS_FRAME_BEGIN":
                data=bytearray()
                for part in vm.stdout:
                    if part.strip()==b"MS_FRAME_END":break
                    data.extend(part.strip())
                    if len(data)>3000000:raise ValueError("frame too large")
                png=base64.b64decode(data,validate=True)
                if xfce:
                    import struct, gzip
                    png=gzip.decompress(png)
                    header=struct.unpack(">25I",png[:100])
                    P("out/xfce.xwd").write_bytes(png)
                    if (header[4],header[5],header[7],header[12])!=(640,480,0,2560):raise ValueError(header)
                    offset=header[0]+12*header[19]
                    rgb=Image.frombytes("RGB",(640,480),png[offset:],"raw","BGRX")
                    rgb.save("out/xfce-probe.png")
                    if len(rgb.getcolors(640*480))<32:raise ValueError("flat")
                    rgb.save("out/xfce.png")
                    frames.append(rgb)
                    continue
                img=Image.open(io.BytesIO(png))
                if img.format!="PNG" or img.size!=(480,320):raise ValueError("frame")
                rgb=img.convert("RGB")
                if len(rgb.getcolors(480*320))<32:raise ValueError("flat output")
                frames.append(rgb)
                P("out/weston-%d.png"%len(frames)).write_bytes(png)
                print("FRAME",len(frames),img.size,hashlib.sha256(png).hexdigest())
            else:
                if xfce and line.lstrip().startswith(b'0x'):
                    for name in (b'Xfwm4',b'Xfce4-panel',b'Xfdesktop',b'Thunar'):
                        if name in line:windows.add(name)
                print(line.decode(errors="replace").strip(),flush=True)
                if line.strip()==(b"XFCE_PASS" if xfce else b"WESTON_PASS"):break
        else:raise SystemExit("Weston failed or timed out")
    finally:
        timer.cancel()
        vm.kill()
if xfce:
    if len(frames)!=1 or len(windows)!=4:raise SystemExit("Missing XFCE windows or frame")
    print("XFCE_WINDOWS_PASS",sorted(n.decode() for n in windows))
    sys.exit(0)
if len(frames)!=2 or not ImageChops.difference(*frames).getbbox():raise SystemExit("No motion")
print("WESTON_FRAMES_PASS")
