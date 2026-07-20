# Android JNI Zero

这是一个独立、可直接构建的 Android JNI Zero 工程。它复用 Chromium JNI Zero 表意明确的 Java/C++ 边界，并用 AGP 内置的纯 JVM codegen 替代 Python 生成链路；项目只维护已验证的能力，不追求兼容 Chromium 的完整生成器。

开发者新增 JNI 类时只写 Java 注解和 C++ 实现：不维护 binding 清单、不修改 CMake、不安装 Python。`dev.chromium.jni-zero` 插件在 Gradle 进程内使用 JDK 17 AST 自动发现并生成 Java proxy、C++ header 和诊断报告；CMake 只消费生成结果。

## 快速开始

环境要求：JDK 17、Android SDK 36、Android NDK `27.0.12077973`、CMake `3.22.1`。Python不是构建依赖。

```bash
./gradlew :app:assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。安装后界面会验证 Java → C++、C++ → Java callback 和 native 整数加法。

## 开发者使用方式

仓库内的 Android application 或 library 模块应用插件，并告诉插件哪一个 CMake library
实现 `src/main/java` 中声明的 JNI 方法：

```kotlin
plugins {
    id("com.android.application")
    id("dev.chromium.jni-zero")
}

jniZero {
    nativeLibrary("jni_zero_demo")
}
```

`nativeLibrary` 的值就是 CMake 中对应 `add_library(jni_zero_demo ...)` 的名字。插件默认把
JNI Zero runtime header 交给名为 `jni_zero_runtime` 的 CMake library，因此常规模块不需要
再配置 runtime。只有项目使用其他名字时才增加 `runtimeLibrary("custom_runtime")`。

插件由本仓库的 included build `build-logic` 提供，目前定位是仓库内部复用，不作为通用
Maven plugin 发布。

在模块的 `src/main/java` 中声明边界：

```java
@JNINamespace("jni_zero_demo")
final class JniZeroDemo {
    @CalledByNative
    private static String decorateInJava(String value) { return value; }

    @NativeMethods
    interface Natives {
        int add(int left, int right);
    }
}
```

C++ 只包含按 Java 类名推导的 header，实现约定函数并展开定义宏：

```cpp
#include "JniZeroDemo_jni.h"

namespace jni_zero_demo {
static int32_t JNI_JniZeroDemo_Add(int32_t left, int32_t right) {
  return left + right;
}
}

