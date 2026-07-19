package dev.chromium.jnizero.beta;

import org.jni_zero.JNINamespace;
import org.jni_zero.NativeMethods;

/** Additional source-root JNI boundary mapped to a different native target. */
@JNINamespace("jni_zero_beta_media")
public final class BetaMediaBridge {
    static {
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
