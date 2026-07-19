#!/bin/sh
set -eu

project_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
apkanalyzer_executable=${1:-apkanalyzer}
debug_apk=${2:-"$project_root/app/build/outputs/apk/debug/app-debug.apk"}
release_apk=${3:-"$project_root/app/build/outputs/apk/release/app-release.apk"}

for apk in "$debug_apk" "$release_apk"; do
  if [ ! -f "$apk" ]; then
    echo "APK does not exist: $apk" >&2
    exit 1
  fi
done

debug_packages=$("$apkanalyzer_executable" dex packages "$debug_apk")
if ! printf '%s\n' "$debug_packages" | grep -q 'dev\.chromium\.jnizero\.compiletest\.JniStandardTypes$'; then
  echo "Debug APK is missing the standard-type fixture." >&2
  exit 1
fi
if ! printf '%s\n' "$debug_packages" | grep -q 'dev\.chromium\.jnizero\.compiletest\.JniStandardTypesJni$'; then
  echo "Debug APK is missing the generated standard-type proxy." >&2
  exit 1
fi

release_packages=$("$apkanalyzer_executable" dex packages "$release_apk")
if printf '%s\n' "$release_packages" | grep -q 'dev\.chromium\.jnizero\.compiletest\.'; then
  echo "Release APK contains debug-only JNI compile fixtures." >&2
  exit 1
fi

echo "JNI test-fixture variant isolation passed."
