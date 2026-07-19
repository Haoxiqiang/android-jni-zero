package dev.chromium.jnizero;

import org.gradle.api.GradleException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Parses the project-local JNI binding manifest shared by Gradle and CMake. */
final class JniZeroBindings {
    private static final Pattern IDENTIFIER =
            Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private JniZeroBindings() {}

    static List<Binding> parse(File manifestFile) {
        if (!manifestFile.isFile()) {
            throw new GradleException("JNI Zero binding manifest not found: " + manifestFile);
        }

        List<String> lines;
        try {
            lines = Files.readAllLines(manifestFile.toPath(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new GradleException(
                    "Could not read JNI Zero binding manifest: " + manifestFile, exception);
        }
        return parse(manifestFile, lines);
    }

    static List<Binding> parse(File manifestFile, String contents) {
        return parse(manifestFile, contents.lines().toList());
    }

    private static List<Binding> parse(File manifestFile, List<String> lines) {
        Path manifestDirectory = manifestFile.toPath().toAbsolutePath().normalize().getParent();
        List<Binding> bindings = new ArrayList<>();
        Set<Path> javaSources = new HashSet<>();
        Set<String> headerBasenames = new HashSet<>();
        Boolean allowPrivateCalledByNatives = null;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }

            String[] fields = line.split("\\|", -1);
            if (fields.length != 4) {
                throw invalid(
                        manifestFile,
                        index,
                        "expected 4 pipe-separated fields, found " + fields.length);
            }
            for (int fieldIndex = 0; fieldIndex < fields.length; fieldIndex++) {
                fields[fieldIndex] = fields[fieldIndex].trim();
                if (fields[fieldIndex].isEmpty()) {
                    throw invalid(
                            manifestFile, index, "field " + (fieldIndex + 1) + " is empty");
                }
            }

            Path relativeSource = Path.of(fields[0]);
            if (relativeSource.isAbsolute()) {
                throw invalid(manifestFile, index, "java_source must be relative");
            }
            Path javaSource = manifestDirectory.resolve(relativeSource).normalize();
            if (!javaSource.startsWith(manifestDirectory)) {
                throw invalid(
                        manifestFile, index, "java_source must stay inside the repository");
            }
            if (!javaSource.getFileName().toString().endsWith(".java")) {
                throw invalid(manifestFile, index, "java_source must end with .java");
            }
            if (!Files.isRegularFile(javaSource)) {
                throw invalid(
                        manifestFile, index, "java_source does not exist: " + fields[0]);
            }
            if (!IDENTIFIER.matcher(fields[1]).matches()) {
                throw invalid(manifestFile, index, "invalid header_basename: " + fields[1]);
            }
            if (!IDENTIFIER.matcher(fields[2]).matches()) {
                throw invalid(manifestFile, index, "invalid native_target: " + fields[2]);
            }

            boolean allowPrivate;
            if ("true".equals(fields[3])) {
                allowPrivate = true;
            } else if ("false".equals(fields[3])) {
                allowPrivate = false;
            } else {
                throw invalid(
                        manifestFile,
                        index,
                        "allow_private_called_by_natives must be true or false");
            }
            if (allowPrivateCalledByNatives != null
                    && allowPrivateCalledByNatives != allowPrivate) {
                throw invalid(
                        manifestFile,
                        index,
                        "all bindings must currently use the same "
                                + "allow_private_called_by_natives value");
            }
            allowPrivateCalledByNatives = allowPrivate;

            if (!javaSources.add(javaSource)) {
                throw invalid(manifestFile, index, "duplicate java_source: " + fields[0]);
            }
            if (!headerBasenames.add(fields[1])) {
                throw invalid(
                        manifestFile, index, "duplicate header_basename: " + fields[1]);
            }
            bindings.add(
                    new Binding(
                            javaSource.toFile(),
                            fields[0],
                            fields[1],
                            fields[2],
                            allowPrivate));
        }

        if (bindings.isEmpty()) {
            throw new GradleException(
                    "JNI Zero binding manifest contains no bindings: " + manifestFile);
        }
        return List.copyOf(bindings);
    }

    static List<File> javaSourceFiles(File manifestFile) {
        return parse(manifestFile).stream().map(Binding::getJavaSource).toList();
    }

    static List<File> javaSourceFiles(File manifestFile, String contents) {
        return parse(manifestFile, contents).stream()
                .map(Binding::getJavaSource)
                .toList();
    }

    private static GradleException invalid(File manifestFile, int lineIndex, String message) {
        return new GradleException(
                manifestFile + ":" + (lineIndex + 1) + ": " + message);
    }

    static final class Binding {
        private final File javaSource;
        private final String sourcePath;
        private final String headerBasename;
        private final String nativeTarget;
        private final boolean allowPrivateCalledByNatives;

        Binding(
                File javaSource,
                String sourcePath,
                String headerBasename,
                String nativeTarget,
                boolean allowPrivateCalledByNatives) {
            this.javaSource = javaSource;
            this.sourcePath = sourcePath;
            this.headerBasename = headerBasename;
            this.nativeTarget = nativeTarget;
            this.allowPrivateCalledByNatives = allowPrivateCalledByNatives;
        }

        File getJavaSource() {
            return javaSource;
        }

        String getSourcePath() {
            return sourcePath;
        }

        String getHeaderBasename() {
            return headerBasename;
        }

        String getNativeTarget() {
            return nativeTarget;
        }

        boolean getAllowPrivateCalledByNatives() {
            return allowPrivateCalledByNatives;
        }
    }
}
