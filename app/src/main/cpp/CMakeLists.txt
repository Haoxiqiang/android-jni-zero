cmake_minimum_required(VERSION 3.22.1)
project(jni_zero_agp_sample LANGUAGES CXX)

if(NOT DEFINED JNI_ZERO_ROOT)
    message(FATAL_ERROR "JNI_ZERO_ROOT must point to the vendored third_party/jni_zero")
endif()
if(NOT EXISTS "${JNI_ZERO_ROOT}/jni_zero.py")
    message(FATAL_ERROR "Invalid JNI_ZERO_ROOT: ${JNI_ZERO_ROOT}")
endif()
if(NOT DEFINED JNI_ZERO_DEMO_JAVA)
    message(FATAL_ERROR "JNI_ZERO_DEMO_JAVA must point to JniZeroDemo.java")
endif()

get_filename_component(JNI_ZERO_INCLUDE_ROOT "${JNI_ZERO_ROOT}/../.." ABSOLUTE)
find_package(Python3 3.8 REQUIRED COMPONENTS Interpreter)
find_library(ANDROID_LOG_LIB log)

file(
    GLOB_RECURSE JNI_ZERO_GENERATOR_SOURCES
    CONFIGURE_DEPENDS
    "${JNI_ZERO_ROOT}/*.py"
)

function(add_jni_zero_codegen TARGET_NAME JAVA_SOURCE OUTPUT_DIRECTORY HEADER_BASENAME)
    set(SHARED_HEADER "${OUTPUT_DIRECTORY}/${HEADER_BASENAME}_shared_jni.h")
    set(UNSHARED_HEADER "${OUTPUT_DIRECTORY}/${HEADER_BASENAME}_jni.h")
    set(SRCJAR "${OUTPUT_DIRECTORY}/${HEADER_BASENAME}.srcjar")

    add_custom_command(
        OUTPUT "${SHARED_HEADER}" "${UNSHARED_HEADER}" "${SRCJAR}"
        COMMAND "${CMAKE_COMMAND}" -E make_directory "${OUTPUT_DIRECTORY}"
        COMMAND
            "${CMAKE_COMMAND}" -E env "PYTHONDONTWRITEBYTECODE=1"
            "${Python3_EXECUTABLE}"
            "${JNI_ZERO_ROOT}/jni_zero.py"
            from-source
            "--input-file=${JAVA_SOURCE}"
            "--output-dir=${OUTPUT_DIRECTORY}"
            "--shared-header-name=${HEADER_BASENAME}_shared_jni.h"
            "--unshared-header-name=${HEADER_BASENAME}_jni.h"
            "--srcjar-path=${SRCJAR}"
            "--include-path-prefix=third_party/jni_zero/"
            --per-file-natives
            --use-std-primitive-types
            --enable-definition-macros
            --allow-private-called-by-natives
        DEPENDS "${JAVA_SOURCE}" ${JNI_ZERO_GENERATOR_SOURCES}
        COMMENT "Generating JNI Zero bindings for ${HEADER_BASENAME}"
        VERBATIM
    )
    add_custom_target(
        "${TARGET_NAME}"
        DEPENDS "${SHARED_HEADER}" "${UNSHARED_HEADER}" "${SRCJAR}"
    )
endfunction()

set(GENERATED_ROOT "${CMAKE_CURRENT_BINARY_DIR}/generated")
set(JNI_INIT_OUTPUT "${GENERATED_ROOT}/include/third_party/jni_zero/generate_jni")
set(DEMO_OUTPUT "${GENERATED_ROOT}/demo")

add_jni_zero_codegen(
    generate_jni_zero_runtime
    "${JNI_ZERO_ROOT}/java/src/org/jni_zero/JniInit.java"
    "${JNI_INIT_OUTPUT}"
    JniInit
)
add_jni_zero_codegen(
    generate_jni_zero_demo
    "${JNI_ZERO_DEMO_JAVA}"
    "${DEMO_OUTPUT}"
    JniZeroDemo
)

add_library(
    jni_zero_runtime
    STATIC
    "${JNI_ZERO_ROOT}/java_refs.cc"
    "${JNI_ZERO_ROOT}/jni_zero.cc"
    "${JNI_ZERO_ROOT}/logging.cc"
)
add_dependencies(jni_zero_runtime generate_jni_zero_runtime)
set_target_properties(jni_zero_runtime PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_compile_features(jni_zero_runtime PUBLIC cxx_std_20)
target_include_directories(
    jni_zero_runtime
    PUBLIC
    "${JNI_ZERO_INCLUDE_ROOT}"
    "${GENERATED_ROOT}/include"
)
target_link_libraries(jni_zero_runtime PUBLIC "${ANDROID_LOG_LIB}")

add_library(jni_zero_demo SHARED native_bridge.cc)
add_dependencies(jni_zero_demo generate_jni_zero_demo)
target_compile_features(jni_zero_demo PRIVATE cxx_std_20)
target_include_directories(jni_zero_demo PRIVATE "${DEMO_OUTPUT}")
target_link_libraries(jni_zero_demo PRIVATE jni_zero_runtime)
