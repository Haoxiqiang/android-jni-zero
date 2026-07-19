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
`CalledByNative.java`, `JNINamespace.java`, `JniInit.java`, `NativeMethods.java`,
and `UsedReflectively.java`.

C++ runtime and required headers:
`common_apis.h`, `default_conversions.h`, `java_refs.cc`, `java_refs.h`,
`jni_export.h`, `jni_methods.h`, `jni_wrappers.h`, `jni_zero.cc`, `jni_zero.h`,
`jni_zero_internal.h`, `logging.cc`, `logging.h`, and `type_conversions.h`.

Build metadata: `proguard.flags`, `LICENSE`, and `REVISION`.

Anything not listed above is excluded unless a concrete binding requires it.

## Updating from Chromium

1. Choose and record one Chromium commit; do not sync from a moving branch.
2. Compare the runtime allowlist with that commit and copy only files already in
   scope. Generator changes must be ported deliberately to the bounded JVM engine;
   do not reintroduce Python scripts or subprocess generation.
3. Update `REVISION` and preserve `LICENSE` plus upstream copyright headers.
4. Run `./gradlew --offline :app:assembleDebug :app:lintDebug`.
5. Inspect generated Java/header changes. Treat unexpected binding or exported
   symbol changes as an API change requiring review.
6. If the runtime changed, repeat the device/emulator bidirectional JNI check and
   16 KB alignment check before marking the update complete.
