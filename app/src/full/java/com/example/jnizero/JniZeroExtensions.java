package com.example.jnizero;

import java.util.Arrays;
import org.jni_zero.CalledByNative;
import org.jni_zero.CalledByNativeUnchecked;
import org.jni_zero.JNINamespace;
import org.jni_zero.JniPtr;
import org.jni_zero.JniRawPtr;
import org.jni_zero.JniType;
import org.jni_zero.JniTypeToken;
import org.jni_zero.JniUniquePtr;
import org.jni_zero.JniZero;
import org.jni_zero.NativeMethods;

/** Exercises the 156 bindings in both the debug and minified sample. */
@JNINamespace("jni_zero_demo")
public final class JniZeroExtensions {
    @JniType("::jni_zero_demo::Counter")
    public interface CounterToken extends JniTypeToken {}

    private static final String CALLBACK_FAILURE = "short borrow callback failed";
    private static final TrackingClassLoader TRACKING_LOADER = new TrackingClassLoader();
    private static boolean sVerifiedClassLoaders;
    private static Boolean sRawHooksEnabled;
    private static JniPtr<CounterToken> sBorrowed;
    private static JniUniquePtr<CounterToken> sTransferredOwner;
    private static JniRawPtr<CounterToken> sTransferredRaw;
    private final int mValue;

    @CalledByNative
    private JniZeroExtensions(int value) {
        mValue = value;
    }

    @CalledByNative
    private int valueWithOffset(int offset) {
        return mValue + offset;
    }

    @CalledByNative
    private static @JniType("::jni_zero_demo::Mode") int echoMode(
            @JniType("::jni_zero_demo::Mode") int mode) {
        return mode;
    }

    @CalledByNative
    private static @JniType("::jni_zero_demo::Text") String echoText(
            @JniType("::jni_zero_demo::Text") String value) {
        return value;
    }

    @CalledByNative
    private static @JniType("std::vector<int32_t>") int[] echoVector(
            @JniType("std::vector<int32_t>") int[] value) {
        return value;
    }

    @CalledByNative
    private static @JniType("std::vector<bool>") boolean[] echoBooleanVector(
            @JniType("std::vector<bool>") boolean[] value) {
        return value;
    }

    @CalledByNative
    private static int rememberBorrow(JniPtr<CounterToken> pointer) {
        sBorrowed = pointer;
        return JniZeroExtensionsJni.get().value(pointer);
    }

    @CalledByNativeUnchecked
    private static void failDuringBorrow(JniPtr<CounterToken> pointer) {
        sBorrowed = pointer;
        throw new IllegalArgumentException(CALLBACK_FAILURE);
    }

    @CalledByNative
    private static void takeOwned(JniUniquePtr<CounterToken> pointer) {
        sTransferredOwner = pointer;
    }

    @CalledByNativeUnchecked
    private static void takePair(JniUniquePtr<CounterToken> first, JniUniquePtr<CounterToken> second) {
        throw new AssertionError("A failed wrapper construction must skip the callback");
    }

    @CalledByNativeUnchecked
    private static void takeRawAndOwned(JniRawPtr<CounterToken> raw, JniUniquePtr<CounterToken> owner) {
        throw new AssertionError("A failed wrapper construction must skip the callback");
    }

    @CalledByNative
    private static void takeRaw(JniRawPtr<CounterToken> pointer) {
        sTransferredRaw = pointer;
    }

    @CalledByNative
    private static JniPtr<CounterToken> returnHeld() {
        return sTransferredOwner;
    }

