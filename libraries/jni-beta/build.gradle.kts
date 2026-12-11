plugins {
    id("com.android.library")
    id("dev.chromium.jni-zero")
}

android {
    namespace = "dev.chromium.jnizero.beta"
    compileSdk = 36
    ndkVersion = "27.0.12077973"
    buildFeatures.prefab = true

    defaultConfig {
        minSdk = 23
        providers.gradleProperty("jniZeroAbis").orNull?.let { value ->
            ndk.abiFilters += value.split(',').map(String::trim).filter(String::isNotEmpty)
        }
        externalNativeBuild {
            cmake {
                arguments(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DANDROID_STL=c++_shared",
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
    nativeLibrary("jni_zero_beta_core")
    sourceSet("media") {
        javaSources("src/mediaJni/java")
        nativeLibrary("jni_zero_beta_media")
    }
}
