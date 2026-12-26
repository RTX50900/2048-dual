#!/usr/bin/env bash
# 2048 双生 · 手工构建脚本（无需 Gradle）
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK:-/home/user/Android/Sdk}"
BT="$SDK/build-tools/34.0.0"
AJAR="$SDK/platforms/android-34/android.jar"
JAVA_HOME="${JAVA_HOME:-$HOME/jdk17}"
PATH="$JAVA_HOME/bin:$PATH"

OUT="$ROOT/build"
rm -rf "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/assets"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/assets/www"
cp -R "$ROOT/www/." "$OUT/assets/www/"

# 1) 资源
"$BT/aapt2" compile --dir "$ROOT/android/res" -o "$OUT/res.zip"

# 2) 链接（同时生成 R.java 与未签名 APK，assets 一并写入）
"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$AJAR" \
  --manifest "$ROOT/android/AndroidManifest.xml" \
  -R "$OUT/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 23 \
  --target-sdk-version 34 \
  --version-code 1 --version-name 1.0.0 \
  -A "$OUT/assets" \
  --auto-add-overlay

# 3) Java
"$JAVA_HOME/bin/javac" -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$AJAR" -classpath "$AJAR" \
  -d "$OUT/classes" \
  "$OUT/gen/com/doubao/g2048/R.java" \
  "$ROOT/android/java/com/doubao/g2048/MainActivity.java"

# 4) dex
"$BT/d8" --lib "$AJAR" --min-api 23 --output "$OUT/dex" "$OUT"/classes/com/doubao/g2048/*.class

# 5) 装包
cp "$OUT/base.apk" "$OUT/unsigned.apk"
( cd "$OUT/dex" && zip -q -j "$OUT/unsigned.apk" classes.dex )

# 6) 对齐 + 签名
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ ! -f "$OUT/debug.keystore" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -v \
    -keystore "$OUT/debug.keystore" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$OUT/debug.keystore" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey --out "$OUT/2048-dual.apk" "$OUT/aligned.apk"

"$BT/apksigner" verify --print-certs "$OUT/2048-dual.apk" | head -4
echo "BUILD OK -> $OUT/2048-dual.apk"
ls -lh "$OUT/2048-dual.apk"