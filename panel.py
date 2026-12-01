#!/data/data/com.termux/files/usr/bin/python3
import http.server
import json
import os
import re
import signal
import socket
import struct
import subprocess
import sys
import threading
import time
import zlib

HOME = '/data/data/com.termux/files/home'
APP = HOME + '/dsh-app'
PREFIX = '/data/data/com.termux/files/usr'
LOG = '/data/local/tmp/dshweb.log'
PANEL_LOG = '/data/local/tmp/panel.log'
DSH_PORT = int(os.environ.get('DSH_PORT', '3080'))
PANEL_PORT = int(os.environ.get('DSH_PANEL_PORT', '8090'))
BIN = PREFIX + '/bin'

LOCK = threading.Lock()
STATE = {'starting': False, 'proc': None}


def get_device_footer():
    def prop(name, default=''):
        try:
            out = subprocess.run(
                ['/system/bin/getprop', name],
                capture_output=True, text=True, timeout=2
            ).stdout.strip()
            return out or default
        except Exception:
            return default

    model = prop('ro.product.model', 'Android')
    release = prop('ro.build.version.release', '')
    ver = ('Android ' + release) if release else 'Android'
    return '%s · %s · Termux' % (model, ver)


DEVICE_FOOTER = get_device_footer()


def port_open(port, host='127.0.0.1'):
    s = socket.socket()
    s.settimeout(0.4)
    try:
        s.connect((host, port))
        return True
    except Exception:
        return False
    finally:
        try:
            s.close()
        except Exception:
            pass


def read_token():
    try:
        with open(LOG, 'r', errors='ignore') as f:
            hits = re.findall(r'token=([A-Za-z0-9_-]+)', f.read())
            return hits[-1] if hits else None
    except Exception:
        return None


def read_tail(path, lines=50):
    try:
        with open(path, 'r', errors='ignore') as f:
            data = f.read().splitlines()
            return '\n'.join(data[-lines:])
    except Exception:
        return ''


def pids():
    try:
        out = subprocess.run(
            [BIN + '/pgrep', '-f', '[d]sh/lib/bin.js web'],
            capture_output=True, text=True, timeout=5
        ).stdout
        return [int(x) for x in out.split() if x.strip().isdigit()]
    except Exception:
        return []


def _reap(proc):
    try:
        proc.wait()
    except Exception:
        pass
    with LOCK:
        if STATE['proc'] is proc:
            STATE['proc'] = None


