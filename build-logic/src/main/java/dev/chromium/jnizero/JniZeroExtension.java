package dev.chromium.jnizero;

import javax.inject.Inject;
import org.gradle.api.NamedDomainObjectContainer;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;

/** Optional locations; source discovery itself is automatic. */
public class JniZeroExtension {
    private final DirectoryProperty jniZeroDirectory;
    private final DirectoryProperty goldenDirectory;
    private final DirectoryProperty compileTestSourceDirectory;
    private final Property<String> runtimeTarget;
    private final NamedDomainObjectContainer<JniZeroGroup> groups;

    @Inject
    public JniZeroExtension(ObjectFactory objects) {
        jniZeroDirectory = objects.directoryProperty();
        goldenDirectory = objects.directoryProperty();
        compileTestSourceDirectory = objects.directoryProperty();
        runtimeTarget = objects.property(String.class);
        groups = objects.domainObjectContainer(
                JniZeroGroup.class,
                name -> objects.newInstance(JniZeroGroup.class, name));
    }

    public DirectoryProperty getJniZeroDirectory() { return jniZeroDirectory; }
    public DirectoryProperty getGoldenDirectory() { return goldenDirectory; }
    public DirectoryProperty getCompileTestSourceDirectory() { return compileTestSourceDirectory; }
    public Property<String> getRuntimeTarget() { return runtimeTarget; }
    public NamedDomainObjectContainer<JniZeroGroup> getGroups() { return groups; }
}
