// SPDX-License-Identifier: Apache-2.0

#include "third_party/jni_zero/jni_zero.h"

JNI_ZERO_BOUNDARY_EXPORT jint JNI_OnLoad(JavaVM* vm, void*) {
  jni_zero::InitVM(vm);
  return JNI_VERSION_1_6;
}
