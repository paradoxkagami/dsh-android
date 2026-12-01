#!/bin/bash
set -euo pipefail

APK="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$APK/.." && pwd)"

SDK="${ANDROID_SDK_ROOT:-$ROOT/sdk}"
BT="${ANDROID_BUILD_TOOLS:-$SDK/bt/android-14}"
AJ="${ANDROID_JAR:-$SDK/pf/android-10/android.jar}"
KEYSTORE="${KEYSTORE:-$APK/dsh.jks}"
KEYSTORE_PASS="${KEYSTORE_PASS:-dshpass}"

if [ -n "${JAVA_HOME:-}" ] && [ -d "$JAVA_HOME/bin" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi

# 兼容 Windows (Git Bash / MSYS2) 与 Linux 工具后缀
pick_bin() {
  local base="$1"
  for ext in "" ".exe" ".bat"; do
    if [ -f "${base}${ext}" ]; then
      echo "${base}${ext}"
      return 0
    fi
  done
  echo "ERROR: tool not found: $base" >&2
  exit 1
}

AAPT2="$(pick_bin "$BT/aapt2")"
D8="$(pick_bin "$BT/d8")"
ZIPALIGN="$(pick_bin "$BT/zipalign")"
APKSIGNER="$(pick_bin "$BT/apksigner")"
PYTHON="${PYTHON:-$(command -v python3 || command -v python)}"

if [ ! -f "$AJ" ]; then
  echo "ERROR: android.jar not found at $AJ (set ANDROID_SDK_ROOT or ANDROID_JAR)" >&2
  exit 1
fi

echo "java: $(command -v java) / javac: $(command -v javac)"

cd "$APK"
rm -rf build
mkdir -p build/compiled build/gen build/classes build/dex

echo "=== 1/6 compile resources ==="
"$AAPT2" compile --dir "res" -o "build/compiled/"
ls build/compiled/

echo "=== 2/6 link ==="
"$AAPT2" link \
  -o "build/base.apk" \
  -I "$AJ" \
  --manifest "AndroidManifest.xml" \
  --java "build/gen" \
  build/compiled/*.flat

echo "=== 3/6 javac ==="
mapfile -t R_FILES < <(find build/gen -name "R.java")
javac -source 8 -target 8 -bootclasspath "$AJ" -nowarn \
  -d "build/classes" \
  "src/com/dsh/launcher/MainActivity.java" \
  "${R_FILES[@]}"
find build/classes -name "*.class"

echo "=== 4/6 d8 ==="
mapfile -t CLASS_FILES < <(find build/classes -name "*.class")
"$D8" --lib "$AJ" --min-api 21 --output "build/dex" "${CLASS_FILES[@]}"
ls -l build/dex/

echo "=== 5/6 pack dex ==="
cp "build/base.apk" "build/unsigned.apk"
"$PYTHON" -c "
import zipfile
with zipfile.ZipFile('build/unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('build/dex/classes.dex', 'classes.dex')
print('dex packed')
"

echo "=== 6/6 align + sign ==="
"$ZIPALIGN" -f 4 "build/unsigned.apk" "build/aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias dsh \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KEYSTORE_PASS" -keypass "$KEYSTORE_PASS" \
    -dname "CN=DSH Launcher, O=DSH, C=CN"
  echo "KEYSTORE_CREATED: $KEYSTORE"
fi

"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-pass "pass:$KEYSTORE_PASS" \
  --key-pass "pass:$KEYSTORE_PASS" \
  --out "build/DSH.apk" \
  "build/aligned.apk"

echo "=== RESULT ==="
ls -lh build/DSH.apk