def start_dsh():
    with LOCK:
        if port_open(DSH_PORT):
            return True, 'already running'
        if STATE['starting']:
            return False, 'starting'
        STATE['starting'] = True

    try:
        env = os.environ.copy()
        env.update({
            'PREFIX': PREFIX,
            'HOME': HOME,
            'PATH': BIN + ':' + env.get('PATH', '/system/bin'),
            'TMPDIR': PREFIX + '/tmp',
            'LD_LIBRARY_PATH': PREFIX + '/lib',
        })
        cmd = (
            'cd %s && exec node --expose-internals '
            'node_modules/@deepseek-ai/dsh/lib/bin.js web --no-open --port %d'
            % (APP, DSH_PORT)
        )
        # 仅属主可读，避免同机其他进程读取日志中的 token；with 语句确保父进程及时关闭 FD
        fd = os.open(LOG, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        try:
            os.fchmod(fd, 0o600)
        except Exception:
            pass
        with os.fdopen(fd, 'w') as log:
            proc = subprocess.Popen(
                [BIN + '/script', '-q', '-c', cmd, '/dev/null'],
                stdout=log, stderr=subprocess.STDOUT, env=env,
                start_new_session=True, cwd=APP,
            )
        with LOCK:
            STATE['proc'] = proc
        threading.Thread(target=_reap, args=(proc,), daemon=True).start()

        for _ in range(120):
            time.sleep(0.5)
            if port_open(DSH_PORT) and read_token():
                return True, 'started'
            if proc.poll() is not None and not port_open(DSH_PORT):
                return False, 'exited early (code=%s)' % proc.returncode
        if port_open(DSH_PORT):
            return True, 'started without token yet'
        return False, 'failed to start'
    finally:
        with LOCK:
            STATE['starting'] = False


def _signal_dsh(sig):
    with LOCK:
        proc = STATE['proc']
    if proc is not None and proc.poll() is None:
        try:
            os.killpg(os.getpgid(proc.pid), sig)
        except Exception:
            pass
    for pid in pids():
        try:
            os.kill(pid, sig)
        except Exception:
            pass


def stop_dsh():
    _signal_dsh(signal.SIGTERM)
    for _ in range(20):
        time.sleep(0.3)
        if not port_open(DSH_PORT) and not pids():
            return True, 'stopped'
    # 优雅退出超时，使用 SIGKILL 兜底
    _signal_dsh(signal.SIGKILL)
    for _ in range(10):
        time.sleep(0.2)
        if not port_open(DSH_PORT) and not pids():
            return True, 'killed'
    return False, 'still running'


def restart_dsh():
    if port_open(DSH_PORT) or pids():
        ok, msg = stop_dsh()
        if not ok:
            return False, 'stop failed: ' + msg
    return start_dsh()


def status():
    running = port_open(DSH_PORT)
    token = read_token() if running else None
    with LOCK:
        starting = STATE['starting']
    return {
        'running': running,
        'starting': starting,
        'token': token,
        'url': ('http://127.0.0.1:%d/?token=%s' % (DSH_PORT, token)) if token else None,
        'pids': pids(),
        'port': DSH_PORT,
    }


PANEL_HTML = r'''<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="theme-color" content="#131315">
<meta name="apple-mobile-web-app-capable" content="yes">
<meta name="apple-mobile-web-app-status-bar-style" content="black-translucent">
<link rel="manifest" href="/manifest.json">
<title>DSH 控制台</title>
<style>
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;padding:0;background:#131315;color:#e8e8ea;
  font:400 15px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI","Noto Sans SC",sans-serif}
body{min-height:100dvh;display:flex;flex-direction:column;
  padding:env(safe-area-inset-top) 20px calc(env(safe-area-inset-bottom) + 24px)}
.wrap{width:100%;max-width:560px;margin:0 auto;flex:1;display:flex;flex-direction:column}
header{display:flex;align-items:center;gap:10px;padding:28px 0 20px}
.dot{width:9px;height:9px;border-radius:50%;background:#58585e;flex:none;
  transition:background .3s,box-shadow .3s}
.dot.on{background:#3ecf8e;box-shadow:0 0 0 4px rgba(62,207,142,.14)}
.dot.busy{background:#d9a441;animation:pulse 1.2s ease-in-out infinite}
@keyframes pulse{0%,100%{opacity:1}50%{opacity:.35}}
h1{margin:0;font-size:17px;font-weight:500;letter-spacing:.2px}
.sub{margin-left:auto;font-size:12px;color:#77777e}
.card{background:#1c1c1f;border:1px solid #2a2a2e;border-radius:14px;
  padding:4px 16px;margin-bottom:14px}
.row{display:flex;align-items:center;justify-content:space-between;
  padding:13px 0;font-size:14px;border-bottom:1px solid #242428}
.row:last-child{border-bottom:0}
.row span{color:#8b8b93}
.row b{font-weight:500;color:#e8e8ea;font-variant-numeric:tabular-nums}
.row b.mono{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:12.5px;
  color:#a9a9b2;max-width:62%;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.actions{display:flex;gap:10px;margin-bottom:10px}
button,a.btn{display:flex;align-items:center;justify-content:center;
  width:100%;height:52px;border:0;border-radius:14px;font-size:15.5px;font-weight:500;
  font-family:inherit;text-decoration:none;cursor:pointer;transition:transform .1s,opacity .2s}
button:disabled{opacity:.55;cursor:default}
button:active,a.btn:active{transform:scale(.985)}
#main{background:#e8e8ea;color:#131315}
#main.stop{background:#2a2a2e;color:#e8a3a3}
#restart{background:#242429;color:#d6d6dc;width:36%;display:none}
#restart.show{display:flex}
#open{background:transparent;color:#7fd8ab;border:1px solid #2f5c46}
#open.off{color:#5c5c63;border-color:#2a2a2e;pointer-events:none}
#install{background:#3ecf8e;color:#0b2419;margin-top:10px;display:none}
#install.show{display:flex}
.log-toggle{margin-top:14px;height:40px;background:#1c1c1f;color:#9a9aa2;
  border:1px solid #2a2a2e;font-size:13px}
.log-box{display:none;margin-top:10px;background:#161619;border:1px solid #2a2a2e;
  border-radius:12px;padding:12px;font:400 11.5px/1.55 ui-monospace,SFMono-Regular,Menlo,monospace;
  color:#a9a9b2;max-height:240px;overflow:auto;white-space:pre-wrap;word-break:break-all}
.log-box.show{display:block}
.hint{margin:18px 0 0;font-size:12.5px;line-height:1.7;color:#6f6f77}
.hint b{color:#9a9aa2;font-weight:500}
.foot{margin-top:auto;padding-top:20px;font-size:11.5px;color:#4d4d54;text-align:center}
</style>
</head>
<body>
<div class="wrap">
  <header>
    <div class="dot" id="dot"></div>
    <h1>DSH 控制台</h1>
    <div class="sub" id="sub">检测中</div>
  </header>

  <div class="card">
    <div class="row"><span>服务状态</span><b id="v-state">-</b></div>
    <div class="row"><span>监听端口</span><b id="v-port">127.0.0.1:__DSH_PORT__</b></div>
    <div class="row"><span>进程 PID</span><b id="v-pid">-</b></div>
    <div class="row"><span>访问令牌</span><b class="mono" id="v-token">-</b></div>
  </div>

  <div class="actions">
    <button id="main">启动服务</button>
    <button id="restart">重启</button>
  </div>
  <a class="btn" id="open" href="#" target="_blank" rel="noopener">打开 DSH 界面</a>
  <button id="install">添加到手机桌面</button>
  <button class="log-toggle" id="log-btn">查看运行日志</button>
  <pre class="log-box" id="log-box">加载中…</pre>

  <p class="hint">
    <b>首次使用</b>：进入 DSH 界面后需配置 DeepSeek API Key。<br>
    <b>令牌会变</b>：每次重启服务都会生成新令牌，本页会自动更新，请始终从这里进入。
  </p>

  <div class="foot">__DEVICE_FOOTER__</div>
</div>

<script>
const $ = id => document.getElementById(id);
let busy = false;
let logOpen = false;

async function api(path, method = 'GET') {
  const opts = {method, cache: 'no-store'};
  if (method === 'POST') {
    opts.headers = {'X-DSH-Panel': '1'};
  }
  const r = await fetch(path, opts);
  return r.json();
}

function render(s) {
  const dot = $('dot');
  dot.className = 'dot' + (s.starting ? ' busy' : (s.running ? ' on' : ''));
  $('sub').textContent = s.starting ? '启动中' : (s.running ? '运行中' : '已停止');
  $('v-state').textContent = s.starting ? '启动中…' : (s.running ? '运行中' : '已停止');
  $('v-port').textContent = '127.0.0.1:' + s.port;
  $('v-pid').textContent = s.pids && s.pids.length ? s.pids.join(', ') : '—';
  $('v-token').textContent = s.token ? (s.token.slice(0, 10) + '…') : '—';

  const btn = $('main');
  const rst = $('restart');
  if (s.starting || busy) {
    btn.textContent = s.starting ? '启动中…' : btn.textContent;
    btn.disabled = true;
    rst.disabled = true;
  } else if (s.running) {
    btn.textContent = '停止服务';
    btn.className = 'stop';
    btn.disabled = false;
    rst.className = 'show';
    rst.disabled = false;
  } else {
    btn.textContent = '启动服务';
    btn.className = '';
    btn.disabled = false;
    rst.className = '';
    rst.disabled = true;
  }

  const open = $('open');
  if (s.url) {
    open.href = s.url;
    open.className = 'btn';
  } else {
    open.removeAttribute('href');
    open.className = 'btn off';
  }
}

async function refreshLogs() {
  if (!logOpen) return;
  try {
    const data = await api('/api/logs');
    const text = '[dshweb.log]\n' + (data.dsh || '(空)') + '\n\n[panel.log]\n' + (data.panel || '(空)');
    $('log-box').textContent = text;
  } catch (e) {
    $('log-box').textContent = '日志获取失败';
  }
}

async function refresh() {
  try { render(await api('/api/status')); }
  catch (e) { $('sub').textContent = '面板无响应'; }
  if (logOpen) refreshLogs();
}

$('main').addEventListener('click', async () => {
  if (busy) return;
  busy = true;
  const s = await api('/api/status');
  $('main').disabled = true;
  $('restart').disabled = true;
  $('main').textContent = s.running ? '停止中…' : '启动中…';
  try {
    await api(s.running ? '/api/stop' : '/api/start', 'POST');
  } catch (e) {}
  busy = false;
  await refresh();
});

$('restart').addEventListener('click', async () => {
  if (busy) return;
  busy = true;
  $('main').disabled = true;
  $('restart').disabled = true;
  $('restart').textContent = '重启中…';
  try {
    await api('/api/restart', 'POST');
  } catch (e) {}
  $('restart').textContent = '重启';
  busy = false;
  await refresh();
});

$('log-btn').addEventListener('click', async () => {
  logOpen = !logOpen;
  $('log-box').classList.toggle('show', logOpen);
  $('log-btn').textContent = logOpen ? '收起运行日志' : '查看运行日志';
  if (logOpen) await refreshLogs();
});

let deferredPrompt = null;

window.addEventListener('beforeinstallprompt', e => {
  e.preventDefault();
  deferredPrompt = e;
  $('install').classList.add('show');
});

window.addEventListener('appinstalled', () => {
  deferredPrompt = null;
  $('install').classList.remove('show');
});

$('install').addEventListener('click', async () => {
  if (!deferredPrompt) return;
  deferredPrompt.prompt();
  try { await deferredPrompt.userChoice; } catch (e) {}
  deferredPrompt = null;
  $('install').classList.remove('show');
});

if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('/sw.js').catch(() => {});
}

refresh();
setInterval(refresh, 4000);
</script>
</body>
</html>'''.replace('__DSH_PORT__', str(DSH_PORT)).replace('__DEVICE_FOOTER__', DEVICE_FOOTER)

MANIFEST = {
    'name': 'DSH 控制台',
    'short_name': 'DSH',
    'start_url': '/',
    'display': 'standalone',
    'background_color': '#131315',
    'theme_color': '#131315',
    'icons': [
        {'src': '/icon-192.png', 'sizes': '192x192', 'type': 'image/png', 'purpose': 'any'},
        {'src': '/icon-512.png', 'sizes': '512x512', 'type': 'image/png', 'purpose': 'any'},
    ],
}


SW_JS = r'''self.addEventListener('install', e => self.skipWaiting());
self.addEventListener('activate', e => e.clients.claim());
self.addEventListener('fetch', e => {
  e.respondWith(fetch(e.request).catch(() => new Response('', {status: 503})));
});'''


def make_icon(size):
    bg = (19, 19, 21)
    fg = (62, 207, 142)
    px = []
    c = size / 2.0
    r_outer = size * 0.30
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            dx, dy = x - c, y - c
            d = (dx * dx + dy * dy) ** 0.5
            if d < r_outer:
                row += bytes(fg)
            else:
                row += bytes(bg)
        px.append(bytes(row))
    raw = b''.join(px)

    def chunk(tag, data):
        return (struct.pack('>I', len(data)) + tag + data
                + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff))

    ihdr = struct.pack('>IIBBBBB', size, size, 8, 2, 0, 0, 0)
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr)
            + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


