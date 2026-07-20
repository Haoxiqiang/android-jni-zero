# 多 Android library 与 JNI source set

## 先理解两个名字

- `nativeLibrary("name")`：`name` 是 CMake 中 `add_library(name ...)` 定义的 library；
  Java native 方法最终由它实现。
- `sourceSet("name")`：一组 Java 源码目录，它们生成的 JNI headers 只提供给指定的
  native library。

Android module 是自动发现和生成的最高边界。插件只扫描当前 module 声明的 Java
sources，不扫描依赖 module、JAR 或 AAR。JNI Java 声明和实现它的 CMake library 必须
属于同一个 Gradle module。

## 常用配置：一个 native library

每个 module 已经有一个名为 `main` 的 JNI source set，并自动扫描 `src/main/java`：

```kotlin
jniZero {
    nativeLibrary("feature_jni")
}
```

对应的 CMake library：

```cmake
add_library(jni_zero_runtime STATIC ...)
add_library(feature_jni SHARED feature_bridge.cc)
target_link_libraries(feature_jni PRIVATE jni_zero_runtime)

# 必须位于所有相关 add_library() 之后。
include("${JNI_ZERO_LIBRARIES_FILE}")
```

`jni_zero_runtime` 是 runtime library 的默认名字。只有 CMake 使用其他名字时才覆盖：

```kotlin
jniZero {
    nativeLibrary("feature_jni")
    runtimeLibrary("feature_runtime")
}
```

## 高级配置：多个 Java 目录或 native libraries

```kotlin
jniZero {
    nativeLibrary("feature_core_jni")

    sourceSet("media") {
        javaSources("src/mediaJni/java")
        nativeLibrary("feature_media_jni")
    }
}
```

`main` 仍指向 `src/main/java` 和 `feature_core_jni`。`media` 目录会自动加入 Android main
Java source set，其 JNI headers 只会挂到 `feature_media_jni`。一个 source set 也可以包含
多个目录：

```kotlin
sourceSet("media") {
    javaSources("src/mediaJni/java", "src/sharedMedia/java")
    nativeLibrary("feature_media_jni")
}
```

当前所有 JNI source sets 对全部 variants 生效；flavor/build-type 专属 JNI 尚不支持。

配置约束：

- source set 名以字母开头，只包含字母、数字、`_`、`-`。
- `nativeLibrary` 和 `runtimeLibrary` 必须是安全且真实存在的 CMake library 名。
- 一个 native library 只能对应一个 JNI source set；多个目录应写在同一次
  `javaSources(...)` 中。
- 不同 source sets 的 Java 目录不能相同或相互嵌套。
- 不同 source sets 不能生成相同的 header basename。

## CMake manifest

插件通过 AGP 公共 DSL 注入 `JNI_ZERO_LIBRARIES_FILE`。生成的 manifest 会：

1. 检查配置的 native/runtime libraries 是否已由 CMake 声明。
2. 把每个 source set 的 generated headers 加到对应 native library。
3. 把 `JniInit_jni.h` 所在目录加到 runtime library。

Manifest 不负责业务 library 间的 `target_link_libraries()`、`.so` 加载顺序或
`JNI_OnLoad()`；这些 ownership 仍由 module CMake 和 Java `System.loadLibrary()` 明确表达。

## 任务和输出

以 main/media 两套 source sets 为例：

```text
generateMainJniZero
generateMediaJniZero
generateJniZeroRuntime
writeJniZeroModuleMetadata
generateJniZero
```

`generateJniZero` 是 module lifecycle task。实际输出：

```text
build/generated/jniZero/
  sourceSets/main/{java,headers}/
  sourceSets/media/{java,headers}/
  runtime/headers/
  cmake/jni-zero-libraries.cmake
build/reports/jniZero/
  sourceSets/main.json
  sourceSets/media.json
  runtime.json
  module.json
```

`module.json` 使用 `runtimeLibrary`、`sourceSets`、`nativeLibrary` 和 `javaSources` 字段，
它是只读诊断结果，不是开发者需要维护的 binding 清单。

Golden 由各 module 自己拥有：

```bash
./gradlew :module:verifyJniZeroGolden
./gradlew :module:updateJniZeroGolden
```

## Android library 与 R8

插件应用于 Android library 时会自动把 vendored `proguard.flags` 注册为 consumer ProGuard
rules，使最终 application 的 R8 保留 `@CalledByNative` callback。

本仓库使用 `:jni-zero-api` 统一提供 `org.jni_zero` annotations 和 `JniInit`：

- app 使用 `implementation(project(":jni-zero-api"))`。
- library 使用 `compileOnly(project(":jni-zero-api"))`。
- 避免每个 AAR 重复打包同一组 `org.jni_zero` classes。

当前验证工程包括单 source set 的 `:libraries:jni-alpha`，以及 main/media 双 source set 的
`:libraries:jni-beta`。这套能力只解决仓库内多 Android library，不扩展为 Maven plugin、
AAR 扫描器、Prefab 发布系统或跨 module native 依赖图推导器。
