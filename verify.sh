#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

cd $HOME/dsh-app || { echo "NO_APP_DIR"; exit 1; }

echo "=== 1. koffi ==="
node -e "require('koffi'); console.log('KOFFI_OK')" 2>&1 | tail -6

echo "=== 2. node-pty ==="
node -e "const p=require('node-pty'); console.log('PTY_OK spawn=' + typeof p.spawn)" 2>&1 | tail -6

echo "=== 3. sharp ==="
node -e "const s=require('sharp'); console.log('SHARP_OK ' + s.versions.vips)" 2>&1 | tail -6

echo "=== 4. dsh --version ==="
node node_modules/@deepseek-ai/dsh/lib/bin.js --version 2>&1 | tail -8

echo "=== 5. node-pty 实际 spawn 测试 ==="
node -e "
const pty=require('node-pty');
const p=pty.spawn('/system/bin/sh',['-c','echo PTY_SPAWN_WORKS'],{name:'xterm',cols:80,rows:24});
let out='';
p.onData(d=>{out+=d});
setTimeout(()=>{console.log('OUT:'+out.trim());process.exit(0)},2500);
" 2>&1 | tail -6
