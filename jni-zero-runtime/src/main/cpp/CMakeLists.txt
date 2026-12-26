cmake_minimum_required(VERSION 3.22.1)
project(jni_zero_runtime LANGUAGES CXX)

option(JNI_ZERO_MINIMAL "Build without the libc++ runtime or STL conversions" OFF)

get_filename_component(JNI_ZERO_INCLUDE_ROOT "${JNI_ZERO_ROOT}/../.." ABSOLUTE)
find_library(ANDROID_LOG_LIB log REQUIRED)

add_library(jni_zero_runtime SHARED
    "${JNI_ZERO_ROOT}/common_apis.cc"
    "${JNI_ZERO_ROOT}/java_refs.cc"
    "${JNI_ZERO_ROOT}/jni_zero.cc"
    "${JNI_ZERO_ROOT}/jni_zero_runtime_onload.cc"
    "${JNI_ZERO_ROOT}/logging.cc"
)
target_compile_features(jni_zero_runtime PUBLIC cxx_std_20)
target_compile_definitions(jni_zero_runtime PUBLIC COMPONENT_BUILD)
if(JNI_ZERO_MINIMAL)
    include(jni_zero_minimal.cmake)
    jni_zero_enable_minimal(jni_zero_runtime PUBLIC)
else()
    target_sources(jni_zero_runtime PRIVATE "${JNI_ZERO_ROOT}/default_conversions.cc")
    target_compile_definitions(jni_zero_runtime PUBLIC JNI_ZERO_ENABLE_TYPE_CONVERSIONS)
endif()
target_include_directories(jni_zero_runtime PUBLIC "${JNI_ZERO_INCLUDE_ROOT}")
target_include_directories(jni_zero_runtime PRIVATE "${JNI_ZERO_RUNTIME_HEADERS}")
target_link_libraries(jni_zero_runtime PRIVATE "${ANDROID_LOG_LIB}")
