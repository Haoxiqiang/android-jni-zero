package dev.chromium.jnizero.beta;

import org.jni_zero.JNINamespace;
import org.jni_zero.JniZeroRuntime;
import org.jni_zero.NativeMethods;

/** JNI boundary from an additional Java source set, implemented by its own native library. */
@JNINamespace("jni_zero_beta_media")
public final class BetaMediaBridge {
    static {
        JniZeroRuntime.ensureLoaded();
        System.loadLibrary("jni_zero_beta_media");
    }

    private BetaMediaBridge() {}

    public static int scale(int value, int factor) {
        return BetaMediaBridgeJni.get().scale(value, factor);
    }

    @NativeMethods
    interface Natives {
        int scale(int value, int factor);
    }
}
