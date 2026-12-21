import zipfile, subprocess, sys
from pathlib import Path
apk, aapt=sys.argv[1:]
with zipfile.ZipFile(apk) as z:
    assert not z.testzip()
    assert len(set(z.namelist()))==len(z.namelist())
    expected={"AndroidManifest.xml","classes.dex","resources.arsc"}
    for abi,arch in [("arm64-v8a","arm64"),("x86_64","amd64")]:
        pin=f"assets/{arch}.raw.sha"
        expected.add(pin)
        assert z.read(pin).strip()==Path("app/lab",pin).read_bytes().strip()
        for lib in ("guest","gui"):
            expected.add(f"lib/{abi}/libms{lib}.so")
    assert {n for n in z.namelist() if not n.startswith("META-INF/")}-{"lib/","lib/arm64-v8a/","lib/x86_64/"}==expected,z.namelist()
xml=subprocess.check_output([aapt,"dump","xmltree",apk,"--file","AndroidManifest.xml"]).decode()
assert "MagicSwitch Lab" in xml
assert not any(k in xml for k in ("sharedUserId","debuggable","persistent","BOOT_COMPLETED","E: receiver","E: service"))
print("LAB_APK_PASS")
