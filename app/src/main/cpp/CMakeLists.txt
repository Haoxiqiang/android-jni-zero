cmake_minimum_required(VERSION 3.22.1)
project(jni_zero_agp_sample LANGUAGES CXX)

if(NOT DEFINED JNI_ZERO_ROOT)
    message(FATAL_ERROR "JNI_ZERO_ROOT must point to the vendored third_party/jni_zero")
endif()
if(NOT EXISTS "${JNI_ZERO_ROOT}/jni_zero.py")
    message(FATAL_ERROR "Invalid JNI_ZERO_ROOT: ${JNI_ZERO_ROOT}")
endif()
if(NOT DEFINED JNI_ZERO_BINDINGS_FILE OR NOT EXISTS "${JNI_ZERO_BINDINGS_FILE}")
    message(FATAL_ERROR "JNI_ZERO_BINDINGS_FILE must point to jni-zero-bindings.txt")
endif()
set_property(
    DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${JNI_ZERO_BINDINGS_FILE}"
)

get_filename_component(JNI_ZERO_INCLUDE_ROOT "${JNI_ZERO_ROOT}/../.." ABSOLUTE)
find_package(Python3 3.8 REQUIRED COMPONENTS Interpreter)
find_library(ANDROID_LOG_LIB log)

if(CMAKE_BUILD_TYPE STREQUAL "Debug" AND ANDROID_ABI STREQUAL "arm64-v8a")
    include("${CMAKE_CURRENT_LIST_DIR}/../../test/cpp/verify_jni_zero_compile_tests.cmake")
endif()

file(
    GLOB_RECURSE JNI_ZERO_GENERATOR_SOURCES
    CONFIGURE_DEPENDS
    "${JNI_ZERO_ROOT}/*.py"
)

function(
    add_jni_zero_codegen
    TARGET_NAME
    JAVA_SOURCE
    OUTPUT_DIRECTORY
    HEADER_BASENAME
    ALLOW_PRIVATE_CALLED_BY_NATIVES
)
    set(SHARED_HEADER "${OUTPUT_DIRECTORY}/${HEADER_BASENAME}_shared_jni.h")
    set(UNSHARED_HEADER "${OUTPUT_DIRECTORY}/${HEADER_BASENAME}_jni.h")
    set(SRCJAR "${OUTPUT_DIRECTORY}/${HEADER_BASENAME}.srcjar")
    set(PRIVATE_CALLED_BY_NATIVES_FLAG)
    if(ALLOW_PRIVATE_CALLED_BY_NATIVES)
        list(APPEND PRIVATE_CALLED_BY_NATIVES_FLAG --allow-private-called-by-natives)
    endif()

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
            ${PRIVATE_CALLED_BY_NATIVES_FLAG}
        DEPENDS "${JAVA_SOURCE}" ${JNI_ZERO_GENERATOR_SOURCES}
        COMMENT "Generating JNI Zero bindings for ${HEADER_BASENAME}"
        VERBATIM
    )
    add_custom_target(
        "${TARGET_NAME}"
        DEPENDS "${SHARED_HEADER}" "${UNSHARED_HEADER}" "${SRCJAR}"
    )
endfunction()

