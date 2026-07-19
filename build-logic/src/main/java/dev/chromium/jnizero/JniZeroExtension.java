package dev.chromium.jnizero;

import javax.inject.Inject;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.model.ObjectFactory;

/** Optional locations; source discovery itself is automatic. */
public class JniZeroExtension {
    private final DirectoryProperty jniZeroDirectory;
    private final DirectoryProperty goldenDirectory;

    @Inject
    public JniZeroExtension(ObjectFactory objects) {
        jniZeroDirectory = objects.directoryProperty();
        goldenDirectory = objects.directoryProperty();
    }

    public DirectoryProperty getJniZeroDirectory() { return jniZeroDirectory; }
    public DirectoryProperty getGoldenDirectory() { return goldenDirectory; }
}
