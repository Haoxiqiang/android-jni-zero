#include "third_party/jni_zero/jni_zero.h"

#include "CompileFailureFixture_jni.h"

namespace jni_zero_compile_test {

static int32_t JNI_CompileFailureFixture_Add(int32_t left, int32_t right) {
  return left + right;
}

}  // namespace jni_zero_compile_test

DEFINE_JNI(CompileFailureFixture)