    @NativeMethods
    interface Natives {
        int constructAndCall(int value, int offset);
        @JniType("::jni_zero_demo::Mode") int roundTripMode(
                @JniType("::jni_zero_demo::Mode") int mode);
        @JniType("::jni_zero_demo::Text") String roundTripText(
                @JniType("::jni_zero_demo::Text") String value);
        @JniType("std::vector<int32_t>") int[] roundTripVector(
                @JniType("std::vector<int32_t>") int[] value);
        @JniType("std::vector<bool>") boolean[] roundTripBooleanVector(
                @JniType("std::vector<bool>") boolean[] value);
        JniUniquePtr<CounterToken> createOwned(int value);
        JniRawPtr<CounterToken> createRaw();
        int value(JniPtr<CounterToken> self);
        boolean isNull(JniPtr<CounterToken> pointer);
        int passShortBorrow(JniPtr<CounterToken> pointer);
        void passShortBorrowAndThrow(JniPtr<CounterToken> pointer);
        void transferThroughCallback();
        void transferPairThroughCallback();
        void transferRawAndOwnedThroughCallback();
        void installRawHooks();
        int rawWrapCount();
        int rawReleaseCount();
        int readHeldCallbackPointer();
        int destructionCount();
        int callFromNativeThread();
    }

    static void installClassLoader() {
        if (!sVerifiedClassLoaders) JniZero.setJniClassLoader(TRACKING_LOADER);
    }

    static String runChecks(boolean enableRawHooks) {
        JniZeroDemo.ensureLoaded();
        Natives natives = JniZeroExtensionsJni.get();
        verifyClassLoaders(natives);
        check(natives.roundTripMode(7) == 7, "primitive conversion");
        String text = "JNI \0\u6807\u51c6\ud83d\ude80";
        check(text.equals(natives.roundTripText(text)), "String conversion");
        int[] values = {Integer.MIN_VALUE, 0, Integer.MAX_VALUE};
        check(Arrays.equals(values, natives.roundTripVector(values)), "primitive array conversion");
        check(natives.roundTripVector(new int[0]).length == 0, "empty converted array");
        verifyBooleanVectors(natives);

        if (sRawHooksEnabled == null) {
            if (enableRawHooks) natives.installRawHooks();
            sRawHooksEnabled = enableRawHooks;
        }
        int initialWraps = natives.rawWrapCount();
        int initialReleases = natives.rawReleaseCount();

        int initialDestructions = natives.destructionCount();
        check(natives.isNull(null) && natives.createOwned(0) == null, "null pointer");
        try {
            natives.value(null);
            throw new AssertionError("A null native receiver must be rejected in Java");
        } catch (NullPointerException expected) {
            // Free native functions can accept null, while a member dispatch needs a receiver.
        }
        JniUniquePtr<CounterToken> owner = natives.createOwned(42);
        check(natives.value(owner) == 42, "typed member dispatch");
        check(natives.passShortBorrow(owner) == 42, "short borrow during callback");
        checkInvalid(() -> natives.value(sBorrowed), "expired short borrow");
        try {
            natives.passShortBorrowAndThrow(owner);
            throw new AssertionError("Expected callback exception");
        } catch (IllegalArgumentException exception) {
            check(CALLBACK_FAILURE.equals(exception.getMessage()), "original callback exception");
        }
        checkInvalid(() -> natives.value(sBorrowed), "short borrow after exception");
        sBorrowed = null;
        owner.destroy();
        owner.destroy();
        checkInvalid(() -> natives.value(owner), "destroyed owner");
        check(natives.destructionCount() == initialDestructions + 1, "one native destruction");

        JniRawPtr<CounterToken> raw = natives.createRaw();
        check(natives.value(raw) == 42, "long borrow");
        raw.release();
        raw.release();
        checkInvalid(() -> natives.value(raw), "released long borrow");
        check(natives.destructionCount() == initialDestructions + 1, "raw release preserves owner");

        natives.transferThroughCallback();
        check(natives.readHeldCallbackPointer() == 42, "pointer returned from Java");
        check(natives.value(sTransferredRaw) == 42, "long borrow passed to Java");
        sTransferredRaw.release();
        sTransferredRaw = null;
        sTransferredOwner.destroy();
        sTransferredOwner = null;
        check(natives.destructionCount() == initialDestructions + 2, "callback ownership transfer");

        int[] wrappers = {0};
        JniZero.setSafePointersTrackerFactory(target -> {
            if (++wrappers[0] == 2) throw new IllegalArgumentException("wrapper creation failed");
            return () -> {};
        });
        try {
            natives.transferPairThroughCallback();
            throw new AssertionError("Expected wrapper creation exception");
        } catch (IllegalArgumentException exception) {
            check("wrapper creation failed".equals(exception.getMessage()), "wrapper failure exception");
        } finally {
            JniZero.setSafePointersTrackerFactory(null);
        }
        check(natives.destructionCount() == initialDestructions + 4, "failed transfer destroys both owners");

        JniRawPtr<CounterToken> fake = JniRawPtr.createForTesting(1);
        fake.release();
        fake.release();
        checkInvalid(() -> natives.value(fake), "released test handle");

        JniZero.setSafePointersTrackerFactory(target -> {
            if (target instanceof JniUniquePtr<?>) throw new IllegalArgumentException("owned wrapper failed");
            return () -> {};
        });
        try {
            natives.transferRawAndOwnedThroughCallback();
            throw new AssertionError("Expected owned wrapper creation exception");
        } catch (IllegalArgumentException exception) {
            check("owned wrapper failed".equals(exception.getMessage()), "mixed transfer exception");
        } finally {
            JniZero.setSafePointersTrackerFactory(null);
        }
        check(natives.destructionCount() == initialDestructions + 5, "mixed transfer destroys owner");
        int expectedRawCalls = sRawHooksEnabled ? 3 : 0;
        check(natives.rawWrapCount() - initialWraps == expectedRawCalls, "raw wrap hook count");
        check(natives.rawReleaseCount() - initialReleases == expectedRawCalls, "raw release hook count");
        return "JNI Zero 156 extensions: passed";
    }

