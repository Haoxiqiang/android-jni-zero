#include "third_party/jni_zero/jni_zero.h"

#include "BetaMediaBridge_jni.h"

namespace jni_zero_beta_media {

static int32_t JNI_BetaMediaBridge_Scale(int32_t value, int32_t factor) {
  return value * factor;
}

}  // namespace jni_zero_beta_media

DEFINE_JNI(BetaMediaBridge)

extern "C" __attribute__((visibility("default"))) jint JNI_OnLoad(
    JavaVM* vm,
    void*) {
  jni_zero::InitVM(vm);
  return JNI_VERSION_1_6;
}
