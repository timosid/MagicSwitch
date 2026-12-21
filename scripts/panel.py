"""Forward only the ARM64 lab's fixed-size Weston frames over authorized ADB."""
import socket,subprocess
from contextlib import ExitStack

class Panel:
    def __init__(self):
        self.stack=ExitStack()
        key="localabstract:magicswitch_weston_058"
        try:
            server=self.stack.enter_context(socket.socket())
            server.bind(("127.0.0.1",0))
            server.listen(1)
            server.settimeout(12)
            subprocess.run(["adb","reverse","--no-rebind",key,"tcp:"+str(server.getsockname()[1])],check=True)
            self.stack.callback(subprocess.run,["adb","reverse","--remove",key])
            subprocess.run(["adb","shell","am","start","-W","-n","org.magicswitch.sessionlab/.Panel"],check=True,timeout=15)
            self.conn=self.stack.enter_context(server.accept()[0])
            self.conn.settimeout(10)
        except BaseException:
            self.close()
            raise
    def present(self,frame,index):
        if len(frame)!=480*320*4:raise ValueError("Frame length")
        self.conn.sendall(b"MS58"+frame)
        if self.conn.recv(1)!=b"\x01":raise RuntimeError("Panel did not acknowledge post")
        print("PANEL_POST",index,flush=True)
    def close(self):
        self.stack.close()
