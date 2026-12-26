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

生成的 Java 目录通过 AGP Sources API 注册。插件生成 CMake manifest，把每个 JNI source set
的 header 目录挂到对应 target，并添加共享 runtime 的 Prefab 依赖。`:jni-zero-api` 单独生成
runtime proxy 和 C++ 私有头，`:jni-zero-runtime` 使用同一份私有头构建共享库。

`generateJniZero` 是模块级入口。主要输出为：

```text
build/generated/jniZero/sourceSets/<name>/{java,headers}/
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

每个示例在 Java static initializer 中先调用 `JniZeroRuntime.ensureLoaded()`，再加载业务 `.so`。
共享 runtime 的 `JNI_OnLoad` 初始化 VM、应用 ClassLoader 和 runtime JNI 入口。类查找用点分
binary name，JNI descriptor 仍用斜线和 `$`。已缓存的类与方法 ID 继续绑定到首次查找的类。

生成的 Java reference 参数在调用期间借用，返回值使用 `ScopedJavaLocalRef`。安全指针的
Java 句柄会检查失效状态。C++→Java 的 `JniPtr` 短借用在回调结束时失效。`JniUniquePtr.destroy()`
调用创建端的 deleter，`JniRawPtr.release()` 只释放借用。C++ owner 必须覆盖长借用的使用期。

生成的 `DEFINE_JNI(...)` 使用 C++20 `requires` 检查实现是否存在、签名是否匹配。
R8 所需 keep rules 来自 vendored `proguard.flags`；Android library 会把它注册为
consumer ProGuard rules。

## libc++ 依赖与精简模式

两种模式都由 `libjni_zero_runtime.so` 持有 VM 和 ClassLoader。完整模式默认链接
`libc++_shared.so`。精简模式仍使用 NDK 的 C++20 头文件来编译模板、原子操作和
引用包装类，链接时不引入静态或动态 libc++。

仓库内各模块读取 `-PjniZeroMinimal=true`，将 `ANDROID_STL=none` 和
`JNI_ZERO_MINIMAL=ON` 传给 CMake。精简版 Prefab 附带
[`jni_zero_minimal.cmake`](../jni-zero-runtime/src/main/cpp/jni_zero_minimal.cmake)。
插件生成的 manifest 在导入 runtime 后，把它的编译和链接选项传递给业务 target。
这会影响同一 target 内的全部 C++ 源文件，包括手写的业务实现。

精简运行时用 pthread 保护指针 hook，用 C 分配函数处理类名和长日志。两种模式均通过
原子缓存发布系统类和方法 ID，避免函数内静态对象的动态初始化依赖 C++ ABI 守卫函数。
精简模式省略 `default_conversions.cc`，保留基本类型装箱和拆箱。生成器仍按 Java
注解生成调用，依赖默认容器转换的绑定会在编译 C++ 时失败。

接入步骤见 [精简模式](../README.md#精简模式)，验证方式见 [测试说明](TESTING.md#精简模式)。

## 固定约束

- 插件当前只接受 AGP `9.5.3`。AGP 没有公开的 task-backed native include API，因此
  插件在一处接入 `pre<Variant>Build`，避免 CMake task 抢跑。
- parser 使用 JDK 17 AST 和当前 source set 的 token 索引。普通 JNI 类型采用白名单。
- 一个类只允许一个 nested `@NativeMethods` interface。
- native 和 callback 方法都不能重载。
- header 名来自 Java 顶层类名，同一 source set 内必须唯一。

## 上游代码

`third_party/jni_zero/REVISION` 固定 Chromium revision。本仓库只同步当前 runtime 需要的
文件，不包含 Chromium Python 生成器。更新规则见
[`third_party/jni_zero/README.md`](../third_party/jni_zero/README.md)。
