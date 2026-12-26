#!/bin/sh
set -eu

project_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
adb_executable=${1:-adb}
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the intended test device before installing the sample}"
release_apk=${2:-"$project_root/app/build/outputs/apk/release/app-release.apk"}
component="com.example.jnizero/.MainActivity"
window_dump="/sdcard/jni-zero-release-window.xml"
expected="JNI Zero 156 extensions: passed"
if [ "${JNI_ZERO_MINIMAL:-0}" = 1 ]; then
  expected="JNI Zero minimal: passed"
fi

if [ ! -f "$release_apk" ]; then
  echo "Release APK not found: $release_apk" >&2
  echo "Run ./gradlew :app:assembleRelease first." >&2
  exit 1
fi

"$adb_executable" get-state >/dev/null
"$adb_executable" install -r "$release_apk" >/dev/null
verify_load_order() {
  reverse_libraries=$1
  "$adb_executable" shell am force-stop com.example.jnizero
  "$adb_executable" shell rm -f "$window_dump"
  "$adb_executable" shell am start -W -n "$component" --ez reverse_libraries "$reverse_libraries" >/dev/null

  attempt=1
  while [ "$attempt" -le 10 ]; do
    "$adb_executable" shell uiautomator dump "$window_dump" >/dev/null 2>&1 || true
    window_xml=$("$adb_executable" exec-out cat "$window_dump" 2>/dev/null || true)
    case "$window_xml" in
      *"Java callback received: AGP"*"Native add(20, 22) = 42"*"Alpha multiply = 42"*"alpha:library"*"Beta subtract = 42"*"Beta media scale = 42"*"$expected"*)
        return 0
        ;;
    esac
    attempt=$((attempt + 1))
    sleep 1
  done

  echo "Release JNI verification failed (reverse_libraries=$reverse_libraries)." >&2
  echo "$window_xml" >&2
  return 1
}

verify_load_order false
verify_load_order true
echo "Release JNI verification passed in both library load orders."
