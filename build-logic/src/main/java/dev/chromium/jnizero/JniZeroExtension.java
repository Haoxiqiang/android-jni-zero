package dev.chromium.jnizero;

import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;

import javax.inject.Inject;

/** Declarative inputs for JNI Zero source generation. */
public class JniZeroExtension {
    private final DirectoryProperty jniZeroDirectory;
    private final ConfigurableFileCollection javaSources;
    private final Property<String> pythonExecutable;
    private final Property<String> includePathPrefix;
    private final Property<Boolean> allowPrivateCalledByNatives;

    @Inject
    public JniZeroExtension(ObjectFactory objects) {
        jniZeroDirectory = objects.directoryProperty();
        javaSources = objects.fileCollection();
        pythonExecutable = objects.property(String.class).convention("python3");
        includePathPrefix =
                objects.property(String.class).convention("third_party/jni_zero/");
        allowPrivateCalledByNatives = objects.property(Boolean.class).convention(true);
    }

    public DirectoryProperty getJniZeroDirectory() {
        return jniZeroDirectory;
    }

    public ConfigurableFileCollection getJavaSources() {
        return javaSources;
    }

    public Property<String> getPythonExecutable() {
        return pythonExecutable;
    }

    public Property<String> getIncludePathPrefix() {
        return includePathPrefix;
    }

    public Property<Boolean> getAllowPrivateCalledByNatives() {
        return allowPrivateCalledByNatives;
    }
}
