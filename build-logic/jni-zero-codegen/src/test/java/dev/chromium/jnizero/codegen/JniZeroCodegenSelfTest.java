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
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
