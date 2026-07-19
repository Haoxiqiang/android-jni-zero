package dev.chromium.jnizero;

import com.android.build.api.variant.AndroidComponentsExtension;
import com.android.build.api.variant.SourceDirectories;
import com.android.build.api.variant.Variant;
import org.gradle.api.Action;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.tasks.Sync;
import org.gradle.api.tasks.TaskProvider;

import java.util.concurrent.atomic.AtomicBoolean;

/** Wires per-variant JNI Zero proxy generation into AGP's public Sources API. */
public class JniZeroPlugin implements Plugin<Project> {
    @Override
    public void apply(Project project) {
        JniZeroExtension extension =
                project.getExtensions().create("jniZero", JniZeroExtension.class);
        extension.getJniZeroDirectory()
                .convention(
                        project.getRootProject()
                                .getLayout()
                                .getProjectDirectory()
                                .dir("third_party/jni_zero"));
        extension.getBindingsFile()
                .convention(
                        project.getRootProject()
                                .getLayout()
                                .getProjectDirectory()
                                .file("jni-zero-bindings.txt"));
        extension.getGoldenDirectory()
                .convention(
                        project.getRootProject()
                                .getLayout()
                                .getProjectDirectory()
                                .dir("testdata/jni_zero/golden"));
        AtomicBoolean configured = new AtomicBoolean();

        for (String androidPluginId :
                new String[] {"com.android.application", "com.android.library"}) {
            project.getPluginManager()
                    .withPlugin(
                            androidPluginId,
                            ignored -> {
                                if (!configured.compareAndSet(false, true)) {
                                    throw new IllegalStateException(
                                            "Apply only one Android application/library plugin.");
                                }
                                configureAndroidVariants(project, extension);
                            });
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void configureAndroidVariants(Project project, JniZeroExtension extension) {
        AndroidComponentsExtension androidComponents =
                project.getExtensions().getByType(AndroidComponentsExtension.class);

        Action<Variant> configureVariant =
                variant -> {
                    String variantName = variant.getName();
                    String taskSuffix =
                            Character.toUpperCase(variantName.charAt(0))
                                    + variantName.substring(1);
                    TaskProvider<GenerateJniZeroTask> taskProvider =
                            project.getTasks()
                                    .register(
                                            "generate" + taskSuffix + "JniZero",
                                            GenerateJniZeroTask.class,
                                            task -> {
                                                task.setGroup("jni zero");
                                                task.setDescription(
                                                        "Generates JNI Zero bindings for the "
                                                                + variantName
                                                                + " variant.");
                                                task.getJniZeroDirectory()
                                                        .set(extension.getJniZeroDirectory());
                                                task.getGeneratorSources()
                                                        .from(
                                                                extension
                                                                        .getJniZeroDirectory()
                                                                        .map(
                                                                                jniZeroDirectory ->
                                                                                        jniZeroDirectory
                                                                                                .getAsFileTree()
                                                                                                .matching(
                                                                                                        patterns ->
                                                                                                                patterns
                                                                                                                        .include(
                                                                                                                                "*.py",
                                                                                                                                "codegen/*.py"))));
                                                task.getBindingsFile()
                                                        .set(extension.getBindingsFile());
                                                String bindingsContents =
                                                        project.getProviders()
                                                                .fileContents(
                                                                        extension
                                                                                .getBindingsFile())
                                                                .getAsText()
                                                                .get();
                                                task.getJavaSources()
                                                        .from(
                                                                JniZeroBindings.javaSourceFiles(
                                                                        extension
                                                                                .getBindingsFile()
                                                                                .get()
                                                                                .getAsFile(),
                                                                        bindingsContents));
                                                task.getPythonExecutable()
                                                        .set(extension.getPythonExecutable());
                                                task.getIncludePathPrefix()
                                                        .set(extension.getIncludePathPrefix());
                                                task.getJavaOutputDirectory()
                                                        .set(
                                                                project.getLayout()
                                                                        .getBuildDirectory()
                                                                        .dir(
                                                                                "generated/jniZero/"
                                                                                        + variantName
                                                                                        + "/java"));
                                                task.getHeaderOutputDirectory()
                                                        .set(
                                                                project.getLayout()
                                                                        .getBuildDirectory()
                                                                        .dir(
                                                                                "generated/jniZero/"
                                                                                        + variantName
                                                                                        + "/headers"));
                                                task.getGeneratedSrcJar()
                                                        .set(
                                                                project.getLayout()
                                                                        .getBuildDirectory()
                                                                        .file(
                                                                                "generated/jniZero/"
                                                                                        + variantName
                                                                                        + "/bindings.srcjar"));
                                            });

                    SourceDirectories javaSources = variant.getSources().getJava();
                    if (javaSources != null) {
                        javaSources.addGeneratedSourceDirectory(
                                taskProvider, GenerateJniZeroTask::getJavaOutputDirectory);
                    }
                    if ("debug".equals(variantName)) {
                        registerGoldenTasks(project, extension, taskProvider);
                    }
                };
        androidComponents.onVariants(androidComponents.selector().all(), configureVariant);
    }

    private void registerGoldenTasks(
            Project project,
            JniZeroExtension extension,
            TaskProvider<GenerateJniZeroTask> generateTask) {
        TaskProvider<VerifyJniZeroGoldenTask> verifyTask =
                project.getTasks()
                        .register(
                                "verifyJniZeroGolden",
                                VerifyJniZeroGoldenTask.class,
                                task -> {
                                    task.setGroup("verification");
                                    task.setDescription(
                                            "Verifies generated JNI Zero sources against "
                                                    + "reviewed golden files.");
                                    task.getActualJavaDirectory()
                                            .set(
                                                    generateTask.flatMap(
                                                            GenerateJniZeroTask
                                                                    ::getJavaOutputDirectory));
                                    task.getActualHeaderDirectory()
                                            .set(
                                                    generateTask.flatMap(
                                                            GenerateJniZeroTask
                                                                    ::getHeaderOutputDirectory));
                                    task.getGoldenDirectory()
                                            .set(extension.getGoldenDirectory());
                                    task.getVerificationMarker()
                                            .set(
                                                    project.getLayout()
                                                            .getBuildDirectory()
                                                            .file(
                                                                    "reports/jniZero/golden/"
                                                                            + "verified.txt"));
                                });

        project.getTasks()
                .register(
                        "updateJniZeroGolden",
                        Sync.class,
                        task -> {
                            task.setGroup("jni zero");
                            task.setDescription(
                                    "Overwrites JNI Zero golden files with current generated "
                                            + "outputs.");
                            task.dependsOn(generateTask);
                            task.into(extension.getGoldenDirectory());
                            task.from(
                                    generateTask.flatMap(
                                            GenerateJniZeroTask::getJavaOutputDirectory),
                                    spec -> spec.into("java"));
                            task.from(
                                    generateTask.flatMap(
                                            GenerateJniZeroTask::getHeaderOutputDirectory),
                                    spec -> spec.into("headers"));
                        });

        project.getTasks().named("check").configure(task -> task.dependsOn(verifyTask));
    }
}
