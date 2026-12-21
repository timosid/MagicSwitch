from pathlib import Path
with Path("out/desktop_assets.h").open("w") as out:
    for name,file in (("module","out/desktop.so"),("script","graphics/desktop.sh"),("bridge","graphics/bridge.py")):
        data=Path(file).read_bytes()
        if name!="module":data=data.replace(bytes([13,10]),bytes([10]))
        print("static const unsigned char "+name+"_bytes[]={"+",".join(map(str,data))+"};",file=out)
