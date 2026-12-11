package dev.chromium.jnizero;

import dev.chromium.jnizero.codegen.JniZeroCodegen;
import java.io.IOException;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/** Runs the built-in JVM generator in-process. No Python executable or subprocess is involved. */
@CacheableTask
public abstract class GenerateJniZeroTask extends DefaultTask {
    public GenerateJniZeroTask() {
        getRuntime().convention(false);
    }

    @Input
    public abstract Property<Boolean> getRuntime();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getJavaSources();

    @OutputDirectory
    public abstract DirectoryProperty getJavaOutputDirectory();

    @OutputDirectory
    public abstract DirectoryProperty getHeaderOutputDirectory();

    @OutputFile
    public abstract RegularFileProperty getBindingReport();

    @TaskAction
    public void generate() throws IOException {
        JniZeroCodegen.generate(
                new JniZeroCodegen.Request(
                        getJavaSources().getFiles().stream().map(file -> file.toPath()).toList(),
                        getJavaOutputDirectory().get().getAsFile().toPath(),
                        getHeaderOutputDirectory().get().getAsFile().toPath(),
                        getBindingReport().get().getAsFile().toPath(),
                        getRuntime().get()));
    }
}
