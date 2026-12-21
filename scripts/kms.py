"""Only for disposable QEMU virt. No connection to Android hardware."""
import hashlib, lzma, re, tarfile, io, json, socket, time
from pathlib import Path
from PIL import Image

def modules(entry):
    package=Path(".local/display64.deb").read_bytes()
    if hashlib.sha256(package).hexdigest()!="cc5be026b4113d670d4355f719b7a0103297a36e59717e45a89d0fbd985af041":
        raise ValueError("Debian kernel modules")
    start=package.index(b"data.tar.xz")+60
    files={}
    with tarfile.open(fileobj=io.BytesIO(package[start:]),mode="r|xz") as archive:
        for m in archive:
            if m.name.endswith(".ko.xz"):
                files[Path(m.name).name[:-6].replace("-","_")]=archive.extractfile(m).read()
    done=set()
    def add(name):
        if name in done:return
        data=lzma.decompress(files[name])
        deps=re.search(rb"\x00depends=([^\x00]*)",data)[1].decode()
        for dep in deps.split(","):
            if dep:add(dep.replace("-","_"))
        entry("mod%d"%len(done),0o100600,data)
        done.add(name)
        print("Module",name)
    add("virtio_mmio")
    add("virtio_gpu")

class Kms:
    def __init__(self,cmd):
        with socket.socket() as sock:
            sock.bind(("127.0.0.1",0))
            self.addr=sock.getsockname()
        cmd.extend(["-global","virtio-mmio.force-legacy=false","-device","virtio-gpu-device,xres=800,yres=600","-qmp",
                    "tcp:127.0.0.1:%d,server=on,wait=off"%self.addr[1]])
    def present(self,frame,index):
        if index==0:
            self.sock=socket.create_connection(self.addr,5)
            self.stream=self.sock.makefile("rb")
            assert "QMP" in json.loads(self.stream.readline())
            self.call("qmp_capabilities")
        time.sleep(.5)
        path="out/kms%d.ppm"%index
        self.call("screendump",filename=path)
        with Image.open(path) as im:
            x,y=(im.width-480)//2,(im.height-320)//2
            actual=im.crop((x,y,x+480,y+320)).convert("RGB")
            expected=Image.frombytes("RGB",(480,320),frame,"raw","BGRX")
            if actual.tobytes()!=expected.tobytes():raise ValueError("scanout mismatch")
            print("KMS_FRAME_PASS",index,im.size)
    def call(self,op,**kw):
        self.sock.sendall(json.dumps({"execute":op,"arguments":kw}).encode()+b"\n")
        while True:
            result=json.loads(self.stream.readline())
            if "error" in result:raise ValueError(result)
            if "return" in result:return
    def close(self):
        if hasattr(self,"sock"):self.sock.close()
