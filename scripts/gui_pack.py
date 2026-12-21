from gui_deps import *
import struct, gzip, posixpath
def generate(arch):
    files={}
    notices=P('out/gui-assets/notices')/arch
    notices.mkdir(exist_ok=True,parents=True)
    links={}
    for dest in packages(arch,'scripts/gui-'+arch+'.lock'):
        if dest.stem.endswith('-dev'):continue
        with contents(dest) as t:
            for m in t:
                path=m.name.removeprefix('./')
                if m.isfile() and path.startswith('usr/share/doc/') and path.endswith('/copyright'):
                    (notices/(dest.stem+'.txt')).write_bytes(t.extractfile(m).read())
                if not (path.startswith(('usr/lib/','usr/lib64/','usr/libexec/weston','usr/share/weston/','usr/share/X11/xkb/','usr/share/fontconfig/','etc/fonts/')) or path in ['usr/bin/'+x for x in ('dash','sleep','mkdir','weston','weston-editor','weston-simple-shm','weston-eventdemo')] or path.endswith('DejaVuSansMono.ttf')):continue
                if m.isfile():files[path]=t.extractfile(m).read()
                if m.issym():links[path]=posixpath.normpath(posixpath.join(posixpath.dirname(path),m.linkname)).lstrip('/')
    for _ in range(3):
        for p,q in links.items():
            if q in files:files[p]=files[q]
    files['weston.ini']=b'[input-method]\npath=\n[shell]\nlocking=false\n'
    files['dev/null']=b''
    files['bin/sh']=files['usr/bin/dash']
    loader='ld-linux-'+('x86-64' if arch=='amd64' else 'aarch64')+'.so.'+('2' if arch=='amd64' else '1')
    files[('lib64/' if arch=='amd64' else 'lib/')+loader]=next(v for k,v in files.items() if k.endswith('/'+loader))
    files['surface.so']=P('out/surface-'+arch+'.so').read_bytes()
    files['launch']=P('graphics/launch.sh').read_text().encode()
    files['fonts.conf']=b'<fontconfig><dir>/usr/share/fonts</dir><cachedir>/tmp/fonts</cachedir></fontconfig>'
    files['etc/passwd']=b'guest:x:10148:10148::/tmp:/bin/sh\n'
    data=P('out/gui-'+arch+'.ms')
    with data.open('wb') as raw, gzip.GzipFile(filename='',fileobj=raw,mode='wb',mtime=0,compresslevel=2) as out:
        out.write(struct.pack('>II',0x4d533035,len(files)))
        for k,v in sorted(files.items()):
            out.write(struct.pack('>H',len(k))+k.encode()+struct.pack('>I',len(v))+v)
    print(arch,len(files),sum(map(len,files.values())),data.stat().st_size)
    hashes=P('out/gui-assets')
    hashes.mkdir(exist_ok=True)
    (hashes/(arch+'.sha')).write_text(hashlib.sha256(data.read_bytes()).hexdigest())
if __name__=='__main__':
    for arch in ['amd64','arm64']:generate(arch)
