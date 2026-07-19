plugins {
    `java-library`
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

val codegenSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs dependency-free parser/emitter contract tests."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("dev.chromium.jnizero.codegen.JniZeroCodegenSelfTest")
    dependsOn(tasks.testClasses)
    val repositoryRoot = rootProject.projectDir.parentFile
    val standardTypes = repositoryRoot.resolve("testdata/jni_zero/compile_test/JniStandardTypes.java")
    inputs.file(standardTypes)
    systemProperty("jniZeroRepositoryRoot", repositoryRoot.absolutePath)
}

tasks.check {
    dependsOn(codegenSelfTest)
}
