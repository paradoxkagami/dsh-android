#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib
export ANDROID_NDK_HOME=$PREFIX

GYP=$PREFIX/lib/node_modules/npm/node_modules/node-gyp/bin/node-gyp.js
D=/data/local/tmp/ptybuild/node_modules/node-pty
cd $D || exit 1

echo "=== 尝试1：默认 target ==="
unset CFLAGS CXXFLAGS LDFLAGS
node $GYP rebuild --nodedir=$PREFIX 2>&1 | tail -25
if [ -f build/Release/pty.node ]; then
  echo "BUILD_OK_DEFAULT"
  ls -la build/Release/pty.node
  exit 0
fi

echo "=== 尝试2：-target aarch64-linux-android30 ==="
export CFLAGS="-target aarch64-linux-android30"
export CXXFLAGS="-target aarch64-linux-android30"
export LDFLAGS="-target aarch64-linux-android30"
node $GYP rebuild --nodedir=$PREFIX 2>&1 | tail -30
if [ -f build/Release/pty.node ]; then
  echo "BUILD_OK_A30"
  ls -la build/Release/pty.node
else
  echo "BUILD_FAILED"
fi
