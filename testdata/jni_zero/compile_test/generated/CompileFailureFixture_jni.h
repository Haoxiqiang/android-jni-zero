// Generated fixture for the JVM codegen C++ signature contract.
#ifndef dev_chromium_jnizero_compiletest_CompileFailureFixture_JNI
#define dev_chromium_jnizero_compiletest_CompileFailureFixture_JNI
#include <atomic>
#include <utility>
#include <jni.h>
#include "third_party/jni_zero/jni_zero_internal.h"
#include "CompileFailureFixture_shared_jni.h"
#define DEFINE_JNI_FOR_CompileFailureFixture() \
namespace { \
using namespace jni_zero_compile_test; \
JNI_ZERO_BOUNDARY_EXPORT jint Java_dev_chromium_jnizero_compiletest_CompileFailureFixtureJni_nativeAdd(JNIEnv* env, jclass, jint left, jint right) { \
auto dependent_context = [&](auto) { auto invoke = [&](auto&&... args) -> decltype(JNI_CompileFailureFixture_Add(std::forward<decltype(args)>(args)...)) { return JNI_CompileFailureFixture_Add(std::forward<decltype(args)>(args)...); }; if constexpr (requires { invoke(env, left, right); }) return invoke(env, left, right); else if constexpr (requires { invoke(left, right); }) return invoke(left, right); else static_assert(false, "JNI_CompileFailureFixture_Add() is missing or has incorrect signature"); }; \
return dependent_context(0); \
} \
}
#endif
