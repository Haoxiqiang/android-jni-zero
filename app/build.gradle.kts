plugins {
    id("com.android.application")
    id("dev.chromium.jni-zero")
}

val jniZeroMinimal = providers.gradleProperty("jniZeroMinimal").orNull.toBoolean()

dependencies {
    implementation(project(":jni-zero-runtime"))
    implementation(project(":libraries:jni-alpha"))
    implementation(project(":libraries:jni-beta"))
}

val jniZeroDir = rootProject.layout.projectDirectory.dir("third_party/jni_zero").asFile
val jniZeroCompileTestHeaders =
    layout.buildDirectory.dir("generated/jniZero/compileFixtures/headers").get().asFile
val jniZeroRevision =
    providers
        .fileContents(rootProject.layout.projectDirectory.file("third_party/jni_zero/REVISION"))
        .asText
        .get()

check(jniZeroDir.resolve("jni_zero.h").isFile) {
    "Vendored JNI Zero was not found under $jniZeroDir."
}
check(Regex("(?m)^chromium_revision=[0-9a-f]{40}$").containsMatchIn(jniZeroRevision)) {
    "third_party/jni_zero/REVISION must contain a full Chromium Git revision."
}
check("upstream_path=third_party/jni_zero" in jniZeroRevision) {
    "third_party/jni_zero/REVISION has an unexpected upstream_path."
}

android {
    namespace = "com.example.jnizero"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    ndkVersion = "28.2.13676358"
    buildFeatures.prefab = true

    defaultConfig {
        applicationId = "com.example.jnizero"
        minSdk = 23
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        providers.gradleProperty("jniZeroAbis").orNull?.let { value ->
            ndk.abiFilters.addAll(value.split(',').map(String::trim).filter(String::isNotEmpty))
        }

        externalNativeBuild {
            cmake {
                arguments(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    if (jniZeroMinimal) "-DANDROID_STL=none" else "-DANDROID_STL=c++_shared",
                    "-DJNI_ZERO_MINIMAL=${if (jniZeroMinimal) "ON" else "OFF"}",
                    "-DJNI_ZERO_ROOT=${jniZeroDir.path}",
                    "-DJNI_ZERO_TEST_HEADERS=${jniZeroCompileTestHeaders.path}",
                )
                cppFlags("-std=c++20")
            }
        }
    }

    buildTypes {
        release {
            // This repository is an executable sample, so use the debug key only to make the
            // minified release artifact installable for the on-device JNI verification.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                jniZeroDir.resolve("proguard.flags"),
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    if (!jniZeroMinimal) {
        sourceSets.named("debug") {
            java.directories.add(rootProject.file("testdata/jni_zero/compile_test").path)
        }
    }
}

jniZero {
    nativeLibrary("jni_zero_demo")
    sourceSet("main") {
        javaSources(if (jniZeroMinimal) "src/minimal/java" else "src/full/java")
    }
    if (jniZeroMinimal) {
        goldenDirectory.set(layout.projectDirectory.dir("src/test/jniZeroMinimalGolden"))
    } else {
        compileTestSourceDirectory.set(
            rootProject.layout.projectDirectory.dir("testdata/jni_zero/compile_test"),
        )
    }
}

// Compile both generated proxies and the debug-only fixtures with strict Java diagnostics.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Xlint:unchecked", "-Xlint:deprecation", "-Werror"))
}
