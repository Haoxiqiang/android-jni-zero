import dev.chromium.jnizero.GenerateJniZeroTask
import dev.chromium.jnizero.VerifyJniZeroGoldenTask

plugins {
    `java-library`
    id("dev.chromium.jni-zero") apply false
}

val runtimeJavaSources = layout.projectDirectory.dir("../third_party/jni_zero/java/src")

val generateJniZeroRuntime = tasks.register<GenerateJniZeroTask>("generateJniZeroRuntime") {
    group = "jni zero"
    description = "Generates the shared JNI Zero runtime Java proxies and native headers."
    runtime.set(true)
    javaSources.from(
        runtimeJavaSources.asFileTree.matching {
            include("**/*.java")
            exclude("org/jni_zero/JniResetterRule.java")
        },
    )
    javaOutputDirectory.set(layout.buildDirectory.dir("generated/jniZero/runtime/java"))
    headerOutputDirectory.set(layout.buildDirectory.dir("generated/jniZero/runtime/headers"))
    bindingReport.set(layout.buildDirectory.file("reports/jniZero/runtime.json"))
}

val runtimeJniHeaders = configurations.consumable("runtimeJniHeaders")
artifacts.add(runtimeJniHeaders.name, generateJniZeroRuntime.flatMap { it.headerOutputDirectory }) {
    builtBy(generateJniZeroRuntime)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

sourceSets.main {
    java.srcDir(runtimeJavaSources)
    java.srcDir(generateJniZeroRuntime.flatMap { it.javaOutputDirectory })
    java.exclude("org/jni_zero/JniResetterRule.java")
}

val runtimeGolden = layout.projectDirectory.dir("src/test/jniZeroGolden")

val verifyJniZeroRuntimeGolden = tasks.register<VerifyJniZeroGoldenTask>("verifyJniZeroRuntimeGolden") {
    group = "verification"
    actualJavaDirectory.set(generateJniZeroRuntime.flatMap { it.javaOutputDirectory })
    actualHeaderDirectories.from(generateJniZeroRuntime.flatMap { it.headerOutputDirectory })
    goldenDirectory.set(runtimeGolden)
    verificationMarker.set(layout.buildDirectory.file("reports/jniZero/golden/runtime.verified.txt"))
}

tasks.register<Sync>("updateJniZeroRuntimeGolden") {
    group = "jni zero"
    into(runtimeGolden)
    from(generateJniZeroRuntime.flatMap { it.javaOutputDirectory }) { into("java") }
    from(generateJniZeroRuntime.flatMap { it.headerOutputDirectory }) { into("headers") }
}

tasks.check {
    dependsOn(verifyJniZeroRuntimeGolden)
}
