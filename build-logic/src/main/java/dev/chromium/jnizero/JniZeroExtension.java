package dev.chromium.jnizero;

import javax.inject.Inject;
import org.gradle.api.Action;
import org.gradle.api.NamedDomainObjectContainer;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;

/** Developer-facing JNI Zero configuration with a one-line default source set. */
public class JniZeroExtension {
    private final DirectoryProperty jniZeroDirectory;
    private final DirectoryProperty goldenDirectory;
    private final DirectoryProperty compileTestSourceDirectory;
    private final Property<String> runtimeLibrary;
    private final NamedDomainObjectContainer<JniZeroSourceSet> sourceSets;
    private final JniZeroSourceSet main;

    @Inject
    public JniZeroExtension(ObjectFactory objects) {
        jniZeroDirectory = objects.directoryProperty();
        goldenDirectory = objects.directoryProperty();
        compileTestSourceDirectory = objects.directoryProperty();
        runtimeLibrary = objects.property(String.class);
        runtimeLibrary.convention("jni_zero_runtime");
        sourceSets = objects.domainObjectContainer(
                JniZeroSourceSet.class,
                name -> objects.newInstance(JniZeroSourceSet.class, name));
        main = sourceSets.maybeCreate("main");
    }

    public DirectoryProperty getJniZeroDirectory() { return jniZeroDirectory; }
    public DirectoryProperty getGoldenDirectory() { return goldenDirectory; }
    public DirectoryProperty getCompileTestSourceDirectory() { return compileTestSourceDirectory; }
    /** The CMake library that compiles bindings discovered under src/main/java. */
    public Property<String> getNativeLibrary() { return main.getNativeLibrary(); }

    public void nativeLibrary(String cmakeLibrary) { main.nativeLibrary(cmakeLibrary); }

    /** The CMake library that compiles the vendored JNI Zero runtime sources. */
    public Property<String> getRuntimeLibrary() { return runtimeLibrary; }

    public void runtimeLibrary(String cmakeLibrary) { runtimeLibrary.set(cmakeLibrary); }

    public NamedDomainObjectContainer<JniZeroSourceSet> getSourceSets() { return sourceSets; }

    /** Adds or configures an additional Java source set and its CMake library. */
    public void sourceSet(String name, Action<? super JniZeroSourceSet> action) {
        action.execute(sourceSets.maybeCreate(name));
    }
}
