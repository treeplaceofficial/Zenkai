#!/usr/bin/env bash
set -euo pipefail

PKG="com.zenkai.recorder.debug"
APK="${1:-dist/app-debug.apk}"

adb wait-for-device
adb logcat -c
adb install -r -g "$APK"

echo "=== Launch MainActivity (Portrait) ==="
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell am start -W -n "$PKG/com.zenkai.recorder.ui.MainActivity"
sleep 4
PID=$(adb shell pidof "$PKG" | tr -d '\r')
echo "Running PID (portrait): $PID"
[ -n "$PID" ] || { echo "::error::App failed to stay running in portrait"; exit 1; }

echo "=== Rotate to Landscape ==="
adb shell settings put system user_rotation 1
sleep 3
PID2=$(adb shell pidof "$PKG" | tr -d '\r')
echo "Running PID (landscape): $PID2"
[ -n "$PID2" ] || { echo "::error::App crashed after rotating to landscape"; exit 1; }

echo "=== Rotate back to Portrait & exercise UI ==="
adb shell settings put system user_rotation 0
sleep 2
adb shell monkey -p "$PKG" --throttle 150 --ignore-security-exceptions -v 60 || true
sleep 2
adb shell am start -W -n "$PKG/com.zenkai.recorder.ui.MainActivity"
sleep 2
PID3=$(adb shell pidof "$PKG" | tr -d '\r')
echo "Running PID (post-exercise): $PID3"
[ -n "$PID3" ] || { echo "::error::App not alive after UI exercise"; exit 1; }

echo "=== Inspect logcat for FATAL EXCEPTION / ANR ==="
adb logcat -d > emulator_logcat.txt
if grep -E "FATAL EXCEPTION|ANR in $PKG" emulator_logcat.txt; then
  echo "::error::Detected crash or ANR during emulator smoke test"
  exit 1
fi
echo "SUCCESS: Zenkai ran cleanly with 0 crashes and 0 ANRs."
