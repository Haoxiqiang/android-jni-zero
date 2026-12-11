#include "third_party/jni_zero/jni_zero.h"

#include "BetaMediaBridge_jni.h"

namespace jni_zero_beta_media {

static int32_t JNI_BetaMediaBridge_Scale(int32_t value, int32_t factor) {
  return value * factor;
}

}  // namespace jni_zero_beta_media

DEFINE_JNI(BetaMediaBridge)

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
  return jni_zero::IsVMInitialized() ? JNI_VERSION_1_6 : JNI_ERR;
}
