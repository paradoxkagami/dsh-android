#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

B=/data/local/tmp/ptybuild
rm -rf $B
mkdir -p $B
cd $B || exit 1

echo '{"name":"ptybuild","version":"1.0.0","private":true}' > package.json

echo "=== 下载 node-pty 1.1.0（不跑脚本） ==="
npm install node-pty@1.1.0 --ignore-scripts --no-audit --no-fund 2>&1 | tail -8

cd node_modules/node-pty || exit 1
echo "=== 目录内容 ==="
ls
echo "=== binding.gyp 中的 android 引用 ==="
grep -n -i "android" binding.gyp 2>/dev/null | head -12
echo "=== node-addon-api 是否可用 ==="
ls -d ../node-addon-api 2>/dev/null || echo "MISSING node-addon-api"
