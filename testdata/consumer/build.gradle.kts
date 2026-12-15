plugins {
    id("com.android.library") version "9.5.3" apply false
}

subprojects {
    layout.buildDirectory.set(rootProject.layout.buildDirectory.dir(name))
}
