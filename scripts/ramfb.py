"""Forward real MS05 frames to a second, bare-metal ARM64 display board."""
import sys, zipfile, itertools, json, socket, subprocess, threading, time
from pathlib import Path
from PIL import Image

class Display:
    def __init__(self):
        firmware=Path("out/display/ramfb.elf")
        if "--apk" in sys.argv:
            with zipfile.ZipFile(sys.argv[sys.argv.index("--apk")+1]) as apk:
                data=apk.read("assets/ramfb-virt.elf")
            if data!=firmware.read_bytes():raise ValueError("Firmware mismatch")
            firmware=firmware.with_name("verified.elf")
            firmware.write_bytes(data)
        self.serial=None
        self.conn=None
        self.stream=None
        with socket.socket() as listener,socket.socket() as serial:
            serial.bind(("127.0.0.1",0))
            serial.listen(1)
            serial.settimeout(10)
            listener.bind(("127.0.0.1",0))
            listener.listen(1)
            listener.settimeout(10)
            endpoint="tcp:127.0.0.1:%d"%listener.getsockname()[1]
            cmd=[".local/qemu/qemu-system-aarch64.exe","-machine","virt","-cpu","cortex-a72",
                 "-m","128","-nodefaults","-nic","none","-display","sdl" if "--window" in sys.argv else "none","-device","ramfb",
                 "-serial","tcp:127.0.0.1:%d"%serial.getsockname()[1],"-qmp",endpoint,"-kernel",str(firmware)]
            self.vm=subprocess.Popen(cmd,stdin=subprocess.PIPE,stdout=subprocess.PIPE)
            self.timer=threading.Timer(180,self.vm.kill)
            self.timer.start()
            try:
                self.serial,_=serial.accept()
                self.serial.settimeout(25)
                self.conn,_=listener.accept()
                self.conn.settimeout(8)
                self.stream=self.conn.makefile("rb")
                if "QMP" not in json.loads(self.stream.readline()):raise ValueError("QMP")
                self.call("qmp_capabilities")
                self.expect(b"R")
            except BaseException:
                self.close()
                raise

    def expect(self,byte):
        actual=self.serial.recv(1)
        if actual!=byte:raise RuntimeError(f"Display expected {byte}, received {actual}")

    def call(self,name,**args):
        self.conn.sendall(json.dumps({"execute":name,"arguments":args}).encode()+b"\n")
        while True:
            result=json.loads(self.stream.readline())
            if "event" in result:continue
            if "return" not in result:raise RuntimeError(result)
            return

    def present(self,frame,index):
        if len(frame)!=480*320*4:raise ValueError("Frame length")
        encoded=bytearray()
        for pixel,run in itertools.groupby(memoryview(frame).cast("I")):
            n=sum(1 for _ in run)
            while n:
                count=min(n,255)
                encoded.append(count)
                encoded.extend((pixel&0xffffff).to_bytes(3,"little"))
                n-=count
        self.serial.sendall(encoded)
        self.expect(b"F")
        expected=Image.frombytes("RGB",(480,320),frame,"raw","BGRX")
        for _ in range(10):
            time.sleep(.1)
            self.call("screendump",filename="out/display/output.ppm")
            with Image.open("out/display/output.ppm") as scan:
                if scan.size==expected.size and scan.convert("RGB").tobytes()==expected.tobytes():
                    scan.save(f"out/display/scan-{index}.png")
                    print("RAMFB_MATCH",index,flush=True)
                    return
        raise RuntimeError("Display pixels differ")

    def close(self):
        self.timer.cancel()
        self.vm.kill()
        self.vm.wait()
        if self.stream:self.stream.close()
        if self.conn:self.conn.close()
        if self.serial:self.serial.close()
