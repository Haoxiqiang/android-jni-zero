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
}

tasks.check {
    dependsOn(codegenSelfTest)
}
