package dev.chromium.jnizero;

import com.android.build.api.variant.AndroidComponentsExtension;
import com.android.build.api.variant.SourceDirectories;
import com.android.build.api.variant.Variant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.gradle.api.Action;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.tasks.Sync;
import org.gradle.api.tasks.TaskProvider;

/** Discovers annotated sources and wires one deterministic JVM generation task into AGP. */
public class JniZeroPlugin implements Plugin<Project> {
    @Override
    public void apply(Project project) {
        JniZeroExtension extension = project.getExtensions().create("jniZero", JniZeroExtension.class);
        extension.getJniZeroDirectory().convention(project.getRootProject().getLayout().getProjectDirectory().dir("third_party/jni_zero"));
        extension.getGoldenDirectory().convention(project.getRootProject().getLayout().getProjectDirectory().dir("testdata/jni_zero/golden"));
        AtomicBoolean configured = new AtomicBoolean();
        for (String id : new String[] {"com.android.application", "com.android.library"}) {
            project.getPluginManager().withPlugin(id, ignored -> {
                if (!configured.compareAndSet(false, true)) throw new IllegalStateException("Apply only one Android application/library plugin.");
                configure(project, extension);
            });
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void configure(Project project, JniZeroExtension extension) {
        AndroidComponentsExtension components = project.getExtensions().getByType(AndroidComponentsExtension.class);
        var agp = components.getPluginVersion();
        if (agp.getMajor() != 8 || agp.getMinor() != 13 || agp.getMicro() != 2) {
            throw new IllegalStateException("dev.chromium.jni-zero supports AGP 8.13.2; found "
                    + components.getPluginVersion()
                    + ". Re-run the native task-graph and configuration-cache contract tests before upgrading.");
        }
        TaskProvider<GenerateJniZeroTask> generate = project.getTasks().register("generateJniZero", GenerateJniZeroTask.class, task -> {
            task.setGroup("jni zero");
            task.setDescription("Discovers JNI Zero annotations and generates Java/C++ bindings using the built-in JVM engine.");
            task.getJavaSources().from(project.fileTree("src/main/java", tree -> tree.include("**/*.java")));
            task.getJavaSources().from(extension.getJniZeroDirectory().file("java/src/org/jni_zero/JniInit.java"));
            task.getJavaOutputDirectory().set(project.getLayout().getBuildDirectory().dir("generated/jniZero/main/java"));
            task.getHeaderOutputDirectory().set(project.getLayout().getBuildDirectory().dir("generated/jniZero/main/headers"));
            task.getBindingReport().set(project.getLayout().getBuildDirectory().file("reports/jniZero/bindings.json"));
        });
        TaskProvider<GenerateJniZeroTask> generateCompileFixtures = project.getTasks().register(
                "generateJniZeroCompileFixtures", GenerateJniZeroTask.class, task -> {
                    task.setGroup("verification");
                    task.setDescription("Generates JNI Zero headers used by the NDK compile-test matrix.");
                    task.getJavaSources().from(extension.getCompileTestSourceDirectory().map(directory ->
                            directory.getAsFileTree().matching(patterns -> patterns.include("**/*.java"))));
                    task.getJavaOutputDirectory().set(project.getLayout().getBuildDirectory().dir("generated/jniZero/compileFixtures/java"));
                    task.getHeaderOutputDirectory().set(project.getLayout().getBuildDirectory().dir("generated/jniZero/compileFixtures/headers"));
                    task.getBindingReport().set(project.getLayout().getBuildDirectory().file("reports/jniZero/compile-fixtures.json"));
                    task.onlyIf(ignored -> extension.getCompileTestSourceDirectory().isPresent());
                });

        Action<Variant> configureVariant = variant -> {
            SourceDirectories java = variant.getSources().getJava();
            if (java != null) java.addGeneratedSourceDirectory(generate, GenerateJniZeroTask::getJavaOutputDirectory);
            String suffix = Character.toUpperCase(variant.getName().charAt(0)) + variant.getName().substring(1);
            // AGP 8.x exposes generated Java sources publicly, but not generated native include dirs.
            // Keep this one isolated compatibility adapter so CMake never races header generation.
            project.getTasks().matching(task -> task.getName().equals("pre" + suffix + "Build"))
                    .configureEach(task -> task.dependsOn(generate));
            if ("debug".equals(variant.getName())) {
                if (java != null) {
                    java.addGeneratedSourceDirectory(
                            generateCompileFixtures, GenerateJniZeroTask::getJavaOutputDirectory);
                }
                project.getTasks().matching(task -> task.getName().equals("pre" + suffix + "Build"))
                        .configureEach(task -> task.dependsOn(generateCompileFixtures));
            }
        };
        components.onVariants(components.selector().all(), configureVariant);
        registerGoldenTasks(project, extension, generate);
    }

    private void registerGoldenTasks(Project project, JniZeroExtension extension, TaskProvider<GenerateJniZeroTask> generate) {
        TaskProvider<VerifyJniZeroGoldenTask> verify = project.getTasks().register("verifyJniZeroGolden", VerifyJniZeroGoldenTask.class, task -> {
            task.setGroup("verification");
            task.getActualJavaDirectory().set(generate.flatMap(GenerateJniZeroTask::getJavaOutputDirectory));
            task.getActualHeaderDirectory().set(generate.flatMap(GenerateJniZeroTask::getHeaderOutputDirectory));
            task.getGoldenDirectory().set(extension.getGoldenDirectory());
            task.getVerificationMarker().set(project.getLayout().getBuildDirectory().file("reports/jniZero/golden/verified.txt"));
        });
        project.getTasks().register("updateJniZeroGolden", Sync.class, task -> {
            task.setGroup("jni zero");
            task.dependsOn(generate);
            task.into(extension.getGoldenDirectory());
            task.from(generate.flatMap(GenerateJniZeroTask::getJavaOutputDirectory), spec -> spec.into("java"));
            task.from(generate.flatMap(GenerateJniZeroTask::getHeaderOutputDirectory), spec -> spec.into("headers"));
        });
        project.getTasks().named("check").configure(task -> task.dependsOn(verify));
    }
}
