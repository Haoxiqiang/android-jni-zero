package com.example.jnizero;

import org.jni_zero.CalledByNative;
import org.jni_zero.JNINamespace;
import org.jni_zero.JniZeroRuntime;
import org.jni_zero.NativeMethods;

/** Small bidirectional JNI Zero API used by the sample activity. */
@JNINamespace("jni_zero_demo")
public final class JniZeroDemo {
    static {
        JniZeroRuntime.ensureLoaded();
        System.loadLibrary("jni_zero_demo");
    }

    private JniZeroDemo() {}

    public static String greeting(String name) {
        return JniZeroDemoJni.get().greet(name);
    }

    public static int add(int left, int right) {
        return JniZeroDemoJni.get().add(left, right);
    }

    static void ensureLoaded() {}

    @CalledByNative
    private static String decorateInJava(String name) {
        return "Java callback received: " + name;
    }

    @NativeMethods
    interface Natives {
        String greet(String name);

        int add(int left, int right);
    }
}
