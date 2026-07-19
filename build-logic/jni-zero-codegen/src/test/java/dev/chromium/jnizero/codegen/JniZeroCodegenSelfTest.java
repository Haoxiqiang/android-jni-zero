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
                "InstanceCallback.java",
                "package sample; final class InstanceCallback {"
                        + " @org.jni_zero.CalledByNative int x() { return 0; } }",
                "InstanceCallback.java:1:",
                "only static @CalledByNative is supported: x");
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
        for (String primitive : List.of("boolean", "byte", "char", "short", "int", "long", "float", "double")) {
            String className = Character.toUpperCase(primitive.charAt(0)) + primitive.substring(1) + "Array";
            expectFailure(
                    root,
                    className + ".java",
                    "package sample; final class " + className
                            + " { @org.jni_zero.NativeMethods interface Natives { " + primitive + "[] value(); } }",
                    className + ".java:1:",
                    "Unsupported JNI Zero type: " + primitive + "[]");
        }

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
        };
        Object[] implementedTypes = JniType.values();
        require(implementedTypes.length == types.length + 1,
                "the supported Type enum changed without a complete standard-type test case");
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
        require(json.contains("\"nativeMethodCount\": 12"), "standard report native count is wrong");
        require(json.contains("\"calledByNativeCount\": 12"), "standard report callback count is wrong");
        compileGeneratedProxy(root, source, proxy);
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

    private static void compileGeneratedProxy(Path root, Path source, Path proxy) throws Exception {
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
