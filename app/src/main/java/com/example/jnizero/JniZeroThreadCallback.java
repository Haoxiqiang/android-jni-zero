package com.example.jnizero;

import org.jni_zero.CalledByNative;
import org.jni_zero.JNINamespace;

@JNINamespace("jni_zero_demo")
final class JniZeroThreadCallback {
    @CalledByNative
    private static int onAttachedThread() {
        return 42;
    }
}
