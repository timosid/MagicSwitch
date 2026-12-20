"""Run only on an isolated bench. No disks, network, guest agent or host shares."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import threading
import time

args = argparse.ArgumentParser()
args.add_argument("--qemu", default=".local/qemu/qemu-system-aarch64.exe")
args.add_argument("--kernel", default=".local/linux")
args.add_argument("--interactive", action="store_true")
a = args.parse_args()
if hashlib.sha256(Path(a.kernel).read_bytes()).hexdigest() != "0c57da85c644612106cba32d3528151c73b752ad72eb0f20b898f677406e5e65":
    sys.exit("Unexpected Debian kernel SHA-256")
cmd = [a.qemu, "-machine", "virt", "-cpu", "cortex-a72", "-accel", "tcg",
       "-m", "2048", "-nodefaults", "-display", "none", "-nic", "none",
       "-monitor", "none", "-serial", "stdio", "-no-reboot", "-kernel", a.kernel,
       "-initrd", "out/initrd", "-append", "console=ttyAMA0 rdinit=/init panic=1 quiet"]
if a.interactive:
    sys.exit(subprocess.call(cmd))
check = b"""set -e
test "$(uname -m)" = aarch64
test "$(dpkg --print-architecture)" = arm64
. /etc/os-release
test "$ID" = debian && test "$VERSION_ID" = 13 || exit 1
echo "$PRETTY_NAME"
uname -a
dpkg --print-architecture
/bin/dash -c 'echo $((6*7))' > /tmp/answer
test "$(cat /tmp/answer)" = 42
echo "CLI_PASS_$(cat /tmp/answer)"
"""
with subprocess.Popen(cmd, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                      stderr=subprocess.STDOUT) as vm:
    timer = threading.Timer(300,vm.kill)
    timer.start()
    try:
        for line in vm.stdout:
            print(line.decode(errors="replace").rstrip(),flush=True)
            if line.strip()==b"MAGIC_READY":
                time.sleep(1)
                for command in check.splitlines(keepends=True):
                    for byte in command:
                        vm.stdin.write(bytes([byte]))
                        vm.stdin.flush()
                        time.sleep(.02)
                    time.sleep(.4)
            if line.strip()==b"SHELL_EXIT":
                sys.exit("Shell exited before completing checks")
            if line.strip()==b"CLI_PASS_42":
                break
        else:
            sys.exit("Guest exited or timed out before CLI test completed")
    finally:
        timer.cancel()
        vm.kill()
