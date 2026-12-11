package dev.chromium.jnizero.beta;

import org.jni_zero.JNINamespace;
import org.jni_zero.JniZeroRuntime;
import org.jni_zero.NativeMethods;

/** Main source-root JNI boundary in the beta Android library. */
@JNINamespace("jni_zero_beta_core")
public final class BetaCoreBridge {
    static {
        JniZeroRuntime.ensureLoaded();
        System.loadLibrary("jni_zero_beta_core");
    }

    private BetaCoreBridge() {}

    public static int subtract(int left, int right) {
        return BetaCoreBridgeJni.get().subtract(left, right);
    }

    @NativeMethods
    interface Natives {
        int subtract(int left, int right);
    }
}
