plugins {
    id("com.android.library")
    id("dev.chromium.jni-zero")
}

val jniZeroDir = rootProject.layout.projectDirectory.dir("third_party/jni_zero").asFile

android {
    namespace = "dev.chromium.jnizero.beta"
    compileSdk = 36
    ndkVersion = "27.0.12077973"

    defaultConfig {
        minSdk = 23
        externalNativeBuild {
            cmake {
                arguments(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DJNI_ZERO_ROOT=${jniZeroDir.path}",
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
    compileOnly(project(":jni-zero-api"))
}

jniZero {
    nativeLibrary("jni_zero_beta_core")
    sourceSet("media") {
        javaSources("src/mediaJni/java")
        nativeLibrary("jni_zero_beta_media")
    }
}
