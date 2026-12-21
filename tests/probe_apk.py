"""Audit packaged ELF imports, manifest and DEX. No guest launchers in this APK."""
import os, re, subprocess, sys, tempfile, zipfile
from pathlib import Path
apk, aapt=sys.argv[1:]
sdk=Path(aapt).resolve().parents[2]
ndk=Path(os.environ.get("ANDROID_NDK_HOME",sdk/"ndk/27.2.12479018"))
readelf=ndk/"toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe"
with zipfile.ZipFile(apk) as z, tempfile.TemporaryDirectory() as d:
    expected={"AndroidManifest.xml","resources.arsc","classes.dex"}
    assert not z.testzip() and len(set(z.namelist()))==len(z.namelist())
    for abi,machine in (("x86_64",62),("arm64-v8a",183)):
        name=f"lib/{abi}/libmsprobe.so"
        expected.add(name)
        elf=z.read(name)
        assert elf[:5]==b"\x7fELF\x02" and int.from_bytes(elf[18:20],"little")==machine
        f=Path(d)/"probe.so"
        f.write_bytes(elf)
        symbols=subprocess.check_output([readelf,"--dyn-syms","--wide",f],text=True)
        imports=set(re.findall(r"UND\s+([a-zA-Z_][a-zA-Z_0-9]*)",symbols))
        assert {"chroot","unshare","setresuid","prctl"}<=imports
        assert not imports.intersection("execve execv execvp execl system popen mount umount umount2 reboot unlink rename chmod chown ptrace connect bind listen".split()),imports
    assert {n for n in z.namelist() if not n.startswith("META-INF/") and not n.endswith("/")}==expected
    dex=z.read("classes.dex")
    for marker in (b"GuestSession;",b"libmsguest",b"libmsgui",b"BOOT_COMPLETED",b"setenforce",b"/dev/block",b"remount"):
        assert marker not in dex
xml=subprocess.check_output([aapt,"dump","xmltree",apk,"--file","AndroidManifest.xml"]).decode()
assert "org.magicswitch.probe" in xml
assert re.findall(r"E: ([\w-]+)",xml)==["manifest","uses-sdk","application","activity","intent-filter","action","category"],xml
assert not any(k in xml for k in ("sharedUserId","debuggable","persistent","BOOT_COMPLETED"))
print("PROBE_APK_PASS arm64-v8a x86_64")
