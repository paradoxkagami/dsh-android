#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export LD_LIBRARY_PATH=$PREFIX/lib
cd $HOME/dsh-app || exit 1

P=node_modules/node-addon-require-builtin
echo "=== 包目录 ==="
ls $P 2>&1

echo "=== package.json 关键字段 ==="
cat $P/package.json 2>/dev/null | head -40

echo "=== 是否有源码构建入口 ==="
for f in binding.gyp src prebuilds build scripts; do
  [ -e "$P/$f" ] && echo "HAS $f" || echo "no  $f"
done
