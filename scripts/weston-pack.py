"""Build the offline Weston's test payload from pinned Debian trixie ARM64 packages."""
import concurrent.futures, hashlib, io, json, pathlib, subprocess, tarfile
cache = pathlib.Path(".local/weston")
cache.mkdir(exist_ok=True, parents=True)
def fetch(item):
    name,(path,sha)=item
    dest=cache/(name+".deb")
    if not dest.exists():
        subprocess.run(["curl.exe","--proto","=https","-fsSL","--retry","2","https://deb.debian.org/debian/"+path,"-o",str(dest)],check=True)
    if hashlib.sha256(dest.read_bytes()).hexdigest()!=sha:
        raise ValueError(name)
    return dest

with concurrent.futures.ThreadPoolExecutor(6) as pool, tarfile.open("out/weston.tar","w") as out:
    for dest in pool.map(fetch,json.loads(pathlib.Path("scripts/weston.lock").read_text()).items()):
        data=subprocess.check_output(["tar.exe","-xOf",str(dest),"data.tar.xz"])
        with tarfile.open(fileobj=io.BytesIO(data)) as package:
            for entry in package:
                if entry.name.startswith(("./usr/lib/","./usr/share/X11/xkb/","./usr/share/weston/","./usr/bin/weston")):
                    if entry.isfile() or entry.issym():
                        out.addfile(entry,package.extractfile(entry) if entry.isfile() else None)
