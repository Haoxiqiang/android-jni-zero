#include <pthread.h>

#include "third_party/jni_zero/jni_zero.h"

#include "JniZeroExtensions_jni.h"
#include "JniZeroThreadCallback_jni.h"

namespace jni_zero_demo {

static void* RunCallback(void* data) {
  JNIEnv* env = jni_zero::AttachCurrentThreadWithName("jni-zero-test");
  {
    auto value = jni_zero::ToJniType<int32_t>(
        env, Java_JniZeroThreadCallback_onAttachedThread(env));
    *static_cast<int32_t*>(data) = jni_zero::FromJniType<int32_t>(env, value);
  }  // Release local references before detaching.
  jni_zero::DetachFromVM();
  return nullptr;
}

static int32_t JNI_JniZeroExtensions_CallFromNativeThread() {
  int32_t result = 0;
  pthread_t worker;
  JNI_ZERO_CHECK(pthread_create(&worker, nullptr, RunCallback, &result) == 0);
  JNI_ZERO_CHECK(pthread_join(worker, nullptr) == 0);
  return result;
}

}  // namespace jni_zero_demo

DEFINE_JNI(JniZeroExtensions)
