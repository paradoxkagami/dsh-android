#!/system/bin/sh
P=/data/data/com.termux/files/usr
D=/data/local/tmp/debs
cd $D || exit 1
BASE=https://mirror.sunred.org/termux/termux-main/pool/main

echo "=== 补下正确版本 ==="
$P/bin/curl -sSL --max-time 90 -o cmake_4.4.5_aarch64.deb "$BASE/c/cmake/cmake_4.4.5_aarch64.deb"
echo "cmake size=$(stat -c %s cmake_4.4.5_aarch64.deb)"
$P/bin/curl -sSL --max-time 90 -o libarchive_3.8.11_aarch64.deb "$BASE/liba/libarchive/libarchive_3.8.11_aarch64.deb"
echo "libarchive size=$(stat -c %s libarchive_3.8.11_aarch64.deb)"

echo "=== 解包 ==="
rm -rf ex
mkdir -p ex
for f in *.deb; do
  [ -f "$f" ] || continue
  sz=$(stat -c %s "$f" 2>/dev/null)
  if [ "$sz" -lt 1000 ]; then echo "SKIP $f (bad size $sz)"; continue; fi
  o=ex/${f%.deb}
  mkdir -p "$o"
  if $P/bin/dpkg-deb -x "$f" "$o" 2>/dev/null; then
    echo "OK $f"
  else
    echo "FAIL $f"
  fi
done

echo "=== 解包产物 ==="
ls ex/ 2>/dev/null
find ex -type f -name cmake 2>/dev/null | head -3
