package dev.chromium.jnizero.codegen;

import dev.chromium.jnizero.codegen.JniZeroCodegen.CodegenException;

enum JniType {
    VOID("void", "void", "V", "void", "void", false),
    BOOLEAN("boolean", "boolean", "Z", "bool", "jboolean", false),
    BYTE("byte", "byte", "B", "int8_t", "jbyte", false),
    CHAR("char", "char", "C", "uint16_t", "jchar", false),
    SHORT("short", "short", "S", "int16_t", "jshort", false),
    INT("int", "int", "I", "int32_t", "jint", false),
    LONG("long", "long", "J", "int64_t", "jlong", false),
    FLOAT("float", "float", "F", "float", "jfloat", false),
    DOUBLE("double", "double", "D", "double", "jdouble", false),
    STRING("String", "Object", "Ljava/lang/String;", "jstring", "jobject", true),
    OBJECT("Object", "Object", "Ljava/lang/Object;", "jobject", "jobject", true),
    OBJECT_ARRAY("Object[]", "Object", "[Ljava/lang/Object;", "jobjectArray", "jobject", true);

    private final String java;
    private final String javaNative;
    private final String descriptor;
    private final String jniType;
    private final String boundary;
    private final boolean reference;

    JniType(
            String java,
            String javaNative,
            String descriptor,
            String jniType,
            String boundary,
            boolean reference) {
        this.java = java;
        this.javaNative = javaNative;
        this.descriptor = descriptor;
        this.jniType = jniType;
        this.boundary = boundary;
        this.reference = reference;
    }

    static JniType parse(String value) {
        String simple = value.startsWith("java.lang.") ? value.substring("java.lang.".length()) : value;
        for (JniType type : values()) {
            if (type.java.equals(simple)) return type;
        }
        throw new CodegenException("Unsupported JNI Zero type: " + value);
    }

    String java() {
        return java;
    }

    String javaNative() {
        return javaNative;
    }

    String javaCast() {
        return reference ? "(" + java + ") " : "";
    }

    String descriptor() {
        return descriptor;
    }

    String jniType() {
        return jniType;
    }

    String jniBoundary() {
        return boundary;
    }

    boolean isReference() {
        return reference;
    }

    boolean isVoid() {
        return this == VOID;
    }

    String cpp() {
        return reference ? "::jni_zero::ScopedJavaLocalRef<" + jniType + ">" : jniType;
    }

    String cppParameter() {
        return reference ? "const ::jni_zero::JavaRef<" + jniType + ">&" : jniType;
    }

    String jniArgument(String name) {
        return reference ? name + ".obj()" : name;
    }

    String jniCall() {
        if (reference) return "Object";
        return switch (this) {
            case BOOLEAN -> "Boolean";
            case BYTE -> "Byte";
            case CHAR -> "Char";
            case SHORT -> "Short";
            case INT -> "Int";
            case LONG -> "Long";
            case FLOAT -> "Float";
            case DOUBLE -> "Double";
            default -> throw new CodegenException("No JNI call for " + this);
        };
    }

    String callbackReturn() {
        return reference
                ? "return ::jni_zero::ScopedJavaLocalRef<" + jniType
                        + ">::Adopt(env, static_cast<" + jniType + ">(result));"
                : "return result;";
    }
}
