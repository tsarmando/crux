#!/bin/sh
# Builds the installable APK. Needs a JDK (not just a JRE) and the Android SDK.
set -e
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/Android/jdk-21}"
[ -f local.properties ] || echo "sdk.dir=${ANDROID_HOME:-$HOME/Android/Sdk}" > local.properties
./gradlew -q :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk crux.apk
ls -lh "$PWD/crux.apk"
