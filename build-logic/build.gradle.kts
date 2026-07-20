plugins {
    `java-gradle-plugin`
}

dependencies {
    implementation(project(":jni-zero-codegen"))
    compileOnly("com.android.tools.build:gradle:8.13.2")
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

val jniZeroSourceSetContractTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs Java-source-set/native-library ownership contract tests."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("dev.chromium.jnizero.JniZeroSourceSetValidatorSelfTest")
    dependsOn(tasks.testClasses)
}

tasks.check {
    dependsOn(jniZeroSourceSetContractTest)
}
