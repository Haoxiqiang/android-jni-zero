# Vendored JNI Zero subset

This directory contains the project-local subset of Chromium JNI Zero required by
the AGP/CMake integration in this repository. It is intentionally not a complete
copy of upstream JNI Zero.

## Provenance

The exact Chromium commit and upstream path are recorded in `REVISION`. Upstream
files retain their original copyright headers and are distributed under `LICENSE`.
Normal builds use only these checked-in files and never download or update them.

## Allowlist

Code generation is implemented by the repository's pure JVM module under
`build-logic/jni-zero-codegen`. No Chromium Python generator is vendored or run.

Java API/runtime inputs:
`CalledByNative`, `CalledByNativeUnchecked`, `JNINamespace`, `JniType`,
`NativeMethods`, `JniZero`, `CommonApis`, the three pointer types and their
implementation classes in `java/src/org/jni_zero`. `JniZeroRuntime` loads the
one shared Android runtime before any bridge library.

C++ runtime and required headers:
The runtime and adapter sources are `common_apis.cc`, `default_conversions.cc`,
`java_refs.cc`, `jni_zero.cc`, `jni_zero_runtime_onload.cc`, and `logging.cc`.
The headers provide JNI references, arrays, conversions, and pointer wrappers.

Build metadata: `proguard.flags`, `LICENSE`, and `REVISION`.

## Standalone adaptations

- The Gradle JVM generator emits the runtime Java proxies and JNI headers. Fixed
  platform class and method lookups in C++ provide the runtime's system JNI
  dependencies.
- `JNI_OnLoad` initializes the shared runtime and captures the application class
  loader for callbacks that first run on native-created threads.
- The boolean vector converter treats null and empty arrays as empty vectors,
  matching the other primitive vector converters.
- Borrowed `JniRawPtr` values require the native owner to keep the object alive
  throughout the borrow. Optional `SetRawPtrHooks()` must be installed before
  the first handoff. The standalone build does not install PartitionAlloc hooks.
  Short borrows are cleared after the callback, and ownership of a
  `JniUniquePtr` moves when its Java wrapper is constructed successfully.

## Updating from Chromium

1. Choose and record one Chromium commit; do not sync from a moving branch.
2. Compare the runtime allowlist with that commit and preserve the standalone
   adaptations. Port generator changes to the JVM engine.
3. Update `REVISION` and preserve `LICENSE` plus upstream copyright headers.
4. Run `./gradlew --offline :app:assembleDebug :app:lintDebug`.
5. Inspect generated Java/header changes. Treat unexpected binding or exported
   symbol changes as an API change requiring review.
6. If the runtime changed, repeat the device/emulator bidirectional JNI check and
   16 KB alignment check before marking the update complete.
