#!/bin/sh
set -eu

project_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
adb_executable=${1:-adb}
debug_apk=${2:-"$project_root/app/build/outputs/apk/debug/app-debug.apk"}
component="com.example.jnizero/.MainActivity"
window_dump="/sdcard/jni-zero-debug-matrix-window.xml"

if [ ! -f "$debug_apk" ]; then
  echo "Debug APK not found: $debug_apk" >&2
  echo "Run ./gradlew :app:assembleDebug first." >&2
  exit 1
fi

"$adb_executable" get-state >/dev/null
"$adb_executable" install -r "$debug_apk" >/dev/null
"$adb_executable" shell am force-stop com.example.jnizero
"$adb_executable" shell am start -W -n "$component" >/dev/null

attempt=1
while [ "$attempt" -le 10 ]; do
  "$adb_executable" shell uiautomator dump "$window_dump" >/dev/null 2>&1 || true
  window_xml=$("$adb_executable" exec-out cat "$window_dump" 2>/dev/null || true)
  case "$window_xml" in
    *"Alpha multiply = 42"*"alpha:library"*"Beta subtract = 42"*"Beta media scale = 42"*"JNI standard type matrix: 20/20"*)
      echo "Debug JNI standard type and multi-library runtime matrix passed."
      exit 0
      ;;
  esac
  attempt=$((attempt + 1))
  sleep 1
done

echo "Debug app did not complete the JNI standard type matrix." >&2
echo "$window_xml" >&2
exit 1
