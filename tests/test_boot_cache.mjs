import assert from 'node:assert/strict';
import test from 'node:test';
import { installBootCache } from '../runtime-pack/boot-cache.mjs';

test('boot-cache caches eligible root paths and uninstalls on ?token=', () => {
  let lstatCalls = 0;
  let readCalls = 0;
  const fakeStdout = {
    chunks: [],
    write(chunk) {
      this.chunks.push(String(chunk));
      return true;
    },
  };

  const files = new Set(['/app', '/app/node_modules', '/app/node_modules/pkg', '/app/node_modules/pkg/package.json']);
  const fakeFs = {
    lstatSync(p) {
      lstatCalls++;
      if (!files.has(p)) {
        throw Object.assign(new Error(`ENOENT: ${p}`), { code: 'ENOENT' });
      }
      return { isSymbolicLink: () => false };
    },
    realpathSync: Object.assign((p) => p, { native: (p) => p }),
    existsSync(p) {
      return files.has(p);
    },
    readFileSync(p) {
      readCalls++;
      return '{"name":"pkg"}';
    },
  };

  const origExists = fakeFs.existsSync;
  installBootCache({ roots: ['/app/node_modules'], fsImpl: fakeFs, stdout: fakeStdout, timeoutMs: 10_000 });

  assert.equal(fakeFs.existsSync('/app/node_modules/pkg/package.json'), true);
  assert.equal(fakeFs.existsSync('/app/node_modules/pkg/package.json'), true);
  const afterExists = lstatCalls;
  assert.equal(fakeFs.existsSync('/app/node_modules/pkg/missing.js'), false);
  assert.equal(fakeFs.existsSync('/app/node_modules/pkg/missing.js'), false);
  assert.equal(lstatCalls, afterExists + 1, 'missing path should only lstat once');

  assert.equal(fakeFs.readFileSync('/app/node_modules/pkg/package.json', 'utf8'), '{"name":"pkg"}');
  assert.equal(fakeFs.readFileSync('/app/node_modules/pkg/package.json', 'utf8'), '{"name":"pkg"}');
  assert.equal(readCalls, 1, 'package.json should be read once while active');

  // Trigger auto-uninstall on token print
  fakeStdout.write('dsh web: http://127.0.0.1:3080/?token=abc123\n');
  assert.equal(fakeFs.existsSync, origExists, 'fs.existsSync should be restored after ?token=');
});
