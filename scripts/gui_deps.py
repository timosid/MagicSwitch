import concurrent.futures, hashlib, io, json, pathlib, subprocess, tarfile, sys
P=pathlib.Path
def get(arch,item):
    name,(path,sha)=item
    cache=P('.local')/('gui-'+arch)
    cache.mkdir(exist_ok=True,parents=True)
    dest=cache/(name+'.deb')
    if not dest.exists() or hashlib.sha256(dest.read_bytes()).hexdigest()!=sha:
        subprocess.run(["curl.exe","--proto","=https","-fsSL","--retry","3","https://deb.debian.org/debian/"+path,"-o",str(dest)],check=True)
    if hashlib.sha256(dest.read_bytes()).hexdigest()!=sha:raise ValueError(name)
    return dest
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
