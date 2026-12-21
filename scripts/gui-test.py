"""Exercise the actual Android helper, its filter and graphics protocol on isolated ARM64."""
import sys
kms="--kms" in sys.argv
wide="--wide" in sys.argv
width,height=(1060,480) if wide else (480,320)
dx,dy=(width-480)//2,(height-320)//2
if wide and (kms or "--panel" in sys.argv or "--ramfb" in sys.argv):
    raise ValueError("fixed-size output")
import gzip,struct,os,zipfile,io
from pathlib import Path
import subprocess,threading,hashlib
from PIL import Image
ndk=Path(os.environ.get("ANDROID_NDK_HOME",".local/sdk/ndk/27.2.12479018"))
subprocess.run([ndk/"toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe","--target=aarch64-linux-android29","-static","-DMS_GRAPHICS","-DMS_ARM_BENCH","-O2","native/kms-vm.c" if kms else "native/guest.c","-o","out/gui-init"],check=True)
with open("out/gui-initrd","wb") as out:
    def write(data):
        out.write(data)
        out.write(bytes(-len(data)%4))
    def entry(name,mode,data=b"",uid=0):
        header=(out.tell()+1,mode,uid,uid,1,0,len(data),0,0,0,0,len(name)+1,0)
        write(b"070701"+b"".join(b"%08x"%x for x in header)+name.encode()+b"\0")
        write(data)
    entry("init",0o100755,Path("out/gui-init").read_bytes())
    if kms:
        from kms import modules
        modules(entry)
    base="data/user/0/org.magicswitch/files/gui-05/"
    dirs=set()
    def directory(name):
        if not name or name in dirs:return
        directory(name.rpartition('/')[0])
        entry(name,0o40755,uid=10148)
        dirs.add(name)
    directory(base+"tmp")
    with zipfile.ZipFile("MagicSwitch.apk") as apk:
        payload=apk.read("assets/arm64.ms")
        if hashlib.sha256(payload).hexdigest()!=apk.read("assets/arm64.sha").decode():
            raise ValueError("APK payload SHA-256")
    with gzip.open(io.BytesIO(payload)) as arc:
        magic,count=struct.unpack(">II",arc.read(8))
        for _ in range(count):
            n=int.from_bytes(arc.read(2),'big')
            name=base+arc.read(n).decode()
            directory(name.rpartition('/')[0])
            data=arc.read(int.from_bytes(arc.read(4),'big'))
            if wide and name==base+'surface.so':
                data=Path('out/desktop.so').read_bytes()
            if wide and name==base+'launch':
                data=data.replace(b'--width=480 --height=320',b'--width=1060 --height=480')
            entry(name,0o100755,data,10148)
    entry("TRAILER!!!",0)
kernel=Path(".local/linux")
if hashlib.sha256(kernel.read_bytes()).hexdigest()!="0c57da85c644612106cba32d3528151c73b752ad72eb0f20b898f677406e5e65":raise ValueError("kernel")
cmd=[".local/qemu/qemu-system-aarch64.exe","-machine","virt","-cpu","cortex-a72","-accel","tcg","-m","2048","-nodefaults","-display","none","-nic","none","-monitor","none","-serial","stdio","-no-reboot","-kernel",str(kernel),"-initrd","out/gui-initrd","-append","console=ttyAMA0 rdinit=/init panic=1 quiet"]
import sys
display=None
if kms:
    from kms import Kms
    display=Kms(cmd)
elif "--panel" in sys.argv:
    from panel import Panel
    display=Panel()
elif "--ramfb" in sys.argv:
    from ramfb import Display
    display=Display()
with subprocess.Popen(cmd,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,stdin=subprocess.PIPE) as vm:
    timer=threading.Timer(170 if display else 70,vm.kill)
    timer.start()
    try:
        import time
        shots=[]
        for line in vm.stdout:
            print(line.decode(errors="replace").strip(),flush=True)
            if line.startswith(b'MS05F '):
                frame=vm.stdout.read(width*height*4)
                im=Image.frombytes("RGB",(width,height),frame,"raw","BGRX")
                im.save("out/gui-%d.png"%len(shots))
                if display:display.present(frame,len(shots))
                shots.append(im)
                if len(shots)==4:break
                time.sleep(4)
                if len(shots)==2:
                    for m in [(1,1,125+dx,175+dy),(1,2,125+dx,175+dy),(2,30,1,0),(2,30,0,0)]:
                        vm.stdin.write(struct.pack('>BBHHH',*m,0));vm.stdin.flush()
                        time.sleep(.15)
                vm.stdin.write(bytes([3])+bytes(7));vm.stdin.flush()
        else:raise SystemExit("No complete output")
        def ink(im):
            return sum(im.getpixel((x+dx,y+dy))[0]<175 for x in range(120,206) for y in range(155,195))
        before,after=ink(shots[1]),ink(shots[-1])
        print("Editor ink pixels",before,after)
        if after<=before+25 or line.strip()!=b"MS05F 4":
            raise SystemExit("Editor did not show a new character after four input events")
        print('GUI_PASS')
    finally:
        timer.cancel()
        vm.kill()
        if display:display.close()
