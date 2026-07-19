package dev.chromium.jnizero.compiletest;

import org.jni_zero.JNINamespace;
import org.jni_zero.NativeMethods;

/** Generator input used only by the C++ signature compile tests. */
@JNINamespace("jni_zero_compile_test")
final class CompileFailureFixture {
    private CompileFailureFixture() {}

    @NativeMethods
    interface Natives {
        int add(int left, int right);
    }
}
