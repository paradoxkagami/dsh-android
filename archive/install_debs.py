import os, io, sys, tarfile, shutil, stat

D = '/data/local/tmp/debs'
DST = '/data/data/com.termux/files/usr'
UID = 10101
GID = 10101

def extract(path, outdir):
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
                    members = t.getmembers()
                    for m in members:
                        if m.issym() and m.linkname.startswith('/'):
                            m.linkname = os.path.basename(m.linkname)
                    t.extractall(outdir, members=members)
                return 'ok'
    return 'no_data_tar'

rhash = os.path.join(D, 'rhash_1.4.6-1_aarch64.deb')
if os.path.exists(rhash):
    print('rhash_fix', extract(rhash, os.path.join(D, 'ex', 'rhash_1.4.6-1_aarch64')))

copied = 0
for pkg in sorted(os.listdir(os.path.join(D, 'ex'))):
    base = os.path.join(D, 'ex', pkg, 'data/data/com.termux/files/usr')
    if not os.path.isdir(base):
        print(pkg, 'no_usr_tree')
        continue
    n = 0
    for root, dirs, files in os.walk(base):
        rel = os.path.relpath(root, base)
        tdir = DST if rel == '.' else os.path.join(DST, rel)
        if not os.path.isdir(tdir):
            os.makedirs(tdir, exist_ok=True)
        for fn in files:
            s = os.path.join(root, fn)
            t = os.path.join(tdir, fn)
            try:
                if os.path.islink(s):
                    if os.path.lexists(t):
                        os.remove(t)
                    os.symlink(os.readlink(s), t)
                else:
                    if os.path.lexists(t):
                        os.remove(t)
                    shutil.copy2(s, t)
                    mode = os.stat(t).st_mode
                    os.chmod(t, mode)
                os.chown(t, UID, GID, follow_symlinks=False)
                n += 1
            except Exception as e:
                print('ERR', t, type(e).__name__)
    print(pkg, 'files=' + str(n))
    copied += n

for d in ['bin', 'lib', 'include', 'share', 'doc', 'var']:
    p = os.path.join(DST, d)
    if os.path.isdir(p):
        for root, dirs, files in os.walk(p):
            try:
                os.chown(root, UID, GID)
            except Exception:
                pass

print('total_files', copied)
print('cmake_exists', os.path.exists(os.path.join(DST, 'bin', 'cmake')))
