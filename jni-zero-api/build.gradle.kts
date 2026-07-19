plugins {
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

sourceSets.main {
    java.srcDir(rootProject.layout.projectDirectory.dir("third_party/jni_zero/java/src"))
    java.exclude("org/jni_zero/JniResetterRule.java")
}
