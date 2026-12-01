#!/system/bin/sh
P=/data/data/com.termux/files/usr
H=/data/data/com.termux/files/home
export PREFIX=$P
export HOME=$H
export PATH=$P/bin:$PATH
export TMPDIR=$P/tmp

echo "node_version=$($P/bin/node -v)"
echo "platform=$($P/bin/node -p process.platform)"
echo "arch=$($P/bin/node -p process.arch)"
echo "npm_version=$($P/bin/npm -v 2>/dev/null)"
echo "home=$H"
echo "prefix=$P"
echo "abi=$(getprop ro.product.cpu.abi)"
echo "sdk=$(getprop ro.build.version.sdk)"

echo "--- 磁盘 ---"
df -h /data/data | tail -1

echo "--- 已有构建工具 ---"
for b in clang cmake make python3 pkg-config binutils; do
  if [ -x "$P/bin/$b" ]; then echo "$b=yes"; else echo "$b=NO"; fi
done
