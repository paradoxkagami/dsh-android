#!/system/bin/sh
# 一键重打 Android 兼容补丁（npm install 或升级 dsh 后重新执行即可）
set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"
HOME="${HOME:-/data/data/com.termux/files/home}"
APP="${DSH_APP:-$HOME/dsh-app}"
PY="$PREFIX/bin/python3"

if [ ! -d "$APP/node_modules" ]; then
  echo "ERROR: $APP/node_modules not found" >&2
  exit 1
fi

echo "=== 1. patch dsh-app-boot (require-builtin fallback) ==="
DSH_APP="$APP" "$PY" "$SCRIPT_DIR/patch-bootstrap.py"

echo "=== 2. patch node-addon-system/lib/flock.js ==="
FLOCK_DST="$APP/node_modules/@deepseek-ai/node-addon-system/lib/flock.js"
if [ -f "$FLOCK_DST" ]; then
  [ ! -f "${FLOCK_DST}.android.bak" ] && cp "$FLOCK_DST" "${FLOCK_DST}.android.bak"
  cp "$SCRIPT_DIR/patched-flock.js" "$FLOCK_DST"
  echo "PATCHED $FLOCK_DST"
else
  echo "SKIP: $FLOCK_DST not found"
fi

echo "=== 3. patch node-addon-require-builtin (if present) ==="
RB_DST="$APP/node_modules/node-addon-require-builtin/lib/index.js"
if [ -f "$RB_DST" ]; then
  [ ! -f "${RB_DST}.android.bak" ] && cp "$RB_DST" "${RB_DST}.android.bak"
  cp "$SCRIPT_DIR/patched-require-builtin.js" "$RB_DST"
  echo "PATCHED $RB_DST"
else
  echo "SKIP: $RB_DST not found"
fi

echo "=== 4. check node-pty prebuild ==="
PTY_DST="$APP/node_modules/node-pty/prebuilds/android-arm64/pty.node"
if [ -f "$PTY_DST" ]; then
  echo "OK: $PTY_DST exists"
else
  echo "WARN: $PTY_DST missing (run archive/step8-build-pty.sh & archive/step9-deploy-pty.sh)"
fi

echo "=== DONE ==="
