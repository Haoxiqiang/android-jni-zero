package dev.chromium.jnizero.compiletest;

import org.jni_zero.JniPtr;
import org.jni_zero.JniType;
import org.jni_zero.JniTypeToken;
import org.jni_zero.JniUniquePtr;
import org.jni_zero.NativeMethods;

public final class JniPointerCompileFixture {
    @JniType("::PointerFixtureValue")
    public interface ValueToken extends JniTypeToken {}

    @NativeMethods
    interface Natives {
        JniUniquePtr<ValueToken> create();
        boolean use(JniPtr<ValueToken> pointer);
    }
}
