pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "android-jni-zero"

include(":app")
include(":jni-zero-api")
include(":jni-zero-runtime")
include(":libraries:jni-alpha")
include(":libraries:jni-beta")
includeBuild("build-logic")
