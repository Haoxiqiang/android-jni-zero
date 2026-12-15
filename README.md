# Android JNI Zero

面向 Android/Gradle 的轻量 JNI Zero 生成方案。

本工程基于 Chromium 156 的 JNI Zero runtime 和注解，使用 Java 17 Gradle 插件生成绑定。
Android application 和 library 通过仓库内 Prefab 依赖共享 `libjni_zero_runtime.so`。

接入一个模块后，新增 JNI 类通常只改两个地方：

1. Java 中声明 `@NativeMethods` / `@CalledByNative`。
2. C++ 中实现 `JNI_<Class>_<Method>`。

插件负责：

- 扫描 Java AST，生成 `<Class>Jni.java` 和 C++ headers；
- 把生成的 Java 加入 AGP，把 headers 接到对应 CMake target；
- 按模块和 source set 隔离产物，不维护逐类 binding 清单；
- 用生成宏在 C++ 编译期检查缺失实现和签名错误；
- 为 Android library 提供 R8 consumer rules；
- 生成可缓存的 Gradle task，不依赖 Python 或 Chromium checkout。

如果 C++ 实现放在 target 已编译的源码中，同一个 source set 新增 JNI 类时不需要再修改
Gradle 或 CMake。

## 运行示例

需要 JDK 17、Android SDK 37.1、Gradle 9.9.4、AGP 9.5.3、NDK `28.2.13676358` 和 CMake `3.22.1`。

```bash
./gradlew :app:assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。示例覆盖双向调用、安全指针及类型转换，
并演示多个 Android 模块各自加载业务 `.so`。

## 接入一个模块

模块只需要配置一次。完整范例可直接参考
[`libraries/jni-alpha`](libraries/jni-alpha)。

### 1. 应用插件

```kotlin
plugins {
    id("com.android.application") // Android library 使用 com.android.library
    id("dev.chromium.jni-zero")
}

dependencies {
    implementation(project(":jni-zero-runtime"))
}

android {
    buildFeatures.prefab = true
}

jniZero {
    nativeLibrary("feature_jni")
}
```

`nativeLibrary` 是实现该模块 JNI 方法的 CMake target。`:jni-zero-runtime` 传递提供 Java API，
最终 APK 每个 ABI 打包一份共享 runtime。

模块的常规 Android/NDK 配置还需要：

- 使用 Java 17 和 C++20；
- 配置 `externalNativeBuild`，业务 target 与 runtime 使用同一 NDK 和共享 C++ runtime。

仓库内可复制的配置见
[`libraries/jni-alpha/build.gradle.kts`](libraries/jni-alpha/build.gradle.kts)。

### 2. 声明 Java 边界

```java
package com.example.feature;

import org.jni_zero.CalledByNative;
import org.jni_zero.JNINamespace;
import org.jni_zero.JniZeroRuntime;
import org.jni_zero.NativeMethods;

@JNINamespace("feature")
public final class FeatureBridge {
    static {
        JniZeroRuntime.ensureLoaded();
        System.loadLibrary("feature_jni");
    }

    private FeatureBridge() {}

    public static int add(int left, int right) {
        return FeatureBridgeJni.get().add(left, right);
    }

    public static String greeting(String value) {
        return FeatureBridgeJni.get().greet(value);
    }

    @CalledByNative
    private static String decorate(String value) {
        return "Java callback: " + value;
    }

    @NativeMethods
    interface Natives {
        int add(int left, int right);

        String greet(String value);
    }
}
```

`FeatureBridgeJni` 不需要手写，它会在构建时生成。

### 3. 实现 C++ 边界

```cpp
#include "third_party/jni_zero/jni_zero.h"

#include "FeatureBridge_jni.h"

namespace feature {

static int32_t JNI_FeatureBridge_Add(int32_t left, int32_t right) {
  return left + right;
}

static jni_zero::ScopedJavaLocalRef<jstring> JNI_FeatureBridge_Greet(
    JNIEnv* env,
    const jni_zero::JavaRef<jstring>& value) {
  return Java_FeatureBridge_decorate(env, value);
}

}  // namespace feature

