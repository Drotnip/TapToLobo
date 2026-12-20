#!/usr/bin/env bash
# Manual build: aapt2 + javac + d8 + zipalign + apksigner.
# No Gradle, no AndroidX, framework APIs only. Produces TapToMuse.apk.
set -euo pipefail
cd "$(dirname "$0")"

TOOLCHAIN="${TOOLCHAIN:-$HOME/workspace/glasses/toolchain}"
export JAVA_HOME="${JAVA_HOME:-$TOOLCHAIN/jdk}"
ANDROID_JAR="$TOOLCHAIN/android-sdk/platforms/android-34/android.jar"
BT="$TOOLCHAIN/android-sdk/build-tools/android-14"
export PATH="$JAVA_HOME/bin:$PATH"

APP=app/src/main
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes"

echo "== aapt2 compile/link =="
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --min-sdk-version 31 --target-sdk-version 34 --version-code 12 --version-name v12 \
  "$OUT/res.zip"

echo "== javac =="
find "$APP/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== d8 =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 31 --output "$OUT" \
  $(find "$OUT/classes" -name '*.class')

echo "== package =="
cd "$OUT"
zip -q unsigned.apk classes.dex
cd ..
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "== sign (stable local keystore) =="
mkdir -p keystore
if [ ! -f keystore/taptomuse.keystore ]; then
  if [ ! -f keystore/build-config.local ]; then
    umask 077
    P="$(openssl rand -hex 24)"
    printf 'STORE_PASS=%s\nKEY_PASS=%s\n' "$P" "$P" \
      > keystore/build-config.local
  fi
  # shellcheck disable=SC1091
  source keystore/build-config.local
  keytool -genkeypair -keystore keystore/taptomuse.keystore -alias taptomuse \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$STORE_PASS" -keypass "$KEY_PASS" \
    -dname "CN=TapToMuse, O=TapToMuse" >/dev/null 2>&1
  echo "generated stable keystore (passwords in keystore/build-config.local, chmod 600)"
fi
# shellcheck disable=SC1091
source keystore/build-config.local
"$BT/apksigner" sign --ks keystore/taptomuse.keystore --ks-key-alias taptomuse \
  --ks-pass "pass:$STORE_PASS" --key-pass "pass:$KEY_PASS" \
  --out TapToMuse.apk "$OUT/aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --verbose TapToMuse.apk | head -4
"$BT/aapt2" dump permissions TapToMuse.apk
if "$BT/aapt2" dump permissions TapToMuse.apk | grep -q INTERNET; then
  echo "FAIL: INTERNET permission present" >&2; exit 1
fi
echo "OK: no INTERNET permission"
ls -lh TapToMuse.apk
