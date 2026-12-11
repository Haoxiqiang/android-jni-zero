#include "third_party/jni_zero/jni_zero.h"

struct PointerFixtureValue {};

#include "JniPointerCompileFixture_jni.h"

static jni_zero::JniRawPtr<PointerFixtureValue>
JNI_JniPointerCompileFixture_Create() {
  return nullptr;
}

static bool JNI_JniPointerCompileFixture_Use(PointerFixtureValue* pointer) {
  return pointer != nullptr;
}

DEFINE_JNI(JniPointerCompileFixture)
