# 多 Android library 与 native target 分组

## 所有权模型

Android module 是 JNI Zero 自动发现和生成的最高边界。每个 application/library module：

- 独立应用 `dev.chromium.jni-zero`。
- 只扫描自己声明的 Java source roots。
- 独立生成 Java proxy、C++ headers、runtime header、report 和 golden。
- 不扫描依赖 module、JAR 或 AAR。
- 通过 module 内的 group 将多个 source roots 映射到一个 CMake target。

JNI Java 声明和实现它的 CMake target 必须属于同一个 Gradle module。跨 module header
发布需要 Prefab 或独立 native artifact，不属于当前工程支持范围。

## Gradle 配置

每个 module 自动创建 `main` group，默认 source root 是 `src/main/java`：

```kotlin
jniZero {
    // 编译 jni_zero.cc、消费 JniInit_jni.h 的 target。
    runtimeTarget.set("feature_jni_runtime")

    groups.named("main") {
        nativeTarget.set("feature_core_jni")
    }

    groups.register("media") {
        sourceRoots.from(layout.projectDirectory.dir("src/mediaJni/java"))
        nativeTarget.set("feature_media_jni")
    }
}
```

Group source roots 会自动加入 Android main Java source set。当前所有 groups 对全部 variants
生效；flavor/build-type 专属 JNI 仍然不支持。

配置约束：

- group 名以字母开头，只包含字母、数字、`_`、`-`。
- native target 必须是安全的 CMake target 名。
- 一个 group 可以包含多个 source roots。
- 同一 module 内一个 native target 只能属于一个 group。
- source roots 不能相同或相互嵌套。
- 不同 group 不能生成相同 header basename。

## CMake 配置

插件通过 AGP 公共 DSL 注入 `JNI_ZERO_TARGETS_FILE`。CMake声明完所有 mapped targets 后包含：

```cmake
add_library(feature_jni_runtime STATIC ...)
add_library(feature_core_jni SHARED ...)
add_library(feature_media_jni SHARED ...)

include("${JNI_ZERO_TARGETS_FILE}")
```

生成 manifest 使用相对路径，将每个 group header directory 添加到对应 target，并把 runtime
header directory 添加到 `runtimeTarget`。声明的 target 不存在时，CMake configure 会报告
Gradle project path、group 和缺失 target。

Manifest 不负责业务 target 间的 `target_link_libraries()`、`.so` 加载顺序或
`JNI_OnLoad()`；这些 native ownership 仍由 module CMake和 Java `System.loadLibrary()` 明确表达。

## 任务和输出

以 main/media 两组为例：

```text
generateMainJniZero
generateMediaJniZero
generateJniZeroRuntime
writeJniZeroModuleMetadata
generateJniZero
```

其中 `generateJniZero` 是 lifecycle task。实际输出：

```text
build/generated/jniZero/
  groups/main/{java,headers}/
  groups/media/{java,headers}/
  runtime/headers/
  cmake/jni-zero-targets.cmake
build/reports/jniZero/
  groups/main.json
  groups/media.json
  runtime.json
  module.json
```

Golden 由 module 自己拥有：

```text
src/test/jniZeroGolden/
  main/{java,headers}/
  media/{java,headers}/
  runtime/{java,headers}/
```

执行：

```bash
./gradlew :module:verifyJniZeroGolden
./gradlew :module:updateJniZeroGolden
```

## R8 与 Java API

插件应用于 Android library 时会把 vendored `proguard.flags` 注册为 consumer ProGuard rules，
使最终 application 的 R8 能保留 library 内 `@CalledByNative` 方法。

本仓库使用 `:jni-zero-api` 统一提供 `org.jni_zero` annotations 和 `JniInit` Java class：

- app 使用 `implementation(project(":jni-zero-api"))`。
- library 使用 `compileOnly(project(":jni-zero-api"))`。
- 避免每个 AAR 重复打包同一组 `org.jni_zero` class。

## 当前验证工程

- `:libraries:jni-alpha`：main group → `jni_zero_alpha`。
- `:libraries:jni-beta`：main group → `jni_zero_beta_core`，media group → `jni_zero_beta_media`。
- `:app` 同时调用三个 library native targets，并在 Debug 类型矩阵和 Release/R8 设备脚本中验证结果。

这套能力解决仓库内多 Android library 的明确需求，但不扩展为通用 Maven plugin、AAR
扫描器、Prefab 发布系统或跨 module native 依赖图推导器。
