plugins {
    id("com.android.application")
    id("dev.chromium.jni-zero")
}

val jniZeroDir = rootProject.layout.projectDirectory.dir("third_party/jni_zero").asFile
val jniZeroGeneratedHeaders =
    layout.buildDirectory.dir("generated/jniZero/main/headers").get().asFile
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
    compileSdk = 36
    ndkVersion = "27.0.12077973"

    defaultConfig {
        applicationId = "com.example.jnizero"
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        providers.gradleProperty("jniZeroAbis").orNull?.let { value ->
            ndk.abiFilters += value.split(',').map(String::trim).filter(String::isNotEmpty)
        }

        externalNativeBuild {
            cmake {
                arguments(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DJNI_ZERO_ROOT=${jniZeroDir.path}",
                    "-DJNI_ZERO_GENERATED_HEADERS=${jniZeroGeneratedHeaders.path}",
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

    sourceSets.named("main") {
        java.srcDir(jniZeroDir.resolve("java/src"))
        java.exclude("org/jni_zero/JniResetterRule.java")
    }
    sourceSets.named("debug") {
        java.srcDir(rootProject.layout.projectDirectory.dir("testdata/jni_zero/compile_test"))
    }
}

jniZero {
    compileTestSourceDirectory.set(
        rootProject.layout.projectDirectory.dir("testdata/jni_zero/compile_test"),
    )
}
