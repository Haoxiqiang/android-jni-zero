cmake_minimum_required(VERSION 3.22.1)
project(jni_zero_beta LANGUAGES CXX)

if(NOT DEFINED JNI_ZERO_LIBRARIES_FILE OR NOT EXISTS "${JNI_ZERO_LIBRARIES_FILE}")
    message(FATAL_ERROR "JNI Zero library manifest is missing: ${JNI_ZERO_LIBRARIES_FILE}")
endif()

add_library(jni_zero_beta_core SHARED beta_core_bridge.cc)
target_compile_features(jni_zero_beta_core PRIVATE cxx_std_20)

add_library(jni_zero_beta_media SHARED beta_media_bridge.cc)
target_compile_features(jni_zero_beta_media PRIVATE cxx_std_20)

include("${JNI_ZERO_LIBRARIES_FILE}")
