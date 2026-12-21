"""Audit packaged ELF imports, manifest and DEX. No guest launchers in this APK."""
import argparse, os, re, subprocess, tempfile, zipfile
from pathlib import Path
if not __debug__:
    raise RuntimeError("Run APK checks without python -O")
cli=argparse.ArgumentParser(description=__doc__)
cli.add_argument("apk")
cli.add_argument("aapt")
cli.add_argument("--compare", help="Check all non-signature payloads against another build")
args=cli.parse_args()
apk,aapt=args.apk,args.aapt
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
        assert {"chroot","unshare","setresuid","prctl","pipe2","poll","waitpid","fork"}<=imports
        assert not imports.intersection("execve execv execvp execl system popen mount umount umount2 reboot unlink rename chmod chown ptrace connect bind listen".split()),imports
        assert all(k in elf for k in (b"pidfd_open",b"child_mnt",b"child_reap",b"pidfd_exit",b"pipe_eof",b"pidfd_signal0"))
        assert all(k not in elf for k in (b"TREE_PASS",b"controller_crash",b"guard_crash"))
    assert {n for n in z.namelist() if not n.startswith("META-INF/") and not n.endswith("/")}==expected
    dex=z.read("classes.dex")
    for marker in (b"GuestSession;",b"libmsguest",b"libmsgui",b"BOOT_COMPLETED",b"setenforce",b"/dev/block",b"remount"):
        assert marker not in dex
    if args.compare:
        with zipfile.ZipFile(args.compare) as other:
            assert not other.testzip() and len(set(other.namelist()))==len(other.namelist())
            assert {n for n in other.namelist() if not n.startswith("META-INF/") and not n.endswith("/")}==expected
            for name in sorted(expected):
                assert z.read(name)==other.read(name),name
        print("PROBE_PAYLOAD_MATCH manifest resources DEX arm64-v8a x86_64")
xml=subprocess.check_output([aapt,"dump","xmltree",apk,"--file","AndroidManifest.xml"]).decode()
assert "org.magicswitch.probe" in xml
assert re.findall(r"E: ([\w-]+)",xml)==["manifest","uses-sdk","application","activity","intent-filter","action","category"],xml
assert not any(k in xml for k in ("sharedUserId","debuggable","persistent","BOOT_COMPLETED"))
print("PROBE_APK_PASS arm64-v8a x86_64")
