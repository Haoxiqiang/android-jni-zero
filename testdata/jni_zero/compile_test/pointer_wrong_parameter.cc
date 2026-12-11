#include "third_party/jni_zero/jni_zero.h"

struct PointerFixtureValue {};
struct WrongPointerFixtureValue {};

#include "JniPointerCompileFixture_jni.h"

static jni_zero::JniUniquePtr<PointerFixtureValue>
JNI_JniPointerCompileFixture_Create() {
  return nullptr;
}

static bool JNI_JniPointerCompileFixture_Use(WrongPointerFixtureValue* pointer) {
  return pointer != nullptr;
}

DEFINE_JNI(JniPointerCompileFixture)
