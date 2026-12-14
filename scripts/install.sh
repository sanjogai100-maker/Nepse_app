#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
APK="app/build/outputs/apk/debug/app-debug.apk"

if [ ! -f "$APK" ]; then
  ./gradlew :app:assembleDebug
fi

SERIAL="${1:-}"
if [ -n "$SERIAL" ]; then
  ADB=(adb -s "$SERIAL")
else
  ADB=(adb)
fi

"${ADB[@]}" install -r "$APK"
"${ADB[@]}" shell am start -n com.anepse.app/.MainActivity
