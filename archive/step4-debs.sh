#!/system/bin/sh
P=/data/data/com.termux/files/usr
D=/data/local/tmp/debs
mkdir -p $D
cd $D || exit 1

BASE=https://mirror.sunred.org/termux/termux-main/pool/main

set -- \
  "$BASE/c/cmake/cmake_4.4.4_aarch64.deb" \
  "$BASE/liba/libarchive/libarchive_3.8.9_aarch64.deb" \
  "$BASE/j/jsoncpp/jsoncpp_1.9.8_aarch64.deb" \
  "$BASE/liba/libandroid-spawn/libandroid-spawn_0.3_aarch64.deb" \
  "$BASE/libu/libuv/libuv_1.53.0_aarch64.deb" \
  "$BASE/r/rhash/rhash_1.4.6-1_aarch64.deb"

for u in "$@"; do
  f=$(basename "$u")
  code=$($P/bin/curl -sSL -w '%{http_code}' --max-time 90 -o "$f" "$u")
  sz=$(stat -c %s "$f" 2>/dev/null)
  echo "$f code=$code size=$sz"
done

echo "=== 下载结果 ==="
ls -la $D/*.deb 2>/dev/null | awk '{print $5, $9}'
