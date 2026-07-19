#include "third_party/jni_zero/jni_zero.h"

#include "AlphaBridge_jni.h"

namespace jni_zero_alpha {

static int32_t JNI_AlphaBridge_Multiply(int32_t left, int32_t right) {
  return left * right;
}

static jni_zero::ScopedJavaLocalRef<jstring> JNI_AlphaBridge_Label(
    JNIEnv* env,
    const jni_zero::JavaRef<jstring>& value) {
  return Java_AlphaBridge_decorate(env, value);
}

}  // namespace jni_zero_alpha

DEFINE_JNI(AlphaBridge)

extern "C" __attribute__((visibility("default"))) jint JNI_OnLoad(
    JavaVM* vm,
    void*) {
  jni_zero::InitVM(vm);
  return JNI_VERSION_1_6;
}
