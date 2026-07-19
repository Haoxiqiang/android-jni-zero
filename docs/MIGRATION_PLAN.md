# JNI Zero 独立工程复用计划

## 目标

本项目的目标不是做一个通用 JNI Zero 发行版，也不是完整复刻 Chromium 的 GN 构建能力，而是把 JNI Zero 这套**表意明确、边界清晰**的 JNI 定义方式稳定地用于当前独立工程：

- Java 用 `@NativeMethods` 声明 Java -> C++ 边界。
- Java 用 `@CalledByNative` 声明 C++ -> Java 边界。
- 业务代码通过 `<ClassName>Jni.get()` 调用，不直接书写 JNI symbol。
- C++ 只实现生成 header 给出的 `JNI_<Class>_<Method>` 接口。
- 生成代码、运行时和业务代码各自有明确所有权，升级时可以独立核对。
- 新增普通 JNI 类时，开发者只写 Java 声明和 C++ 实现，不维护逐类构建映射。
- AGP task 直接实现并调用 JVM codegen，生产构建不启动 Python。

开发者友好和消除手工映射是第一优先级。实现范围仍按“本工程是否实际需要”决定；没有明确使用方的 Chromium 能力不进入迁移范围。

## 使用边界

### 支持并承诺维护

- 当前仓库内自有的 Java 源码，不扫描外部依赖。
- `com.android.application`；仓库内出现 Android library 时复用同一内部插件。
- CMake + NDK 构建。
- per-file natives 模式。
- `@NativeMethods`、`@CalledByNative`、`@JNINamespace`。
- primitive、`String` 和普通 Java object/reference 的双向传递。
- `System.loadLibrary()`、`JNI_OnLoad`、`jni_zero::InitVM()` 组成的固定加载流程。
- Debug/Release 使用同一种绑定语义。
- R8 keep rules、configuration cache、增量生成和 16 KB page size。

### 按业务需求再增加

以下能力只有出现真实调用场景并补齐测试后才接入：

- `@JniType` 和自定义转换；采用类型白名单，不追求 Chromium 全部 conversion。
- 多 Android library 模块和模块级 source/native groups（已实现，不使用 binding 清单）。
- build type / flavor 专属 JNI 源。
- `setInstanceForTesting()` 等 native mock 测试能力。
- system Java class 的生成 header。

### 明确不做

- `generate-final`、`GEN_JNI`、`N` multiplexing 和 hashed JNI names。
- Chromium 全程序 Java/native 依赖闭包与 GN metadata 传播。
- `from-jar`、预编译 AAR 扫描、manual `RegisterNatives()`。
- dynamic feature、isolated split、多个 `GEN_JNI` namespace 和 `module_name`。
- package prefix、重打包和 class renaming。
- 旧式 Java `native` keyword 的兼容迁移。
- 面向外部项目的 Maven Plugin、AAR、Prefab 发布。
- 覆盖任意 AGP/Gradle/NDK 版本的通用兼容矩阵。
- 为没有业务使用方的 JNI Zero API 做完整移植或性能优化。

如果以后确实需要上述能力，应先更新本节的边界和验收标准，再实现代码，而不是预先把 Chromium 构建系统搬过来。

## 目标目录形态

独立化完成后，仓库内部维护一份固定 revision 的最小 JNI Zero 子集：

```text
third_party/jni_zero/
  REVISION
  LICENSE
  java/                      本工程使用的 annotations/runtime
  *.h / *.cc                 最小 C++ runtime
build-logic/
  jni-zero-codegen/          纯 JVM parser、IR 与 Java/C++ emitters
  ...                        仅供本仓库使用的 AGP adapter
app/                         业务调用与 C++ 实现
```

`build-logic` 是工程内部的构建封装，不作为公共插件发布。JNI Zero 上游同步通过明确 allowlist 完成，避免把 Chromium sample、benchmark、GN rules 和未使用的 conversions 一起带入。

## 阶段 A：行为基线（已完成）

- 分析 Chromium README、生成器、GN rules、sample 与 runtime。
- 实现 per-file AGP task 和 CMake codegen。
- 覆盖 Java -> C++、C++ -> Java 和 JVM 初始化。
- 验证四 ABI、JNI 导出 symbol、configuration cache、lint 和 16 KB 模拟器运行。

验收结果：示例在 16 KB 模拟器显示 `Java callback received: AGP` 和 `Native add(20, 22) = 42`。

## 阶段 B：工程自包含（已实现，待独立环境验收）

