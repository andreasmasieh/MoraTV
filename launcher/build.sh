#!/bin/bash
# Builds the MoraTV launcher (launcher-compose) with Gradle.
# Needs: JDK 17+ and the Android SDK.
#   ANDROID_HOME   path to the Android SDK (default: ~/Android/Sdk)
set -e
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
export ANDROID_HOME="$SDK"
./gradlew :launcher-compose:assembleDebug
APK="launcher-compose/build/outputs/apk/debug/launcher-compose-debug.apk"
echo "Built: $APK"
ls -la "$APK"