#!/system/bin/sh
export PREFIX=/data/data/com.termux/files/usr
export HOME=/data/data/com.termux/files/home
export PATH=$PREFIX/bin:$PATH
export TMPDIR=$PREFIX/tmp
export LD_LIBRARY_PATH=$PREFIX/lib

LOG=/data/local/tmp/dshweb.log

echo "=== 停止旧进程 ==="
pkill -f "dsh/lib/bin.js web" 2>/dev/null
sleep 2
netstat -tln 2>/dev/null | grep 3080 || echo "port_free"

cd $HOME/dsh-app || exit 1
rm -f "$LOG"

echo "=== 后台启动 ==="
setsid node --expose-internals node_modules/@deepseek-ai/dsh/lib/bin.js web --no-open --port 3080 > "$LOG" 2>&1 < /dev/null &
echo "launched"

sleep 20

echo "=== 启动日志 ==="
cat "$LOG" 2>/dev/null | head -40

echo "=== 端口 ==="
netstat -tln 2>/dev/null | grep 3080 || echo "NO_LISTEN"