function(configure_jni_zero_bindings)
    get_filename_component(
        BINDINGS_DIRECTORY "${JNI_ZERO_BINDINGS_FILE}" DIRECTORY
    )
    file(REAL_PATH "${BINDINGS_DIRECTORY}" BINDINGS_DIRECTORY)
    file(STRINGS "${JNI_ZERO_BINDINGS_FILE}" BINDING_LINES ENCODING UTF-8)

    set(BINDING_COUNT 0)
    set(SEEN_HEADER_BASENAMES)
    foreach(BINDING_LINE IN LISTS BINDING_LINES)
        string(STRIP "${BINDING_LINE}" BINDING_LINE)
        if(BINDING_LINE STREQUAL "" OR BINDING_LINE MATCHES "^#")
            continue()
        endif()

        string(REPLACE "|" ";" BINDING_FIELDS "${BINDING_LINE}")
        list(LENGTH BINDING_FIELDS FIELD_COUNT)
        if(NOT FIELD_COUNT EQUAL 4)
            message(
                FATAL_ERROR
                "Invalid JNI Zero binding '${BINDING_LINE}': expected 4 fields"
            )
        endif()
        list(TRANSFORM BINDING_FIELDS STRIP)
        list(GET BINDING_FIELDS 0 JAVA_SOURCE_RELATIVE)
        list(GET BINDING_FIELDS 1 HEADER_BASENAME)
        list(GET BINDING_FIELDS 2 NATIVE_TARGET)
        list(GET BINDING_FIELDS 3 ALLOW_PRIVATE)

        if(
            JAVA_SOURCE_RELATIVE STREQUAL ""
            OR HEADER_BASENAME STREQUAL ""
            OR NATIVE_TARGET STREQUAL ""
            OR ALLOW_PRIVATE STREQUAL ""
        )
            message(FATAL_ERROR "JNI Zero binding fields must not be empty")
        endif()
        if(IS_ABSOLUTE "${JAVA_SOURCE_RELATIVE}")
            message(FATAL_ERROR "JNI Zero java_source must be relative")
        endif()
        file(
            REAL_PATH "${JAVA_SOURCE_RELATIVE}" JAVA_SOURCE
            BASE_DIRECTORY "${BINDINGS_DIRECTORY}"
        )
        string(FIND "${JAVA_SOURCE}" "${BINDINGS_DIRECTORY}/" SOURCE_PREFIX_INDEX)
        if(NOT SOURCE_PREFIX_INDEX EQUAL 0 OR NOT EXISTS "${JAVA_SOURCE}")
            message(
                FATAL_ERROR
                "JNI Zero java_source must exist inside the repository: "
                "${JAVA_SOURCE_RELATIVE}"
            )
        endif()
        if(NOT HEADER_BASENAME MATCHES "^[A-Za-z_][A-Za-z0-9_]*$")
            message(FATAL_ERROR "Invalid JNI Zero header_basename: ${HEADER_BASENAME}")
        endif()
        if(NOT NATIVE_TARGET MATCHES "^[A-Za-z_][A-Za-z0-9_]*$")
            message(FATAL_ERROR "Invalid JNI Zero native_target: ${NATIVE_TARGET}")
        endif()
        if(NOT TARGET "${NATIVE_TARGET}")
            message(FATAL_ERROR "JNI Zero native_target does not exist: ${NATIVE_TARGET}")
        endif()
        if(HEADER_BASENAME IN_LIST SEEN_HEADER_BASENAMES)
            message(
                FATAL_ERROR
                "Duplicate JNI Zero header_basename: ${HEADER_BASENAME}"
            )
        endif()
        list(APPEND SEEN_HEADER_BASENAMES "${HEADER_BASENAME}")

        if(ALLOW_PRIVATE STREQUAL "true")
            set(ALLOW_PRIVATE_FLAG ON)
        elseif(ALLOW_PRIVATE STREQUAL "false")
            set(ALLOW_PRIVATE_FLAG OFF)
        else()
            message(
                FATAL_ERROR
                "allow_private_called_by_natives must be true or false"
            )
        endif()

        string(MAKE_C_IDENTIFIER "${HEADER_BASENAME}" BINDING_TARGET_SUFFIX)
        set(BINDING_OUTPUT "${GENERATED_ROOT}/bindings/${HEADER_BASENAME}")
        set(BINDING_CODEGEN_TARGET "generate_jni_zero_${BINDING_TARGET_SUFFIX}")
        add_jni_zero_codegen(
            "${BINDING_CODEGEN_TARGET}"
            "${JAVA_SOURCE}"
            "${BINDING_OUTPUT}"
            "${HEADER_BASENAME}"
            "${ALLOW_PRIVATE_FLAG}"
        )
        add_dependencies("${NATIVE_TARGET}" "${BINDING_CODEGEN_TARGET}")
        target_include_directories("${NATIVE_TARGET}" PRIVATE "${BINDING_OUTPUT}")
        math(EXPR BINDING_COUNT "${BINDING_COUNT} + 1")
    endforeach()

    if(BINDING_COUNT EQUAL 0)
        message(FATAL_ERROR "JNI Zero binding manifest contains no bindings")
    endif()
endfunction()

set(GENERATED_ROOT "${CMAKE_CURRENT_BINARY_DIR}/generated")
set(JNI_INIT_OUTPUT "${GENERATED_ROOT}/include/third_party/jni_zero/generate_jni")

add_jni_zero_codegen(
    generate_jni_zero_runtime
    "${JNI_ZERO_ROOT}/java/src/org/jni_zero/JniInit.java"
    "${JNI_INIT_OUTPUT}"
    JniInit
    ON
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
target_compile_features(jni_zero_demo PRIVATE cxx_std_20)
target_link_libraries(jni_zero_demo PRIVATE jni_zero_runtime)

configure_jni_zero_bindings()
