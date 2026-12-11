#include "third_party/jni_zero/jni_zero.h"

#include "JniStandardTypes_jni.h"

namespace jni_zero_compile_test {

static void JNI_JniStandardTypes_DoNothing() {
  Java_JniStandardTypes_callbackVoid(jni_zero::AttachCurrentThread());
}
static bool JNI_JniStandardTypes_RoundTripBoolean(JNIEnv* env, bool value) {
  return Java_JniStandardTypes_callbackBoolean(env, value);
}
static int8_t JNI_JniStandardTypes_RoundTripByte(int8_t value) {
  return Java_JniStandardTypes_callbackByte(jni_zero::AttachCurrentThread(), value);
}
static uint16_t JNI_JniStandardTypes_RoundTripChar(JNIEnv* env, uint16_t value) {
  return Java_JniStandardTypes_callbackChar(env, value);
}
static int16_t JNI_JniStandardTypes_RoundTripShort(int16_t value) {
  return Java_JniStandardTypes_callbackShort(jni_zero::AttachCurrentThread(), value);
}
static int32_t JNI_JniStandardTypes_RoundTripInt(JNIEnv* env, int32_t value) {
  return Java_JniStandardTypes_callbackInt(env, value);
}
static int64_t JNI_JniStandardTypes_RoundTripLong(int64_t value) {
  return Java_JniStandardTypes_callbackLong(jni_zero::AttachCurrentThread(), value);
}
static float JNI_JniStandardTypes_RoundTripFloat(JNIEnv* env, float value) {
  return Java_JniStandardTypes_callbackFloat(env, value);
}
static double JNI_JniStandardTypes_RoundTripDouble(double value) {
  return Java_JniStandardTypes_callbackDouble(jni_zero::AttachCurrentThread(), value);
}

static jni_zero::ScopedJavaLocalRef<jstring> JNI_JniStandardTypes_RoundTripString(
    JNIEnv* env,
    const jni_zero::JavaRef<jstring>& value) {
  return Java_JniStandardTypes_callbackString(env, value);
}

static jni_zero::ScopedJavaLocalRef<jobject> JNI_JniStandardTypes_RoundTripObject(
    JNIEnv* env,
    const jni_zero::JavaRef<jobject>& value) {
  return Java_JniStandardTypes_callbackObject(env, value);
}

static jni_zero::ScopedJavaLocalRef<jobjectArray>
JNI_JniStandardTypes_RoundTripObjectArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jobjectArray>& value) {
  return Java_JniStandardTypes_callbackObjectArray(env, value);
}

static jni_zero::ScopedJavaLocalRef<jbooleanArray>
JNI_JniStandardTypes_RoundTripBooleanArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jbooleanArray>& value) {
  return Java_JniStandardTypes_callbackBooleanArray(env, value);
}

static jni_zero::ScopedJavaLocalRef<jbyteArray>
JNI_JniStandardTypes_RoundTripByteArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jbyteArray>& value) {
  return Java_JniStandardTypes_callbackByteArray(env, value);
}

static jni_zero::ScopedJavaLocalRef<jcharArray>
JNI_JniStandardTypes_RoundTripCharArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jcharArray>& value) {
  return Java_JniStandardTypes_callbackCharArray(env, value);
}

static jni_zero::ScopedJavaLocalRef<jshortArray>
JNI_JniStandardTypes_RoundTripShortArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jshortArray>& value) {
  return Java_JniStandardTypes_callbackShortArray(env, value);
}

static jni_zero::ScopedJavaLocalRef<jintArray>
JNI_JniStandardTypes_RoundTripIntArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jintArray>& value) {
  return Java_JniStandardTypes_callbackIntArray(env, value);
}

static jni_zero::ScopedJavaLocalRef<jlongArray>
JNI_JniStandardTypes_RoundTripLongArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jlongArray>& value) {
  return Java_JniStandardTypes_callbackLongArray(env, value);
}

static jni_zero::ScopedJavaLocalRef<jfloatArray>
JNI_JniStandardTypes_RoundTripFloatArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jfloatArray>& value) {
  return Java_JniStandardTypes_callbackFloatArray(env, value);
}

static jni_zero::ScopedJavaLocalRef<jdoubleArray>
JNI_JniStandardTypes_RoundTripDoubleArray(
    JNIEnv* env,
    const jni_zero::JavaRef<jdoubleArray>& value) {
  return Java_JniStandardTypes_callbackDoubleArray(env, value);
}

// Compile the scalar and object C++ -> Java accessors as an actual call expression. This function is
// intentionally not executed: try_compile validates descriptors, wrapper parameters and returns.
[[maybe_unused]] static void CompileCalledByNativeAccessors(
    JNIEnv* env,
    const jni_zero::JavaRef<jstring>& string_value,
    const jni_zero::JavaRef<jobject>& object_value,
    const jni_zero::JavaRef<jobjectArray>& array_value) {
  Java_JniStandardTypes_callbackVoid(env);
  (void)Java_JniStandardTypes_callbackBoolean(env, true);
  (void)Java_JniStandardTypes_callbackByte(env, int8_t{1});
  (void)Java_JniStandardTypes_callbackChar(env, uint16_t{1});
  (void)Java_JniStandardTypes_callbackShort(env, int16_t{1});
  (void)Java_JniStandardTypes_callbackInt(env, int32_t{1});
  (void)Java_JniStandardTypes_callbackLong(env, int64_t{1});
  (void)Java_JniStandardTypes_callbackFloat(env, 1.0f);
  (void)Java_JniStandardTypes_callbackDouble(env, 1.0);
  (void)Java_JniStandardTypes_callbackString(env, string_value);
  (void)Java_JniStandardTypes_callbackObject(env, object_value);
  (void)Java_JniStandardTypes_callbackObjectArray(env, array_value);
}

}  // namespace jni_zero_compile_test

DEFINE_JNI(JniStandardTypes)
