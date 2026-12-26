package com.example.jnizero;

import org.jni_zero.JNINamespace;
import org.jni_zero.JniZero;
import org.jni_zero.NativeMethods;

/** Exercises the runtime from a native-created thread without STL conversions. */
@JNINamespace("jni_zero_demo")
final class JniZeroExtensions {
    private JniZeroExtensions() {}

    static void installClassLoader() {
        JniZero.setJniClassLoader(JniZeroExtensions.class.getClassLoader());
    }

    static String runChecks(boolean reverseLibraries) {
        JniZeroDemo.ensureLoaded();
        if (JniZeroExtensionsJni.get().callFromNativeThread() != 42) {
            throw new AssertionError("Native thread callback or integer boxing failed");
        }
        return "JNI Zero minimal: passed";
    }

    @NativeMethods
    interface Natives {
        int callFromNativeThread();
    }
}
