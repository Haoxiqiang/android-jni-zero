package dev.chromium.jnizero.alpha;

import org.jni_zero.CalledByNative;
import org.jni_zero.JNINamespace;
import org.jni_zero.JniZeroRuntime;
import org.jni_zero.NativeMethods;

/** JNI boundary owned entirely by the alpha Android library. */
@JNINamespace("jni_zero_alpha")
public final class AlphaBridge {
    static {
        JniZeroRuntime.ensureLoaded();
        System.loadLibrary("jni_zero_alpha");
    }

    private AlphaBridge() {}

    public static int multiply(int left, int right) {
        return AlphaBridgeJni.get().multiply(left, right);
    }

    public static String label(String value) {
        return AlphaBridgeJni.get().label(value);
    }

    @CalledByNative
    private static String decorate(String value) {
        return "alpha:" + value;
    }

    @NativeMethods
    interface Natives {
        int multiply(int left, int right);

        String label(String value);
    }
}
