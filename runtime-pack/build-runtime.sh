#!/usr/bin/env bash
# Package a self-contained arm64 Android runtime (Bionic Node + libs + patched DSH + pty.node + boot-cache.mjs)
# into android/app/src/main/assets/runtime-arm64.tar.gz + runtime-manifest.json.
#
# Usage:
#   bash runtime-pack/build-runtime.sh --from-dir /path/to/staged-runtime
#   bash runtime-pack/build-runtime.sh --from-adb [serial]   # pulls verified Termux node + dsh-app from rooted Android device
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
OUT_DIR="$REPO_ROOT/android/app/src/main/assets"
WORK_DIR="$SCRIPT_DIR/.staging"
ARCHIVE="$OUT_DIR/runtime-arm64.tgz"
MANIFEST="$OUT_DIR/runtime-manifest.json"
VERSION="${RUNTIME_VERSION:-1.0.0}"

mkdir -p "$OUT_DIR"
rm -rf "$WORK_DIR"
mkdir -p "$WORK_DIR/bin" "$WORK_DIR/lib" "$WORK_DIR/app"

MODE="${1:-}"
if [ "$MODE" = "--from-dir" ]; then
  SRC="${2:?Missing staging directory path}"
  cp -a "$SRC/bin/node" "$WORK_DIR/bin/node"
  cp -a "$SRC/lib/." "$WORK_DIR/lib/"
  cp -a "$SRC/app/." "$WORK_DIR/app/"
elif [ "$MODE" = "--from-adb" ]; then
  ADB="${ADB:-adb}"
  SERIAL_ARGS=()
  if [ -n "${2:-}" ]; then
    SERIAL_ARGS=(-s "$2")
  fi
  echo "=== Packing Termux node + libs + dsh-app on connected device ==="
  "$ADB" "${SERIAL_ARGS[@]}" shell "su -c '
    set -e
    PREFIX=/data/data/com.termux/files/usr
    HOME_DIR=/data/data/com.termux/files/home
    TMP=/data/local/tmp/dsh-runtime-stage
    rm -rf \"\$TMP\"
    mkdir -p \"\$TMP/bin\" \"\$TMP/lib\" \"\$TMP/app\"
    cp -L \"\$PREFIX/bin/node\" \"\$TMP/bin/node\"
    # Copy required Termux shared libraries for node and pty.node
    for lib in libc++_shared.so libuv.so libcares.so* libffi.so* libcrypto.so.3 libssl.so.3 libz.so.1 libbrotlidec.so.1 libbrotlienc.so.1 libbrotlicommon.so.1 libicui18n.so* libicuuc.so* libicudata.so* libsqlite3.so* libnghttp2.so* libnghttp3.so* libngtcp2.so* libsimdjson.so* libada.so* libzstd.so* libandroid-support.so; do
      for f in \$PREFIX/lib/\$lib; do
        [ -e \"\$f\" ] && cp -a \"\$f\" \"\$TMP/lib/\" || true
      done
    done
    cp -a \"\$HOME_DIR/dsh-app/package.json\" \"\$TMP/app/\"
    tar --exclude='*.map' --exclude='*.d.ts' --exclude='*.android.bak' -cf - -C \"\$HOME_DIR/dsh-app\" node_modules | tar -xf - -C \"\$TMP/app\"
    tar -czf /data/local/tmp/runtime-raw.tar.gz -C \"\$TMP\" bin lib app
    rm -rf \"\$TMP\"
    ls -lh /data/local/tmp/runtime-raw.tar.gz
  '"
  "$ADB" "${SERIAL_ARGS[@]}" pull /data/local/tmp/runtime-raw.tar.gz "$WORK_DIR/raw.tar.gz"
  "$ADB" "${SERIAL_ARGS[@]}" shell "su -c 'rm -f /data/local/tmp/runtime-raw.tar.gz'"
  tar -xzf "$WORK_DIR/raw.tar.gz" -C "$WORK_DIR"
  rm -f "$WORK_DIR/raw.tar.gz"
else
  echo "Usage: $0 --from-dir <dir> | --from-adb [serial]" >&2
  exit 1
fi

cp "$SCRIPT_DIR/boot-cache.mjs" "$WORK_DIR/boot-cache.mjs"
chmod 755 "$WORK_DIR/bin/node"

echo "=== Creating $ARCHIVE ==="
tar -czf "$ARCHIVE" -C "$WORK_DIR" bin lib app boot-cache.mjs
SHA256="$(sha256sum "$ARCHIVE" | awk '{print $1}')"
BYTES="$(wc -c < "$ARCHIVE" | tr -d ' ')"

cat > "$MANIFEST" <<EOF
{
  "runtimeVersion": "$VERSION",
  "abi": "arm64-v8a",
  "asset": "runtime-arm64.tgz",
  "sha256": "$SHA256",
  "bytes": $BYTES,
  "entry": "app/node_modules/@deepseek-ai/dsh/lib/bin.js"
}
EOF

rm -rf "$WORK_DIR"
echo "=== DONE ==="
cat "$MANIFEST"
