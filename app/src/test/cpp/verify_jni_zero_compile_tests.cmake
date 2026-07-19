set(JNI_ZERO_COMPILE_TEST_ROOT "${JNI_ZERO_INCLUDE_ROOT}/testdata/jni_zero/compile_test")
set(
    JNI_ZERO_COMPILE_TEST_GENERATED
    "${CMAKE_CURRENT_BINARY_DIR}/jni_zero_compile_tests/generated"
)
set(
    JNI_ZERO_COMPILE_TEST_JAVA
    "${JNI_ZERO_COMPILE_TEST_ROOT}/CompileFailureFixture.java"
)
file(
    GLOB JNI_ZERO_COMPILE_TEST_INPUTS
    "${JNI_ZERO_COMPILE_TEST_ROOT}/*.java"
    "${JNI_ZERO_COMPILE_TEST_ROOT}/*.cc"
)
set_property(
    DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS
    ${JNI_ZERO_COMPILE_TEST_INPUTS}
    "${CMAKE_CURRENT_LIST_FILE}"
)

file(MAKE_DIRECTORY "${JNI_ZERO_COMPILE_TEST_GENERATED}")
execute_process(
    COMMAND
        "${CMAKE_COMMAND}" -E env "PYTHONDONTWRITEBYTECODE=1"
        "${Python3_EXECUTABLE}"
        "${JNI_ZERO_ROOT}/jni_zero.py"
        from-source
        "--input-file=${JNI_ZERO_COMPILE_TEST_JAVA}"
        "--output-dir=${JNI_ZERO_COMPILE_TEST_GENERATED}"
        "--shared-header-name=CompileFailureFixture_shared_jni.h"
        "--unshared-header-name=CompileFailureFixture_jni.h"
        "--srcjar-path=${JNI_ZERO_COMPILE_TEST_GENERATED}/fixture.srcjar"
        "--include-path-prefix=third_party/jni_zero/"
        --per-file-natives
        --use-std-primitive-types
        --enable-definition-macros
    WORKING_DIRECTORY "${JNI_ZERO_ROOT}"
    RESULT_VARIABLE JNI_ZERO_COMPILE_TEST_GENERATOR_RESULT
    OUTPUT_VARIABLE JNI_ZERO_COMPILE_TEST_GENERATOR_OUTPUT
    ERROR_VARIABLE JNI_ZERO_COMPILE_TEST_GENERATOR_ERROR
)
if(NOT JNI_ZERO_COMPILE_TEST_GENERATOR_RESULT EQUAL 0)
    message(
        FATAL_ERROR
        "Could not generate JNI Zero compile-test header:\n"
        "${JNI_ZERO_COMPILE_TEST_GENERATOR_OUTPUT}\n"
        "${JNI_ZERO_COMPILE_TEST_GENERATOR_ERROR}"
    )
endif()

set(CMAKE_TRY_COMPILE_TARGET_TYPE STATIC_LIBRARY)
set(
    JNI_ZERO_COMPILE_TEST_INCLUDE_DIRECTORIES
    "${JNI_ZERO_INCLUDE_ROOT};${JNI_ZERO_COMPILE_TEST_GENERATED}"
)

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
    file(
        WRITE
        "${CMAKE_CURRENT_BINARY_DIR}/jni_zero_compile_tests/${CASE_NAME}.log"
        "${COMPILE_OUTPUT}"
    )

    if(EXPECT_SUCCESS AND NOT ${RESULT_VARIABLE})
        message(
            FATAL_ERROR
            "JNI Zero positive compile control failed (${CASE_NAME}):\n${COMPILE_OUTPUT}"
        )
    endif()
    if(NOT EXPECT_SUCCESS AND ${RESULT_VARIABLE})
        message(
            FATAL_ERROR
            "JNI Zero compile-failure fixture unexpectedly succeeded: ${CASE_NAME}"
        )
    endif()
    if(
        NOT EXPECT_SUCCESS
        AND NOT COMPILE_OUTPUT MATCHES "JNI_CompileFailureFixture_Add"
    )
        message(
            FATAL_ERROR
            "JNI Zero fixture failed for an unexpected reason (${CASE_NAME}):\n"
            "${COMPILE_OUTPUT}"
        )
    endif()
endfunction()

verify_jni_zero_compile_case(correct_signature ON)
verify_jni_zero_compile_case(missing_implementation OFF)
verify_jni_zero_compile_case(wrong_signature OFF)
message(
    STATUS
    "Verified JNI Zero C++ signatures: correct succeeds; missing/wrong fail"
)
