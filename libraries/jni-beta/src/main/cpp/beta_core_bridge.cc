#include "third_party/jni_zero/jni_zero.h"

#include "BetaCoreBridge_jni.h"

namespace jni_zero_beta_core {

static int32_t JNI_BetaCoreBridge_Subtract(int32_t left, int32_t right) {
  return left - right;
}

}  // namespace jni_zero_beta_core

DEFINE_JNI(BetaCoreBridge)

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
  return jni_zero::IsVMInitialized() ? JNI_VERSION_1_6 : JNI_ERR;
}
