pluginManagement {
    includeBuild("../../build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "external-consumer"
for (module in listOf("jni-zero-api", "jni-zero-runtime", "libraries/jni-alpha", "libraries/jni-beta")) {
    val path = ":" + module.substringAfterLast('/')
    include(path)
    project(path).projectDir = file("../../$module")
}
