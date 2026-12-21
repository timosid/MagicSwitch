"""Check the actual distribution, including merged permissions and dex strings."""
import subprocess, sys, zipfile, re

apk, aapt = sys.argv[1:]
with zipfile.ZipFile(apk) as z:
    assert not z.testzip()
    assert len(set(z.namelist())) == len(z.namelist())
    for name in z.namelist():
        assert name in ("AndroidManifest.xml", "classes.dex", "resources.arsc") or name.startswith("META-INF/"), name
    dex = z.read("classes.dex")
    for marker in (b"\x02su\x00", b"libmsguest", b"libmsgui", b"GuestSession;", b"Desktop;", b"Terminal;", b"BOOT_COMPLETED", b"setenforce", b"/dev/block", b"remount"):
        assert marker not in dex, marker
xml = subprocess.check_output([aapt,"dump","xmltree",apk,"--file","AndroidManifest.xml"]).decode()
assert "org.magicswitch.inspect" in xml and "org.magicswitch.Main" in xml
assert re.findall(r"E: ([\w-]+)",xml) == ["manifest","uses-sdk","uses-permission","application","activity","intent-filter","action","category"], xml
assert "android.permission.INTERNET" in xml
assert not any(k in xml for k in ("sharedUserId","debuggable","persistent","BOOT_COMPLETED"))
print("INSPECT_APK_PASS")
