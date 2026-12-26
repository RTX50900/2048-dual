#!/usr/bin/env bash
# 纯手工构建：aapt2 → javac → d8 → zip → zipalign → apksigner
# 依赖：JDK 17、Android SDK build-tools 34 与 platforms/android-34
set -e
cd "$(dirname "$0")"

SDK="${ANDROID_SDK:-$HOME/Android/Sdk}"
BT="$SDK/build-tools/34.0.0"
AJAR="$SDK/platforms/android-34/android.jar"
KS="${KEYSTORE:-$HOME/.android/debug.keystore}"
KS_PASS="${KS_PASS:-android}"
KS_ALIAS="${KS_ALIAS:-androiddebugkey}"
OUT="${OUT:-2048-dual-v2.0.0.apk}"

if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias "$KS_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi

rm -rf build
mkdir -p build/res build/gen build/classes build/dex

echo "==> aapt2 compile"
"$BT/aapt2" compile --dir res -o build/res.zip

echo "==> aapt2 link"
"$BT/aapt2" link \
  -o build/base.apk \
  -I "$AJAR" \
  --manifest AndroidManifest.xml \
  -R build/res.zip \
  --java build/gen \
  --min-sdk-version 23 \
  --target-sdk-version 34 \
  --version-code 3 \
  --version-name 2.0.0 \
  --auto-add-overlay

echo "==> javac"
find src build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJAR" -d build/classes @build/sources.txt

echo "==> d8"
find build/classes -name '*.class' > build/classes.txt
"$BT/d8" --release --min-api 23 --lib "$AJAR" --output build/dex @build/classes.txt

echo "==> package"
cp build/base.apk build/unsigned.apk
(cd build && zip -q -j unsigned.apk dex/classes.dex)

echo "==> zipalign"
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

echo "==> sign"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:"$KS_PASS" --key-pass pass:"$KS_PASS" \
  --ks-key-alias "$KS_ALIAS" --min-sdk-version 23 --out "$OUT" build/aligned.apk

echo "==> verify"
"$BT/apksigner" verify --verbose "$OUT"
"$BT/aapt2" dump badging "$OUT" | head -6
ls -l "$OUT"
