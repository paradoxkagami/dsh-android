#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

LOG=/data/local/tmp/dshweb.log
pkill -f "dsh/lib/bin.js web" 2>/dev/null
sleep 2
rm -f "$LOG"

cd $HOME/dsh-app || exit 1
setsid script -q -c "node --expose-internals node_modules/@deepseek-ai/dsh/lib/bin.js web --no-open --port 3080" /dev/null > "$LOG" 2>&1 &
echo "launched"

sleep 22

echo "=== 启动日志 ==="
cat "$LOG" 2>/dev/null | head -30

echo "=== 端口 ==="
netstat -tln 2>/dev/null | grep 3080 || echo "NO_LISTEN"
