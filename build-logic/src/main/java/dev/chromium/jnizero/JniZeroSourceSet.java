package dev.chromium.jnizero;

import javax.inject.Inject;
import org.gradle.api.Named;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;

/** Java sources whose generated JNI bindings are compiled by one CMake library. */
public class JniZeroSourceSet implements Named {
    private final String name;
    private final ConfigurableFileCollection javaSources;
    private final Property<String> nativeLibrary;

    @Inject
    public JniZeroSourceSet(String name, ObjectFactory objects) {
        this.name = name;
        javaSources = objects.fileCollection();
        nativeLibrary = objects.property(String.class);
    }

    @Override
    public String getName() {
        return name;
    }

    public ConfigurableFileCollection getJavaSources() {
        return javaSources;
    }

    public void javaSources(Object... sources) {
        javaSources.from(sources);
    }

    public Property<String> getNativeLibrary() {
        return nativeLibrary;
    }

    public void nativeLibrary(String cmakeLibrary) {
        nativeLibrary.set(cmakeLibrary);
    }
}
