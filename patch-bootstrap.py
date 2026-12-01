#!/data/data/com.termux/files/usr/bin/python3
import io
import os
import shutil
import sys

APP_DIR = os.environ.get('DSH_APP', '/data/data/com.termux/files/home/dsh-app')

TARGETS = [
    os.path.join(APP_DIR, 'node_modules/@deepseek-ai/dsh-app-boot/lib/worker/profile-resolution-bootstrap.js'),
    os.path.join(APP_DIR, 'node_modules/@deepseek-ai/dsh-app-boot/lib/index.js'),
]

OLD_A = '''\tconst addon = createRequire(import.meta.url)("node-addon-require-builtin");
\tconst esmModule = addon.requireBuiltin("internal/modules/esm/loader");'''

NEW_A = '''\tconst __rbReq = createRequire(import.meta.url);
\tconst __rbGet = (id) => { try { return __rbReq("node-addon-require-builtin").requireBuiltin(id); } catch { return __rbReq(id); } };
\tconst esmModule = __rbGet("internal/modules/esm/loader");'''


def patch(path):
    if not os.path.exists(path):
        print('MISSING', path)
        return True
    s = io.open(path, encoding='utf-8').read()
    if '__rbGet' in s and 'addon.requireBuiltin(' not in s:
        print('ALREADY_PATCHED', os.path.basename(path))
        return True
    if OLD_A not in s:
        if 'addon.requireBuiltin(' in s:
            print('ERROR: pattern OLD_A not found in', path, '— refusing unsafe partial replace', file=sys.stderr)
            return False
        print('NO_CHANGE', os.path.basename(path))
        return True

    s = s.replace(OLD_A, NEW_A).replace('addon.requireBuiltin(', '__rbGet(')
    if not os.path.exists(path + '.android.bak'):
        shutil.copy2(path, path + '.android.bak')
    io.open(path, 'w', encoding='utf-8').write(s)
    print('PATCHED', os.path.basename(path), 'addon_refs_left=', s.count('addon.requireBuiltin'))
    return True


def main():
    ok = True
    for t in TARGETS:
        if not patch(t):
            ok = False

    print('--- 验证 ---')
    for t in TARGETS:
        if os.path.exists(t):
            s = io.open(t, encoding='utf-8').read()
            print(os.path.basename(t), 'has__rbGet=', '__rbGet' in s, 'has_addon_direct=', 'addon.requireBuiltin' in s)
    sys.exit(0 if ok else 1)


if __name__ == '__main__':
    main()
