import os, io, tarfile

D = '/data/local/tmp/debs'

def deb_extract(path, outdir):
    with open(path, 'rb') as f:
        if f.read(8) != b'!<arch>\n':
            return 'not_ar'
        os.makedirs(outdir, exist_ok=True)
        while True:
            hdr = f.read(60)
            if len(hdr) < 60:
                break
            name = hdr[0:16].decode(errors='ignore').strip().rstrip('/')
            size_s = hdr[48:58].decode(errors='ignore').strip()
            try:
                size = int(size_s)
            except ValueError:
                break
            data = f.read(size)
            if size % 2:
                f.read(1)
            if name.startswith('data.tar'):
                with tarfile.open(fileobj=io.BytesIO(data)) as t:
                    t.extractall(outdir)
                return 'ok:' + name
    return 'no_data_tar'

for fn in sorted(os.listdir(D)):
    if not fn.endswith('.deb'):
        continue
    p = os.path.join(D, fn)
    if os.path.getsize(p) < 1000:
        print(fn, 'skip_small')
        continue
    out = os.path.join(D, 'ex', fn[:-4])
    try:
        print(fn, deb_extract(p, out))
    except Exception as e:
        print(fn, 'ERROR', type(e).__name__, str(e)[:80])
