package dev.chromium.jnizero;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ArchiveOperations;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.process.ExecOperations;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.inject.Inject;

@CacheableTask
public abstract class GenerateJniZeroTask extends DefaultTask {
    private final ExecOperations execOperations;
    private final FileSystemOperations fileSystemOperations;
    private final ArchiveOperations archiveOperations;

    @Inject
    public GenerateJniZeroTask(
            ExecOperations execOperations,
            FileSystemOperations fileSystemOperations,
            ArchiveOperations archiveOperations) {
        this.execOperations = execOperations;
        this.fileSystemOperations = fileSystemOperations;
        this.archiveOperations = archiveOperations;
    }

    @Internal
    public abstract DirectoryProperty getJniZeroDirectory();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getGeneratorSources();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getJavaSources();

    @Input
    public abstract Property<String> getPythonExecutable();

    @Input
    public abstract Property<String> getIncludePathPrefix();

    @Input
    public abstract Property<Boolean> getAllowPrivateCalledByNatives();

    @OutputDirectory
    public abstract DirectoryProperty getJavaOutputDirectory();

    @OutputDirectory
    public abstract DirectoryProperty getHeaderOutputDirectory();

    @OutputFile
    public abstract RegularFileProperty getGeneratedSrcJar();

    @TaskAction
    public void generate() {
        List<File> inputs = new ArrayList<>(getJavaSources().getFiles());
        inputs.sort((left, right) -> left.getAbsolutePath().compareTo(right.getAbsolutePath()));
        if (inputs.isEmpty()) {
            throw new IllegalArgumentException(
                    "No JNI Zero Java sources configured. "
                            + "Add files with jniZero.javaSources.from(...).");
        }

        List<String> headerNames = new ArrayList<>();
        Set<String> uniqueNames = new HashSet<>();
        for (File source : inputs) {
            if (!source.isFile() || !source.getName().endsWith(".java")) {
                throw new IllegalArgumentException(
                        "JNI Zero input must be a .java file: " + source);
            }
            String name =
                    source.getName().substring(0, source.getName().length() - ".java".length())
                            .replace("$", "__");
            if (!uniqueNames.add(name)) {
                throw new IllegalArgumentException(
                        "JNI Zero inputs must have unique Java file names; duplicate: " + name);
            }
            headerNames.add(name);
        }

        File jniZeroDir = getJniZeroDirectory().get().getAsFile();
        File script = new File(jniZeroDir, "jni_zero.py");
        if (!script.isFile()) {
            throw new IllegalArgumentException(
                    "JNI Zero generator not found at "
                            + script
                            + ". Check jniZeroDirectory.");
        }

        File javaOutput = getJavaOutputDirectory().get().getAsFile();
        File headerOutput = getHeaderOutputDirectory().get().getAsFile();
        File srcJar = getGeneratedSrcJar().get().getAsFile();
        fileSystemOperations.delete(
                spec -> spec.delete(javaOutput, headerOutput, srcJar));
        javaOutput.mkdirs();
        headerOutput.mkdirs();
        srcJar.getParentFile().mkdirs();

        List<String> arguments = new ArrayList<>();
        arguments.add(getPythonExecutable().get());
        arguments.add(script.getAbsolutePath());
        arguments.add("from-source");
        arguments.add("--output-dir=" + headerOutput.getAbsolutePath());
        arguments.add("--srcjar-path=" + srcJar.getAbsolutePath());
        arguments.add("--include-path-prefix=" + getIncludePathPrefix().get());
        arguments.add("--per-file-natives");
        arguments.add("--use-std-primitive-types");
        arguments.add("--enable-definition-macros");
        if (getAllowPrivateCalledByNatives().get()) {
            arguments.add("--allow-private-called-by-natives");
        }
        for (int i = 0; i < inputs.size(); i++) {
            arguments.add("--input-file=" + inputs.get(i).getAbsolutePath());
            arguments.add("--shared-header-name=" + headerNames.get(i) + "_shared_jni.h");
            arguments.add("--unshared-header-name=" + headerNames.get(i) + "_jni.h");
        }

        execOperations.exec(
                spec -> {
                    spec.commandLine(arguments);
                    spec.setWorkingDir(jniZeroDir);
                    spec.environment("PYTHONDONTWRITEBYTECODE", "1");
                });
        fileSystemOperations.copy(
                spec -> {
                    spec.from(archiveOperations.zipTree(srcJar));
                    spec.into(javaOutput);
                });
    }
}
