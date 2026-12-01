#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

echo "=== apt install cmake (as root) ==="
apt install -y cmake 2>&1 | tail -30

echo "=== verify ==="
$PREFIX/bin/cmake --version 2>&1 | head -2
