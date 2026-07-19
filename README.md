# JNI Zero 的 AGP / Android 移植示例

这是一个可以直接构建的 JNI Zero + Android Gradle Plugin 示例，也是当前独立工程内部复用 JNI Zero 声明方式的基线。

项目追求的是让 Java/C++ 边界表意明确、生成规则稳定、使用范围可审阅，不以兼容 Chromium 的全部构建模式或对外提供通用插件为目标。

开发者体验的最终目标是：新增 JNI 类只写 Java 注解和 C++ 实现，不维护 Gradle、CMake 或逐类 binding 映射，也不要求 Python 环境。当前 `jni-zero-bindings.txt` 和 Python generator 是过渡实现，下一阶段由 AGP task 直接调用纯 JVM parser/emitters 生成 Java 与 C++ headers，见 [开发者无感知改进计划](docs/DEVELOPER_EXPERIENCE_PLAN.md) 和 [JVM Codegen 迁移计划](docs/JVM_CODEGEN_PLAN.md)。

当前版本已经覆盖：

- Java -> C++：`@NativeMethods`、生成 `JniZeroDemoJni.java`、导出 JNI 符号。
- C++ -> Java：`@CalledByNative`、缓存并调用 Java method ID。
- AGP Variant API：按 `debug` / `release` variant 注册可缓存的生成任务。
- CMake / NDK：生成 C++ header，编译 JNI Zero 最小运行时并打包四个 ABI。
- 16 KB page size：为 NDK r27 启用 flexible page sizes。
- R8：引用 Chromium 的 `proguard.flags`，保留 native 可访问成员。
- Golden test：固定生成的 Java proxy 与 C++ headers，并接入 `check`。
- C++ compile test：正确 JNI 签名必须成功，缺失实现和错误签名必须失败。
- Gradle Wrapper：Gradle 8.13；示例使用 AGP 8.13.2。

工程已内置实际使用的 JNI Zero 最小子集，不依赖 Chromium checkout。上游来源固定为 Chromium revision `c41b3e47e69c929c79773167979e00d206675cb0`；构建不会联网或自动更新。

## 快速开始

环境要求：

- JDK 17
- Python 3.8+
- Android SDK 36
- Android NDK `27.0.12077973`
- CMake `3.22.1`

构建 Debug APK：

```bash
./gradlew :app:assembleDebug
```

APK 输出：

```text
app/build/outputs/apk/debug/app-debug.apk
```

安装后，界面会显示一次 Java -> C++ -> Java 回调结果，以及由 C++ 完成的整数加法结果。

## 工程结构

```text
build-logic/
  src/main/java/dev/chromium/jnizero/
    JniZeroPlugin.java          AGP 插件入口
    JniZeroExtension.java       声明式配置
    JniZeroBindings.java        binding 清单解析与校验
    GenerateJniZeroTask.java    每个 variant 的可缓存生成任务
jni-zero-bindings.txt           Java/C++ binding 的唯一构建声明
third_party/jni_zero/           固定 revision 的最小上游子集
  REVISION                      上游 Chromium commit
  README.md                     allowlist 与同步流程
testdata/jni_zero/golden/       已审阅的 generator 输出基线
app/
  build.gradle.kts              插件、JNI Zero Java 源与 CMake 配置
  src/main/java/.../
    JniZeroDemo.java            JNI API 声明
    MainActivity.java           示例界面
  src/main/cpp/
    CMakeLists.txt              native 生成与最小 JNI Zero runtime
    native_bridge.cc            C++ 实现
scripts/
  verify_release_jni_zero.sh    设备端 Release + R8 双向 JNI 自检
docs/
  CHROMIUM_ANALYSIS.md          Chromium 实现分析
  MIGRATION_PLAN.md             分阶段迁移方案
TODO.md                         后续工作清单
```

## AGP 插件怎么工作

`dev.chromium.jni-zero` 使用 AGP 公共 Variant / Sources API。对每个 Android variant，它注册 `generate<Variant>JniZero`，运行 Chromium 的：

