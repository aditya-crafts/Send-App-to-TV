#!/usr/bin/env bash
# Builds the dependency-free app with Android SDK command-line tools; no Gradle required.
# Set ANDROID_HOME (or ANDROID_SDK_ROOT) and install API 35 and build-tools 35.0.0.
set -euo pipefail
cd "$(dirname "$0")/.."
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
tools="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
out="${1:-$PWD/app/build/personal}"
mkdir -p "$out"
out="$(cd "$out" && pwd)"
mkdir -p "$out"/{gen,classes,dex}
python3 - "$out/AndroidManifest.xml" <<'PY'
import pathlib, sys
s=pathlib.Path('app/src/main/AndroidManifest.xml').read_text()
s=s.replace('<manifest xmlns:', '<manifest package="com.aditya.sendapptotv" xmlns:', 1)
s=s.replace('android:name=".MainActivity"', 'android:name="dev.droptv.MainActivity"')
s=s.replace('android:name=".TransferService"', 'android:name="dev.droptv.TransferService"')
s=s.replace('android:name=".WifiSendActivity"', 'android:name="dev.droptv.WifiSendActivity"')
s=s.replace('android:name=".AppearanceActivity"', 'android:name="dev.droptv.AppearanceActivity"')
s=s.replace('android:name=".FileBrowserActivity"', 'android:name="dev.droptv.FileBrowserActivity"')
s=s.replace('android:name=".LocalFilesProvider"', 'android:name="dev.droptv.LocalFilesProvider"')
pathlib.Path(sys.argv[1]).write_text(s)
PY
"$tools/aapt2" compile --dir app/src/main/res -o "$out/resources.zip"
"$tools/aapt2" link -I "$platform" --manifest "$out/AndroidManifest.xml" \
    --java "$out/gen" --custom-package dev.droptv --min-sdk-version 26 --target-sdk-version 35 \
    --version-code 24 --version-name 2.1.0 -o "$out/unsigned.apk" "$out/resources.zip"
find app/src/main/java "$out/gen" -name '*.java' > "$out/sources.txt"
if [[ -n "${ECJ_JAR:-}" ]]; then
    java -jar "$ECJ_JAR" -8 -encoding UTF-8 -bootclasspath "$platform:$tools/core-lambda-stubs.jar" -d "$out/classes" @"$out/sources.txt"
else
    javac -source 8 -target 8 -encoding UTF-8 -classpath "$platform" -d "$out/classes" @"$out/sources.txt"
fi
rm -f "$out/classes.jar"
(cd "$out/classes" && zip -qr "$out/classes.jar" .)
"$tools/d8" --min-api 26 --lib "$platform" --output "$out/dex" "$out/classes.jar"
(cd "$out/dex" && zip -q -j "$out/unsigned.apk" classes*.dex)
"$tools/zipalign" -f 4 "$out/unsigned.apk" "$out/aligned.apk"
# This personal test build uses an ordinary debug certificate, not the upstream key.
key="${TV_RELAY_KEYSTORE:-$PWD/../.relay-signing/tv-relay-debug.keystore}"
mkdir -p "$(dirname "$key")"
chmod 700 "$(dirname "$key")"
if [[ ! -f "$key" ]]; then
    (umask 077; keytool -genkeypair -keystore "$key" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US")
fi
"$tools/apksigner" sign --ks "$key" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --out "$out/Send-App-to-TV.apk" "$out/aligned.apk"
"$tools/apksigner" verify --verbose --print-certs "$out/Send-App-to-TV.apk"
"$tools/aapt" dump badging "$out/Send-App-to-TV.apk" | head -25