ICONS = {}


class Handler(http.server.BaseHTTPRequestHandler):
    server_version = 'dsh-panel'

    def log_message(self, fmt, *args):
        pass

    def _send(self, code, body, ctype='application/json; charset=utf-8'):
        if isinstance(body, str):
            body = body.encode('utf-8')
        self.send_response(code)
        self.send_header('Content-Type', ctype)
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Cache-Control', 'no-store')
        self.end_headers()
        try:
            self.wfile.write(body)
        except Exception:
            pass

    def _check_csrf(self):
        if self.headers.get('X-DSH-Panel') != '1':
            return False
        origin = self.headers.get('Origin')
        if origin:
            port = self.server.server_port
            allowed = {
                'http://127.0.0.1:%d' % port,
                'http://localhost:%d' % port,
            }
            if origin not in allowed:
                return False
        return True

    def do_GET(self):
        path = self.path.split('?')[0]

        if path == '/':
            self._send(200, PANEL_HTML, 'text/html; charset=utf-8')
        elif path == '/manifest.json':
            self._send(200, json.dumps(MANIFEST, ensure_ascii=False), 'application/manifest+json')
        elif path == '/sw.js':
            self._send(200, SW_JS, 'application/javascript; charset=utf-8')
        elif path in ('/icon-192.png', '/icon-512.png'):
            size = 192 if '192' in path else 512
            if size not in ICONS:
                ICONS[size] = make_icon(size)
            self._send(200, ICONS[size], 'image/png')
        elif path == '/api/status':
            self._send(200, json.dumps(status(), ensure_ascii=False))
        elif path == '/api/logs':
            self._send(200, json.dumps({
                'dsh': read_tail(LOG, 50),
                'panel': read_tail(PANEL_LOG, 30),
            }, ensure_ascii=False))
        elif path in ('/api/start', '/api/stop', '/api/restart'):
            self._send(405, json.dumps({'error': 'use POST'}))
        elif path == '/favicon.ico':
            self._send(404, b'', 'image/x-icon')
        else:
            self._send(404, json.dumps({'error': 'not found'}))

    def do_POST(self):
        path = self.path.split('?')[0]
        if not self._check_csrf():
            self._send(403, json.dumps({'error': 'forbidden'}))
            return

        if path == '/api/start':
            ok, msg = start_dsh()
        elif path == '/api/stop':
            ok, msg = stop_dsh()
        elif path == '/api/restart':
            ok, msg = restart_dsh()
        else:
            self._send(404, json.dumps({'error': 'not found'}))
            return

        payload = status()
        payload.update({'ok': ok, 'msg': msg})
        self._send(200, json.dumps(payload, ensure_ascii=False))


def main():
    port = PANEL_PORT
    if len(sys.argv) > 1:
        try:
            port = int(sys.argv[1])
        except ValueError:
            pass

    if os.environ.get('DSH_PANEL_AUTOSTART', '1') == '1':
        def _boot():
            time.sleep(2)
            try:
                if not port_open(DSH_PORT):
                    start_dsh()
            except Exception:
                pass
        threading.Thread(target=_boot, daemon=True).start()

    server = http.server.ThreadingHTTPServer(('127.0.0.1', port), Handler)
    server.daemon_threads = True
    print('dsh panel on http://127.0.0.1:%d' % port, flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == '__main__':
    main()
