package dev.chromium.jnizero.codegen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
