#include "third_party/jni_zero/jni_zero.h"

#include "JniZeroDemo_jni.h"

namespace jni_zero_demo {

static jni_zero::ScopedJavaLocalRef<jstring> JNI_JniZeroDemo_Greet(
    JNIEnv* env,
    const jni_zero::JavaRef<jstring>& name) {
  return Java_JniZeroDemo_decorateInJava(env, name);
}

static int32_t JNI_JniZeroDemo_Add(int32_t left, int32_t right) {
  return left + right;
}

}  // namespace jni_zero_demo

DEFINE_JNI(JniZeroDemo)

extern "C" __attribute__((visibility("default"))) jint JNI_OnLoad(
    JavaVM* vm,
    void*) {
  jni_zero::InitVM(vm);
  return JNI_VERSION_1_6;
}
