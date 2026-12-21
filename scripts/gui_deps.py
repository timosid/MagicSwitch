import concurrent.futures, hashlib, io, json, pathlib, subprocess, tarfile, sys, tempfile
P=pathlib.Path
def get(arch,item):
    name,(path,sha)=item
    cache=P('.local')/('gui-'+arch)
    cache.mkdir(exist_ok=True,parents=True)
    dest=cache/(name+'.deb')
    if dest.exists() and hashlib.sha256(dest.read_bytes()).hexdigest()==sha:
        return dest
    # Retry outside curl too, since the Windows process itself can crash.
    with tempfile.TemporaryDirectory(dir=cache) as tmp:
        part=P(tmp)/dest.name
        for host in ('deb.debian.org','ftp.debian.org','deb.debian.org'):
            part.unlink(missing_ok=True)
            result=subprocess.run(["curl.exe","--proto","=https","-fsSL",
                "--connect-timeout","15","--max-time","90",
                f"https://{host}/debian/{path}","-o",str(part)])
            if result.returncode:
                print(f"{host} {name}: curl exited {result.returncode}",file=sys.stderr)
                continue
            if hashlib.sha256(part.read_bytes()).hexdigest()!=sha:
                raise ValueError(f"{name}: SHA-256 mismatch on {host}")
            part.replace(dest)
            return dest
    raise RuntimeError(f"Cannot download {name} for {arch}")
def packages(arch,lock):
    with concurrent.futures.ThreadPoolExecutor(6) as pool:
        yield from pool.map(lambda item:get(arch,item),json.loads(P(lock).read_text()).items())
def contents(dest):
    data=subprocess.check_output(["tar.exe","-xOf",str(dest),"data.tar.xz"])
    return tarfile.open(fileobj=io.BytesIO(data))
if __name__=='__main__':
    for arch in ['amd64','arm64']:
        for dest in packages(arch,'scripts/gui-'+arch+'.lock'):
            if dest.stem.endswith('-dev'):
                with contents(dest) as t:
                    for m in t:
                        if m.isfile() and m.name.startswith('./usr/include/'):
                            t.extract(m,'.local/headers-'+arch,filter='data')
        print(arch,'ready')
