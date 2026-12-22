#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
TC="$HOME/workspace/.android-toolchain"
export JAVA_HOME="$TC/jdk"; export PATH="$JAVA_HOME/bin:$PATH"
BT="$TC/sdk/build-tools/34.0.0"
ANDROID_JAR="$TC/sdk/platforms/android-34/android.jar"
KEYSTORE="${KEYSTORE_TETAP:-$HOME/workspace/rieltl/kunci-tanda-tangan/debug.keystore}"
OUT="${1:-$HOME/workspace/Sendly-1.01.apk}"
rm -rf build && mkdir -p build/gen build/classes build/dex
sed 's|<manifest |<manifest package="com.riellabs.sendly" |' app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
"$BT/aapt2" link -o build/tanpa-dex.apk -I "$ANDROID_JAR" --manifest build/AndroidManifest.xml \
  --custom-package com.riellabs.sendly --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 2 --version-name 1.01 build/res.zip
"$JAVA_HOME/bin/javac" -cp "$ANDROID_JAR" -d build/classes $(find build/gen -name '*.java')
"$TC/kotlinc/bin/kotlinc" -cp "$ANDROID_JAR:build/classes:libs/zxing-core.jar" -d build/classes $(find app/src/main/java -name '*.kt')
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output build/dex \
  $(find build/classes -name '*.class') "$TC/kotlinc/lib/kotlin-stdlib.jar" libs/zxing-core.jar
cp build/tanpa-dex.apk build/mentah.apk
(cd build/dex && zip -q ../mentah.apk classes*.dex)
"$BT/zipalign" -f 4 build/mentah.apk build/sejajar.apk
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias androiddebugkey \
  --ks-pass pass:android --key-pass pass:android --out "$OUT" build/sejajar.apk
echo "SELESAI: $OUT ($(stat -c%s "$OUT") byte)"
