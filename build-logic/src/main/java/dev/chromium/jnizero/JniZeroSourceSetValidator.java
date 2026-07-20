package dev.chromium.jnizero;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;

/** Deterministic validation for Java-source and native-library ownership. */
final class JniZeroSourceSetValidator {
    private static final Pattern SOURCE_SET_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_-]*");
    private static final Pattern LIBRARY_NAME = Pattern.compile("[A-Za-z0-9_.+:-]+");

    private JniZeroSourceSetValidator() {}

    static void validate(String projectPath, String runtimeLibrary, List<SourceSet> sourceSets) {
        validateLibrary("runtimeLibrary", runtimeLibrary);
        Set<String> libraries = new TreeSet<>();
        Map<Path, String> roots = new TreeMap<>();
        for (SourceSet sourceSet : sourceSets) {
            if (!SOURCE_SET_NAME.matcher(sourceSet.name()).matches()) {
                throw new GradleException("Invalid JNI Zero source set name '" + sourceSet.name()
                        + "'; use letters, digits, '_' or '-' and start with a letter.");
            }
            validateLibrary("sourceSet(\"" + sourceSet.name() + "\").nativeLibrary", sourceSet.library());
            if (!libraries.add(sourceSet.library())) {
                throw new GradleException("CMake library '" + sourceSet.library()
                        + "' is assigned to multiple JNI Zero source sets in " + projectPath
                        + "; put their paths in one javaSources(...) call.");
            }
            for (Path root : sourceSet.roots()) {
                Path normalized = root.toAbsolutePath().normalize();
                for (Map.Entry<Path, String> existing : roots.entrySet()) {
                    if (normalized.startsWith(existing.getKey())
                            || existing.getKey().startsWith(normalized)) {
                        throw new GradleException("JNI Zero Java sources overlap in " + projectPath
                                + ": source set '" + existing.getValue() + "' uses " + existing.getKey()
                                + " and source set '" + sourceSet.name() + "' uses " + normalized);
                    }
                }
                roots.put(normalized, sourceSet.name());
            }
        }
    }

    static void validateUniqueHeaders(String projectPath, Map<String, List<String>> headersBySourceSet) {
        Map<String, String> owners = new TreeMap<>();
        for (Map.Entry<String, List<String>> sourceSet : new TreeMap<>(headersBySourceSet).entrySet()) {
            for (String header : sourceSet.getValue()) {
                String previous = owners.putIfAbsent(header, sourceSet.getKey());
                if (previous != null) {
                    throw new GradleException("Duplicate JNI Zero header basename across source sets in "
                            + projectPath + ": " + header + " belongs to both '"
                            + previous + "' and '" + sourceSet.getKey() + "'");
                }
            }
        }
    }

    private static void validateLibrary(String property, String library) {
        if (library == null || !LIBRARY_NAME.matcher(library).matches()) {
            throw new GradleException("jniZero." + property + " has invalid CMake library name: " + library);
        }
    }

    record SourceSet(String name, String library, List<Path> roots) {}
}
