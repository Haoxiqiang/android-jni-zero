package dev.chromium.jnizero;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.gradle.api.GradleException;

/** Dependency-free contract tests for module/group ownership diagnostics. */
public final class JniZeroGroupValidatorSelfTest {
    public static void main(String[] args) {
        JniZeroGroupValidator.validate(
                ":valid",
                "runtime",
                List.of(
                        new JniZeroGroupValidator.Group("main", "core", List.of(Path.of("src/main/java"))),
                        new JniZeroGroupValidator.Group("media", "media", List.of(Path.of("src/media/java")))));
        JniZeroGroupValidator.validateUniqueHeaders(
                ":valid", Map.of("main", List.of("Core_jni.h"), "media", List.of("Media_jni.h")));

        expectFailure(
                () -> JniZeroGroupValidator.validate(":bad", "bad target", List.of()),
                "runtimeTarget has invalid CMake target name");
        expectFailure(
                () -> JniZeroGroupValidator.validate(
                        ":bad",
                        "runtime",
                        List.of(new JniZeroGroupValidator.Group(
                                "1invalid", "core", List.of(Path.of("src/main/java"))))),
                "Invalid JNI Zero group name");
        expectFailure(
                () -> JniZeroGroupValidator.validate(
                        ":bad",
                        "runtime",
                        List.of(
                                new JniZeroGroupValidator.Group("main", "same", List.of(Path.of("src/main/java"))),
                                new JniZeroGroupValidator.Group("media", "same", List.of(Path.of("src/media/java"))))),
                "assigned to multiple JNI Zero groups");
        expectFailure(
                () -> JniZeroGroupValidator.validate(
                        ":bad",
                        "runtime",
                        List.of(
                                new JniZeroGroupValidator.Group("main", "core", List.of(Path.of("src"))),
                                new JniZeroGroupValidator.Group("media", "media", List.of(Path.of("src/media/java"))))),
                "source roots overlap");
        expectFailure(
                () -> JniZeroGroupValidator.validateUniqueHeaders(
                        ":bad", Map.of("main", List.of("Same_jni.h"), "media", List.of("Same_jni.h"))),
                "Duplicate JNI Zero header basename across groups");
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