    private static void verifyClassLoaders(Natives natives) {
        if (sVerifiedClassLoaders) return;
        check(natives.callFromNativeThread() == 42 && TRACKING_LOADER.sawThreadCallback,
                "ClassLoader lookup from an attached thread");
        TrackingClassLoader replacement = new TrackingClassLoader();
        JniZero.setJniClassLoader(replacement);
        check(natives.constructAndCall(40, 2) == 42 && replacement.sawExtensions,
                "uncached constructor and instance callback after replacing ClassLoader");
        check(natives.callFromNativeThread() == 42 && !replacement.sawThreadCallback,
                "cached callback after replacing ClassLoader");
        sVerifiedClassLoaders = true;
    }

    private static void verifyBooleanVectors(Natives natives) {
        check(natives.roundTripBooleanVector(null).length == 0, "null converted boolean array");
        check(natives.roundTripBooleanVector(new boolean[0]).length == 0, "empty converted boolean array");
        for (int size : new int[] {1024, 1025}) {
            boolean[] flags = new boolean[size];
            for (int index = 0; index < size; index += 3) flags[index] = true;
            check(Arrays.equals(flags, natives.roundTripBooleanVector(flags)), "boolean array size " + size);
        }
    }

    private static void checkInvalid(Runnable action, String test) {
        try {
            action.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new AssertionError("JNI extension failed: " + test);
    }

    private static void check(boolean condition, String test) {
        if (!condition) throw new AssertionError("JNI extension failed: " + test);
    }

    private static final class TrackingClassLoader extends ClassLoader {
        volatile boolean sawThreadCallback;
        boolean sawExtensions;

        TrackingClassLoader() {
            super(JniZeroExtensions.class.getClassLoader());
        }

        @Override
        public Class<?> loadClass(String name) throws ClassNotFoundException {
            if (name.equals(JniZeroThreadCallback.class.getName())) sawThreadCallback = true;
            if (name.equals(JniZeroExtensions.class.getName())) sawExtensions = true;
            return super.loadClass(name);
        }
    }
}
