#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib
cd $HOME/dsh-app || exit 1
exec node --expose-internals node_modules/@deepseek-ai/dsh/lib/bin.js web --no-open --port 3080 2>&1
