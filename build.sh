#!/usr/bin/env bash
# Builds TapBoost.apk using a portable toolchain (JDK + Android SDK build-tools + platform).
# Set TAPBOOST_TOOLS to a folder with jdk/ and sdk/ inside (default: /tmp/httpsbridge-tools).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
WORK="${TAPBOOST_TOOLS:-/tmp/httpsbridge-tools}"

JAVA=$(find "$WORK/jdk" -maxdepth 3 -name java.exe | head -1)
JAVAC=$(find "$WORK/jdk" -maxdepth 3 -name javac.exe | head -1)
KEYTOOL=$(find "$WORK/jdk" -maxdepth 3 -name keytool.exe | head -1)
AAPT2=$(find "$WORK/sdk/build-tools" -maxdepth 3 -name aapt2.exe | head -1)
ZIPALIGN=$(find "$WORK/sdk/build-tools" -maxdepth 3 -name zipalign.exe | head -1)
D8JAR=$(find "$WORK/sdk/build-tools" -maxdepth 4 -name d8.jar | head -1)
APKSIGNER=$(find "$WORK/sdk/build-tools" -maxdepth 4 -name apksigner.jar | head -1)
ANDROID_JAR=$(find "$WORK/sdk/platforms" -maxdepth 3 -name android.jar | head -1)

for f in "$JAVA" "$JAVAC" "$KEYTOOL" "$AAPT2" "$ZIPALIGN" "$D8JAR" "$APKSIGNER" "$ANDROID_JAR"; do
  if [ -z "$f" ] || [ ! -f "$f" ]; then echo "[build] Missing tool: '$f'"; exit 1; fi
done

OUT="$ROOT/build"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen"

echo "[build] aapt2 compile"
"$AAPT2" compile --dir "$ROOT/res" -o "$OUT/res.zip"

echo "[build] aapt2 link"
"$AAPT2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" --manifest "$ROOT/AndroidManifest.xml" "$OUT/res.zip" -A "$ROOT/assets" --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34

echo "[build] javac"
mapfile -t LIBS < <(find "$ROOT/libs" -name '*.jar' | sort)
LIB_PATH=""
for f in "${LIBS[@]}"; do
  w=$(cygpath -w "$f" 2>/dev/null || echo "$f")
  LIB_PATH="${LIB_PATH:+$LIB_PATH;}$w"
done
mapfile -t SRCS < <(find "$ROOT/src" "$OUT/gen" -name '*.java')
"$JAVAC" -source 8 -target 8 -encoding UTF-8 -nowarn -Xlint:none -bootclasspath "$ANDROID_JAR" -cp "$LIB_PATH" -d "$OUT/classes" "${SRCS[@]}"

echo "[build] d8"
mapfile -t CLS < <(find "$OUT/classes" -name '*.class')
"$JAVA" -cp "$D8JAR" com.android.tools.r8.D8 --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" "${CLS[@]}" "${LIBS[@]}"

echo "[build] package"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
python "$ROOT/add_dex.py" "$OUT/unaligned.apk" "$OUT/dex/classes.dex"
"$ZIPALIGN" -f 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

KS="$ROOT/tapboost.keystore"
if [ ! -f "$KS" ]; then
  echo "[build] create signing key"
  "$KEYTOOL" -genkeypair -keystore "$KS" -alias bridge -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname "CN=Tap Boost,O=Local" >/dev/null 2>&1
fi

echo "[build] sign"
"$JAVA" -jar "$APKSIGNER" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias bridge --out "$ROOT/TapBoost.apk" "$OUT/aligned.apk"

echo "[build] verify"
"$JAVA" -jar "$APKSIGNER" verify --verbose "$ROOT/TapBoost.apk" | head -12
ls -la "$ROOT/TapBoost.apk"
