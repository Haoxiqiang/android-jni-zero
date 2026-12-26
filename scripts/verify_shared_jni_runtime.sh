#!/usr/bin/env bash
set -euo pipefail

root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
sdk_root=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
ndk_root=${ANDROID_NDK_HOME:-${sdk_root:+$sdk_root/ndk/28.2.13676358}}
if [[ ! -d "$ndk_root" && -n "$sdk_root" ]]; then
  ndk_root="$sdk_root/ndk/28.2.13676358"
fi
abi=${JNI_ZERO_VERIFY_ABI:-arm64-v8a}
archives=("$@")
if ((${#archives[@]} == 0)); then
  archives=("$root/app/build/outputs/apk/debug/app-debug.apk"
            "$root/app/build/outputs/apk/release/app-release.apk")
fi

apkanalyzer=${APKANALYZER:-apkanalyzer}
if ! command -v "$apkanalyzer" >/dev/null && [[ -n "$sdk_root" ]]; then
  apkanalyzer="$sdk_root/cmdline-tools/latest/bin/apkanalyzer"
fi
readelf_tools=("$ndk_root"/toolchains/llvm/prebuilt/*/bin/llvm-readelf)
readelf=${readelf_tools[0]}
if [[ ! -x "$readelf" ]]; then
  echo "llvm-readelf was not found in Android NDK $ndk_root." >&2
  exit 1
fi

work_dir=$(mktemp -d)
trap 'rm -rf "$work_dir"' EXIT
runtime_exports='Java_org_jni_1zero_(JniZero|CommonApis)Jni_'
runtime_entry="lib/$abi/libjni_zero_runtime.so"
for apk in "${archives[@]}"; do
  entries=$(unzip -Z1 "$apk")
  if [[ ${JNI_ZERO_MINIMAL:-0} == 1 ]]; then
    # Check every packaged ABI, including libraries other than the runtime.
    while IFS= read -r entry; do
      [[ "$entry" == lib/*/*.so ]] || continue
      unzip -p "$apk" "$entry" > "$work_dir/check.so"
      dynamic=$("$readelf" --dynamic "$work_dir/check.so")
      symbols=$("$readelf" --dyn-syms --wide "$work_dir/check.so")
      if [[ "$entry" == */libc++*.so ]] ||
         grep -Eq 'NEEDED.*\[lib(c\+\+|stdc\+\+)' <<< "$dynamic" ||
         grep -Eq ' UND (_Z(NK?St|St|n[aw]|d[al])|__cxa_(throw|guard|begin_catch)|__gxx_personality)' <<< "$symbols"; then
        echo "Unexpected C++ runtime dependency in $apk: $entry" >&2
        exit 1
      fi
    done <<< "$entries"
    echo "Verified minimal JNI dependencies for all packaged ABIs in $apk."
  fi
  if [[ $(awk -v entry="$runtime_entry" '$0 == entry {count++} END {print count + 0}' <<< "$entries") != 1 ]]; then
    echo "Expected one $runtime_entry in $apk." >&2
    exit 1
  fi

  classes=$("$apkanalyzer" dex packages --defined-only "$apk")
  for proxy in JniZeroJni CommonApisJni; do
    if [[ $(awk -v type="org.jni_zero.$proxy" '$NF == type {count++} END {print count + 0}' <<< "$classes") != 1 ]]; then
      echo "Expected one org.jni_zero.$proxy in $apk." >&2
      exit 1
    fi
  done

  unzip -p "$apk" "$runtime_entry" > "$work_dir/runtime.so"
  symbols=$("$readelf" --dyn-syms --wide "$work_dir/runtime.so")
  for symbol in JniZeroJni_nativeSetJniClassLoader CommonApisJni_nativeDeleteDeleterBasePtr CommonApisJni_nativeReleaseRawPtr; do
    if ! grep -q "Java_org_jni_1zero_$symbol\$" <<< "$symbols"; then
      echo "Shared runtime does not export $symbol in $apk." >&2
      exit 1
    fi
  done

  for target in jni_zero_demo jni_zero_alpha jni_zero_beta_core jni_zero_beta_media; do
    unzip -p "$apk" "lib/$abi/lib$target.so" > "$work_dir/business.so"
    needed=$("$readelf" --dynamic "$work_dir/business.so")
    symbols=$("$readelf" --dyn-syms --wide "$work_dir/business.so")
    if ! grep -Fq '[libjni_zero_runtime.so]' <<< "$needed" || grep -Eq "$runtime_exports" <<< "$symbols"; then
      echo "Unexpected runtime ownership for $target in $apk." >&2
      exit 1
    fi
  done
  echo "Verified one shared JNI runtime and its four consumers in $apk."
done
