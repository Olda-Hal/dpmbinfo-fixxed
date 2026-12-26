#!/usr/bin/env bash
# Sestaví nativní DPMBinfo (Rust core + Kotlin UI).
# Použití: ./scripts/build-native.sh [all|arm64]
#   all     - arm64-v8a + x86_64 (pro emulátor i telefon)
#   arm64   - jen arm64-v8a (nejmenší APK pro telefon)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export ANDROID_HOME="${ANDROID_HOME:-/home/olda/Android/Sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
MODE="${1:-all}"
GRADLE="/home/olda/programovani/dpmb/tools/gradle/gradle-9.9.4/bin/gradle"

if [ "$MODE" = "arm64" ]; then
  rm -rf "$ROOT/app/src/main/jniLibs/x86_64"
  "$ROOT/scripts/build-rust.sh" arm64
else
  "$ROOT/scripts/build-rust.sh" arm64 x86_64
fi

cd "$ROOT"
"$GRADLE" --no-daemon :app:assembleRelease
APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
[ -f "$APK" ] || { echo "APK nenalezeno: $APK" >&2; exit 1; }
mkdir -p "$ROOT/../build"
OUT="$ROOT/../build/DPMBinfo-native.apk"
if [ "$MODE" = "arm64" ]; then OUT="$ROOT/../build/DPMBinfo-native-arm64.apk"; fi
cp "$APK" "$OUT"
echo "Hotovo: $OUT ($(stat -c%s "$OUT") bajtů)"
