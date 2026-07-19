#!/bin/sh
set -eu

project_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
adb_executable=${1:-adb}
release_apk=${2:-"$project_root/app/build/outputs/apk/release/app-release.apk"}
component="com.example.jnizero/.MainActivity"
window_dump="/sdcard/jni-zero-release-window.xml"

if [ ! -f "$release_apk" ]; then
  echo "Release APK not found: $release_apk" >&2
  echo "Run ./gradlew :app:assembleRelease first." >&2
  exit 1
fi

"$adb_executable" get-state >/dev/null
"$adb_executable" install -r "$release_apk" >/dev/null
"$adb_executable" shell am force-stop com.example.jnizero
"$adb_executable" shell am start -W -n "$component" >/dev/null

attempt=1
while [ "$attempt" -le 10 ]; do
  "$adb_executable" shell uiautomator dump "$window_dump" >/dev/null 2>&1 || true
  window_xml=$("$adb_executable" exec-out cat "$window_dump" 2>/dev/null || true)
  case "$window_xml" in
    *"Java callback received: AGP"*"Native add(20, 22) = 42"*"Alpha multiply = 42"*"alpha:library"*"Beta subtract = 42"*"Beta media scale = 42"*)
      echo "Release + R8 multi-library JNI verification passed."
      exit 0
      ;;
  esac
  attempt=$((attempt + 1))
  sleep 1
done

echo "Release app did not display the expected bidirectional JNI result." >&2
echo "$window_xml" >&2
exit 1
