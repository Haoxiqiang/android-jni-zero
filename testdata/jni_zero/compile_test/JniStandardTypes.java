package dev.chromium.jnizero.compiletest;

import org.jni_zero.CalledByNative;
import org.jni_zero.JNINamespace;
import org.jni_zero.NativeMethods;

/** Compile fixture covering every Java/JNI type supported by this bounded generator. */
@JNINamespace("jni_zero_compile_test")
public final class JniStandardTypes {
    private static int sVoidCallbackCount;

    static {
        System.loadLibrary("jni_zero_demo");
    }

    private JniStandardTypes() {}

    @CalledByNative
    static void callbackVoid() { sVoidCallbackCount++; }

    @CalledByNative
    static boolean callbackBoolean(boolean value) { return value; }

    @CalledByNative
    static byte callbackByte(byte value) { return value; }

    @CalledByNative
    static char callbackChar(char value) { return value; }

    @CalledByNative
    static short callbackShort(short value) { return value; }

    @CalledByNative
    static int callbackInt(int value) { return value; }

    @CalledByNative
    static long callbackLong(long value) { return value; }

    @CalledByNative
    static float callbackFloat(float value) { return value; }

    @CalledByNative
    static double callbackDouble(double value) { return value; }

    @CalledByNative
    static String callbackString(String value) { return value; }

    @CalledByNative
    static Object callbackObject(Object value) { return value; }

    @CalledByNative
    static Object[] callbackObjectArray(Object[] value) { return value; }

    @NativeMethods
    interface Natives {
        void doNothing();
        boolean roundTripBoolean(boolean value);
        byte roundTripByte(byte value);
        char roundTripChar(char value);
        short roundTripShort(short value);
        int roundTripInt(int value);
        long roundTripLong(long value);
        float roundTripFloat(float value);
        double roundTripDouble(double value);
        String roundTripString(String value);
        Object roundTripObject(Object value);
        Object[] roundTripObjectArray(Object[] value);
    }

    /** Executes every supported type through Java -> C++ -> Java on ART. */
    public static String runAll() {
        Natives natives = JniStandardTypesJni.get();
        sVoidCallbackCount = 0;
        natives.doNothing();
        check(sVoidCallbackCount == 1, "void");
        check(natives.roundTripBoolean(true), "boolean");
        check(natives.roundTripByte((byte) -128) == (byte) -128, "byte");
        check(natives.roundTripChar('\uffff') == '\uffff', "char");
        check(natives.roundTripShort((short) -32768) == (short) -32768, "short");
        check(natives.roundTripInt(Integer.MIN_VALUE) == Integer.MIN_VALUE, "int");
        check(natives.roundTripLong(Long.MIN_VALUE) == Long.MIN_VALUE, "long");
        check(Float.floatToIntBits(natives.roundTripFloat(-0.0f)) == Float.floatToIntBits(-0.0f), "float");
        check(Double.doubleToLongBits(natives.roundTripDouble(Double.NaN))
                == Double.doubleToLongBits(Double.NaN), "double");
        String stringValue = "JNI \u6807\u51c6\u7c7b\u578b";
        check(natives.roundTripString(stringValue) == stringValue, "String identity");
        Object objectValue = new Object();
        check(natives.roundTripObject(objectValue) == objectValue, "Object identity");
        Object[] arrayValue = {objectValue, stringValue};
        check(natives.roundTripObjectArray(arrayValue) == arrayValue, "Object[] identity");
        return "JNI standard type matrix: 12/12";
    }

    private static void check(boolean condition, String type) {
        if (!condition) throw new AssertionError("JNI round trip failed for " + type);
    }
}
