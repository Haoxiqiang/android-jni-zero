package dev.chromium.jnizero;

import javax.inject.Inject;
import org.gradle.api.Named;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;

/** Module-local Java source roots that are implemented by one CMake target. */
public class JniZeroGroup implements Named {
    private final String name;
    private final ConfigurableFileCollection sourceRoots;
    private final Property<String> nativeTarget;

    @Inject
    public JniZeroGroup(String name, ObjectFactory objects) {
        this.name = name;
        sourceRoots = objects.fileCollection();
        nativeTarget = objects.property(String.class);
    }

    @Override
    public String getName() {
        return name;
    }

    public ConfigurableFileCollection getSourceRoots() {
        return sourceRoots;
    }

    public Property<String> getNativeTarget() {
        return nativeTarget;
    }
}
