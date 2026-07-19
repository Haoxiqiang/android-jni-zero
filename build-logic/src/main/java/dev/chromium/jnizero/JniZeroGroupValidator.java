package dev.chromium.jnizero;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;

/** Deterministic validation for module-local source-root and native-target ownership. */
final class JniZeroGroupValidator {
    private static final Pattern GROUP_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_-]*");
    private static final Pattern TARGET_NAME = Pattern.compile("[A-Za-z0-9_.+:-]+");

    private JniZeroGroupValidator() {}

    static void validate(String projectPath, String runtimeTarget, List<Group> groups) {
        validateTarget("runtimeTarget", runtimeTarget);
        Set<String> targets = new TreeSet<>();
        Map<Path, String> roots = new TreeMap<>();
        for (Group group : groups) {
            if (!GROUP_NAME.matcher(group.name()).matches()) {
                throw new GradleException("Invalid JNI Zero group name '" + group.name()
                        + "'; use letters, digits, '_' or '-' and start with a letter.");
            }
            validateTarget("groups." + group.name() + ".nativeTarget", group.target());
            if (!targets.add(group.target())) {
                throw new GradleException("CMake target '" + group.target()
                        + "' is assigned to multiple JNI Zero groups in " + projectPath
                        + "; merge their sourceRoots into one group.");
            }
            for (Path root : group.roots()) {
                Path normalized = root.toAbsolutePath().normalize();
                for (Map.Entry<Path, String> existing : roots.entrySet()) {
                    if (normalized.startsWith(existing.getKey())
                            || existing.getKey().startsWith(normalized)) {
                        throw new GradleException("JNI Zero source roots overlap in " + projectPath
                                + ": group '" + existing.getValue() + "' uses " + existing.getKey()
                                + " and group '" + group.name() + "' uses " + normalized);
                    }
                }
                roots.put(normalized, group.name());
            }
        }
    }

    static void validateUniqueHeaders(String projectPath, Map<String, List<String>> headersByGroup) {
        Map<String, String> owners = new TreeMap<>();
        for (Map.Entry<String, List<String>> group : new TreeMap<>(headersByGroup).entrySet()) {
            for (String header : group.getValue()) {
                String previous = owners.putIfAbsent(header, group.getKey());
                if (previous != null) {
                    throw new GradleException("Duplicate JNI Zero header basename across groups in "
                            + projectPath + ": " + header + " belongs to both '"
                            + previous + "' and '" + group.getKey() + "'");
                }
            }
        }
    }

    private static void validateTarget(String property, String target) {
        if (target == null || !TARGET_NAME.matcher(target).matches()) {
            throw new GradleException("jniZero." + property + " has invalid CMake target name: " + target);
        }
    }

    record Group(String name, String target, List<Path> roots) {}
}
