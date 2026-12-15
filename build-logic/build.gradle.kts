plugins {
    `java-gradle-plugin`
}

dependencies {
    implementation(project(":jni-zero-codegen"))
    compileOnly("com.android.tools.build:gradle:9.4.1")
}

gradlePlugin {
    plugins {
        create("jniZero") {
            id = "dev.chromium.jni-zero"
            implementationClass = "dev.chromium.jnizero.JniZeroPlugin"
            displayName = "JNI Zero Android Gradle Plugin"
            description = "Generates JNI Zero Java proxies and C++ headers per Android variant."
        }
    }
}

val jniZeroSourceSetContractTest = tasks.register<JavaExec>("jniZeroSourceSetContractTest") {
    group = "verification"
    description = "Runs Java-source-set/native-library ownership contract tests."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("dev.chromium.jnizero.JniZeroSourceSetValidatorSelfTest")
    dependsOn(tasks.testClasses)
}

// Contract tests are main classes executed by the JavaExec task below check.
tasks.test { failOnNoDiscoveredTests.set(false) }

tasks.check {
    dependsOn(jniZeroSourceSetContractTest)
}
