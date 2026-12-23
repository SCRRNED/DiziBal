#!/usr/bin/env bash
# DiziBal build script (works without Android Studio, including on Termux).
# Usage:
#   ./build.sh                 -> debug APK
#   ./build.sh assembleRelease -> release APK (signed when DIZIBAL_* vars are set)
#   ./build.sh test            -> JVM unit tests
set -euo pipefail
cd "$(dirname "$0")"

export ANDROID_HOME="${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties)}"

if [ "${1:-}" = "test" ]; then
  shift
  ./gradlew testDebugUnitTest --console=plain "$@"
  exit 0
fi

TASK="${1:-assembleDebug}"
ARGS=("$TASK" --console=plain)

# On Termux, Android SDK build-tools binaries are x86_64 and cannot run on the phone.
# Use the native Termux aapt2 for resource linking instead.
if [ -z "${AAPT2_OVERRIDE:-}" ] && [ -n "${PREFIX:-}" ] && [ -x "${PREFIX}/bin/aapt2" ]; then
  AAPT2_OVERRIDE="${PREFIX}/bin/aapt2"
fi
if [ -n "${AAPT2_OVERRIDE:-}" ]; then
  ARGS+=("-Pandroid.aapt2FromMavenOverride=${AAPT2_OVERRIDE}")
fi

if [ -f keystore/keystore.properties ] && [ -z "${DIZIBAL_KEYSTORE:-}" ]; then
  DIZIBAL_KEYSTORE="$(sed -n 's/^storeFile=//p' keystore/keystore.properties)"
  DIZIBAL_STORE_PASSWORD="$(sed -n 's/^storePassword=//p' keystore/keystore.properties)"
  DIZIBAL_KEY_ALIAS="$(sed -n 's/^keyAlias=//p' keystore/keystore.properties)"
  DIZIBAL_KEY_PASSWORD="$(sed -n 's/^keyPassword=//p' keystore/keystore.properties)"
  export DIZIBAL_KEYSTORE DIZIBAL_STORE_PASSWORD DIZIBAL_KEY_ALIAS DIZIBAL_KEY_PASSWORD
fi

./gradlew "${ARGS[@]}"

APK_DIR="app/build/outputs/apk"
mkdir -p output
if [ -f "$APK_DIR/debug/app-debug.apk" ] && [[ "$TASK" == *Debug* || "$TASK" == *debug* ]]; then
  cp "$APK_DIR/debug/app-debug.apk" output/DiziBal-debug.apk
  echo "Hazır: output/DiziBal-debug.apk"
fi
if [[ "$TASK" == *Release* || "$TASK" == *release* ]]; then
  if [ -f "$APK_DIR/release/app-release.apk" ]; then
    cp "$APK_DIR/release/app-release.apk" output/DiziBal-release.apk
    echo "Hazır: output/DiziBal-release.apk"
  elif [ -f "$APK_DIR/release/app-release-unsigned.apk" ]; then
    cp "$APK_DIR/release/app-release-unsigned.apk" output/DiziBal-release-unsigned.apk
    echo "Hazır (imzasız): output/DiziBal-release-unsigned.apk"
  fi
fi
