# 设计说明

## 目标

本工程解决一个范围明确的问题：在 Android Gradle 构建中，根据模块内的 Java 注解生成
JNI Zero Java proxy 和 C++ header。

保留的 Chromium 概念包括 `@NativeMethods`、`@CalledByNative`、`@JNINamespace`、
生成 header 的调用约定和 JNI Zero runtime。生成器和构建集成由本工程实现。

## 构建链

每个应用插件的 Android 模块都有一组 cacheable Gradle task：

```text
Java sources
  -> JDK 17 AST parser
  -> binding model
  -> Java proxy / C++ headers / JSON report
```

生成的 Java 目录通过 AGP Sources API 注册。插件同时生成 CMake manifest，把每个 JNI
source set 的 header 目录挂到对应 target，并把 `JniInit_jni.h` 挂到 runtime target。
CMake 只消费生成结果，不扫描 Java，也不运行生成器。

`generateJniZero` 是模块级入口。主要输出为：

```text
build/generated/jniZero/sourceSets/<name>/{java,headers}/
build/generated/jniZero/runtime/headers/
build/generated/jniZero/cmake/jni-zero-libraries.cmake
build/reports/jniZero/
```

## 为什么使用 per-file natives

Chromium 还支持收集完整 Java/native 依赖图，再生成集中注册、短名和 multiplexing。
本工程没有这一步。每个 `<Class>Jni.java` 直接声明自己的 native 方法，构建关系只需要
在当前模块和 source set 内闭合。

代价是保留更多 JNI symbol，产物体积不如 Chromium 的全程序优化；好处是 Gradle/CMake
接入简单，新增类也不需要维护 binding 清单。

## 模块和 source set

插件只扫描当前 Gradle 模块声明的 Java 目录，不扫描依赖模块、JAR 或 AAR。每个 JNI
source set 映射到一个 CMake target；不同 source set 的 header 不会互相暴露。

`main` 默认使用 `src/main/java`。额外目录和 target 通过 `jniZero.sourceSet(...)`
声明，当前对所有 variants 生效。详细配置见 [SOURCE_SETS.md](SOURCE_SETS.md)。

## 运行时边界

每个示例 `.so` 在 Java static initializer 中通过 `System.loadLibrary()` 加载，并在
`JNI_OnLoad()` 中调用 `jni_zero::InitVM(vm)`。当前各 native library 不共享业务状态。

生成的 reference 参数只在调用期间借用，reference 返回值使用
`ScopedJavaLocalRef`。示例没有保存 global ref、native pointer 或跨调用对象，因此也没有
额外销毁协议。以后若引入这些对象，需要先明确 owner 和释放入口。

生成的 `DEFINE_JNI(...)` 使用 C++20 `requires` 检查实现是否存在、签名是否匹配。
R8 所需 keep rules 来自 vendored `proguard.flags`；Android library 会把它注册为
consumer ProGuard rules。

## 固定约束

- 插件当前只接受 AGP `8.13.2`。AGP 没有公开的 task-backed native include API，因此
  插件在一处接入 `pre<Variant>Build`，避免 CMake task 抢跑。
- parser 只使用 JDK 17 AST，不做完整 classpath 类型分析；支持类型采用白名单。
- 一个类只允许一个 nested `@NativeMethods` interface。
- `@CalledByNative` 只支持 static 方法；native 和 callback 方法都不能重载。
- header 名来自 Java 顶层类名，同一 source set 内必须唯一。

## 上游代码

`third_party/jni_zero/REVISION` 固定 Chromium revision。本仓库只同步当前 runtime 需要的
文件，不包含 Chromium Python 生成器。更新规则见
[`third_party/jni_zero/README.md`](../third_party/jni_zero/README.md)。
