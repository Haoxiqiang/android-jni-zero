package dev.chromium.jnizero.codegen;

import java.util.Locale;
import java.util.Map;

record JniType(String java, String descriptor, String jniType, String convertedType,
        Pointer pointer, String pointerTarget, JniType element) {
    enum Pointer {
        NONE, BORROWED, RAW, UNIQUE;

        static Pointer forClass(String binaryName) {
            return switch (binaryName) {
                case "org.jni_zero.JniPtr" -> BORROWED;
                case "org.jni_zero.JniRawPtr" -> RAW;
                case "org.jni_zero.JniUniquePtr" -> UNIQUE;
                default -> NONE;
            };
        }
    }

    private static final Map<String, JniType> PRIMITIVES = Map.ofEntries(
            Map.entry("void", primitive("void", "V", "void")),
            Map.entry("boolean", primitive("boolean", "Z", "jboolean")),
            Map.entry("byte", primitive("byte", "B", "jbyte")),
            Map.entry("char", primitive("char", "C", "jchar")),
            Map.entry("short", primitive("short", "S", "jshort")),
            Map.entry("int", primitive("int", "I", "jint")),
            Map.entry("long", primitive("long", "J", "jlong")),
            Map.entry("float", primitive("float", "F", "jfloat")),
            Map.entry("double", primitive("double", "D", "jdouble")));

    private static JniType primitive(String name, String descriptor, String jniType) {
        return new JniType(name, descriptor, jniType, null, Pointer.NONE, null, null);
    }

    static JniType primitive(String name) {
        return PRIMITIVES.get(name);
    }

    static JniType reference(String java, String binaryName, Pointer pointer, String target) {
        String jniType = binaryName.equals("java.lang.String") ? "jstring" : "jobject";
        return new JniType(java, "L" + binaryName.replace('.', '/') + ";",
                jniType, null, pointer, target, null);
    }

    static JniType array(JniType element) {
        String jniType = element.isReference() ? "jobjectArray" : element.jniType + "Array";
        return new JniType(element.java + "[]", "[" + element.descriptor, jniType,
                null, Pointer.NONE, null, element);
    }

    JniType withConversion(String converted) {
        return new JniType(java, descriptor, jniType, converted, pointer, pointerTarget, element);
    }

    boolean isReference() {
        return descriptor.startsWith("L") || isArray();
    }

    boolean isArray() {
        return element != null;
    }

    boolean isVoid() {
        return descriptor.equals("V");
    }

    boolean isPointer() {
        return pointer != Pointer.NONE;
    }

    boolean isConverted() {
        return convertedType != null;
    }

    String binaryName() {
        return descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
    }

    String javaNative() {
        if (pointer == Pointer.BORROWED) return "long";
        return isReference() ? "Object" : java;
    }

    String javaCast() {
        return isReference() ? "(" + java + ") " : "";
    }

    String jniBoundary() {
        if (pointer == Pointer.BORROWED) return "jlong";
        return isReference() ? "jobject" : jniType;
    }

    String cpp() {
        if (isPointer()) {
            return switch (pointer) {
                case BORROWED -> pointerTarget + "*";
                case RAW -> "::jni_zero::JniRawPtr<" + pointerTarget + ">";
                case UNIQUE -> "::jni_zero::JniUniquePtr<" + pointerTarget + ">";
                case NONE -> throw new IllegalStateException();
            };
        }
        if (isConverted()) return convertedType;
        return isReference() ? "::jni_zero::ScopedJavaLocalRef<" + jniType + ">" : jniType;
    }

    String cppParameter() {
        if (isPointer()) return pointer == Pointer.UNIQUE ? cpp() + "&&" : cpp();
        if (isConverted()) {
            return !isReference() || cpp().endsWith("&&") ? cpp() : "const " + cpp() + "&";
        }
        return isReference() ? "const ::jni_zero::JavaRef<" + jniType + ">&" : jniType;
    }

    String jniArgument(String name) {
        return isReference() ? name + ".obj()" : name;
    }

    String jniCall() {
        if (isReference()) return "Object";
        return java.substring(0, 1).toUpperCase(Locale.ROOT) + java.substring(1);
    }

    String fromJni(String value) {
        if (!isReference()) return primitiveConverter() + "::FromJniType(env, " + value + ")";
        String converter = isArray() ? "FromJniArray" : "FromJniType";
        return "::jni_zero::" + converter + "<" + cpp() + ">(env, " + value + ")";
    }

    String toJni(String value) {
        if (!isReference()) return primitiveConverter() + "::ToJniType(env, " + value + ")";
        String converter = isArray() ? "ToJniArray" : "ToJniType";
        return "::jni_zero::" + converter + "(env, " + value + ")";
    }

    private String primitiveConverter() {
        return "::jni_zero::internal::PrimitiveConvert<" + cpp() + ", " + jniType + ">";
    }

    String callbackReturn() {
        return isReference()
                ? "return ::jni_zero::ScopedJavaLocalRef<" + jniType
                        + ">::Adopt(env, static_cast<" + jniType + ">(result));"
                : "return result;";
    }
}
