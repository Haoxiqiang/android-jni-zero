package dev.chromium.jnizero;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.gradle.api.GradleException;

/** Dependency-free contract tests for source-set/native-library diagnostics. */
public final class JniZeroSourceSetValidatorSelfTest {
    public static void main(String[] args) {
        JniZeroSourceSetValidator.validate(
                ":valid",
                List.of(
                        new JniZeroSourceSetValidator.SourceSet(
                                "main", "core", List.of(Path.of("src/main/java"))),
                        new JniZeroSourceSetValidator.SourceSet(
                                "media", "media", List.of(Path.of("src/media/java")))));
        JniZeroSourceSetValidator.validateUniqueHeaders(
                ":valid", Map.of("main", List.of("Core_jni.h"), "media", List.of("Media_jni.h")));

        expectFailure(
                () -> JniZeroSourceSetValidator.validate(
                        ":bad", List.of(new JniZeroSourceSetValidator.SourceSet(
                                "main", "bad target", List.of(Path.of("src/main/java"))))),
                "nativeLibrary has invalid CMake library name");
        expectFailure(
                () -> JniZeroSourceSetValidator.validate(
                        ":bad",
                        List.of(new JniZeroSourceSetValidator.SourceSet(
                                "1invalid", "core", List.of(Path.of("src/main/java"))))),
                "Invalid JNI Zero source set name");
        expectFailure(
                () -> JniZeroSourceSetValidator.validate(
                        ":bad",
                        List.of(
                                new JniZeroSourceSetValidator.SourceSet(
                                        "main", "same", List.of(Path.of("src/main/java"))),
                                new JniZeroSourceSetValidator.SourceSet(
                                        "media", "same", List.of(Path.of("src/media/java"))))),
                "assigned to multiple JNI Zero source sets");
        expectFailure(
                () -> JniZeroSourceSetValidator.validate(
                        ":bad",
                        List.of(
                                new JniZeroSourceSetValidator.SourceSet(
                                        "main", "core", List.of(Path.of("src"))),
                                new JniZeroSourceSetValidator.SourceSet(
                                        "media", "media", List.of(Path.of("src/media/java"))))),
                "Java sources overlap");
        expectFailure(
                () -> JniZeroSourceSetValidator.validateUniqueHeaders(
                        ":bad", Map.of("main", List.of("Same_jni.h"), "media", List.of("Same_jni.h"))),
                "Duplicate JNI Zero header basename across source sets");
    }

    private static void expectFailure(Runnable action, String message) {
        try {
            action.run();
            throw new AssertionError("Expected failure containing: " + message);
        } catch (GradleException expected) {
            if (!expected.getMessage().contains(message)) {
                throw new AssertionError("Unexpected diagnostic: " + expected.getMessage());
            }
        }
    }
}
