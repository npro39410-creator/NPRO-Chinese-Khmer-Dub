#!/bin/bash
set -e
cd "$(dirname "$0")"
export JAVA_HOME="$HOME/workspace/android-toolchain/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$HOME/workspace/android-toolchain/sdk"; BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"; OUT="build-manual"
KS="private/zhkhdub.keystore"
if [ ! -f "$KS" ]; then
  mkdir -p private
  PASS=$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)
  keytool -genkeypair -keystore "$KS" -alias zhkhdub -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=NPRO ZH-KH Dub, O=NPRO, C=KH" >/dev/null 2>&1
  printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=zhkhdub\n' "$PWD/$KS" "$PASS" > private/keystore.properties
  chmod 600 private/keystore.properties "$KS"
  echo "New permanent keystore created (private, never bundle)"
fi
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/dex" "$OUT/classes"
sed 's|<manifest xmlns:android="http://schemas.android.com/apk/res/android">|<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.npro.zhkhdub">|' app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/compiled.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" --manifest "$OUT/AndroidManifest.xml" --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 --version-code 20 --version-name 3.8 "$OUT/compiled.zip"
# sherpa-onnx Android AAR (official k2-fsa) — download once, arm64 only
if [ ! -f libs/sherpa-classes.jar ]; then
  mkdir -p libs jniLibs/arm64-v8a
  curl -sL -o /tmp/sherpa-onnx-1.13.4.aar https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.4/sherpa-onnx-1.13.4.aar
  (cd /tmp && unzip -o -q sherpa-onnx-1.13.4.aar classes.jar 'jni/arm64-v8a/*')
  cp /tmp/classes.jar libs/sherpa-classes.jar
  cp /tmp/jni/arm64-v8a/*.so jniLibs/arm64-v8a/
fi
if [ ! -f libs/kotlin-stdlib.jar ]; then
  mkdir -p libs
  if [ -f "$HOME/workspace/android-toolchain/kotlinc/lib/kotlin-stdlib.jar" ]; then cp "$HOME/workspace/android-toolchain/kotlinc/lib/kotlin-stdlib.jar" libs/
  else curl -sL -o libs/kotlin-stdlib.jar https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/1.9.24/kotlin-stdlib-1.9.24.jar; fi
fi
javac -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR:libs/sherpa-classes.jar:libs/kotlin-stdlib.jar" -d "$OUT/classes" app/src/main/java/com/npro/zhkhdub/*.java "$OUT/gen/com/npro/zhkhdub/R.java"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" $(find "$OUT/classes" -name '*.class') libs/sherpa-classes.jar libs/kotlin-stdlib.jar
(cd "$OUT/dex" && zip -q ../unsigned.apk classes*.dex)
mkdir -p "$OUT/lib/arm64-v8a" && cp jniLibs/arm64-v8a/*.so "$OUT/lib/arm64-v8a/"
(cd "$OUT" && zip -q unsigned.apk lib/arm64-v8a/*.so)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
PROPS="private/keystore.properties"
KSF=$(grep '^storeFile=' "$PROPS" | cut -d= -f2-); KSPASS=$(grep '^storePassword=' "$PROPS" | cut -d= -f2-)
"$BT/apksigner" sign --ks "$KSF" --ks-pass "pass:$KSPASS" --ks-key-alias zhkhdub --key-pass "pass:$KSPASS" --out "$HOME/workspace/NPRO-Chinese-Khmer-Dub-v3.8-ANDROID.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$HOME/workspace/NPRO-Chinese-Khmer-Dub-v3.8-ANDROID.apk" | head -4
"$BT/aapt" dump badging "$HOME/workspace/NPRO-Chinese-Khmer-Dub-v3.8-ANDROID.apk" | head -6
ls -la "$HOME/workspace/NPRO-Chinese-Khmer-Dub-v3.8-ANDROID.apk"
