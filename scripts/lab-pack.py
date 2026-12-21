import gzip, hashlib, pathlib
for arch in ('amd64','arm64'):
    raw=gzip.decompress(pathlib.Path(f'out/gui-{arch}.ms').read_bytes())
    digest=hashlib.sha256(raw).hexdigest()
    pin=pathlib.Path(f'app/lab/assets/{arch}.raw.sha')
    if digest!=pin.read_text().strip():raise SystemExit(f'Unexpected {arch} Weston payload SHA-256: {digest}')
    pathlib.Path(f'out/weston-{arch}.msraw').write_bytes(raw)
    print(arch,digest)
