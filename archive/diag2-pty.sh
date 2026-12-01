#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export LD_LIBRARY_PATH=$PREFIX/lib
cd $HOME/dsh-app || exit 1

F=$HOME/dsh-app/node_modules/node-pty/prebuilds/android-arm64/pty.node

echo "=== 文件信息 ==="
ls -la "$F"
file "$F" 2>/dev/null | head -2

echo "=== NEEDED 依赖 ==="
$PREFIX/bin/readelf -d "$F" 2>/dev/null | grep -E "NEEDED|SONAME" | head -12

echo "=== 直接 dlopen 看真实错误 ==="
node -e "try{process.dlopen({exports:{}}, process.argv[1]); console.log('DLOPEN_OK')}catch(e){console.log('DLOPEN_FAIL: '+e.message)}" "$F" 2>&1 | head -6

echo "=== 检查 NAPI 版本符号 ==="
$PREFIX/bin/readelf -s "$F" 2>/dev/null | grep -oE "napi_[a-z_0-9]+" | sort -u | tail -8
