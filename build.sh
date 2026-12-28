#!/usr/bin/env bash
# Compila el APK sin Gradle: aapt2 + javac + d8 + zipalign + apksigner.
# Requiere JDK 17 y Android SDK (platform 36, build-tools 36) en ../android-sdk
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_SDK:-$PWD/../android-sdk}"
export JAVA_HOME="${JAVA_HOME:-$SDK/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$SDK/build-tools/36.0.0"
ANDROID_JAR="$SDK/platforms/android-36/android.jar"
OUT=build
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

# Imágenes binarias versionadas en base64 (assets-b64/) para poder subirlas a
# GitHub con herramientas de solo texto; se restauran si faltan.
if [ -d assets-b64 ]; then
  (cd assets-b64 && find . -name '*.b64' | while read -r f; do
    dest="../app/src/main/res/${f%.b64}"
    if [ ! -f "$dest" ]; then mkdir -p "$(dirname "$dest")"; base64 -d "$f" > "$dest"; fi
  done)
fi
# Fuente Olde English (binaria, en assets-b64/font/) también como asset.
if [ ! -f app/src/main/assets/fonts/OldeEnglish.ttf ] && [ -f assets-b64/font/olde_english.ttf.b64 ]; then
  mkdir -p app/src/main/assets/fonts
  base64 -d assets-b64/font/olde_english.ttf.b64 > app/src/main/assets/fonts/OldeEnglish.ttf
fi

"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java "$OUT/gen" -A app/src/main/assets --min-sdk-version 33 --target-sdk-version 36 \
  --version-code 32 --version-name 32.0 "$OUT/res.zip"

find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" --release 11 -encoding UTF-8 \
  -classpath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

"$BT/d8" --lib "$ANDROID_JAR" --min-api 33 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f debug.keystore ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore -storepass android \
    -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=GaleriaLG,C=MX" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out Galeria.apk "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose Galeria.apk > "$OUT/verify.txt"; head -5 "$OUT/verify.txt"
"$BT/aapt2" dump badging Galeria.apk > "$OUT/badging.txt"; head -8 "$OUT/badging.txt"
cp Galeria.apk GaleriaLG-Android16.apk
cp Galeria.apk GaleriaLG-v32.apk
ls -lh Galeria.apk GaleriaLG-Android16.apk GaleriaLG-v32.apk
