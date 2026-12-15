// Startup-only read-only filesystem cache for `dsh web` on Android.
// Preloaded via `node --expose-internals --import <path>/boot-cache.mjs ...`.
// Automatically uninstalls once DSH prints its `?token=` readiness URL or after timeout.
import fs from 'node:fs';
import { syncBuiltinESMExports } from 'node:module';
import { posix } from 'node:path';
import { isMainThread } from 'node:worker_threads';

const PASS = Symbol('pass');

export function createStartupFsCache(roots, fsImpl = fs) {
  const normalizedRoots = roots.map((r) => (r.endsWith('/') ? r : r + '/'));
  const lstatSync = fsImpl.lstatSync.bind(fsImpl);
  const realpathNative = fsImpl.realpathSync.native.bind(fsImpl.realpathSync);
  const realpathLogical = fsImpl.realpathSync.bind(fsImpl);

  const pathCache = new Map();
  const missCache = new Map();
  const pkgCache = new Map();

  const inRoots = (p) => normalizedRoots.some((r) => (p + '/').startsWith(r));
  const cacheable = (p) => inRoots(p) || normalizedRoots.some((r) => r.startsWith(p + '/'));
  const eligible = (p) =>
    typeof p === 'string' &&
    p.startsWith('/') &&
    !p.endsWith('/') &&
    !/(?:^|\/)\.{1,2}(?:\/|$)/u.test(p) &&
    inRoots(p);

  function resolvePath(p) {
    const direct = pathCache.get(p);
    if (direct !== undefined) {
      return typeof direct === 'string' ? direct : direct.code !== undefined ? direct : direct.link;
    }
    const miss = missCache.get(p);
    if (miss !== undefined) return miss;

    const segments = posix.resolve(p).split('/');
    let current = '';
    for (let i = 1; i < segments.length; i++) {
      const candidate = current + '/' + segments[i];
      let entry = pathCache.get(candidate);
      if (entry === undefined) {
        let st;
        try {
          st = lstatSync(candidate);
        } catch (err) {
          if (err?.code !== 'ENOENT' && err?.code !== 'ENOTDIR') return PASS;
          entry = { code: err.code, at: candidate };
          if (cacheable(current)) {
            pathCache.set(candidate, entry);
            if (candidate !== p) missCache.set(p, entry);
          }
          return entry;
        }
        if (st.isSymbolicLink()) {
          try {
            const target = realpathNative(candidate);
            if (!inRoots(target) || realpathLogical(candidate) !== target) return PASS;
            entry = { link: target };
          } catch {
            return PASS;
          }
        } else {
          entry = candidate;
        }
        if (cacheable(candidate)) pathCache.set(candidate, entry);
      }
      if (typeof entry === 'object') {
        if (entry.code !== undefined) {
          if (candidate !== p) missCache.set(p, entry);
          return entry;
        }
        current = entry.link;
      } else {
        current = entry;
      }
    }
    return current || '/';
  }

  return {
    resolve(p) {
      return eligible(p) ? resolvePath(p) : PASS;
    },
    readManifest(p, reader) {
      if (!eligible(p) || !p.endsWith('/package.json')) return PASS;
      let content = pkgCache.get(p);
      if (content === undefined) {
        if (typeof resolvePath(p) !== 'string') return PASS;
        content = reader();
        pkgCache.set(p, content);
      }
      return content;
    },
    clear() {
      pathCache.clear();
      missCache.clear();
      pkgCache.clear();
    },
  };
}

function makeFsError(code, syscall, targetPath) {
  const msg = code === 'ENOTDIR' ? 'not a directory' : 'no such file or directory';
  return Object.assign(new Error(`${code}: ${msg}, ${syscall} '${targetPath}'`), {
    errno: code === 'ENOTDIR' ? -20 : -2,
    code,
    syscall,
    path: targetPath,
  });
}

const isUtf8Opts = (opt) =>
  opt === 'utf8' ||
  opt === 'utf-8' ||
  (opt !== null && typeof opt === 'object' && /^utf-?8$/i.test(opt.encoding ?? '') && opt.flag === undefined);

