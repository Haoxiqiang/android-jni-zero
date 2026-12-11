package dev.chromium.jnizero.codegen;

import javax.lang.model.SourceVersion;

record JniParameter(String name, JniType type) {
    String cppName() {
        if (name.equals("env") || name.equals("obj") || name.equals("clazz")
                || name.equals("result") || name.equals("call_context")
                || name.equals("cached_method_id") || name.equals("invoke")
                || name.equals("dependent_context") || name.equals("return_value")
                || name.startsWith("_") || name.endsWith("_ref")
                || name.endsWith("_converted") || name.endsWith("_class")
                || name.endsWith("_class_cache") || SourceVersion.isKeyword(name)
                || name.matches("alignas|alignof|and|and_eq|asm|auto|bitand|bitor|bool|char8_t|char16_t|char32_t|compl|concept|const_cast|consteval|constexpr|constinit|co_await|co_return|co_yield|decltype|delete|dynamic_cast|explicit|export|friend|inline|mutable|namespace|noexcept|not|not_eq|nullptr|operator|or|or_eq|reinterpret_cast|requires|signed|sizeof|static_assert|static_cast|struct|template|thread_local|typeid|typename|union|unsigned|using|virtual|wchar_t|xor|xor_eq")
                || !name.matches("[A-Za-z][A-Za-z0-9_]*")) {
            return "jni_arg_" + JniNames.mangle(name);
        }
        return name.startsWith("jni_arg_") ? "jni_arg_" + JniNames.mangle(name) : name;
    }
}
