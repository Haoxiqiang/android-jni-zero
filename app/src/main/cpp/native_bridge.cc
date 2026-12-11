#include "third_party/jni_zero/jni_zero.h"
#include "third_party/jni_zero/default_conversions.h"

#include <thread>
#include <utility>
#include <vector>

namespace jni_zero_demo {

int g_destruction_count = 0;

class Counter {
 public:
  explicit Counter(int32_t value) : value_(value) {}
  ~Counter() { ++g_destruction_count; }

  int32_t Value() const { return value_; }

 private:
  const int32_t value_;
};

enum class Mode : int32_t { kSample = 7 };

struct Text {
  std::vector<jchar> code_units;
};

}  // namespace jni_zero_demo

namespace jni_zero {

template <>
jni_zero_demo::Text FromJniType<jni_zero_demo::Text>(
    JNIEnv* env,
    const JavaRef<jobject>& value) {
  if (!value) return {};
  auto string = static_cast<jstring>(value.obj());
  jsize length = env->GetStringLength(string);
  std::vector<jchar> code_units(length);
  if (length != 0) env->GetStringRegion(string, 0, length, code_units.data());
  return {std::move(code_units)};
}

template <>
ScopedJavaLocalRef<jobject> ToJniType<jni_zero_demo::Text>(
    JNIEnv* env,
    const jni_zero_demo::Text& value) {
  return AdoptRef(env, static_cast<jobject>(env->NewString(
                           value.code_units.data(), value.code_units.size())));
}

}  // namespace jni_zero

#include "JniZeroDemo_jni.h"
#include "JniZeroExtensions_jni.h"
#include "JniZeroThreadCallback_jni.h"

namespace jni_zero_demo {

static jni_zero::ScopedJavaLocalRef<jstring> JNI_JniZeroDemo_Greet(
    JNIEnv* env,
    const jni_zero::JavaRef<jstring>& name) {
  return Java_JniZeroDemo_decorateInJava(env, name);
}

static int32_t JNI_JniZeroDemo_Add(int32_t left, int32_t right) {
  return left + right;
}

// C++ retains this object for the lifetime of the process.
Counter g_raw_counter(42);
int g_raw_wrap_count = 0;
int g_raw_release_count = 0;

uintptr_t CountRawWrap(uintptr_t address) {
  JNI_ZERO_CHECK(address == reinterpret_cast<uintptr_t>(&g_raw_counter));
  ++g_raw_wrap_count;
  return address;
}

void CountRawRelease(uintptr_t address) {
  JNI_ZERO_CHECK(address == reinterpret_cast<uintptr_t>(&g_raw_counter));
  ++g_raw_release_count;
}

static int32_t JNI_JniZeroExtensions_ConstructAndCall(JNIEnv* env,
                                                     int32_t value,
                                                     int32_t offset) {
  auto instance = Java_JniZeroExtensions_Constructor(env, value);
  return Java_JniZeroExtensions_valueWithOffset(env, instance, offset);
}

static Mode JNI_JniZeroExtensions_RoundTripMode(JNIEnv* env, Mode value) {
  return Java_JniZeroExtensions_echoMode(env, value);
}

static Text JNI_JniZeroExtensions_RoundTripText(JNIEnv* env, Text value) {
  return Java_JniZeroExtensions_echoText(env, std::move(value));
}

static std::vector<int32_t> JNI_JniZeroExtensions_RoundTripVector(
    JNIEnv* env,
    std::vector<int32_t> value) {
  return Java_JniZeroExtensions_echoVector(env, std::move(value));
}

static std::vector<bool> JNI_JniZeroExtensions_RoundTripBooleanVector(
    JNIEnv* env,
    std::vector<bool> value) {
  return Java_JniZeroExtensions_echoBooleanVector(env, std::move(value));
}

static jni_zero::JniUniquePtr<Counter> JNI_JniZeroExtensions_CreateOwned(
    int32_t value) {
  if (value == 0) return nullptr;
  return jni_zero::MakeUnique<Counter>(value);
}

static jni_zero::JniRawPtr<Counter> JNI_JniZeroExtensions_CreateRaw() {
  return jni_zero::MakeRaw(&g_raw_counter);
}

static bool JNI_JniZeroExtensions_IsNull(Counter* pointer) {
  return pointer == nullptr;
}

static int32_t JNI_JniZeroExtensions_PassShortBorrow(JNIEnv* env,
                                                     Counter* pointer) {
  return Java_JniZeroExtensions_rememberBorrow(env, pointer);
}

static void JNI_JniZeroExtensions_PassShortBorrowAndThrow(JNIEnv* env,
                                                         Counter* pointer) {
  Java_JniZeroExtensions_failDuringBorrow(env, pointer);
}

static void JNI_JniZeroExtensions_TransferThroughCallback(JNIEnv* env) {
  Java_JniZeroExtensions_takeOwned(env, jni_zero::MakeUnique<Counter>(42));
  Java_JniZeroExtensions_takeRaw(env, jni_zero::MakeRaw(&g_raw_counter));
}

static void JNI_JniZeroExtensions_TransferPairThroughCallback(JNIEnv* env) {
  Java_JniZeroExtensions_takePair(env, jni_zero::MakeUnique<Counter>(1),
                                 jni_zero::MakeUnique<Counter>(2));
}

static void JNI_JniZeroExtensions_TransferRawAndOwnedThroughCallback(JNIEnv* env) {
  Java_JniZeroExtensions_takeRawAndOwned(env, jni_zero::MakeRaw(&g_raw_counter),
                                        jni_zero::MakeUnique<Counter>(1));
}

static void JNI_JniZeroExtensions_InstallRawHooks() {
  jni_zero::SetRawPtrHooks(CountRawWrap, CountRawRelease);
}

static int32_t JNI_JniZeroExtensions_RawWrapCount() {
  return g_raw_wrap_count;
}

static int32_t JNI_JniZeroExtensions_RawReleaseCount() {
  return g_raw_release_count;
}

static int32_t JNI_JniZeroExtensions_ReadHeldCallbackPointer(JNIEnv* env) {
  Counter* counter = Java_JniZeroExtensions_returnHeld(env);
  return counter ? counter->Value() : 0;
}

static int32_t JNI_JniZeroExtensions_DestructionCount() {
  return g_destruction_count;
}

static int32_t JNI_JniZeroExtensions_CallFromNativeThread() {
  int32_t result = 0;
  std::thread worker([&result] {
    result = Java_JniZeroThreadCallback_onAttachedThread(
        jni_zero::AttachCurrentThread());
    jni_zero::DetachFromVM();
  });
  worker.join();
  return result;
}

}  // namespace jni_zero_demo

DEFINE_JNI(JniZeroDemo)
DEFINE_JNI(JniZeroExtensions)

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
  return jni_zero::IsVMInitialized() ? JNI_VERSION_1_6 : JNI_ERR;
}
