package dev.chromium.jnizero;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/** Verifies that generated JNI Zero Java and header files match reviewed baselines. */
@CacheableTask
public abstract class VerifyJniZeroGoldenTask extends DefaultTask {
    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getActualJavaDirectory();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getActualHeaderDirectories();

    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getGoldenDirectory();

    @OutputFile
    public abstract RegularFileProperty getVerificationMarker();

    @TaskAction
    public void verify() throws IOException {
        Path goldenRoot = getGoldenDirectory().get().getAsFile().toPath();
        Map<String, Path> expected = collectFiles(goldenRoot);
        Map<String, Path> actual = new TreeMap<>();
        collectFiles(getActualJavaDirectory().get().getAsFile().toPath())
                .forEach((path, file) -> actual.put("java/" + path, file));
        for (java.io.File directory : getActualHeaderDirectories().getFiles()) {
            collectFiles(directory.toPath())
                    .forEach((path, file) -> {
                        Path previous = actual.put("headers/" + path, file);
                        if (previous != null) {
                            throw new IllegalStateException("Duplicate generated JNI Zero header: " + path);
                        }
                    });
        }

        TreeSet<String> missing = new TreeSet<>(expected.keySet());
        missing.removeAll(actual.keySet());
        TreeSet<String> unexpected = new TreeSet<>(actual.keySet());
        unexpected.removeAll(expected.keySet());
        if (!missing.isEmpty() || !unexpected.isEmpty()) {
            throw mismatch(
                    "file set changed; missing=" + missing + ", unexpected=" + unexpected);
        }

        for (Map.Entry<String, Path> entry : expected.entrySet()) {
            Path actualFile = actual.get(entry.getKey());
            if (Files.mismatch(entry.getValue(), actualFile) != -1L) {
                throw mismatch(
                        entry.getKey()
                                + " differs at "
                                + firstDifferentLine(entry.getValue(), actualFile));
            }
        }

        Path marker = getVerificationMarker().get().getAsFile().toPath();
        Files.createDirectories(marker.getParent());
        Files.writeString(
                marker,
                "JNI Zero golden files verified\n",
                StandardCharsets.UTF_8);
    }

    private static Map<String, Path> collectFiles(Path root) throws IOException {
        Map<String, Path> files = new TreeMap<>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile)
                    .forEach(
                            path ->
                                    files.put(
                                            root.relativize(path)
                                                    .toString()
                                                    .replace(
                                                            path.getFileSystem()
                                                                    .getSeparator(),
                                                            "/"),
                                            path));
        }
        return files;
    }

    private static String firstDifferentLine(Path expected, Path actual) throws IOException {
        java.util.List<String> expectedLines =
                Files.readAllLines(expected, StandardCharsets.UTF_8);
        java.util.List<String> actualLines =
                Files.readAllLines(actual, StandardCharsets.UTF_8);
        int sharedLength = Math.min(expectedLines.size(), actualLines.size());
        for (int index = 0; index < sharedLength; index++) {
            if (!expectedLines.get(index).equals(actualLines.get(index))) {
                return "line "
                        + (index + 1)
                        + "\nexpected: "
                        + expectedLines.get(index)
                        + "\nactual:   "
                        + actualLines.get(index);
            }
        }
        return "line "
                + (sharedLength + 1)
                + " (expected "
                + expectedLines.size()
                + " lines, actual "
                + actualLines.size()
                + " lines)";
    }

    private GradleException mismatch(String details) {
        String taskPath = getPath();
        String projectPath = taskPath.substring(0, taskPath.lastIndexOf(':'));
        String updateTask = getName().equals("verifyJniZeroRuntimeGolden")
                ? "updateJniZeroRuntimeGolden"
                : "updateJniZeroGolden";
        return new GradleException(
                "JNI Zero generated output no longer matches the reviewed golden files: "
                        + details
                        + "\nInspect the generator/API change. If intentional, run "
                        + "./gradlew " + projectPath + ':' + updateTask + " and review the diff.");
    }
}
