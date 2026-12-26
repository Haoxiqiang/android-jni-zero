plugins {
    id("com.android.library")
    id("dev.chromium.jni-zero")
}

val jniZeroMinimal = providers.gradleProperty("jniZeroMinimal").orNull.toBoolean()

android {
    namespace = "dev.chromium.jnizero.beta"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    ndkVersion = "28.2.13676358"
    buildFeatures.prefab = true

    defaultConfig {
        minSdk = 23
        providers.gradleProperty("jniZeroAbis").orNull?.let { value ->
            ndk.abiFilters.addAll(value.split(',').map(String::trim).filter(String::isNotEmpty))
        }
        externalNativeBuild {
            cmake {
                arguments(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    if (jniZeroMinimal) "-DANDROID_STL=none" else "-DANDROID_STL=c++_shared",
                    "-DJNI_ZERO_MINIMAL=${if (jniZeroMinimal) "ON" else "OFF"}",
                )
                cppFlags("-std=c++20")
            }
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
}

dependencies {
    implementation(project(":jni-zero-runtime"))
}

jniZero {
    jniZeroDirectory.set(layout.projectDirectory.dir("../../third_party/jni_zero"))
    nativeLibrary("jni_zero_beta_core")
    sourceSet("media") {
        javaSources("src/mediaJni/java")
        nativeLibrary("jni_zero_beta_media")
    }
}
