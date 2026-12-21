from gui_deps import *
with tarfile.open("out/xfce.tar","w") as out:
    for dest in packages("arm64","scripts/xfce.lock"):
        with contents(dest) as t:
            for m in t:
                if not m.name.startswith(("./usr/lib/","./usr/share/","./usr/bin/","./usr/libexec/","./etc/")):continue
                if m.name.startswith(("./usr/share/locale/","./usr/share/doc/","./usr/share/man/")):continue
                if m.isfile() or m.issym():
                    out.addfile(m,t.extractfile(m) if m.isfile() else None)
