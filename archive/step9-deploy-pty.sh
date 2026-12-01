#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export LD_LIBRARY_PATH=$PREFIX/lib

SRC=/data/local/tmp/ptybuild/node_modules/node-pty/build/Release/pty.node
DSTDIR=$HOME/dsh-app/node_modules/node-pty/prebuilds/android-arm64
DST=$DSTDIR/pty.node

echo "=== 备份原文件 ==="
[ -f "$DST" ] && cp "$DST" "$DST.mmmbuto.bak" && echo "backed up"

mkdir -p "$DSTDIR"
cp "$SRC" "$DST"
OWNER=$(stat -c '%u:%g' "$HOME" 2>/dev/null || echo "")
[ -n "$OWNER" ] && chown "$OWNER" "$DST"
chmod 755 "$DST"
ls -la "$DST"

echo "=== 新 pty.node 的依赖 ==="
$PREFIX/bin/readelf -d "$DST" 2>/dev/null | grep NEEDED

echo "=== dlopen 测试 ==="
node -e "try{process.dlopen({exports:{}}, process.argv[1]); console.log('DLOPEN_OK')}catch(e){console.log('FAIL: '+e.message)}" "$DST" 2>&1 | head -4

cd $HOME/dsh-app || exit 1
echo "=== require('node-pty') ==="
node -e "const p=require('node-pty'); console.log('PTY_REQUIRE_OK spawn=' + typeof p.spawn)" 2>&1 | head -6

echo "=== 真实 spawn 测试 ==="
node -e "
const pty=require('node-pty');
const p=pty.spawn('/system/bin/sh',['-c','echo PTY_SPAWN_WORKS'],{name:'xterm',cols:80,rows:24});
let o='';
p.onData(d=>{o+=d});
setTimeout(()=>{console.log('OUT=['+o.trim()+']');process.exit(0);},3000);
" 2>&1 | head -6
