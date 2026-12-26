# JNI source sets

一个 JNI source set 表示“一组 Java 源码及实现它们的一个 CMake target”。插件以 Android
模块为边界，不扫描依赖模块。

## 默认配置

每个模块都有 `main` source set，默认目录为 `src/main/java`：

```kotlin
jniZero {
    nativeLibrary("feature_jni")
}
```

`feature_jni` 必须与 CMake 中的 target 同名：

```cmake
add_library(feature_jni SHARED feature_bridge.cc)

# 放在相关 add_library() 之后
include("${JNI_ZERO_LIBRARIES_FILE}")
```

模块声明 `implementation(project(":jni-zero-runtime"))` 并启用 `android.buildFeatures.prefab`。
manifest 给各业务 target 添加共享 runtime 链接依赖。

## 额外目录或 target

下面的模块有 core 和 media 两组 JNI：

```kotlin
jniZero {
    nativeLibrary("feature_core_jni")

    sourceSet("media") {
        javaSources("src/mediaJni/java")
        nativeLibrary("feature_media_jni")
    }
}
```

额外目录会加入 Android main Java sources。`main` 生成的 headers 只提供给
`feature_core_jni`，`media` 只提供给 `feature_media_jni`。

一个 source set 可以包含多个目录：

```kotlin
sourceSet("media") {
    javaSources("src/mediaJni/java", "src/sharedMedia/java")
    nativeLibrary("feature_media_jni")
}
```

当前所有 JNI source sets 对全部 variants 生效。

示例应用在同一个 `main` source set 中保留 `src/main/java`，并根据
`-PjniZeroMinimal=true` 选择 `src/minimal/java`，默认选择 `src/full/java`。
这两个目录各自声明 `JniZeroExtensions`，每次构建只加入一个。CMake 为
`jni_zero_demo` 选择对应目录的 `cpp/extensions.cc`。该选择同时作用于 Debug 和 Release。

## 配置限制

- 名称以字母开头，只使用字母、数字、`_` 和 `-`。
- 每个 source set 必须指定一个存在的 CMake target。
- 一个 target 只能属于一个 source set。
- 不同 source set 的 Java 目录不能相同或相互嵌套。
- 不同 source set 不能生成同名 header。

插件生成的 CMake manifest 会检查 target 是否存在，并添加对应 include directory。
每个业务桥接类在加载自己的 `.so` 前调用 `JniZeroRuntime.ensureLoaded()`。
业务 target 之间的链接关系和业务 JNI 初始化仍由模块维护。

## 任务和输出

以 `main`、`media` 为例，生成任务是：

```text
generateMainJniZero
generateMediaJniZero
writeJniZeroModuleMetadata
generateJniZero
```

输出按 source set 隔离在：

```text
build/generated/jniZero/sourceSets/<name>/{java,headers}/
build/reports/jniZero/sourceSets/<name>.json
```

Golden 也由各模块独立维护：

```bash
./gradlew :module:verifyJniZeroGolden
./gradlew :module:updateJniZeroGolden
```

本仓库的 `jni-alpha` 展示单 source set，`jni-beta` 展示 `main`/`media` 两个 source set。
共享 runtime 的生成入口是 `:jni-zero-api:generateJniZeroRuntime`，它提供单份 proxy 和 C++ 私有头。
Android library 会自动携带 JNI Zero consumer ProGuard rules。
