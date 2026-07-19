# Chromium JNI Zero 实现分析

## 结论

JNI Zero 不是单纯的 annotation processor，也不是只生成一层 JNI 函数。它由“逐源文件生成、可选的全程序注册/压缩、Java/C++ 运行时、构建系统元数据”四部分组成。AGP 迁移的难点主要是构建图，而不是 JNI 函数本身。

当前原型先移植逐源文件链路，并采用 per-file natives。这样每个生成的 `<Class>Jni.java` 自己声明 native 方法，不需要等待整个 APK 的 Java/native 依赖闭包。

## 本地源码角色

分析基于 `/Users/haoxiqiang/workspace/cloak-launcher/src/third_party/jni_zero`：

| 文件或目录 | 职责 |
| --- | --- |
| `jni_zero.py` | Python 3.8+ CLI；分派 `from-source`、`from-jar`、`generate-final` |
| `jni_generator.py` | 单批 Java/Jar 输入的主要生成流程 |
| `jni_registration_generator.py` | 收集全程序输入，生成 `GEN_JNI`、`N` 和注册/分发 C++ |
| `parse.py`、`java_types.py`、`proxy.py` | 正则解析、类型模型、proxy/native 方法模型 |
| `codegen/` | Java proxy、CalledByNative header、native header、注册代码生成 |
| `jni_zero.gni` | GN 构建图：生成 action、metadata 传播、registration、Java srcjar |
| `java/src/org/jni_zero` | `@NativeMethods`、`@CalledByNative`、测试 override 等 Java API |
| `jni_zero.h`、`jni_zero_internal.h` | native 公共 API、生成代码使用的内部 API |
| `jni_zero.cc`、`java_refs.cc`、`logging.cc` | JVM 初始化、引用生命周期、异常和日志 |
| `common_apis.*`、`default_conversions.*` | 集合、boxed type、数组等默认转换 |

## 两个方向的调用链

### Java -> C++

Java 源码：

```java
@NativeMethods
interface Natives {
    int add(int left, int right);
}
```

逐文件生成器创建 `<Class>Jni.java`。在 per-file 模式下，它直接声明 `nativeAdd()`；生成的 `<Class>_jni.h` 导出对应 JNI symbol，并把参数转换后转发到业务侧：

```cpp
int32_t JNI_Class_Add(int32_t left, int32_t right);
```

业务 `.cc` 包含生成 header，并用 `DEFINE_JNI(Class)` 实例化 definition macro。definition macro 还能在编译期检查实现函数是否缺失或签名不兼容。

### C++ -> Java

`@CalledByNative` 不需要 Java proxy。生成 header 直接调用 `JNIEnv` 的 class/method lookup API，并用静态原子变量缓存 `jclass` / `jmethodID`。C++ 通过生成的 `Java_Class_method()` 或 jobject subclass API 调回 Java。

R8 必须保留或至少不重命名这些成员，因此 `proguard.flags` 是运行正确性的一部分，不是可选优化。

## Chromium 的两阶段模式

普通 `generate_jni` 为每个源文件产出：

- `<Class>Jni.java`
- `<Class>_jni.h`
- `<Class>_shared_jni.h`
- placeholder srcjar
- 可供全局阶段消费的 Java 源或 `.jni.pickle`

全局 `generate_jni_registration` 再收集 Java 与 native 依赖闭包。

Debug 模式生成集中声明 native 方法的 `GEN_JNI`。Release 模式可以生成短名 `N`，按 JNI signature multiplex 多个方法，并在 C++ 侧用 switch 分发，从而减少导出 symbol 和字符串开销。

per-file 模式绕过全局阶段，优点是构建集成简单；代价是每个 native 方法保留独立 JNI symbol，二进制体积不如 multiplexing。

## GN 与 AGP 的差异

| Chromium GN | 当前 AGP / CMake 映射 |
| --- | --- |
| `generate_jni()` action | `GenerateJniZeroTask` + `add_jni_zero_codegen()` |
| `srcjar_deps` | `variant.sources.java.addGeneratedSourceDirectory()` |
| native target 对生成 action 的依赖 | CMake `add_dependencies()` |
| `jni_zero_java` | Chromium `java/src` 作为 app Java source |
| `component("jni_zero")` | CMake `jni_zero_runtime` static library |
| `shared_library_with_jni()` | AGP externalNativeBuild + CMake shared library |
| `generate_jni_registration()` | 不移植；本工程固定使用 per-file natives |
| GN metadata 传播 Java/native 闭包 | 不移植；使用本工程最小 binding 清单 |

GN 可以把 action output 同时接到 Java 和 native target，并通过 metadata 递归收集依赖。AGP 的 Java generated-source API 很稳定，但 native 参数集合必须在配置期确定，不能直接消费 task-backed Provider。因此当前实现不猜测 `configureCMake*` / `buildCMake*` 内部任务，而是让 CMake 拥有 native header 的生成依赖。

## 对迁移的约束

- Python 解析器没有 classpath，类型消歧依赖 import、包名和源码写法；必须保留 golden tests。
- 当前生成的 definition macro 使用 C++20 `requires`。
- 同一批输入的 header name 由 Java 文件 basename 派生，AGP 插件需要检测重名。
- `System.loadLibrary()` 和 `jni_zero::InitVM()` 都必须在第一次调用前完成。
- `@CalledByNative` 与 native 方法的 R8 rules 必须随本工程 Java 源一起维护。
- 本工程固定使用 per-file natives，不建立全局 Java/native registration 闭包。
- Chromium 官方 README 提到 annotation processor 验证 Python 类型解析；当前本地 `third_party/jni_zero` 树没有独立 processor 实现，因此移植时不能假设 AGP 自动获得这层校验，应以生成器测试和后续校验任务补足。

## 原型的运行时闭包

示例只需要基础引用、字符串和 JVM 初始化，因此 CMake 编译：

- `jni_zero.cc`
- `java_refs.cc`
- `logging.cc`
- 为 `JniInit.java` 生成的 native-to-Java header

没有编译 `common_apis.cc`，因为它还依赖一组由 `from-jar` 从 Android/JDK class 生成的 system JNI headers。只有出现实际复杂类型或 system class 调用时，才按类型白名单加入对应 conversion/header，不追求完整覆盖。
