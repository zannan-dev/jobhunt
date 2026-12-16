#!/usr/bin/env bash
# Build JobHunt (native Android, no Gradle) into a signed debug APK.
#
# Requirements: JDK 17, Android SDK platform 34 + build-tools 34.0.0,
# Python 3 with Pillow (only to regenerate launcher icons if missing).
# Environment overrides: JAVA_HOME, ANDROID_HOME / ANDROID_SDK_ROOT,
# OUT (APK path), KEYSTORE (signing keystore path).
set -euo pipefail

PROJECT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# --- toolchain -------------------------------------------------------------
if [ -z "${JAVA_HOME:-}" ] && [ -x "$HOME/workspace/tools/jdk/bin/javac" ]; then
  JAVA_HOME="$HOME/workspace/tools/jdk"
fi
if [ -n "${JAVA_HOME:-}" ]; then
  export JAVA_HOME
  export PATH="$JAVA_HOME/bin:$PATH"
fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  for candidate in "$HOME/workspace/tools/android-sdk" \
                   "$HOME/Android/Sdk" \
                   "$HOME/Library/Android/sdk"; do
    if [ -d "$candidate" ]; then SDK="$candidate"; break; fi
  done
fi
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
  echo "Android SDK not found. Set ANDROID_HOME to your SDK directory." >&2
  exit 1
fi
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
if [ ! -f "$ANDROID_JAR" ] || [ ! -x "$BT/aapt2" ]; then
  echo "Need Android SDK platform 34 and build-tools 34.0.0 under $SDK" >&2
  exit 1
fi

# --- icons (generated, not committed as binaries) ---------------------------
if [ ! -f "$PROJECT/res/mipmap-xxxhdpi/ic_launcher.png" ] \
   || [ ! -f "$PROJECT/res/drawable-nodpi/splash_icon.png" ]; then
  python3 "$PROJECT/generate_icons.py"
fi

BUILD="$PROJECT/build"
OUT="${OUT:-$PROJECT/build/JobHunt.apk}"

rm -rf "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$(dirname "$OUT")"

"$BT/aapt2" compile --dir "$PROJECT/res" -o "$BUILD/compiled.zip"
"$BT/aapt2" link \
  -o "$BUILD/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$PROJECT/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --min-sdk-version 24 \
  --target-sdk-version 34 \
  --version-code 52 \
  --version-name 5.29 \
  "$BUILD/compiled.zip"

find "$PROJECT/src" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -d "$BUILD/classes" @"$BUILD/sources.txt"

"$BT/d8" --lib "$ANDROID_JAR" --min-api 24 \
  --output "$BUILD/dex" $(find "$BUILD/classes" -name '*.class')

cp "$BUILD/unsigned.apk" "$BUILD/with-dex.apk"
(cd "$BUILD/dex" && zip -q "$BUILD/with-dex.apk" classes.dex)
"$BT/zipalign" -p -f 4 "$BUILD/with-dex.apk" "$BUILD/aligned.apk"

# --- signing (debug key; generated locally, never committed) ----------------
KEYSTORE="${KEYSTORE:-}"
if [ -z "$KEYSTORE" ] && [ -f "$HOME/workspace/android-todo/debug.keystore" ]; then
  KEYSTORE="$HOME/workspace/android-todo/debug.keystore"
fi
KEYSTORE="${KEYSTORE:-$PROJECT/debug.keystore}"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android \
    -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT" "$BUILD/aligned.apk"

echo "=== Verify signature ==="
"$BT/apksigner" verify --verbose "$OUT"
echo "=== Package info ==="
"$BT/aapt2" dump badging "$OUT" > "$BUILD/badging.txt"
head -8 "$BUILD/badging.txt"
echo "=== APK contents ==="
unzip -l "$OUT"
echo "=== APK ==="
ls -lh "$OUT"
sha256sum "$OUT"
