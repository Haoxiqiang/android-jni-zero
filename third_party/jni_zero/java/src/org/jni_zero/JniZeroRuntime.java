// SPDX-License-Identifier: Apache-2.0

package org.jni_zero;

/** Loads the shared native runtime used by JNI Zero bindings. */
public final class JniZeroRuntime {
    static {
        System.loadLibrary("jni_zero_runtime");
    }

    private JniZeroRuntime() {}

    /** Initializes the native runtime before a binding library is loaded. */
    public static void ensureLoaded() {}
}
