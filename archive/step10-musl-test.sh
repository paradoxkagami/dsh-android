#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

W=/data/local/tmp/musltest
rm -rf $W
mkdir -p $W
cd $W || exit 1

echo "=== 下载 musl 变体 ==="
npm pack node-addon-require-builtin-linux-arm64-musl@0.1.9 2>&1 | tail -3

TGZ=$(ls *.tgz 2>/dev/null | head -1)
echo "tgz=$TGZ"
tar xzf "$TGZ" || exit 1

echo "=== 包内 .node 文件 ==="
find . -name "*.node" 2>/dev/null

NODE_FILE=$(find . -name "*.node" 2>/dev/null | head -1)
echo "target=$NODE_FILE"

echo "=== ELF 依赖 ==="
$PREFIX/bin/readelf -d "$NODE_FILE" 2>/dev/null | grep -E "NEEDED|SONAME"

echo "=== dlopen 测试 ==="
node -e "try{process.dlopen({exports:{}}, process.argv[1]); console.log('MUSL_DLOPEN_OK')}catch(e){console.log('MUSL_FAIL: '+e.message.slice(0,200))}" "$NODE_FILE" 2>&1 | head -5