const isStringRealpathOpts = (opt) =>
  opt === undefined ||
  opt === 'utf8' ||
  opt === 'utf-8' ||
  (opt !== null && typeof opt === 'object' && (opt.encoding === undefined || /^utf-?8$/i.test(opt.encoding)));

export function installBootCache({ roots, fsImpl = fs, stdout = process.stdout, timeoutMs = 90_000 } = {}) {
  const cache = createStartupFsCache(roots, fsImpl);
  const orig = {
    realpathSync: fsImpl.realpathSync,
    realpathNative: fsImpl.realpathSync.native,
    existsSync: fsImpl.existsSync,
    readFileSync: fsImpl.readFileSync,
    write: stdout.write,
  };

  let active = true;
  let tail = '';

  function uninstall() {
    if (!active) return;
    active = false;
    tail = '';
    cache.clear();
    clearTimeout(timer);
    if (fsImpl.realpathSync === wrappedRealpath) fsImpl.realpathSync = orig.realpathSync;
    if (fsImpl.existsSync === wrappedExists) fsImpl.existsSync = orig.existsSync;
    if (fsImpl.readFileSync === wrappedReadFile) fsImpl.readFileSync = orig.readFileSync;
    if (stdout.write === watchedWrite) stdout.write = orig.write;
  }

  function wrappedRealpath(p, options) {
    if (active && isStringRealpathOpts(options)) {
      const hit = cache.resolve(p);
      if (typeof hit === 'string') return hit;
      if (hit !== PASS) throw makeFsError(hit.code, 'lstat', hit.at);
    }
    return Reflect.apply(orig.realpathSync, this, arguments);
  }

  wrappedRealpath.native = function wrappedNative(p, options) {
    if (active && isStringRealpathOpts(options)) {
      const hit = cache.resolve(p);
      if (typeof hit === 'string') return hit;
      if (hit !== PASS) throw makeFsError(hit.code, 'realpath', p);
    }
    return Reflect.apply(orig.realpathNative, this, arguments);
  };

  function wrappedExists(p) {
    if (active) {
      const hit = cache.resolve(p);
      if (hit !== PASS) return typeof hit === 'string';
    }
    return Reflect.apply(orig.existsSync, this, arguments);
  }

  function wrappedReadFile(p, options) {
    if (active && isUtf8Opts(options)) {
      const args = arguments;
      const hit = cache.readManifest(p, () => Reflect.apply(orig.readFileSync, this, args));
      if (hit !== PASS) return hit;
    }
    return Reflect.apply(orig.readFileSync, this, arguments);
  }

  function watchedWrite(chunk, ...rest) {
    const res = Reflect.apply(orig.write, this, [chunk, ...rest]);
    const text =
      typeof chunk === 'string'
        ? chunk
        : ArrayBuffer.isView(chunk)
          ? Buffer.from(chunk.buffer, chunk.byteOffset, chunk.byteLength).toString()
          : String(chunk);
    const merged = tail + text;
    if (merged.includes('?token=')) {
      uninstall();
    } else {
      tail = merged.slice(-8);
    }
    return res;
  }

  fsImpl.realpathSync = wrappedRealpath;
  fsImpl.existsSync = wrappedExists;
  fsImpl.readFileSync = wrappedReadFile;
  stdout.write = watchedWrite;
  if (fsImpl === fs) syncBuiltinESMExports();

  const timer = setTimeout(uninstall, timeoutMs);
  timer.unref?.();
  return uninstall;
}

if (isMainThread && process.env.DSH_BOOT_CACHE !== '0' && process.argv.includes('web')) {
  try {
    const roots = [];
    if (process.env.DSH_BOOT_CACHE_ROOTS) {
      for (const r of process.env.DSH_BOOT_CACHE_ROOTS.split(':')) {
        if (r.trim()) roots.push(r.trim());
      }
    } else {
      const cwd = process.cwd();
      roots.push(posix.join(cwd, 'node_modules'));
    }
    if (roots.length > 0) {
      installBootCache({ roots });
    }
  } catch {
    // Non-fatal: DSH boots normally without cache.
  }
}
