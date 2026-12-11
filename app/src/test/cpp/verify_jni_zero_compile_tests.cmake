set(JNI_ZERO_COMPILE_TEST_ROOT "${JNI_ZERO_INCLUDE_ROOT}/testdata/jni_zero/compile_test")
if(NOT DEFINED JNI_ZERO_TEST_HEADERS OR NOT EXISTS "${JNI_ZERO_TEST_HEADERS}")
    message(FATAL_ERROR "JNI_ZERO_TEST_HEADERS must point to AGP-generated compile fixtures")
endif()
file(
    GLOB JNI_ZERO_COMPILE_TEST_INPUTS
    "${JNI_ZERO_COMPILE_TEST_ROOT}/*.cc"
    "${JNI_ZERO_COMPILE_TEST_ROOT}/*.java"
    "${JNI_ZERO_TEST_HEADERS}/*.h"
)
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${JNI_ZERO_COMPILE_TEST_INPUTS} "${CMAKE_CURRENT_LIST_FILE}")

set(CMAKE_TRY_COMPILE_TARGET_TYPE STATIC_LIBRARY)
set(JNI_ZERO_COMPILE_TEST_INCLUDE_DIRECTORIES "${JNI_ZERO_INCLUDE_ROOT};${JNI_ZERO_TEST_HEADERS}")

function(verify_jni_zero_compile_case CASE_NAME EXPECT_SUCCESS)
    string(TOUPPER "${CASE_NAME}" CASE_VARIABLE_SUFFIX)
    string(REPLACE "-" "_" CASE_VARIABLE_SUFFIX "${CASE_VARIABLE_SUFFIX}")
    set(RESULT_VARIABLE "JNI_ZERO_${CASE_VARIABLE_SUFFIX}_RESULT")
    unset("${RESULT_VARIABLE}" CACHE)
    try_compile(
        "${RESULT_VARIABLE}"
        "${CMAKE_CURRENT_BINARY_DIR}/jni_zero_compile_tests/${CASE_NAME}"
        "${JNI_ZERO_COMPILE_TEST_ROOT}/${CASE_NAME}.cc"
        CMAKE_FLAGS
            "-DCMAKE_CXX_STANDARD=20"
            "-DCMAKE_CXX_STANDARD_REQUIRED=ON"
            "-DINCLUDE_DIRECTORIES=${JNI_ZERO_COMPILE_TEST_INCLUDE_DIRECTORIES}"
        OUTPUT_VARIABLE COMPILE_OUTPUT
    )
    file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/jni_zero_compile_tests/${CASE_NAME}.log" "${COMPILE_OUTPUT}")
    if(EXPECT_SUCCESS AND NOT ${RESULT_VARIABLE})
        message(FATAL_ERROR "JNI Zero positive compile control failed (${CASE_NAME}):\n${COMPILE_OUTPUT}")
    endif()
    if(NOT EXPECT_SUCCESS AND ${RESULT_VARIABLE})
        message(FATAL_ERROR "JNI Zero compile-failure fixture unexpectedly succeeded: ${CASE_NAME}")
    endif()
    if(NOT EXPECT_SUCCESS AND NOT COMPILE_OUTPUT MATCHES "${ARGV2}")
        message(FATAL_ERROR "JNI Zero fixture failed for an unexpected reason (${CASE_NAME}):\n${COMPILE_OUTPUT}")
    endif()
endfunction()

verify_jni_zero_compile_case(correct_signature ON)
verify_jni_zero_compile_case(missing_implementation OFF JNI_CompileFailureFixture_Add)
verify_jni_zero_compile_case(wrong_signature OFF JNI_CompileFailureFixture_Add)
verify_jni_zero_compile_case(standard_types ON)
verify_jni_zero_compile_case(pointer_correct ON)
verify_jni_zero_compile_case(pointer_wrong_parameter OFF JNI_JniPointerCompileFixture_Use)
verify_jni_zero_compile_case(pointer_wrong_return OFF JNI_JniPointerCompileFixture_Create)
verify_jni_zero_compile_case(pointer_untyped_null_return OFF "JNI_JniPointerCompileFixture_Create\\(\\) has incorrect safe pointer return type")
message(STATUS "Verified JNI Zero standard types and safe pointer signatures")
