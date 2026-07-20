package dev.chromium.jnizero;

import com.android.build.api.dsl.AndroidSourceSet;
import com.android.build.api.dsl.CommonExtension;
import com.android.build.api.dsl.DefaultConfig;
import com.android.build.api.dsl.LibraryDefaultConfig;
import com.android.build.api.variant.AndroidComponentsExtension;
import com.android.build.api.variant.SourceDirectories;
import com.android.build.api.variant.Variant;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.gradle.api.Action;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.tasks.Sync;
import org.gradle.api.tasks.TaskProvider;

/** Discovers module-local JNI source sets and wires deterministic JVM generation into AGP. */
public class JniZeroPlugin implements Plugin<Project> {
    @Override
    public void apply(Project project) {
        JniZeroExtension extension = project.getExtensions().create("jniZero", JniZeroExtension.class);
        extension.getJniZeroDirectory().convention(
                project.getRootProject().getLayout().getProjectDirectory().dir("third_party/jni_zero"));
        extension.getGoldenDirectory().convention(
                project.getLayout().getProjectDirectory().dir("src/test/jniZeroGolden"));
        JniZeroSourceSet main = extension.getSourceSets().getByName("main");
        main.getJavaSources().from(project.getLayout().getProjectDirectory().dir("src/main/java"));

        AtomicBoolean configured = new AtomicBoolean();
        for (String id : new String[] {"com.android.application", "com.android.library"}) {
            project.getPluginManager().withPlugin(id, ignored -> {
                if (!configured.compareAndSet(false, true)) {
                    throw new IllegalStateException("Apply only one Android application/library plugin.");
                }
                configure(project, extension, id.equals("com.android.library"));
            });
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked", "deprecation"})
    private void configure(Project project, JniZeroExtension extension, boolean library) {
        AndroidComponentsExtension components =
                project.getExtensions().getByType(AndroidComponentsExtension.class);
        var agp = components.getPluginVersion();
        if (agp.getMajor() != 8 || agp.getMinor() != 13 || agp.getMicro() != 2) {
            throw new IllegalStateException("dev.chromium.jni-zero supports AGP 8.13.2; found "
                    + components.getPluginVersion()
                    + ". Re-run the native task-graph and configuration-cache contract tests before upgrading.");
        }

        CommonExtension androidDsl = project.getExtensions().getByType(CommonExtension.class);
        TaskProvider<GenerateJniZeroTask> runtime = registerRuntimeTask(project, extension);
        TaskProvider<GenerateJniZeroTask> compileFixtures = registerCompileFixtures(project, extension);
        TaskProvider<WriteJniZeroModuleMetadataTask> metadata = project.getTasks().register(
                "writeJniZeroModuleMetadata", WriteJniZeroModuleMetadataTask.class, task -> {
                    task.setGroup("jni zero");
                    task.setDescription("Writes module-level JNI Zero CMake library mappings and diagnostics.");
                    task.getProjectPath().set(project.getPath());
                    task.getCmakeManifest().set(project.getLayout().getBuildDirectory()
                            .file("generated/jniZero/cmake/jni-zero-libraries.cmake"));
                    task.getModuleReport().set(project.getLayout().getBuildDirectory()
                            .file("reports/jniZero/module.json"));
                });
        TaskProvider<DefaultTask> lifecycle = project.getTasks().register("generateJniZero", DefaultTask.class, task -> {
            task.setGroup("jni zero");
            task.setDescription("Generates all module-local JNI Zero source sets and CMake metadata.");
            task.dependsOn(runtime, metadata);
        });

        Map<String, TaskProvider<GenerateJniZeroTask>> sourceSetTasks = new LinkedHashMap<>();
        extension.getSourceSets().all(sourceSet -> {
            TaskProvider<GenerateJniZeroTask> generate = registerSourceSetTask(project, sourceSet);
            sourceSetTasks.put(sourceSet.getName(), generate);
            lifecycle.configure(task -> task.dependsOn(generate));
            metadata.configure(task -> task.getBindingReports().from(
                    generate.flatMap(GenerateJniZeroTask::getBindingReport)));
        });

        String manifestArgument = "-DJNI_ZERO_LIBRARIES_FILE=" + project.getLayout().getBuildDirectory()
                .file("generated/jniZero/cmake/jni-zero-libraries.cmake").get().getAsFile().getAbsolutePath();
        DefaultConfig defaultConfig = (DefaultConfig) androidDsl.getDefaultConfig();
        defaultConfig.getExternalNativeBuild().getCmake().getArguments().add(manifestArgument);
        if (library) {
            ((LibraryDefaultConfig) defaultConfig)
                    .consumerProguardFile(extension.getJniZeroDirectory().file("proguard.flags"));
        }

        components.finalizeDSl(ignored -> {
            ValidatedSourceSets validated = validateSourceSets(project, extension);
            for (JniZeroSourceSet sourceSet : extension.getSourceSets()) {
                ((AndroidSourceSet) androidDsl.getSourceSets().getByName("main")).getJava()
                        .srcDirs(sourceSet.getJavaSources().getFiles().toArray());
            }
            metadata.configure(task -> {
                task.getRuntimeLibrary().set(extension.getRuntimeLibrary());
                task.getSourceSetLibraries().set(validated.libraries());
                task.getSourceSetJavaSources().set(validated.javaSources());
            });
            registerGoldenTasks(project, extension, sourceSetTasks, runtime);
        });

        Action<Variant> configureVariant = variant -> {
            SourceDirectories java = variant.getSources().getJava();
            if (java != null) {
                for (TaskProvider<GenerateJniZeroTask> generate : sourceSetTasks.values()) {
                    java.addGeneratedSourceDirectory(generate, GenerateJniZeroTask::getJavaOutputDirectory);
                }
            }
            String suffix = capitalize(variant.getName());
            // AGP 8.x exposes generated Java sources publicly, but not generated native include dirs.
            // Keep this isolated compatibility adapter so direct CMake tasks cannot race generation.
            project.getTasks().matching(task -> task.getName().equals("pre" + suffix + "Build"))
                    .configureEach(task -> task.dependsOn(lifecycle));
            if ("debug".equals(variant.getName())
                    && extension.getCompileTestSourceDirectory().isPresent()) {
                if (java != null) {
                    java.addGeneratedSourceDirectory(
                            compileFixtures, GenerateJniZeroTask::getJavaOutputDirectory);
                }
                project.getTasks().matching(task -> task.getName().equals("pre" + suffix + "Build"))
                        .configureEach(task -> task.dependsOn(compileFixtures));
            }
        };
        components.onVariants(components.selector().all(), configureVariant);
    }

    private TaskProvider<GenerateJniZeroTask> registerSourceSetTask(
            Project project, JniZeroSourceSet sourceSet) {
        String taskName = "generate" + capitalize(sourceSet.getName()) + "JniZero";
        return project.getTasks().register(taskName, GenerateJniZeroTask.class, task -> {
            task.setGroup("jni zero");
            task.setDescription("Generates JNI Zero bindings for source set '" + sourceSet.getName() + "'.");
            task.getJavaSources().from(sourceSet.getJavaSources().getAsFileTree()
                    .matching(patterns -> patterns.include("**/*.java")));
            task.getJavaOutputDirectory().set(project.getLayout().getBuildDirectory()
                    .dir("generated/jniZero/sourceSets/" + sourceSet.getName() + "/java"));
            task.getHeaderOutputDirectory().set(project.getLayout().getBuildDirectory()
                    .dir("generated/jniZero/sourceSets/" + sourceSet.getName() + "/headers"));
            task.getBindingReport().set(project.getLayout().getBuildDirectory()
                    .file("reports/jniZero/sourceSets/" + sourceSet.getName() + ".json"));
        });
    }

    private TaskProvider<GenerateJniZeroTask> registerRuntimeTask(
            Project project, JniZeroExtension extension) {
        return project.getTasks().register("generateJniZeroRuntime", GenerateJniZeroTask.class, task -> {
            task.setGroup("jni zero");
            task.setDescription("Generates the module-local JniInit runtime header.");
            task.getJavaSources().from(extension.getJniZeroDirectory()
                    .file("java/src/org/jni_zero/JniInit.java"));
            task.getJavaOutputDirectory().set(project.getLayout().getBuildDirectory()
                    .dir("generated/jniZero/runtime/java"));
            task.getHeaderOutputDirectory().set(project.getLayout().getBuildDirectory()
                    .dir("generated/jniZero/runtime/headers"));
            task.getBindingReport().set(project.getLayout().getBuildDirectory()
                    .file("reports/jniZero/runtime.json"));
        });
    }

    private TaskProvider<GenerateJniZeroTask> registerCompileFixtures(
            Project project, JniZeroExtension extension) {
        return project.getTasks().register(
                "generateJniZeroCompileFixtures", GenerateJniZeroTask.class, task -> {
                    task.setGroup("verification");
                    task.setDescription("Generates JNI Zero headers used by the NDK compile-test matrix.");
                    task.getJavaSources().from(extension.getCompileTestSourceDirectory()
                            .orElse(project.getLayout().getProjectDirectory().dir("src/test/jniZeroCompileFixtures"))
                            .map(directory -> directory.getAsFileTree()
                                    .matching(patterns -> patterns.include("**/*.java"))));
                    task.getJavaOutputDirectory().set(project.getLayout().getBuildDirectory()
                            .dir("generated/jniZero/compileFixtures/java"));
                    task.getHeaderOutputDirectory().set(project.getLayout().getBuildDirectory()
                            .dir("generated/jniZero/compileFixtures/headers"));
                    task.getBindingReport().set(project.getLayout().getBuildDirectory()
                            .file("reports/jniZero/compile-fixtures.json"));
                });
    }

    private ValidatedSourceSets validateSourceSets(Project project, JniZeroExtension extension) {
        Map<String, String> libraries = new LinkedHashMap<>();
        Map<String, String> javaSources = new LinkedHashMap<>();
        List<JniZeroSourceSetValidator.SourceSet> sourceSets = new ArrayList<>();
        for (JniZeroSourceSet sourceSet : extension.getSourceSets()) {
            if (!sourceSet.getNativeLibrary().isPresent()) {
                String usage = "main".equals(sourceSet.getName())
                        ? "jniZero.nativeLibrary(\"<cmake-library>\")"
                        : "jniZero.sourceSet(\"" + sourceSet.getName()
                                + "\") { nativeLibrary(\"<cmake-library>\") }";
                throw new GradleException(usage + " is required in " + project.getPath());
            }
            String library = sourceSet.getNativeLibrary().get();
            libraries.put(sourceSet.getName(), library);
            List<String> sourcePaths = new ArrayList<>();
            List<Path> validationRoots = new ArrayList<>();
            for (File javaSource : sourceSet.getJavaSources().getFiles()) {
                Path root = javaSource.toPath().toAbsolutePath().normalize();
                validationRoots.add(root);
                sourcePaths.add(project.relativePath(javaSource).replace(File.separatorChar, '/'));
            }
            sourcePaths.sort(String::compareTo);
            javaSources.put(sourceSet.getName(), String.join("\n", sourcePaths));
            sourceSets.add(new JniZeroSourceSetValidator.SourceSet(
                    sourceSet.getName(), library, validationRoots));
        }
        JniZeroSourceSetValidator.validate(
                project.getPath(), extension.getRuntimeLibrary().get(), sourceSets);
        return new ValidatedSourceSets(libraries, javaSources);
    }

    private void registerGoldenTasks(
            Project project,
            JniZeroExtension extension,
            Map<String, TaskProvider<GenerateJniZeroTask>> sourceSetTasks,
            TaskProvider<GenerateJniZeroTask> runtime) {
        TaskProvider<DefaultTask> verify = project.getTasks().register(
                "verifyJniZeroGolden", DefaultTask.class, task -> {
                    task.setGroup("verification");
                    task.setDescription("Verifies all module-local JNI Zero golden outputs.");
                });
        TaskProvider<Sync> update = project.getTasks().register("updateJniZeroGolden", Sync.class, task -> {
            task.setGroup("jni zero");
            task.into(extension.getGoldenDirectory());
        });
        for (Map.Entry<String, TaskProvider<GenerateJniZeroTask>> entry : sourceSetTasks.entrySet()) {
            String name = entry.getKey();
            TaskProvider<GenerateJniZeroTask> generate = entry.getValue();
            TaskProvider<VerifyJniZeroGoldenTask> sourceSetVerify = project.getTasks().register(
                    "verify" + capitalize(name) + "JniZeroGolden",
                    VerifyJniZeroGoldenTask.class,
                    task -> {
                        task.setGroup("verification");
                        task.getActualJavaDirectory().set(
                                generate.flatMap(GenerateJniZeroTask::getJavaOutputDirectory));
                        task.getActualHeaderDirectories().from(
                                generate.flatMap(GenerateJniZeroTask::getHeaderOutputDirectory));
                        task.getGoldenDirectory().set(extension.getGoldenDirectory().dir(name));
                        task.getVerificationMarker().set(project.getLayout().getBuildDirectory()
                                .file("reports/jniZero/golden/" + name + ".verified.txt"));
                    });
            verify.configure(task -> task.dependsOn(sourceSetVerify));
            update.configure(task -> {
                task.dependsOn(generate);
                task.from(generate.flatMap(GenerateJniZeroTask::getJavaOutputDirectory),
                        spec -> spec.into(name + "/java"));
                task.from(generate.flatMap(GenerateJniZeroTask::getHeaderOutputDirectory),
                        spec -> spec.into(name + "/headers"));
            });
        }
        TaskProvider<VerifyJniZeroGoldenTask> runtimeVerify = project.getTasks().register(
                "verifyJniZeroRuntimeGolden", VerifyJniZeroGoldenTask.class,
                task -> {
                    task.setGroup("verification");
                    task.getActualJavaDirectory().set(
                            runtime.flatMap(GenerateJniZeroTask::getJavaOutputDirectory));
                    task.getActualHeaderDirectories().from(
                            runtime.flatMap(GenerateJniZeroTask::getHeaderOutputDirectory));
                    task.getGoldenDirectory().set(extension.getGoldenDirectory().dir("runtime"));
                    task.getVerificationMarker().set(project.getLayout().getBuildDirectory()
                            .file("reports/jniZero/golden/runtime.verified.txt"));
                });
        verify.configure(task -> task.dependsOn(runtimeVerify));
        update.configure(task -> {
            task.dependsOn(runtime);
            task.from(runtime.flatMap(GenerateJniZeroTask::getJavaOutputDirectory),
                    spec -> spec.into("runtime/java"));
            task.from(runtime.flatMap(GenerateJniZeroTask::getHeaderOutputDirectory),
                    spec -> spec.into("runtime/headers"));
        });
        project.getTasks().named("check").configure(task -> task.dependsOn(verify));
    }

    private static String capitalize(String value) {
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private record ValidatedSourceSets(Map<String, String> libraries, Map<String, String> javaSources) {}
}