1. 根据当前实际调用生成最小文件 allowlist。
2. 把 generator、Java annotations/runtime、native runtime、`LICENSE` 同步到仓库。
3. 写入上游 `REVISION`，禁止 generator/Java/native 使用不同版本。
4. 将 Gradle 和 CMake 从外部 `chromiumSrcDir` 切换到仓库内相对路径。
5. 增加同步说明；只允许显式执行上游同步，不在普通构建中联网。
6. 在干净 checkout、没有 Chromium 源码的环境中构建 APK（待做）。

当前结果：生成器、Java API、C++ runtime、`LICENSE` 与 `REVISION` 已按 allowlist 内置；Gradle/CMake 已切换到仓库相对路径，普通构建不联网。已在现有工作区完成离线 Debug 四 ABI 构建，仍需用全新 checkout 完成最终独立环境验收。

## 阶段 C：统一绑定声明（过渡阶段，已完成）

过渡期曾使用 `jni-zero-bindings.txt` 作为业务 binding 清单；该机制现已被 AGP 内置 JVM 自动发现替代。历史设计表达：

- Java source。
- 归属的 native target。
- header basename。
- 是否允许 private `@CalledByNative`。

namespace 不在清单重复填写，由 Java package / `@JNINamespace` 直接定义。Gradle task 与 CMake codegen 都从清单获取相同输入和 flags；清单只描述本工程需要的字段，不设计成通用 DSL。

验收结果：现有 `JniZeroDemo` 已移除 Gradle/CMake 双重 source 声明。该阶段证明了两条生成链路可以共享同一事实来源，但逐类清单仍然暴露构建细节，将由下一阶段替代。

## 阶段 C2：注解驱动的自动映射（下一优先级）

以 Java 注解为 JNI source 的唯一事实来源：

1. 将当前支持的 JNI Zero 解析和生成能力直接移植为纯 JVM codegen。
2. Gradle 默认扫描模块 `src/main/java`，不要求开发者配置 Java 文件。
3. AGP task 同时生成 Java 和 headers；CMake只消费输出，不运行生成器。
4. 生成机器 binding report 用于诊断，不作为手写输入提交。
5. 删除 `jni-zero-bindings.txt`、Gradle/CMake清单解析和生产构建的 Python依赖。

验收标准：新增或删除 JNI 类时，只修改 Java/C++ 业务文件；Gradle、CMake 和清单零改动；在没有 Python 的环境完成构建。详细设计见 [开发者无感知改进计划](DEVELOPER_EXPERIENCE_PLAN.md) 和 [JVM Codegen 迁移计划](JVM_CODEGEN_PLAN.md)。

## 阶段 D：迁移实际业务

1. 盘点本工程现有 Java/C++ JNI 边界。
2. 优先迁移边界简单、没有手工注册的调用。
3. Java 侧改为 nested `@NativeMethods`；C++ 侧按生成 header 修正签名。
4. 每迁移一组接口，删除对应手写 JNI glue，避免两套入口并存。
5. 对对象生命周期明确 owner、`long native<ClassName>` 和释放路径。
6. 在 Release + R8 下验证每组已迁移调用。

验收标准：业务 JNI API 的 Java 声明就是边界文档；不再需要从手写 symbol 推断调用关系。

## 阶段 E：维护与验收（进行中）

只维护覆盖已支持边界的测试：

- generator golden test：已覆盖 `@NativeMethods`、`@CalledByNative`、namespace、`String` 和 primitive；完整文件集合与内容接入 Gradle `check`。
- C++ compile test：已在 arm64-v8a Android toolchain 下验证正确签名成功、缺失实现失败、错误返回类型失败，并核对诊断来自目标 JNI 方法。
- Android 端到端测试：已通过可重复脚本安装 minified Release，并在 16 KB arm64 模拟器验证 Java -> C++、C++ -> Java 和加载时序。
- 构建测试：增量、configuration cache、arm64-v8a、16 KB page size。
- 上游同步测试：revision 变化时生成结果差异必须可审阅。

## 新功能准入规则

增加 JNI Zero 能力前，同时满足：

1. 当前工程已有明确业务调用方。
2. per-file 和现有基础类型无法表达该边界。
3. 新能力能写成明确的支持范围，而不是“兼容 Chromium 全部行为”。
4. 有生成结果测试、C++ 编译测试或 Android 运行测试。
5. 不破坏现有 Java 声明方式和 C++ ownership 边界。

不满足以上条件的能力保留在非目标列表，不进入 TODO。
