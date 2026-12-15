package dev.chromium.jnizero.codegen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.tools.ToolProvider;

/** Dependency-free smoke tests so the included build remains fully offline. */
public final class JniZeroCodegenSelfTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("jni-zero-codegen-test");
        Path source = root.resolve("Demo.java");
        Files.writeString(source, """
                package sample;
                // @NativeMethods in a comment must not be discovered.
                @org.jni_zero.JNINamespace("sample_ns")
                final class Demo {
                  static String text = "@CalledByNative";
                  @org.jni_zero.CalledByNative static String callback(String value) { return value; }
                  @org.jni_zero.NativeMethods interface Natives { int add(int a, int b); }
                }
                """);
        Path ordinary = root.resolve("Ordinary.java");
        Files.writeString(ordinary, "package sample; final class Ordinary { String value; }");
        Path javaOut = root.resolve("java");
        Path headerOut = root.resolve("headers");
        Path report = root.resolve("bindings.json");
        JniZeroCodegen.generate(new JniZeroCodegen.Request(List.of(source, ordinary), javaOut, headerOut, report));
        require(Files.exists(javaOut.resolve("sample/DemoJni.java")), "proxy was not generated");
        require(Files.exists(headerOut.resolve("Demo_jni.h")), "header was not generated");
        String json = Files.readString(report);
        require(json.contains("\"javaClass\": \"sample.Demo\""), "binding report omitted Demo");
        require(!json.contains("Ordinary"), "ordinary source was incorrectly discovered");
        Path cleanupJava = root.resolve("cleanup-java");
        Path cleanupHeaders = root.resolve("cleanup-headers");
        Path cleanupReport = root.resolve("cleanup-report.json");
        JniZeroCodegen.generate(
                new JniZeroCodegen.Request(List.of(source), cleanupJava, cleanupHeaders, cleanupReport));
        JniZeroCodegen.generate(
                new JniZeroCodegen.Request(List.of(ordinary), cleanupJava, cleanupHeaders, cleanupReport));
        try (var files = Files.walk(cleanupJava)) {
            require(files.noneMatch(Files::isRegularFile), "deleted Java binding left a stale proxy");
        }
        try (var files = Files.walk(cleanupHeaders)) {
            require(files.noneMatch(Files::isRegularFile), "deleted Java binding left a stale header");
        }
        require(Files.readString(cleanupReport).contains("\"bindings\": [\n\n  ]"),
                "empty discovery did not replace the binding report");

        Path noSourcesReport = root.resolve("no-sources-report.json");
        JniZeroCodegen.generate(new JniZeroCodegen.Request(
                List.of(), root.resolve("no-sources-java"), root.resolve("no-sources-headers"), noSourcesReport));
        require(Files.readString(noSourcesReport).contains("\"bindings\": [\n\n  ]"),
                "empty source collection did not produce an empty binding report");

        Path duplicate = root.resolve("other/Demo.java");
        Files.createDirectories(duplicate.getParent());
        Files.writeString(duplicate, "package other; @org.jni_zero.JNINamespace(\"x\") final class Demo { @org.jni_zero.NativeMethods interface Natives { int x(); } }");
        try {
            JniZeroCodegen.generate(new JniZeroCodegen.Request(List.of(source, duplicate), javaOut, headerOut, report));
            throw new AssertionError("duplicate header basename was accepted");
        } catch (JniZeroCodegen.CodegenException expected) {
            require(expected.getMessage().contains("Duplicate JNI header basename Demo"), "unexpected duplicate diagnostic");
        }

        expectFailure(
                root,
                "InvalidContainer.java",
                "package sample; final class InvalidContainer { @org.jni_zero.NativeMethods abstract static class Natives { abstract int x(); } }",
                "InvalidContainer.java:1:",
                "@NativeMethods must annotate a nested interface");
        expectFailure(
                root,
                "Overloaded.java",
                "package sample; final class Overloaded { @org.jni_zero.NativeMethods interface Natives { int x(); int x(int value); } }",
                "Overloaded.java:1:",
                "overloaded or duplicate @NativeMethods method is not supported: x");
        expectFailure(
                root,
                "MultipleNativeInterfaces.java",
                "package sample; final class MultipleNativeInterfaces {"
                        + " @org.jni_zero.NativeMethods interface First { int x(); }"
                        + " @org.jni_zero.NativeMethods interface Second { int y(); } }",
                "MultipleNativeInterfaces.java:1:",
                "only one nested @NativeMethods interface is supported per class");
        expectFailure(
                root,
                "OverloadedCallback.java",
                "package sample; final class OverloadedCallback {"
                        + " @org.jni_zero.CalledByNative static int x() { return 0; }"
                        + " @org.jni_zero.CalledByNative static int x(int value) { return value; } }",
                "OverloadedCallback.java:1:",
                "overloaded or duplicate @CalledByNative method is not supported: x");
        expectFailure(
                root,
                "UnsupportedType.java",
                "package sample; final class UnsupportedType { @org.jni_zero.NativeMethods interface Natives { java.util.List x(); } }",
                "UnsupportedType.java:1:",
                "Unsupported JNI Zero type: java.util.List");
        expectFailure(
                root,
                "NativeBody.java",
                "package sample; final class NativeBody { @org.jni_zero.NativeMethods interface Natives { default int x() { return 1; } } }",
                "NativeBody.java:1:",
                "@NativeMethods declarations must not have a method body: x");
        expectFailure(
                root,
                "DefaultPackage.java",
                "final class DefaultPackage { @org.jni_zero.NativeMethods interface Natives { int x(); } }",
                "DefaultPackage.java:1:",
                "JNI classes that declare @NativeMethods must have a package");
        verifyExtendedBindings(root);
        verifyRuntimeLayout(root);
        verifyInvalidPointers(root);
        verifyInvalidConversionsAndCallbacks(root);
        verifyStandardTypeMatrix(root);
        verifyTemplateContracts();
        verifyCppMacroWriter();
    }

    private static void verifyStandardTypeMatrix(Path root) throws Exception {
        Path repositoryRoot = Path.of(System.getProperty("jniZeroRepositoryRoot"));
        Path source = repositoryRoot.resolve("testdata/jni_zero/compile_test/JniStandardTypes.java");
        Path javaOut = root.resolve("standard-java");
        Path headerOut = root.resolve("standard-headers");
        Path report = root.resolve("standard-report.json");
        JniZeroCodegen.generate(
                new JniZeroCodegen.Request(List.of(source), javaOut, headerOut, report));

        Path proxy = javaOut.resolve("dev/chromium/jnizero/compiletest/JniStandardTypesJni.java");
        String java = Files.readString(proxy);
        String header = Files.readString(headerOut.resolve("JniStandardTypes_jni.h"));
        String[][] types = {
            {"Boolean", "boolean", "boolean", "jboolean", "Z"},
            {"Byte", "byte", "byte", "jbyte", "B"},
            {"Char", "char", "char", "jchar", "C"},
            {"Short", "short", "short", "jshort", "S"},
            {"Int", "int", "int", "jint", "I"},
            {"Long", "long", "long", "jlong", "J"},
            {"Float", "float", "float", "jfloat", "F"},
            {"Double", "double", "double", "jdouble", "D"},
            {"String", "String", "Object", "jobject", "Ljava/lang/String;"},
            {"Object", "Object", "Object", "jobject", "Ljava/lang/Object;"},
            {"ObjectArray", "Object[]", "Object", "jobject", "[Ljava/lang/Object;"},
            {"BooleanArray", "boolean[]", "Object", "jobject", "[Z"},
            {"ByteArray", "byte[]", "Object", "jobject", "[B"},
            {"CharArray", "char[]", "Object", "jobject", "[C"},
            {"ShortArray", "short[]", "Object", "jobject", "[S"},
            {"IntArray", "int[]", "Object", "jobject", "[I"},
            {"LongArray", "long[]", "Object", "jobject", "[J"},
            {"FloatArray", "float[]", "Object", "jobject", "[F"},
            {"DoubleArray", "double[]", "Object", "jobject", "[D"},
        };
        require(java.contains("private static native void nativeDoNothing();"), "void proxy mapping is missing");
        require(header.contains("JNI_ZERO_BOUNDARY_EXPORT void Java_dev_chromium_jnizero_compiletest_JniStandardTypesJni_nativeDoNothing"),
                "void JNI boundary mapping is missing");
        require(header.contains("\"callbackVoid\", \"()V\""), "void callback descriptor is missing");
        for (String[] type : types) {
            String suffix = type[0];
            String javaType = type[1];
            String nativeJavaType = type[2];
            String boundaryType = type[3];
            String descriptor = type[4];
            require(java.contains("private static native " + nativeJavaType + " nativeRoundTrip" + suffix
                            + "(" + nativeJavaType + " value);"),
                    suffix + " Java native declaration is missing");
            require(java.contains("public " + javaType + " roundTrip" + suffix + "(" + javaType + " value)"),
                    suffix + " Java proxy method is missing");
            require(header.contains("JniStandardTypesJni_nativeRoundTrip" + suffix
                            + "(JNIEnv* env, jclass, " + boundaryType + " value)"),
                    suffix + " JNI boundary type is missing");
            require(header.contains("\"callback" + suffix + "\", \"(" + descriptor + ")" + descriptor + "\""),
                    suffix + " callback descriptor is missing");
        }
        String json = Files.readString(report);
        require(json.contains("\"nativeMethodCount\": " + (types.length + 1)), "standard report native count is wrong");
        require(json.contains("\"calledByNativeCount\": " + (types.length + 1)), "standard report callback count is wrong");
        compileGeneratedProxy(root, source, proxy, repositoryRoot.resolve(
                "third_party/jni_zero/java/src/org/jni_zero/JniZeroRuntime.java"));
    }

    private static void verifyExtendedBindings(Path root) throws Exception {
        Path tokens = root.resolve("PointerTokens.java");
        Files.writeString(tokens, """
                package sample_feature;
                import org.jni_zero.JniType;
                import org.jni_zero.JniTypeToken;
                class PointerTokens {
                  @JniType("::sample_feature::Counter")
                  interface Counter$Token extends JniTypeToken {}
                }
                """);
        Path source = root.resolve("Extended_Bridge.java");
        Files.writeString(source, """
                package sample_feature;
                import org.jni_zero.*;
                import sample_feature.PointerTokens.Counter$Token;
                @JNINamespace("sample_feature")
                class Extended_Bridge {
                  @CalledByNative Extended_Bridge(int value) {}
                  @CalledByNativeUnchecked String label(String prefix) { return prefix; }
                  @CalledByNative static void borrow(JniPtr<Counter$Token> ptr) {}
                  @CalledByNative static void take(JniUniquePtr<Counter$Token> owner,
                          JniRawPtr<Counter$Token> raw, @JniType("Text") String value) {}
                  @CalledByNative static JniPtr<Counter$Token> held() { return null; }
                  @CalledByNative static @JniType("Text") String text(@JniType("Text") String arg) {
                    return arg;
                  }
                  @NativeMethods interface BridgeNatives {
                    JniUniquePtr<Counter$Token> create_owner();
                    int value(JniPtr<Counter$Token> self);
                    @JniType("Mode") int convert(@JniType("std::vector<int32_t>") int[] values);
                  }
                }
                """);
        Path java = root.resolve("extended-java");
        Path headers = root.resolve("extended-headers");
        JniZeroCodegen.generate(new JniZeroCodegen.Request(
                List.of(source, tokens), java, headers, root.resolve("extended-report.json")));
        String proxy = Files.readString(java.resolve("sample_feature/Extended_BridgeJni.java"));
        String header = Files.readString(headers.resolve("Extended_Bridge_jni.h"));
        require(proxy.contains("implements Extended_Bridge.BridgeNatives"),
                "proxy must implement the annotated interface by its declared name");
        require(proxy.contains("JniPtr<sample_feature.PointerTokens.Counter$Token> self"),
                "tokens declared in other source-set files must retain valid Java source names");
        require(proxy.contains("private static native int nativeValue(long self);"),
                "safe pointer input must use a long JVM boundary");
        require(proxy.contains("org.jni_zero.JniZeroInternal.getNativePtr(java.util.Objects.requireNonNull(self))"),
                "proxy must reject a null native receiver before entering C++");
        require(proxy.contains("private static native Object nativeCreate_owner();"),
                "safe pointer return must use an object JVM boundary");
        require(proxy.contains("@SuppressWarnings(\"unchecked\")\n  public org.jni_zero.JniUniquePtr<")
                        && proxy.indexOf("@SuppressWarnings") == proxy.lastIndexOf("@SuppressWarnings"),
                "only the erased safe pointer return may suppress an unchecked cast");
        require(header.contains("Java_sample_1feature_Extended_1BridgeJni_nativeCreate_1owner"),
                "native symbol must escape underscores across package, class, and method");
        require(header.contains("Java_Extended_Bridge_Constructor(JNIEnv* env, jint value)")
                        && header.contains("TYPE_INSTANCE>(env, clazz, \"<init>\", \"(I)V\"")
                        && header.contains("env->NewObject(clazz, call_context.method_id(), value)"),
                "constructor must look up <init> and call NewObject");
        require(header.contains("JniJavaCallContext<false>")
                        && header.contains("env->CallObjectMethod(obj.obj(), call_context.method_id()"),
                "unchecked instance callback must use the passed receiver");
        require(header.contains("CreateJavaJniPtr(env, reinterpret_cast<jlong>(ptr))")
                        && header.contains("ReleaseJavaJniPtr(env, ptr_converted)"),
                "borrowed pointers must be invalidated after callback");
        require(header.contains("TransferJavaJniUniquePtr(env, return_value)"),
                "native unique pointer returns must transfer ownership");
        int prepare = header.indexOf("CreateJavaJniUniquePtr(env, reinterpret_cast<jlong>(owner.get())");
        int rollbackRaw = header.lastIndexOf("AbandonJavaJniRawPtr(env, raw_converted)");
        int rollbackUnique = header.lastIndexOf("AbandonJavaJniUniquePtr(env, owner_converted)");
        int commit = header.indexOf("(void)owner.release()");
        int call = header.indexOf("owner_converted.obj(), raw_converted.obj(), value_converted.obj()");
        require(prepare >= 0 && rollbackRaw > prepare && rollbackUnique > prepare
                        && commit > rollbackRaw && commit > rollbackUnique && call > commit,
                "pending conversion exceptions must abandon raw wrappers and preserve unique ownership");
        int textStart = header.indexOf("Java_Extended_Bridge_text(");
        int textEnd = header.indexOf("\n}\n", textStart);
        require(textStart >= 0 && textEnd > textStart
                        && !header.substring(textStart, textEnd).contains("return {};"),
                "checked conversion must accept a result type without a default constructor");
        require(header.contains("GetJavaJniPtrRawValue(env,"),
                "callbacks returning a pointer must unwrap the Java handle");
        require(header.contains("self_converted->Value("),
                "first pointer named self must use typed C++ member dispatch");
        require(header.contains("FromJniArray<std::vector<int32_t>>(env, values_ref)")
                        && header.contains("PrimitiveConvert<Mode, jint>::ToJniType(env,"),
                "primitive array and scalar conversions must preserve the Java binding signature");
        require(header.contains("FromJniType<Text>(env,")
                        && header.contains("ToJniType(env, arg)"),
                "callback string conversion must use both customization directions");
    }

    private static void verifyRuntimeLayout(Path root) throws Exception {
        Path source = root.resolve("RuntimeBinding.java");
        Files.writeString(source, """
                package org.jni_zero;
                import java.util.Map;
                class RuntimeBinding {
                    @CalledByNative static Object[] mapToArray(Map<Object, Object> map) {
                        return null;
                    }
                    @NativeMethods interface Natives {
                        void install(ClassLoader loader);
                    }
                }
                """);
        Path java = root.resolve("runtime-java");
        Path headers = root.resolve("runtime-headers");
        JniZeroCodegen.generate(new JniZeroCodegen.Request(
                List.of(source), java, headers, root.resolve("runtime-report.json"), true));
        require(Files.exists(java.resolve("org/jni_zero/RuntimeBindingJni.java")),
                "runtime proxy follows the declared package");
        String header = Files.readString(headers.resolve(
                "third_party/jni_zero/generate_jni/RuntimeBinding_jni.h"));
        require(header.contains("(Ljava/util/Map;)[Ljava/lang/Object;"),
                "runtime headers must use JVM generic erasure");
        require(header.contains("LazyGetClass(env, \"org.jni_zero.RuntimeBinding\""),
                "runtime class lookup must use the binary name");
    }

    private static void verifyInvalidPointers(Path root) throws Exception {
        String prelude = "package sample; import org.jni_zero.*; class BadPointer {"
                + " @JniType(\"Counter\") interface Token extends JniTypeToken {} ";
        expectFailure(root, "BadPointerParameter.java",
                prelude + "@NativeMethods interface Natives { void take(JniRawPtr<Token> value); } }",
                "BadPointerParameter.java:1:", "@NativeMethods safe pointer parameters must use JniPtr");
        expectFailure(root, "BadPointerReturn.java",
                prelude + "@NativeMethods interface Natives { JniPtr<Token> create(); } }",
                "BadPointerReturn.java:1:", "@NativeMethods safe pointer returns must use");
        expectFailure(root, "BadCallbackReturn.java",
                prelude + "@CalledByNative JniUniquePtr<Token> create() { return null; } }",
                "BadCallbackReturn.java:1:", "@CalledByNative safe pointer returns must use JniPtr");
        expectFailure(root, "BadPointerArray.java",
                prelude + "@CalledByNative void take(JniPtr<Token>[] values) {} }",
                "BadPointerArray.java:1:", "arrays of safe pointers are unsupported");
        expectFailure(root, "MissingToken.java",
                prelude + "@CalledByNative void take(JniPtr<Object> values) {} }",
                "MissingToken.java:1:", "declared in this JNI source set");
        expectFailure(root, "NullableReceiver.java",
                prelude + "@NativeMethods interface Natives { int value("
                        + "@org.jni_zero.internal.Nullable JniPtr<Token> self); } }",
                "NullableReceiver.java:1:", "native receiver self cannot be @Nullable");
        expectFailure(root, "RawPointerType.java",
                prelude + "@NativeMethods interface Natives { void take(JniPtr pointer); } }",
                "RawPointerType.java:1:", "safe pointer requires one JniTypeToken");
    }

    private static void verifyInvalidConversionsAndCallbacks(Path root) throws Exception {
        expectFailure(root, "InvalidConversion.java", """
                package sample;
                import org.jni_zero.*;
                class InvalidConversion {
                    @NativeMethods interface Natives { @JniType(" ") int value(); }
                }
                """, "InvalidConversion.java:4:40:", "@JniType requires one nonempty string literal");
        expectFailure(root, "ConvertedObjectArray.java", """
                package sample;
                import org.jni_zero.*;
                class ConvertedObjectArray {
                    @CalledByNative @JniType("std::vector<int>") Object[] values() { return null; }
                }
                """, "ConvertedObjectArray.java:4:5:", "@JniType is unsupported");
        expectFailure(root, "ConflictingCallback.java", """
                package sample;
                import org.jni_zero.*;
                class ConflictingCallback {
                    @CalledByNative @CalledByNativeUnchecked void callback() {}
                }
                """, "ConflictingCallback.java:4:5:", "choose one @CalledByNative annotation");
    }

    private static void verifyTemplateContracts() {
        require(
                StrictTemplate.renderText("test", "Hello ${name}!", Map.of("name", "${value}\\path"))
                        .equals("Hello ${value}\\path!"),
                "template replacement corrupted dollar or backslash characters");
        expectCodegenFailure(
                () -> StrictTemplate.renderText("missing", "${required}", Map.of()),
                "requires missing value: required");
        expectCodegenFailure(
                () -> StrictTemplate.renderText(
                        "unused", "${used}", Map.of("used", "x", "zExtra", "y", "aExtra", "z")),
                "received unused values: [aExtra, zExtra]");
        expectCodegenFailure(
                () -> StrictTemplate.renderText("invalid", "${not-valid}", Map.of()),
                "invalid or unresolved placeholder");
    }

    private static void verifyCppMacroWriter() {
        CppMacroWriter macro = new CppMacroWriter("#define EXAMPLE()");
        macro.line("first");
        macro.block("second\nthird\n");
        require(
                macro.render().equals("#define EXAMPLE() \\\nfirst\\\nsecond\\\nthird\\\n\n"),
                "C++ macro continuation formatting changed");
        expectCodegenFailure(() -> macro.line("already-continued\\"), "must not contain continuations");
        expectCodegenFailure(() -> macro.block("missing-final-lf"), "must end with an LF newline");
    }

    private static void expectCodegenFailure(Runnable action, String messagePart) {
        try {
            action.run();
            throw new AssertionError("expected codegen failure containing: " + messagePart);
        } catch (JniZeroCodegen.CodegenException expected) {
            require(expected.getMessage().contains(messagePart), "unexpected codegen failure: " + expected.getMessage());
        }
    }

    private static void compileGeneratedProxy(Path root, Path source, Path proxy, Path runtime)
            throws Exception {
        Path stubs = root.resolve("annotation-stubs/org/jni_zero");
        Files.createDirectories(stubs);
        Path calledByNative = stubs.resolve("CalledByNative.java");
        Path jniNamespace = stubs.resolve("JNINamespace.java");
        Path nativeMethods = stubs.resolve("NativeMethods.java");
        Files.writeString(calledByNative, "package org.jni_zero; public @interface CalledByNative {}");
        Files.writeString(jniNamespace, "package org.jni_zero; public @interface JNINamespace { String value(); }");
        Files.writeString(nativeMethods, "package org.jni_zero; public @interface NativeMethods {}");
        Path classes = root.resolve("standard-classes");
        Files.createDirectories(classes);
        int result = ToolProvider.getSystemJavaCompiler().run(
                null,
                null,
                null,
                "-proc:none",
                "-d",
                classes.toString(),
                source.toString(),
                proxy.toString(),
                runtime.toString(),
                calledByNative.toString(),
                jniNamespace.toString(),
                nativeMethods.toString());
        require(result == 0, "generated standard-type Java proxy did not compile");
    }

    private static void expectFailure(Path root, String filename, String source, String... messageParts)
            throws Exception {
        Path input = root.resolve("invalid").resolve(filename);
        Files.createDirectories(input.getParent());
        Files.writeString(input, source);
        try {
            JniZeroCodegen.generate(
                    new JniZeroCodegen.Request(
                            List.of(input),
                            root.resolve("invalid-java"),
                            root.resolve("invalid-headers"),
                            root.resolve("invalid-report.json")));
            throw new AssertionError(filename + " was accepted");
        } catch (JniZeroCodegen.CodegenException expected) {
            for (String part : messageParts) {
                require(expected.getMessage().contains(part),
                        "diagnostic for " + filename + " omitted: " + part + "\n" + expected.getMessage());
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
