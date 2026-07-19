package dev.chromium.jnizero;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;

import javax.inject.Inject;

/** Declarative inputs for JNI Zero source generation. */
public class JniZeroExtension {
    private final DirectoryProperty jniZeroDirectory;
    private final DirectoryProperty goldenDirectory;
    private final RegularFileProperty bindingsFile;
    private final Property<String> pythonExecutable;
    private final Property<String> includePathPrefix;

    @Inject
    public JniZeroExtension(ObjectFactory objects) {
        jniZeroDirectory = objects.directoryProperty();
        goldenDirectory = objects.directoryProperty();
        bindingsFile = objects.fileProperty();
        pythonExecutable = objects.property(String.class).convention("python3");
        includePathPrefix =
                objects.property(String.class).convention("third_party/jni_zero/");
    }

    public DirectoryProperty getJniZeroDirectory() {
        return jniZeroDirectory;
    }

    public RegularFileProperty getBindingsFile() {
        return bindingsFile;
    }

    public DirectoryProperty getGoldenDirectory() {
        return goldenDirectory;
    }

    public Property<String> getPythonExecutable() {
        return pythonExecutable;
    }

    public Property<String> getIncludePathPrefix() {
        return includePathPrefix;
    }
}
