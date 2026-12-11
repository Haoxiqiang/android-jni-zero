#include "third_party/jni_zero/jni_zero.h"

struct PointerFixtureValue {};

#include "JniPointerCompileFixture_jni.h"

static jni_zero::JniUniquePtr<PointerFixtureValue>
JNI_JniPointerCompileFixture_Create() {
  return jni_zero::MakeUnique<PointerFixtureValue>();
}

static bool JNI_JniPointerCompileFixture_Use(PointerFixtureValue* pointer) {
  return pointer != nullptr;
}

DEFINE_JNI(JniPointerCompileFixture)
