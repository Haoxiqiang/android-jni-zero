# Keep the NDK's C++20 headers, but do not link libc++, even statically.
function(jni_zero_enable_minimal target scope)
    if(NOT ANDROID_STL STREQUAL "none")
        message(FATAL_ERROR "JNI_ZERO_MINIMAL requires -DANDROID_STL=none")
    endif()
    target_compile_definitions(${target} ${scope} JNI_ZERO_MINIMAL=1)
    target_include_directories(${target} SYSTEM ${scope}
        "$<$<COMPILE_LANGUAGE:CXX>:${CMAKE_SYSROOT}/usr/include/c++/v1>")
    target_compile_options(${target} ${scope} "$<$<COMPILE_LANGUAGE:CXX>:-fno-exceptions;-fno-rtti>")
    target_link_options(${target} ${scope} -nostdlib++ -Wl,--no-undefined)
endfunction()
