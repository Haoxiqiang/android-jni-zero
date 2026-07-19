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
import org.gradle.api.tasks.InputFile;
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
import java.util.List;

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

    @InputFile
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract RegularFileProperty getBindingsFile();

    @Input
    public abstract Property<String> getPythonExecutable();

    @Input
    public abstract Property<String> getIncludePathPrefix();

    @OutputDirectory
    public abstract DirectoryProperty getJavaOutputDirectory();

    @OutputDirectory
    public abstract DirectoryProperty getHeaderOutputDirectory();

    @OutputFile
    public abstract RegularFileProperty getGeneratedSrcJar();

    @TaskAction
    public void generate() {
        List<JniZeroBindings.Binding> bindings =
                JniZeroBindings.parse(getBindingsFile().get().getAsFile());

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
        if (bindings.get(0).getAllowPrivateCalledByNatives()) {
            arguments.add("--allow-private-called-by-natives");
        }
        for (JniZeroBindings.Binding binding : bindings) {
            arguments.add("--input-file=" + binding.getJavaSource().getAbsolutePath());
            arguments.add(
                    "--shared-header-name="
                            + binding.getHeaderBasename()
                            + "_shared_jni.h");
            arguments.add(
                    "--unshared-header-name="
                            + binding.getHeaderBasename()
                            + "_jni.h");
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
