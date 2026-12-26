// Copyright 2024 The Chromium Authors
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

#include "third_party/jni_zero/common_apis.h"

#include <algorithm>
#include <atomic>
#include <cstddef>
#include <type_traits>

#include "third_party/jni_zero/generate_jni/CommonApis_jni.h"
#include "third_party/jni_zero/jni_unique_ptr.h"
#include "third_party/jni_zero/jni_zero.h"
#include "third_party/jni_zero/jni_zero_internal.h"

namespace jni_zero {
namespace {

// The standalone build needs a fixed set of platform method lookups. Cache
// their JNI IDs without requiring Chromium's system-class header generator.
template <std::size_t N>
struct SystemSymbol {
  constexpr SystemSymbol(const char (&name)[N]) : value{} {
    std::copy_n(name, N, value);
  }
  char value[N];
};

template <SystemSymbol kClass>
jclass GetSystemClass(JNIEnv* env) {
  // System classes bypass the application ClassLoader. Publish only one
  // global reference even if several threads resolve the class concurrently.
  static std::atomic<jclass> cached = nullptr;
  jclass clazz = cached.load(std::memory_order_acquire);
  if (!clazz) {
    auto local = AdoptRef(env, env->FindClass(kClass.value));
    JNI_ZERO_CHECK(local);
    auto global = static_cast<jclass>(env->NewGlobalRef(local.obj()));
    JNI_ZERO_CHECK(global);
    if (cached.compare_exchange_strong(clazz, global, std::memory_order_acq_rel)) {
      return global;
    }
    env->DeleteGlobalRef(global);
  }
  return clazz;
}

template <SystemSymbol kClass,
          SystemSymbol kMethod,
          SystemSymbol kDescriptor,
          typename Result,
          typename... Args>
Result CallSystemInstance(JNIEnv* env,
                          Result (JNIEnv::*call)(jobject, jmethodID, ...),
                          jobject receiver,
                          Args... args) {
  static std::atomic<jmethodID> cached_method = nullptr;
  jmethodID method = MethodID::LazyGet<MethodID::TYPE_INSTANCE>(
      env, GetSystemClass<kClass>(env), kMethod.value, kDescriptor.value,
      &cached_method);
  if constexpr (std::is_void_v<Result>) {
    (env->*call)(receiver, method, args...);
    CheckException(env);
  } else {
    Result result = (env->*call)(receiver, method, args...);
    CheckException(env);
    return result;
  }
}

template <SystemSymbol kClass,
          SystemSymbol kMethod,
          SystemSymbol kDescriptor,
          bool kCheckException = true,
          typename... Args>
ScopedJavaLocalRef<jobject> CallSystemStaticObject(JNIEnv* env, Args... args) {
  jclass clazz = GetSystemClass<kClass>(env);
  static std::atomic<jmethodID> cached_method = nullptr;
  jmethodID method = MethodID::LazyGet<MethodID::TYPE_STATIC>(
      env, clazz, kMethod.value, kDescriptor.value, &cached_method);
  auto result =
      AdoptRef(env, env->CallStaticObjectMethod(clazz, method, args...));
  if constexpr (kCheckException) {
    CheckException(env);
  }
  return result;
}

}  // namespace

ScopedJavaLocalRef<jstring> NewAsciiString(JNIEnv* env, const char* str) {
  return ScopedJavaLocalRef<jstring>::Adopt(env, env->NewStringUTF(str));
}

ScopedJavaLocalRef<jobjectArray> CollectionToArray(
    JNIEnv* env,
    const JavaRef<jobject>& collection) {
  auto array = CallSystemInstance<"java/util/Collection", "toArray",
                                  "()[Ljava/lang/Object;">(
      env, &JNIEnv::CallObjectMethod, collection.obj());
  return AdoptRef(env, static_cast<jobjectArray>(array));
}

ScopedJavaLocalRef<jobject> ArrayToList(JNIEnv* env,
                                        const JavaRef<jobjectArray>& array) {
  return CallSystemStaticObject<"java/util/Arrays", "asList",
                                "([Ljava/lang/Object;)Ljava/util/List;">(
      env, array.obj());
}

ScopedJavaLocalRef<jobjectArray> MapToArray(JNIEnv* env,
                                            const JavaRef<jobject>& map) {
  return Java_CommonApis_mapToArray(env, map);
}

ScopedJavaLocalRef<jobject> ArrayToMap(JNIEnv* env,
                                       const JavaRef<jobjectArray>& array) {
  return Java_CommonApis_arrayToMap(env, array);
}

//
// java.lang.Runnable
//

void RunRunnable(const JavaRef<>& runnable) {
  CallSystemInstance<"java/lang/Runnable", "run", "()V">(
      AttachCurrentThread(), &JNIEnv::CallVoidMethod, runnable.obj());
}

//
// java.util.List
//

ScopedJavaLocalRef<jobject> ListGet(JNIEnv* env,
                                    const JavaRef<jobject>& list,
                                    int32_t idx) {
  return AdoptRef(
      env, CallSystemInstance<"java/util/List", "get", "(I)Ljava/lang/Object;">(
               env, &JNIEnv::CallObjectMethod, list.obj(), idx));
}

ScopedJavaLocalRef<jobject> ListSet(JNIEnv* env,
                                    const JavaRef<jobject>& list,
                                    int32_t idx,
                                    const JavaRef<jobject>& value) {
  return AdoptRef(
      env, CallSystemInstance<"java/util/List", "set",
                              "(ILjava/lang/Object;)Ljava/lang/Object;">(
               env, &JNIEnv::CallObjectMethod, list.obj(), idx, value.obj()));
}

//
// java.util.Collection
//

bool CollectionAdd(JNIEnv* env,
                   const JavaRef<jobject>& collection,
                   const JavaRef<jobject>& value) {
  return CallSystemInstance<"java/util/Collection", "add",
                            "(Ljava/lang/Object;)Z">(
      env, &JNIEnv::CallBooleanMethod, collection.obj(), value.obj());
}

bool CollectionRemove(JNIEnv* env,
                      const JavaRef<jobject>& collection,
                      const JavaRef<jobject>& value) {
  return CallSystemInstance<"java/util/Collection", "remove",
                            "(Ljava/lang/Object;)Z">(
      env, &JNIEnv::CallBooleanMethod, collection.obj(), value.obj());
}

void CollectionClear(JNIEnv* env, const JavaRef<jobject>& collection) {
  CallSystemInstance<"java/util/Collection", "clear", "()V">(
      env, &JNIEnv::CallVoidMethod, collection.obj());
}

bool CollectionContains(JNIEnv* env,
                        const JavaRef<jobject>& collection,
                        const JavaRef<jobject>& value) {
  return CallSystemInstance<"java/util/Collection", "contains",
                            "(Ljava/lang/Object;)Z">(
      env, &JNIEnv::CallBooleanMethod, collection.obj(), value.obj());
}

int32_t CollectionSize(JNIEnv* env, const JavaRef<jobject>& collection) {
  return CallSystemInstance<"java/util/Collection", "size", "()I">(
      env, &JNIEnv::CallIntMethod, collection.obj());
}

//
// java.util.Map
//

ScopedJavaLocalRef<jobject> MapGet(JNIEnv* env,
                                   const JavaRef<jobject>& map,
                                   const JavaRef<jobject>& key) {
  return AdoptRef(env,
                  CallSystemInstance<"java/util/Map", "get",
                                     "(Ljava/lang/Object;)Ljava/lang/Object;">(
                      env, &JNIEnv::CallObjectMethod, map.obj(), key.obj()));
}

ScopedJavaLocalRef<jobject> MapPut(JNIEnv* env,
                                   const JavaRef<jobject>& map,
                                   const JavaRef<jobject>& key,
                                   const JavaRef<jobject>& value) {
  return AdoptRef(
      env,
      CallSystemInstance<
          "java/util/Map", "put",
          "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;">(
          env, &JNIEnv::CallObjectMethod, map.obj(), key.obj(), value.obj()));
}

bool MapContainsKey(JNIEnv* env,
                    const JavaRef<jobject>& map,
                    const JavaRef<jobject>& key) {
  return CallSystemInstance<"java/util/Map", "containsKey",
                            "(Ljava/lang/Object;)Z">(
      env, &JNIEnv::CallBooleanMethod, map.obj(), key.obj());
}

ScopedJavaLocalRef<jobject> MapRemove(JNIEnv* env,
                                      const JavaRef<jobject>& map,
                                      const JavaRef<jobject>& key) {
  return AdoptRef(env,
                  CallSystemInstance<"java/util/Map", "remove",
                                     "(Ljava/lang/Object;)Ljava/lang/Object;">(
                      env, &JNIEnv::CallObjectMethod, map.obj(), key.obj()));
}

int32_t MapSize(JNIEnv* env, const JavaRef<jobject>& map) {
  return CallSystemInstance<"java/util/Map", "size", "()I">(
      env, &JNIEnv::CallIntMethod, map.obj());
}

//
// Boxed types
//

bool FromJavaBoolean(JNIEnv* env, const JavaRef<jobject>& val) {
  return CallSystemInstance<"java/lang/Boolean", "booleanValue", "()Z">(
      env, &JNIEnv::CallBooleanMethod, val.obj());
}

ScopedJavaLocalRef<jobject> ToJavaBoolean(JNIEnv* env, bool val) {
  return CallSystemStaticObject<"java/lang/Boolean", "valueOf",
                                "(Z)Ljava/lang/Boolean;">(env, val);
}

int32_t FromJavaInteger(JNIEnv* env, const JavaRef<jobject>& val) {
  return CallSystemInstance<"java/lang/Integer", "intValue", "()I">(
      env, &JNIEnv::CallIntMethod, val.obj());
}

ScopedJavaLocalRef<jobject> ToJavaInteger(JNIEnv* env, int32_t val) {
  return CallSystemStaticObject<"java/lang/Integer", "valueOf",
                                "(I)Ljava/lang/Integer;">(env, val);
}

int64_t FromJavaLong(JNIEnv* env, const JavaRef<jobject>& val) {
  return CallSystemInstance<"java/lang/Long", "longValue", "()J">(
      env, &JNIEnv::CallLongMethod, val.obj());
}

ScopedJavaLocalRef<jobject> ToJavaLong(JNIEnv* env, int64_t val) {
  return CallSystemStaticObject<"java/lang/Long", "valueOf",
                                "(J)Ljava/lang/Long;">(env, val);
}

float FromJavaFloat(JNIEnv* env, const JavaRef<jobject>& val) {
  return CallSystemInstance<"java/lang/Float", "floatValue", "()F">(
      env, &JNIEnv::CallFloatMethod, val.obj());
}

ScopedJavaLocalRef<jobject> ToJavaFloat(JNIEnv* env, float val) {
  return CallSystemStaticObject<"java/lang/Float", "valueOf",
                                "(F)Ljava/lang/Float;">(env, val);
}

double FromJavaDouble(JNIEnv* env, const JavaRef<jobject>& val) {
  return CallSystemInstance<"java/lang/Double", "doubleValue", "()D">(
      env, &JNIEnv::CallDoubleMethod, val.obj());
}

ScopedJavaLocalRef<jobject> ToJavaDouble(JNIEnv* env, double val) {
  return CallSystemStaticObject<"java/lang/Double", "valueOf",
                                "(D)Ljava/lang/Double;">(env, val);
}

//
// android.os.Process
//

bool ProcessIsIsolated(JNIEnv* env) {
  jclass clazz = GetSystemClass<"android/os/Process">(env);
  static std::atomic<jmethodID> cached_method = nullptr;
  jmethodID method = MethodID::LazyGet<MethodID::TYPE_STATIC>(
      env, clazz, "isIsolated", "()Z", &cached_method);
  const jboolean isolated = env->CallStaticBooleanMethod(clazz, method);
  CheckException(env);
  return isolated;
}

//
// java.nio.ByteBuffer
//

ScopedJavaLocalRef<jobject> ByteBufferAllocateDirect(JNIEnv* env, int size) {
  ScopedJavaLocalRef<jobject> ret =
      CallSystemStaticObject<"java/nio/ByteBuffer", "allocateDirect",
                             "(I)Ljava/nio/ByteBuffer;", false>(env, size);
  ClearException(env);
  return ret;
}

static void JNI_CommonApis_DeleteDeleterBasePtr(JNIEnv* env,
                                                int64_t ptr,
                                                int64_t deleter_ptr) {
  JNI_ZERO_DCHECK(ptr != 0);
  JNI_ZERO_DCHECK(deleter_ptr != 0);
  const auto* deleter = reinterpret_cast<const DeleterBase*>(deleter_ptr);
  deleter->Destroy(reinterpret_cast<void*>(ptr));
}

static void JNI_CommonApis_ReleaseRawPtr(JNIEnv* env, int64_t ptr) {
  JNI_ZERO_DCHECK(ptr != 0);
  if (internal::g_raw_ptr_release_fn) {
    internal::g_raw_ptr_release_fn(static_cast<uintptr_t>(ptr));
  }
}

}  // namespace jni_zero

DEFINE_JNI(CommonApis)
