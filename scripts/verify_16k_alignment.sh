#!/usr/bin/env bash
set -euo pipefail

apk_path="${1:-app/build/outputs/apk/release/app-release.apk}"
sdk_root="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
ndk_root="${2:-${sdk_root:+$sdk_root/ndk/27.0.12077973}}"
if [[ ! -d "$ndk_root" && -n "${ANDROID_NDK_HOME:-}" ]]; then
  ndk_root="$ANDROID_NDK_HOME"
fi

if [[ ! -f "$apk_path" ]]; then
  echo "APK does not exist: $apk_path" >&2
  exit 1
fi
if [[ -z "$sdk_root" || ! -d "$sdk_root" ]]; then
  echo "Set ANDROID_SDK_ROOT or ANDROID_HOME." >&2
  exit 1
fi
if [[ -z "$ndk_root" || ! -d "$ndk_root" ]]; then
  echo "Android NDK does not exist: $ndk_root" >&2
  exit 1
fi

zipalign_path=""
for candidate in "$sdk_root"/build-tools/*/zipalign; do
  if [[ -x "$candidate" ]]; then
    zipalign_path="$candidate"
  fi
done
if [[ -z "$zipalign_path" ]]; then
  echo "zipalign was not found under $sdk_root/build-tools." >&2
  exit 1
fi

readelf_path=""
for candidate in "$ndk_root"/toolchains/llvm/prebuilt/*/bin/llvm-readelf; do
  if [[ -x "$candidate" ]]; then
    readelf_path="$candidate"
    break
  fi
done
if [[ -z "$readelf_path" ]]; then
  echo "llvm-readelf was not found under $ndk_root." >&2
  exit 1
fi

"$zipalign_path" -c -P 16 4 "$apk_path"

work_dir="$(mktemp -d)"
trap 'rm -rf "$work_dir"' EXIT
library_count=0
while IFS= read -r entry; do
  library_count=$((library_count + 1))
  output="$work_dir/${entry//\//_}"
  unzip -p "$apk_path" "$entry" > "$output"
  while IFS= read -r alignment; do
    if (( alignment < 0x4000 )); then
      echo "$entry has LOAD alignment $alignment; expected at least 0x4000." >&2
      exit 1
    fi
  done < <("$readelf_path" -lW "$output" | awk '$1 == "LOAD" {print $NF}')
done < <(unzip -Z1 "$apk_path" | grep '^lib/arm64-v8a/.*\.so$')

if (( library_count == 0 )); then
  echo "No arm64-v8a shared libraries found in $apk_path." >&2
  exit 1
fi

echo "16 KB alignment verification passed for $library_count arm64-v8a libraries."