DEFINE_JNI(JniZeroDemo)
```

默认的 `main` source set 自动扫描 `src/main/java`。新增或删除类后直接构建即可。输出按
Gradle module 和 source set 隔离：

```text
<module>/build/generated/jniZero/sourceSets/main/java/
<module>/build/generated/jniZero/sourceSets/main/headers/
<module>/build/generated/jniZero/runtime/headers/
<module>/build/generated/jniZero/cmake/jni-zero-libraries.cmake
<module>/build/reports/jniZero/sourceSets/main.json
<module>/build/reports/jniZero/module.json
```

这些 JSON 是自动生成的只读诊断报告，不是开发者输入，也不参与逐类映射。

一个 module 有额外 Java 目录并由另一套 native library 实现时，声明额外 source set：

```kotlin
jniZero {
    nativeLibrary("feature_core")

    sourceSet("media") {
        javaSources("src/mediaJni/java")
        nativeLibrary("feature_media")
    }
}
```

插件会把这些目录同时注册为 Android Java sources，并为每个 source set 创建独立
cacheable task。CMake 在所有 `add_library()` 之后包含一次生成的 manifest，即可把 header
目录挂到对应 library；新增普通 JNI 类仍不修改 Gradle/CMake。完整边界见
[多模块与 JNI source set](docs/MULTI_MODULE_SOURCE_SETS.md)。

## AGP 与 CMake 的职责

插件为每个 source set 注册 cacheable task；`generateJniZero` 是模块级 lifecycle。任务扫描
Java sources，使用 `JavacTask` 解析真实 AST，在进程内调用与 AGP 解耦的
`jni-zero-codegen` 模块。普通类、注释和字符串中的伪注解不会成为 binding。

所有 variant 通过 AGP 公共 Sources API 复用同一份 main Java 产物。AGP 8.13.2 没有公开的 task-backed native include API，因此插件把唯一的 `pre<Variant>Build` 任务名适配隔离在一处，并对 AGP 版本做精确检查。CMake 不解析 Java、不启动生成器，也不依赖 Python。

## 支持边界

当前稳定支持：

- nested `@NativeMethods` interface；
- static `@CalledByNative`；
- `@JNINamespace`；
- primitive、`String`，以及 runtime `JniInit` 使用的 `Object` / `Object[]`；
- per-file Java proxy、shared/unshared C++ headers；
- 可选 `JNIEnv*` 的 `DEFINE_JNI` 签名检查；
- 固定 `System.loadLibrary()` / `JNI_OnLoad` / `InitVM()` 流程。

不支持的类型或声明会在生成阶段明确失败，不回退 Python。当前已经验证多个 Android
library、模块内多个 source set/native library；instance callback、任意业务 object
converter、flavor source set 等仍只在出现真实需求后扩展。

为保证一个 Java 方法稳定对应一个 C++ symbol，每个类只允许一个 nested
`@NativeMethods` interface，native/callback 方法不允许重载，native 声明不能带方法体，
声明 native 的类必须处于命名 package。违反边界时错误会包含源码路径、行和列。

明确不做 `generate-final`、`GEN_JNI`、multiplexing、hashed names、jar/AAR 扫描、manual registration、dynamic feature、package rewriting 或通用 Maven/AAR/Prefab 发布。

## 验证与升级

```bash
./gradlew :app:generateJniZero
./gradlew :app:verifyJniZeroGolden
./gradlew :app:assembleDebug :app:check
./gradlew :app:assembleRelease
```

Debug arm64 CMake 配置还会验证三组 C++ compile fixtures：正确签名成功，缺失实现和返回类型错误必须失败。Release 启用 R8；设备双向验证使用：

```bash
./scripts/verify_release_jni_zero.sh "$ANDROID_SDK_ROOT/platform-tools/adb"
```

Debug 标准类型矩阵会在 ART 上执行全部受支持类型的 Java → C++ → Java round trip：

```bash
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleDebug
./scripts/verify_debug_jni_matrix.sh "$ANDROID_SDK_ROOT/platform-tools/adb"
```

无需设备的产物对齐检查：

```bash
./scripts/verify_16k_alignment.sh
```

CI 固定使用 JDK 17、SDK 36、NDK 27.0.12077973 和 CMake 3.22.1，只构建
`arm64-v8a` 以控制耗时，并验证 JVM codegen、Debug/Release、R8、golden、C++
签名、configuration cache 复用以及 APK/ELF 的 16 KB 对齐。Gradle Wrapper
分发包由 `distributionSha256Sum` 固定。

本工程还在排除 `.git`、`local.properties`、Gradle project cache、`build/` 与
`.cxx/` 后的独立临时目录完成过 Debug、Release 和 `check`，验证构建路径不依赖
Chromium checkout 或当前工作区的历史产物。

升级 AGP 时必须重新验证插件编译、直接 CMake task、configuration cache、四 ABI、golden、R8 和设备运行。上游 runtime 来源固定在 `third_party/jni_zero/REVISION`；同步规则见 `third_party/jni_zero/README.md`。

更多当前文档见 [多模块与 JNI source set](docs/MULTI_MODULE_SOURCE_SETS.md)、
[JNI 测试覆盖矩阵](docs/JNI_TEST_COVERAGE.md)、[JNI 边界与所有权](docs/JNI_BOUNDARIES.md)、
[Codegen 模板维护指南](docs/CODEGEN_TEMPLATES.md)、[Chromium 实现分析](docs/CHROMIUM_ANALYSIS.md)
以及 [Roadmap](TODO.md)。

## 许可证

本仓库自行实现的代码使用 [Apache License 2.0](LICENSE)。

`third_party/jni_zero` 中同步自 Chromium 的文件保留其上游版权声明，并继续遵循
[Chromium JNI Zero 的 BSD 许可证](third_party/jni_zero/LICENSE)；根目录许可证不会覆盖
这些第三方文件。