```text
jni_zero.py from-source --per-file-natives
```

然后解开生成的 srcjar，并通过 `addGeneratedSourceDirectory()` 把目录接到对应 variant 的 Java 编译输入。没有使用 `afterEvaluate`，也没有猜测 AGP 内部任务名称。

插件默认读取仓库根目录的 `jni-zero-bindings.txt`。在模块中只需应用插件：

```kotlin
plugins {
    id("com.android.application")
    id("dev.chromium.jni-zero")
}
```

需要更换清单位置时才配置：

```kotlin
jniZero {
    bindingsFile.set(rootProject.layout.projectDirectory.file("config/jni-bindings.txt"))
}
```

可单独查看生成结果：

```bash
./gradlew :app:generateDebugJniZero
```

输出位于：

```text
app/build/generated/jniZero/debug/java/
app/build/generated/jniZero/debug/headers/
app/build/generated/jniZero/debug/bindings.srcjar
```

校验已审阅的生成结果：

```bash
./gradlew :app:verifyJniZeroGolden
```

`:app:check` 已依赖该任务。校验会比较完整文件集合和逐字节内容，失败时报告首个不同文件与行。若 generator 或 JNI API 的变化是有意的，显式更新后必须审阅 diff：

```bash
./gradlew :app:updateJniZeroGolden
git diff -- testdata/jni_zero/golden
```

不要为了让构建通过而直接接受 golden 更新；生成的 JNI symbol、签名和 callback accessor 都属于需要审阅的边界变化。

Debug 的 arm64-v8a CMake 配置还会使用真实 Android toolchain 运行三个 C++ compile fixtures：

- 正确的 `JNI_<Class>_<Method>` 实现必须编译成功，证明测试环境有效。
- 完全缺失实现必须触发生成 header 的 static assertion。
- 返回类型错误的实现必须编译失败。

`./gradlew :app:assembleDebug` 会自动执行这些检查。fixtures 或校验脚本变化已加入 `CMAKE_CONFIGURE_DEPENDS`，不会因为已有 CMake 配置而漏测。预期失败的诊断保存在 ABI 构建目录的 `jni_zero_compile_tests/*.log`，用于确认失败来自被测 JNI 方法而非工具链配置。

## Release + R8 运行验证

Release 构建启用了 R8，并仅为这个可执行示例使用 debug signing key，使产物可以安装到测试设备。该签名配置不能复制到真实产品发布流程。

```bash
./gradlew :app:assembleRelease
./scripts/verify_release_jni_zero.sh "$ANDROID_SDK_ROOT/platform-tools/adb"
```

脚本安装 `app-release.apk`、启动 `MainActivity` 并读取 UI hierarchy，同时断言：

- Java -> C++：`Native add(20, 22) = 42`。
- C++ -> Java：`Java callback received: AGP`。

脚本第一个参数是 adb 路径，第二个可选参数是 APK 路径。已在 16 KB page-size 的 arm64 模拟器完成 minified Release 验证；APK 同时通过 v1/v2 签名检查和 `zipalign -P 16`。

Gradle 任务生成的 header 用于检查生成结果。真正参与 native 编译的 header 由 CMake 根据同一 binding 清单生成到 ABI 专属 `.cxx` 目录。

这是有意的边界：AGP 的公共 native Variant API 目前不能把 task-backed Provider 接入 CMake 参数集合。让 AGP 管 Java 生成、让 CMake 管 native 生成，可以避免依赖不稳定的 AGP 内部任务。两边读取同一清单并调用相同生成器，代价是一次很轻量的重复 Python 解析。

清单格式、字段约束与使用边界见 [binding 清单文档](docs/BINDINGS.md)。

## 新增一个 JNI 类

