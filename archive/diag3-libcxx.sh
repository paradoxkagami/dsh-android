#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export PATH=$PREFIX/bin:$PATH

echo "=== PREFIX 下的 C++ 运行时 ==="
ls -la $PREFIX/lib/libc++* $PREFIX/lib/libunwind* 2>&1 | head -10

echo "=== 系统 C++ 运行时 ==="
ls -la /system/lib64/libc++* 2>&1 | head -5

echo "=== 各库是否含 _Unwind_Resume ==="
for f in $PREFIX/lib/libc++_shared.so /system/lib64/libc++_shared.so $PREFIX/lib/libunwind.so; do
  if [ -f "$f" ]; then
    n=$($PREFIX/bin/readelf -s --dyn-syms "$f" 2>/dev/null | grep -c "_Unwind_Resume")
    echo "$f -> _Unwind_Resume 命中 $n"
  else
    echo "$f -> 不存在"
  fi
done

echo "=== Termux clang 自带的 libc++ ==="
find $PREFIX -name "libc++_shared.so" 2>/dev/null | head -5