DEFINE_JNI(FeatureBridge)
```

`DEFINE_JNI(FeatureBridge)` 会把生成的 JNI boundary 展开，并在编译期检查上面的实现。

### 4. 连接 CMake target

在所有业务 target 都定义后包含插件生成的 manifest。它链接共享 runtime 并设置生成头目录。

```cmake
add_library(feature_jni SHARED feature_bridge.cc)

# 必须放在相关 add_library() 之后
include("${JNI_ZERO_LIBRARIES_FILE}")
```

从 148 迁移时，删除业务 CMake 中的静态 runtime target 及原有 `jniZero.runtimeLibrary(...)` 配置，
改为上一节的 Prefab 依赖。由共享 runtime 的 `JNI_OnLoad` 调用 `InitVM`。

### 5. 构建

```bash
./gradlew :your-module:generateJniZero
./gradlew :your-module:assembleDebug
```

生成文件和诊断报告位于模块的 `build/generated/jniZero/` 与
`build/reports/jniZero/`，不需要提交。需要审阅的稳定基线放在
`src/test/jniZeroGolden/`。

## 多目录和多 native library

`main` 默认扫描 `src/main/java`。一个模块需要额外 Java 目录或多个 CMake target 时，
增加 source set：

```kotlin
jniZero {
    nativeLibrary("feature_core_jni")

    sourceSet("media") {
        javaSources("src/mediaJni/java")
        nativeLibrary("feature_media_jni")
    }
}
```

插件只把 `media` 生成的 headers 提供给 `feature_media_jni`。更多约束和任务名称见
[JNI source sets](docs/SOURCE_SETS.md)。

## 支持范围

当前支持：

- nested `@NativeMethods` interface；
- `@CalledByNative` 静态方法、实例方法和构造器，以及 `@CalledByNativeUnchecked`；
- `@JNINamespace`；
- primitive、八种一维 primitive 数组、`String`、`Object` 和 `Object[]`；
- `@JniType` 标量转换、`String`/`Object` C++ 自定义 converter 和 primitive 数组 `std::vector<T>` 转换；
- 安全指针 `JniPtr<T>`、`JniUniquePtr<T>` 和 `JniRawPtr<T>`；
- Java → C++ 与 C++ → Java；
- 多 Android module、模块内多 source set/native library。

一个类只能有一个 `@NativeMethods` interface，native 和 callback 方法不能重载。
安全指针的 `JniTypeToken` 声明和用法放在同一 JNI source set，绑定到具体 C++ 类型。
短借用回调结束后失效，独占句柄由 Java 调用 `destroy()`，长借用由 Java 调用 `release()`，其 C++ owner
必须保持对象存活。独立 runtime 默认没有 Chromium 的 BackupRefPtr hook。指针访问与销毁由调用方串行化。
示例见 [`JniZeroExtensions.java`](app/src/main/java/com/example/jnizero/JniZeroExtensions.java)。

跨 source set 的 token、任意类型对象数组转换、variant 专属 JNI 和 JAR/AAR 扫描尚不支持。
声明错误会在生成阶段指出源码路径、行和列。

本工程选择 per-file natives，不实现 Chromium 的全程序 registration、`GEN_JNI`、短名
和 multiplexing。这样牺牲一部分极限体积优化，换取更简单的 Gradle/CMake 接入。
详细取舍见 [设计说明](docs/DESIGN.md)。

## 验证

```bash
# JVM parser/emitter
./gradlew -p build-logic :jni-zero-codegen:check

# Android 构建、C++ 签名检查和 golden
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleDebug :app:check

# Release + R8
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleRelease
```

设备测试、16 KB 对齐和 CI 覆盖见 [测试说明](docs/TESTING.md)。
生成器内部维护见 [Codegen](docs/CODEGEN.md)，待办见 [Roadmap](TODO.md)。

## 许可证

本仓库自行实现的代码使用 [Apache License 2.0](LICENSE)。
`third_party/jni_zero` 保留 Chromium 上游版权和
[BSD 许可证](third_party/jni_zero/LICENSE)，同步方式见
[third_party/jni_zero/README.md](third_party/jni_zero/README.md)。
