#!/system/bin/sh
# Magisk service.d 开机自启脚本：拉起本地 DSH 控制面板（面板再自动拉起 dsh）
(
  PREFIX=/data/data/com.termux/files/usr
  HOME=/data/data/com.termux/files/home
  PY=$PREFIX/bin/python3
  PANEL=$HOME/bin/dsh-panel.py
  LOG=/data/local/tmp/panel.log
  LOCK=/data/local/tmp/dsh-panel-boot.lock

  umask 077

  # 日志轮转（超过 256KB 时备份并截断，避免长期运行无限增长）
  if [ -f "$LOG" ]; then
    chmod 600 "$LOG" 2>/dev/null || true
    SIZE=$(wc -c < "$LOG" 2>/dev/null || echo 0)
    if [ "$SIZE" -gt 262144 ] 2>/dev/null; then
      mv -f "$LOG" "${LOG}.1" 2>/dev/null || : > "$LOG"
    fi
  fi

  # 防止 Magisk late_start 多次并发触发产生竞态
  # （此前 3 次并发调用在解锁后同时执行 pgrep -f 互相匹配，导致全部误判已运行而退出）
  if [ -x /system/bin/flock ]; then
    exec 9>"$LOCK"
    if ! /system/bin/flock -n 9; then
      exit 0
    fi
  fi

  # 等待系统开机完成与 FBE 解密（用户首次解锁前 /data/data/com.termux 不可访问）
  # 前 1 分钟每 3 秒检测一次，之后每 10 秒检测一次，不设硬超时，避免久未解锁后放弃启动
  i=0
  while [ ! -x "$PY" ] || [ ! -r "$PANEL" ]; do
    if [ $i -lt 20 ]; then
      sleep 3
    else
      sleep 10
    fi
    i=$((i + 1))
  done

  export PREFIX
  export HOME
  export PATH=$PREFIX/bin:/system/bin:/system/xbin
  export TMPDIR=$PREFIX/tmp
  export LD_LIBRARY_PATH=$PREFIX/lib
  export DSH_PANEL_AUTOSTART=1

  # 使用 [b]in 避免 pgrep -f 匹配到自身或其他 pgrep 进程
  if /system/bin/pgrep -f "[b]in/dsh-panel.py" >/dev/null 2>&1; then
    echo "[dsh-panel] $(date '+%F %T') already running, skip" >> "$LOG"
    exit 0
  fi

  echo "[dsh-panel] $(date '+%F %T') starting" >> "$LOG"
  setsid "$PY" "$PANEL" >> "$LOG" 2>&1 < /dev/null &
) &
