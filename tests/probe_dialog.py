"""Root Probe r4 cancellation, denial and cold restart on a disposable AOSP AVD.

Run after scripts/probe-avd.ps1. This test never interacts with a root manager,
the device lock screen or an Android permission prompt. No UI dump is saved.
"""
import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as ET


PACKAGE = "org.magicswitch.probe"
COMPONENT = PACKAGE + "/.Probe"
SHA256 = "6b780c46210ec3f436e5559f6233cd82bee451345c3096ceaa453b365f4cbd78"


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


class ProbeDialog:
    def __init__(self, serial):
        require(re.fullmatch(r"emulator-[0-9]+", serial), "Emulator required")
        self.serial = serial

    def adb(self, *args):
        p = subprocess.run(["adb", "-s", self.serial, *args], capture_output=True, timeout=150)
        require(p.returncode == 0, "AVD command failed")
        return p.stdout.decode("utf-8", errors="replace").strip()

    def shell(self, command):
        return self.adb("shell", command)

    def check_target(self):
        require(self.adb("emu", "avd", "name").splitlines()[:1] == ["Clock35"],
                "Only the dedicated Clock35 AVD is allowed")
        info = self.shell("getprop ro.kernel.qemu;getprop ro.build.type;getprop ro.product.cpu.abi;"
                          "getprop ro.build.version.sdk;getprop sys.boot_completed;id -u;getenforce")
        require(info.splitlines() == ["1", "userdebug", "x86_64", "35", "1", "2000", "Enforcing"],
                "Expected booted AOSP API 35 x86_64 userdebug AVD")
        path = self.shell("pm path " + PACKAGE).removeprefix("package:")
        require(re.fullmatch(r"/data/app/[-a-zA-Z0-9_=+~]+/org\.magicswitch\.probe-[-a-zA-Z0-9_=+~]+/base\.apk",
                             path), "Unexpected Probe path")
        require(self.shell("sha256sum " + path).split()[:1] == [SHA256], "Expected the published r4")

    def preflight(self):
        text = self.shell("dumpsys activity " + COMPONENT + " ms-preflight")
        return dict(re.findall(r"MS_PREFLIGHT (\w+)=([A-Z0-9_]+)", text))

    def await_status(self, expected):
        for _ in range(15):
            now = self.preflight()
            if all(now.get(k) == v for k, v in expected.items()):
                require(now.get("storage_check") == "PASS" and now.get("revision") == "4",
                        "Unexpected preflight")
                return now
            time.sleep(2)
        raise TimeoutError("Probe did not reach expected state")

    def tap(self, label, resource):
        raw = self.adb("exec-out", "uiautomator", "dump", "/dev/tty")
        first, last = raw.find("<?xml"), raw.find("</hierarchy>")
        require(0 <= first < last and len(raw) < 262144, "Missing AVD layout")
        view = ET.fromstring(raw[first:last + len("</hierarchy>")])
        choices = [e for e in view.iter("node") if e.get("package") == PACKAGE
                   and e.get("resource-id") == resource and e.get("text", "").casefold() == label.casefold()
                   and e.get("enabled") == "true" and e.get("clickable") == "true"]
        require(len(choices) == 1, "Expected a unique Probe button. Resolve AVD overlays manually")
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", choices[0].get("bounds")))
        require(x2 > x1 and y2 > y1, "Button not visible")
        focus = self.shell("dumpsys window | grep 'mCurrentFocus='")
        require(f" u0 {PACKAGE}/{PACKAGE}.Probe" in focus, "Foreground changed, refusing to tap")
        self.shell(f"input tap {(x1+x2)//2} {(y1+y2)//2}")
        time.sleep(2)

    def run(self):
        self.check_target()
        baseline = self.shell("pidof system_server; getenforce;getprop sys.boot_completed")
        require(re.fullmatch(r"[1-9][0-9]*\r?\nEnforcing\r?\n1", baseline), "Missing baseline")
        ready = {"root": "NOT_REQUESTED", "step": "READY", "result": "NOT_TESTED"}
        self.await_status(ready)
        self.tap("Проверить изоляцию через su", "")
        self.tap("Отмена", "android:id/button2")
        self.await_status(ready)
        print("DIALOG_CANCEL_PASS root=NOT_REQUESTED", flush=True)
        self.tap("Проверить изоляцию через su", "")
        self.tap("Запросить su", "android:id/button1")
        denial = self.await_status({"result": "BLOCKED"})
        require(denial.get("root") in {"SU_PERMISSION_DENIED", "SU_NOT_FOUND", "DENIED_OR_FAILED"},
                "Expected an explicit app-level su denial")
        require(self.shell("pidof " + PACKAGE).isdigit(), "App did not survive denial")
        print("APP_SU_DENIAL_CONFIRMED", denial["root"], "BLOCKED", flush=True)
        self.shell("am force-stop " + PACKAGE)
        require(self.shell("pidof " + PACKAGE + " || echo STOPPED") == "STOPPED", "App still running")
        self.shell("am start -W -n " + COMPONENT)
        self.await_status(ready)
        require(self.shell("pidof system_server; getenforce;getprop sys.boot_completed") == baseline,
                "Host baseline changed")
        print("REOPEN_NO_RETRY root=NOT_REQUESTED result=NOT_TESTED")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--serial", default="emulator-5574")
    ProbeDialog(cli.parse_args().serial).run()
