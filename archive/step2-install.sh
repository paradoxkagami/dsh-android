#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib
export ANDROID_DATA=/data
export ANDROID_ROOT=/system

export CFLAGS="-target aarch64-linux-android30"
export CXXFLAGS="-target aarch64-linux-android30"
export LDFLAGS="-target aarch64-linux-android30"

APP=$HOME/dsh-app
mkdir -p $APP
cd $APP || exit 1

cat > package.json <<'PKGEOF'
{
  "name": "dsh-app",
  "private": true,
  "version": "1.0.0",
  "overrides": {
    "node-pty": "npm:@mmmbuto/node-pty-android-arm64"
  }
}
PKGEOF

echo "=== 开始安装 @deepseek-ai/dsh ==="
echo "registry=$($PREFIX/bin/npm config get registry)"
npm install @deepseek-ai/dsh @img/sharp-wasm32 --no-audit --no-fund 2>&1 | tail -60

echo "=== 安装结束 exit=$? ==="
ls -d node_modules/@deepseek-ai/dsh 2>/dev/null && echo DSH_PRESENT
