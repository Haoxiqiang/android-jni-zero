cmake_minimum_required(VERSION 3.22.1)
project(jni_zero_beta LANGUAGES CXX)

if(NOT DEFINED JNI_ZERO_ROOT OR NOT EXISTS "${JNI_ZERO_ROOT}/jni_zero.h")
    message(FATAL_ERROR "JNI_ZERO_ROOT must point to third_party/jni_zero")
endif()
if(NOT DEFINED JNI_ZERO_TARGETS_FILE OR NOT EXISTS "${JNI_ZERO_TARGETS_FILE}")
    message(FATAL_ERROR "JNI Zero target manifest is missing: ${JNI_ZERO_TARGETS_FILE}")
endif()

get_filename_component(JNI_ZERO_INCLUDE_ROOT "${JNI_ZERO_ROOT}/../.." ABSOLUTE)
find_library(ANDROID_LOG_LIB log)

add_library(
    jni_zero_beta_runtime
    STATIC
    "${JNI_ZERO_ROOT}/java_refs.cc"
    "${JNI_ZERO_ROOT}/jni_zero.cc"
    "${JNI_ZERO_ROOT}/logging.cc"
)
set_target_properties(jni_zero_beta_runtime PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_compile_features(jni_zero_beta_runtime PUBLIC cxx_std_20)
target_include_directories(jni_zero_beta_runtime PUBLIC "${JNI_ZERO_INCLUDE_ROOT}")
target_link_libraries(jni_zero_beta_runtime PUBLIC "${ANDROID_LOG_LIB}")

add_library(jni_zero_beta_core SHARED beta_core_bridge.cc)
target_compile_features(jni_zero_beta_core PRIVATE cxx_std_20)
target_link_libraries(jni_zero_beta_core PRIVATE jni_zero_beta_runtime)

add_library(jni_zero_beta_media SHARED beta_media_bridge.cc)
target_compile_features(jni_zero_beta_media PRIVATE cxx_std_20)
target_link_libraries(jni_zero_beta_media PRIVATE jni_zero_beta_runtime)

include("${JNI_ZERO_TARGETS_FILE}")
