plugins {
    id("com.android.library")
}

val jniZeroMinimal = providers.gradleProperty("jniZeroMinimal").orNull.toBoolean()

val jniZeroDir = layout.projectDirectory.dir("../third_party/jni_zero")
val runtimeHeaderDir = layout.buildDirectory.dir("generated/jniZero/runtime/headers")
val prefabHeaderDir = layout.buildDirectory.dir("generated/jniZero/prefab/include")
val runtimeJniHeaderDependencies = configurations.dependencyScope("runtimeJniHeaderDependencies")
val runtimeJniHeaders = configurations.resolvable("runtimeJniHeaders") {
    extendsFrom(runtimeJniHeaderDependencies.get())
}

dependencies {
    api(project(":jni-zero-api"))
    add(
        runtimeJniHeaderDependencies.name,
        project(path = ":jni-zero-api", configuration = "runtimeJniHeaders"),
    )
}

val stageJniZeroRuntimeHeaders = tasks.register<Sync>("stageJniZeroRuntimeHeaders") {
    from(runtimeJniHeaders)
    into(runtimeHeaderDir)
}

val stageJniZeroPrefabHeaders = tasks.register<Sync>("stageJniZeroPrefabHeaders") {
    from(jniZeroDir) {
        include("*.h")
        into("third_party/jni_zero")
    }
    if (jniZeroMinimal) {
        from("src/main/cpp/jni_zero_minimal.cmake")
    }
    into(prefabHeaderDir)
}

android {
    namespace = "dev.chromium.jnizero.runtime"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 23
        consumerProguardFiles(jniZeroDir.file("proguard.flags"))
        providers.gradleProperty("jniZeroAbis").orNull?.let { value ->
            ndk.abiFilters.addAll(value.split(',').map(String::trim).filter(String::isNotEmpty))
        }
        externalNativeBuild {
            cmake {
                arguments(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    if (jniZeroMinimal) "-DANDROID_STL=none" else "-DANDROID_STL=c++_shared",
                    "-DJNI_ZERO_MINIMAL=${if (jniZeroMinimal) "ON" else "OFF"}",
                    "-DJNI_ZERO_ROOT=${jniZeroDir.asFile.path}",
                    "-DJNI_ZERO_RUNTIME_HEADERS=${runtimeHeaderDir.get().asFile.path}",
                )
            }
        }
    }

    buildFeatures.prefabPublishing = true
    prefab.create("jni_zero_runtime") {
        headers = prefabHeaderDir.get().asFile.path
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

androidComponents.onVariants { variant ->
    val suffix = variant.name.replaceFirstChar(Char::uppercaseChar)
    tasks.matching { it.name == "pre${suffix}Build" }.configureEach {
        dependsOn(stageJniZeroRuntimeHeaders)
    }
    // The Prefab DSL accepts a path rather than a task provider for its public headers.
    tasks.matching {
        it.name == "prefab${suffix}ConfigurePackage" || it.name == "prefab${suffix}Package"
    }.configureEach {
        dependsOn(stageJniZeroPrefabHeaders)
        inputs.dir(prefabHeaderDir).withPathSensitivity(PathSensitivity.RELATIVE)
    }
}
