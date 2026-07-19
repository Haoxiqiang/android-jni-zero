# JNI Zero 的 AGP / Android 移植示例

这是一个独立、可直接构建的 JNI Zero + Android Gradle Plugin 示例。它复用 Chromium JNI Zero 表意明确的 Java/C++ 边界，但只维护本工程实际需要的能力，不追求兼容 Chromium 的完整生成器。

开发者新增 JNI 类时只写 Java 注解和 C++ 实现：不维护 binding 清单、不修改 CMake、不安装 Python。`dev.chromium.jni-zero` 插件在 Gradle 进程内使用 JDK 17 AST 自动发现并生成 Java proxy、C++ header 和诊断报告；CMake只消费生成结果。

## 快速开始

环境要求：JDK 17、Android SDK 36、Android NDK `27.0.12077973`、CMake `3.22.1`。Python不是构建依赖。

```bash
./gradlew :app:assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。安装后界面会验证 Java → C++、C++ → Java callback 和 native 整数加法。

## 开发者使用方式

Android 模块只需应用插件：

```kotlin
plugins {
    id("com.android.application")
    id("dev.chromium.jni-zero")
}
```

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

新增或删除类后直接构建即可。输出目录固定为：

```text
app/build/generated/jniZero/main/java/
app/build/generated/jniZero/main/headers/
app/build/reports/jniZero/bindings.json
```

`bindings.json` 是自动生成的只读诊断报告，不是开发者输入，也不参与映射配置。

## AGP 与 CMake 的职责

插件注册一个 cacheable `generateJniZero` task：扫描 `src/main/java/**/*.java`，使用 `JavacTask` 解析真实 AST，在进程内调用与 AGP 解耦的 `jni-zero-codegen` 模块。普通类、注释和字符串中的伪注解不会成为 binding。

所有 variant 通过 AGP 公共 Sources API复用同一份 main Java 产物。AGP 8.13.2 没有公开的 task-backed native include API，因此插件把唯一的 `pre<Variant>Build` 任务名适配隔离在一处，并对 AGP 版本做精确检查。CMake不解析 Java、不启动生成器，也不依赖 Python。

## 支持边界

当前稳定支持：

- nested `@NativeMethods` interface；
- static `@CalledByNative`；
- `@JNINamespace`；
- primitive、`String`，以及 runtime `JniInit` 使用的 `Object` / `Object[]`；
- per-file Java proxy、shared/unshared C++ headers；
- 可选 `JNIEnv*` 的 `DEFINE_JNI` 签名检查；
- 固定 `System.loadLibrary()` / `JNI_OnLoad` / `InitVM()` 流程。

不支持的类型或声明会在生成阶段明确失败，不回退 Python。instance callback、任意业务 object converter、flavor source set、多模块 native target 等只有出现真实需求后才扩展并补测试。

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

更多设计背景见 [JNI 测试覆盖矩阵](docs/JNI_TEST_COVERAGE.md)、[当前 JNI 边界与所有权](docs/JNI_BOUNDARIES.md)、[JVM Codegen 迁移记录](docs/JVM_CODEGEN_PLAN.md)、[开发者体验设计](docs/DEVELOPER_EXPERIENCE_PLAN.md) 和 [Chromium 实现分析](docs/CHROMIUM_ANALYSIS.md)。
