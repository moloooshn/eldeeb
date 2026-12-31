#!/usr/bin/env bash
# Builds and signs the release APK without any CI.
#
# Needs: JDK 17, Android SDK with platform 35 and build-tools 35.0.0, Gradle 8.9,
# and the release keystore. Nothing here is committed: the keystore and its password
# stay outside the repo and are passed in as environment variables.
set -euo pipefail
: "${KEYSTORE_PATH:?set KEYSTORE_PATH to the release keystore}"
: "${KEYSTORE_PASSWORD:?set KEYSTORE_PASSWORD}"
: "${KEY_ALIAS:=nazzel}"
: "${KEY_PASSWORD:=$KEYSTORE_PASSWORD}"

ARIA2_VERSION=1.35.0
ARIA2_SHA256=88b8b5feec7e4e7392f129fed4cf61f52a88fdc5dfe1e1464ed467fb41bd1a7f
mkdir -p app/src/main/jniLibs/arm64-v8a
if [ ! -f app/src/main/jniLibs/arm64-v8a/libaria2c.so ]; then
  curl -fsSL -o /tmp/aria2c-arm64 \
    "https://github.com/devgianlu/aria2-android/releases/download/v${ARIA2_VERSION}/aria2c-arm64-v8a"
  ACTUAL=$(sha256sum /tmp/aria2c-arm64 | awk '{print $1}')
  [ "$ACTUAL" = "$ARIA2_SHA256" ] || { echo "aria2c hash mismatch: $ACTUAL"; exit 1; }
  cp /tmp/aria2c-arm64 app/src/main/jniLibs/arm64-v8a/libaria2c.so
  chmod 755 app/src/main/jniLibs/arm64-v8a/libaria2c.so
fi

gradle --no-daemon --console=plain -Dorg.gradle.jvmargs="-Xmx1100m" --max-workers=1 :app:assembleRelease

APK=$(ls app/build/outputs/apk/release/*.apk | head -n1)
echo "APK=$APK bytes=$(wc -c < "$APK")"
echo "sha256=$(sha256sum "$APK" | awk '{print $1}')"
