cmake_minimum_required(VERSION 3.22.1)
project(jni_zero_agp_sample LANGUAGES CXX)

if(NOT DEFINED JNI_ZERO_ROOT OR NOT EXISTS "${JNI_ZERO_ROOT}/jni_zero.h")
    message(FATAL_ERROR "JNI_ZERO_ROOT must point to third_party/jni_zero")
endif()
if(
    NOT DEFINED JNI_ZERO_GENERATED_HEADERS
    OR NOT EXISTS "${JNI_ZERO_GENERATED_HEADERS}/JniZeroDemo_jni.h"
    OR NOT EXISTS "${JNI_ZERO_GENERATED_HEADERS}/third_party/jni_zero/generate_jni/JniInit_jni.h"
)
    message(
        FATAL_ERROR
        "JNI Zero headers are missing. AGP must run generateJniZero before CMake: "
        "${JNI_ZERO_GENERATED_HEADERS}"
    )
endif()

get_filename_component(JNI_ZERO_INCLUDE_ROOT "${JNI_ZERO_ROOT}/../.." ABSOLUTE)
find_library(ANDROID_LOG_LIB log)
if(DEFINED JNI_ZERO_TEST_HEADERS)
    message(DEBUG "JNI Zero compile-test headers: ${JNI_ZERO_TEST_HEADERS}")
endif()

if(CMAKE_BUILD_TYPE STREQUAL "Debug" AND ANDROID_ABI STREQUAL "arm64-v8a")
    include("${CMAKE_CURRENT_LIST_DIR}/../../test/cpp/verify_jni_zero_compile_tests.cmake")
endif()

add_library(
    jni_zero_runtime
    STATIC
    "${JNI_ZERO_ROOT}/java_refs.cc"
    "${JNI_ZERO_ROOT}/jni_zero.cc"
    "${JNI_ZERO_ROOT}/logging.cc"
)
set_target_properties(jni_zero_runtime PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_compile_features(jni_zero_runtime PUBLIC cxx_std_20)
target_include_directories(
    jni_zero_runtime
    PUBLIC
    "${JNI_ZERO_INCLUDE_ROOT}"
    "${JNI_ZERO_GENERATED_HEADERS}"
)
target_link_libraries(jni_zero_runtime PUBLIC "${ANDROID_LOG_LIB}")

add_library(jni_zero_demo SHARED native_bridge.cc)
if(CMAKE_BUILD_TYPE STREQUAL "Debug")
    target_sources(
        jni_zero_demo
        PRIVATE "${JNI_ZERO_INCLUDE_ROOT}/testdata/jni_zero/compile_test/standard_types.cc"
    )
    target_include_directories(jni_zero_demo PRIVATE "${JNI_ZERO_TEST_HEADERS}")
endif()
target_compile_features(jni_zero_demo PRIVATE cxx_std_20)
target_link_libraries(jni_zero_demo PRIVATE jni_zero_runtime)
