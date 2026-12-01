#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export LD_LIBRARY_PATH=$PREFIX/lib
cd $HOME/dsh-app || exit 1

echo "=== node-pty 解析到哪个包 ==="
cat node_modules/node-pty/package.json 2>/dev/null | grep -E '"name"|"version"' | head -3

echo "=== 是否为软链 ==="
ls -ld node_modules/node-pty

echo "=== prebuilds 目录 ==="
ls node_modules/node-pty/prebuilds/ 2>&1

echo "=== android-arm64 目录内容 ==="
ls -la node_modules/node-pty/prebuilds/android-arm64/ 2>&1 | head -10

echo "=== 完整错误 ==="
node -e "require('node-pty')" 2>&1 | head -12
