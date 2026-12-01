#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

TGT="-target aarch64-linux-android30"
export CFLAGS="$TGT"
export CXXFLAGS="$TGT"
export LDFLAGS="$TGT"
export CPPFLAGS="$TGT"
export CMAKE_C_FLAGS="$TGT"
export CMAKE_CXX_FLAGS="$TGT"
export CMAKE_EXE_LINKER_FLAGS="$TGT"
export CMAKE_SHARED_LINKER_FLAGS="$TGT"

APP=$HOME/dsh-app
cd $APP || exit 1

echo "cmake=$(command -v cmake) $($PREFIX/bin/cmake --version 2>/dev/null | head -1)"
echo "clang=$($PREFIX/bin/clang --version 2>/dev/null | head -1)"

rm -rf node_modules package-lock.json

echo "=== 开始安装 ==="
npm install @deepseek-ai/dsh @img/sharp-wasm32 --no-audit --no-fund 2>&1 | tail -50
echo "=== 安装完成 ==="
ls -d node_modules/@deepseek-ai/dsh 2>/dev/null && echo DSH_PRESENT || echo DSH_MISSING
ls -d node_modules/koffi 2>/dev/null && echo KOFFI_PRESENT || echo KOFFI_MISSING
