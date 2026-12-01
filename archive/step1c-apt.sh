#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

echo "=== 当前 apt 源 ==="
cat $PREFIX/etc/apt/sources.list 2>/dev/null | grep -v '^#' | head -5

echo "=== 网络测试 ==="
$PREFIX/bin/curl -s -o /dev/null -w "sunred=%{http_code} time=%{time_total}\n" --max-time 12 https://mirror.sunred.org/termux/termux-main/ 2>&1
$PREFIX/bin/curl -s -o /dev/null -w "tuna=%{http_code} time=%{time_total}\n" --max-time 12 https://mirrors.tuna.tsinghua.edu.cn/termux/apt/termux-main/ 2>&1

echo "=== apt update ==="
apt update 2>&1 | tail -8

echo "=== 安装 cmake ==="
yes | apt install -y cmake 2>&1 | tail -15

echo "=== 校验 ==="
$PREFIX/bin/cmake --version 2>&1 | head -1
