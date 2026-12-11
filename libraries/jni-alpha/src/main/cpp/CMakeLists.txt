cmake_minimum_required(VERSION 3.22.1)
project(jni_zero_alpha LANGUAGES CXX)

if(NOT DEFINED JNI_ZERO_LIBRARIES_FILE OR NOT EXISTS "${JNI_ZERO_LIBRARIES_FILE}")
    message(FATAL_ERROR "JNI Zero library manifest is missing: ${JNI_ZERO_LIBRARIES_FILE}")
endif()

add_library(jni_zero_alpha SHARED alpha_bridge.cc)
target_compile_features(jni_zero_alpha PRIVATE cxx_std_20)

include("${JNI_ZERO_LIBRARIES_FILE}")
