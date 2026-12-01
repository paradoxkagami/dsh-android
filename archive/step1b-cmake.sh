#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

echo "=== 执行身份 ==="
id

echo "=== 安装 cmake ==="
yes | pkg install -y cmake 2>&1 | tail -20

echo "=== 校验 ==="
$PREFIX/bin/cmake --version 2>&1 | head -1