1. 在 Java 类中声明 `@NativeMethods` 接口，调用 `<ClassName>Jni.get()`。
2. 需要从 C++ 调用的 Java 方法加 `@CalledByNative`。
3. 在 `jni-zero-bindings.txt` 增加一行，声明 Java source、header basename、现有 native target 和 private callback 策略。
4. C++ 包含 `<ClassName>_jni.h`，实现 `JNI_<ClassName>_<MethodName>`，并调用 `DEFINE_JNI(<ClassName>)`。
5. 在第一次 JNI 调用前执行 `System.loadLibrary()`。

参考当前实现：

- Java API：[JniZeroDemo.java](app/src/main/java/com/example/jnizero/JniZeroDemo.java)
- C++ 实现：[native_bridge.cc](app/src/main/cpp/native_bridge.cc)
- Binding 声明：[jni-zero-bindings.txt](jni-zero-bindings.txt)
- CMake 集成：[CMakeLists.txt](app/src/main/cpp/CMakeLists.txt)
- AGP 配置：[app/build.gradle.kts](app/build.gradle.kts)

## 项目定位与使用边界

当前承诺维护的范围：

- 只处理本仓库拥有的 Java 源码。
- 使用 per-file natives，不做全程序注册和 symbol multiplexing。
- 支持 `@NativeMethods`、`@CalledByNative`、`@JNINamespace`。
- 支持 primitive、`String` 和普通 Java object/reference。
- 使用 CMake + NDK，并保持固定的 `System.loadLibrary()` / `JNI_OnLoad` / `InitVM()` 流程。
- 维护 R8、增量构建、configuration cache 和 16 KB page-size 正确性。

只有出现实际业务调用时，才增加 `@JniType` converter、多模块、flavor 专属 JNI、native mock 或 system class header，并为新增边界补测试。

明确不做：

- `generate-final`、`GEN_JNI`、`N` multiplexing 和 hashed names。
- `from-jar`、预编译 AAR 扫描、manual registration。
- dynamic feature、isolated split、`module_name` 和 package renaming。
- 面向其他项目发布通用 Maven Plugin、AAR 或 Prefab。
- 为没有业务使用方的 Chromium JNI Zero 功能做完整移植。

JNI Zero 的 generator、Java API 与 C++ runtime 通过显式 allowlist 固定在 [third_party/jni_zero](third_party/jni_zero/README.md)。正常构建只使用仓库内文件；同步上游是人工、可审阅的维护动作。后续阶段见 [迁移计划](docs/MIGRATION_PLAN.md) 和 [TODO](TODO.md)。

## 常见问题

`Vendored JNI Zero was not found`

确认仓库中的 `third_party/jni_zero` 完整，尤其是 `jni_zero.py`、`codegen/` 和 `java/src/`；不要在构建时从网络或外部 checkout 补文件。

`UnsatisfiedLinkError`

确认 Java 在调用前已经 `System.loadLibrary("jni_zero_demo")`，C++ 文件包含生成 header 且调用了 `DEFINE_JNI`。

生成器报告 private `@CalledByNative`

把 binding 行的第四个字段设为 `true` 会传入 `--allow-private-called-by-natives`。设为 `false` 时，方法需要改为包可见或 public。当前批量生成要求清单中所有 binding 使用相同值。

C++ 编译需要 C++20

当前 Chromium 生成的 definition macro 使用 `requires` 表达式，因此示例固定为 C++20。

Clang 报 `-Wunique-object-duplication` 未知

这是当前 NDK Clang 与 Chromium 生成 pragma 的兼容性 warning，不影响构建或 JNI 符号。

## 上游资料

- [JNI Zero 官方 README](https://chromium.googlesource.com/chromium/src/+/main/third_party/jni_zero/README.md)
- [Android Developers：扩展 AGP](https://developer.android.com/build/extend-agp)
- [Android Developers：JNI Tips](https://developer.android.com/ndk/guides/jni-tips)
- [Android Developers：支持 16 KB 页面大小](https://developer.android.com/guide/practices/page-sizes?hl=zh-cn)
