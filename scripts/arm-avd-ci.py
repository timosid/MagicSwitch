"""Disposable ARM64 API 35 AVD on an isolated Linux x86_64 CI runner.

Never selects an existing ADB device. Only synthetic tests and the diagnostic
APK are allowed here. The emulator's raw boot log stays in the temp directory.
"""
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time


PORT = 5580
SERIAL = f"emulator-{PORT}"
ROOT = Path(__file__).resolve().parents[1]
NAME = "MagicProbe" + secrets.token_hex(4)
STATUS = {
    "Linux version ": "kernel",
    "init first stage started": "init",
    "apexd-bootstrap: Activated": "bootstrap",
    "starting service 'lmkd'": "lmkd",
    "starting service 'adbd'": "adbd",
    "starting service 'zygote'": "zygote",
    "boot_completed": "boot",
}


def adb(*args, timeout=10):
    p = subprocess.run(["adb", "-s", SERIAL, *args], text=True, timeout=timeout,
                       stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    return p.stdout.strip() if p.returncode == 0 else ""


def config(home):
    path = home / f"{NAME}.avd"
    path.mkdir(parents=True)
    (home / f"{NAME}.ini").write_text(f"path={path}\ntarget=android-35\n")
    (path / "config.ini").write_text(f"""AvdId={NAME}
abi.type=arm64-v8a
hw.cpu.arch=arm64
hw.cpu.ncore=1
hw.ramSize=2560
hw.lcd.width=480
hw.lcd.height=854
hw.lcd.density=200
hw.keyboard=yes
disk.dataPartition.size=4G
image.sysdir.1=system-images/android-35/default/arm64-v8a/
tag.id=default
tag.display=Default
vm.heapSize=256
""")


def wait_boot(emulator, log):
    started = time.monotonic()
    seen = set()
    # Do not publish raw boot logs, user data or ADB key material.
    while time.monotonic() - started < 1800:
        time.sleep(8)
        boot = log.read_text(errors="replace")[-1_000_000:]
        for needle, stage in STATUS.items():
            if needle in boot and stage not in seen:
                print("BOOT", stage, flush=True)
                seen.add(stage)
        fatal = re.search(r"critical process '([a-z0-9._-]{1,48})' exited|Kernel panic|InitFatalReboot", boot)
        if fatal:
            raise RuntimeError(f"AVD boot failed before tests: {fatal[0]}")
        if emulator.poll() is not None:
            for line in boot.splitlines()[-50:]:
                if re.search(r"ERROR|PANIC|not found|not available|invalid|unsupported|cannot open", line, re.I):
                    if not re.search("key|auth|token|password|serial|address", line, re.I):
                        print(line[:200])
            raise RuntimeError(f"AVD terminated during boot (exit {emulator.returncode})")
        try:
            if adb("get-state") != "device":
                continue
            if adb("emu", "avd", "name").splitlines()[:1] != [NAME]:
                raise RuntimeError("ADB transport does not belong to this job")
            if adb("shell", "getprop", "sys.boot_completed") == "1":
                print("AVD_READY", flush=True)
                return
        except subprocess.TimeoutExpired:
            continue
    raise TimeoutError("ARM64 API 35 AVD never reached sys.boot_completed")


def run(sdk, temp):
    if not sys.platform.startswith("linux") or os.environ.get("GITHUB_ACTIONS") != "true":
        raise RuntimeError("Requires a clean ephemeral GitHub-hosted Linux runner")
    if not shutil.which("adb") or not shutil.which("pwsh"):
        raise RuntimeError("Missing ADB or PowerShell")
    for port in (PORT, PORT + 1):
        with socket.socket() as test:
            test.bind(("127.0.0.1", port))
    subprocess.run(["adb", "start-server"], check=True, timeout=25)
    inventory = subprocess.check_output(["adb", "devices"], text=True, timeout=10)
    if inventory.strip().splitlines() != ["List of devices attached"]:
        raise RuntimeError("Expected an empty ADB inventory")
    home = temp / "avds"
    config(home)
    emu = sdk / "emulator"
    engine = emu / "qemu/linux-x86_64/qemu-system-aarch64-headless"
    env = dict(os.environ, ANDROID_AVD_HOME=str(home), ANDROID_HOME=str(sdk),
               ANDROID_SDK_ROOT=str(sdk), ANDROID_EMULATOR_LAUNCHER_DIR=str(emu),
               LD_LIBRARY_PATH=":".join(str(emu / d) for d in (
                   "lib64", "lib64/qt/lib", "lib64/gles_swiftshader", "lib64/libstdc++")))
    # The generic launcher refuses a foreign ISA on x86_64. The SDK's
    # AArch64 system emulator is experimental in TCG mode. virt provides PCI.
    # Use one instruction per translation block. The ordinary translator
    # repeatedly failed during lmkd initialization in the stock API 35 image.
    cmd = [str(engine), "-avd", NAME, "-port", str(PORT), "-accel", "off",
           "-no-window", "-no-snapshot", "-no-boot-anim", "-no-audio",
           "-gpu", "swiftshader_indirect", "-feature", "-Vulkan", "-cores", "1",
           "-show-kernel", "-qemu", "-machine", "type=virt", "-cpu", "cortex-a57",
           "-singlestep", "-no-reboot", "-icount", "shift=3,align=off,sleep=on"]
    log = temp / "boot.log"
    with log.open("wb") as stream:
        avd = subprocess.Popen(cmd, stdin=subprocess.DEVNULL, env=env,
                               stdout=stream, stderr=subprocess.STDOUT)
        try:
            wait_boot(avd, log)
            for script, extra in (("supervision-test", ["-Repeat", "5"]), ("probe-avd", [])):
                if avd.poll() is not None or adb("emu", "avd", "name").splitlines()[:1] != [NAME]:
                    raise RuntimeError("Lost AVD")
                subprocess.run(["pwsh", "-NoProfile", "-File", f"./scripts/{script}.ps1",
                                "-Serial", SERIAL, "-Abi", "arm64-v8a", *extra],
                               check=True, timeout=360, cwd=ROOT)
            subprocess.run(["pwsh", "-NoProfile", "-File", "./scripts/probe-test.ps1",
                            "-Report", "out/probe-avd-arm64.txt"], check=True, timeout=90, cwd=ROOT)
        finally:
            if avd.poll() is None:
                avd.terminate()
                try:
                    avd.wait(timeout=30)
                except subprocess.TimeoutExpired:
                    avd.kill()
                    avd.wait(timeout=10)


if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="ms-arm-avd-") as work:
        run(Path(os.environ["MS_TEST_SDK"]), Path(work))
