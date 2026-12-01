#!/system/bin/sh
P=/data/data/com.termux/files/usr
H=/data/data/com.termux/files/home
export PREFIX=$P
export HOME=$H
export PATH=$P/bin:$PATH
export TMPDIR=$P/tmp

echo "=== 切换 npm 镜像 ==="
$P/bin/npm config set registry https://registry.npmmirror.com
$P/bin/npm config get registry

echo "=== 当前 apt 源 ==="
head -3 $P/etc/apt/sources.list 2>/dev/null

echo "=== 安装 cmake binutils ==="
yes | pkg install -y cmake binutils 2>&1 | tail -25

echo "=== 结果 ==="
for b in cmake ld as objcopy; do
  if [ -x "$P/bin/$b" ]; then echo "$b=yes"; else echo "$b=NO"; fi
done
