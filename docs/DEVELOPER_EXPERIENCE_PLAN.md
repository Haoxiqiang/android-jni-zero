# JNI Zero 开发者无感知改进计划

## 第一原则

本工程存在的首要意义，是让 JNI 边界由 Java 注解和 C++ 类型系统表达，并消除开发者手工维护 Java source、header 名、JNI symbol 和生成参数之间的映射。

目标工作流只有两类业务改动：

1. Java 声明 `@NativeMethods` / `@CalledByNative` / `@JNINamespace`。
2. C++ 包含 `<ClassName>_jni.h`，实现生成签名并调用 `DEFINE_JNI(ClassName)`。

新增普通 JNI 类时，不应修改 Gradle、CMake、binding 清单或 generator 参数。

## 当前问题

`jni-zero-bindings.txt` 已经消除了 Gradle 与 CMake 的双重 source 声明，但仍要求开发者逐类填写：

- Java source。
- header basename。
- native target。
- private callback 策略。

这些字段在当前单 Android 模块、单 native target 的工程中都可以通过约定推导。清单属于有价值的迁移过渡层，但不符合最终的零手工映射目标。

另一个约束是：上游 `jni_zero.py from-source` 不能直接接收整个 Java source tree。无 JNI 方法的 Java 文件会导致该次生成提前结束。因此自动发现必须在调用上游生成器之前完成，并且 Gradle 与 CMake 必须共用同一套发现规则。

## 目标架构

### 单一构建 façade

新增一个项目自有的构建入口，例如 `tools/jni_zero_codegen.py`。它是内部工具，不是业务 API，负责：

1. 在约定的 Java source roots 中扫描 `.java`。
2. 使用可测试的 Java 词法发现逻辑识别 JNI Zero 注解，忽略注释和字符串中的伪匹配。
3. 从 Java 文件名推导 header basename。
4. 拒绝重复 basename、越界路径、空发现结果等不明确状态。
5. 封装本项目固定的 per-file generator flags。
6. 调用 vendored `jni_zero.py`。
7. 输出机器生成的 binding report，供诊断和测试使用。

Gradle 与 CMake 只调用这一个 façade，不各自实现注解扫描，也不再复制 generator flags。

### 约定优于配置

当前默认约定：

- Java root：Android 模块的 `src/main/java`。
- native target：模块级配置一次，当前为 `jni_zero_demo`。
- header basename：Java 文件名去掉 `.java`。
- private `@CalledByNative`：工程统一启用。
- 生成模式：per-file natives、C++20。

未来出现多个 source root 或多个 native target 时，增加模块级分组配置；不恢复全局逐文件清单。

### 可观察而非魔法

“无感知”只表示正常开发不需要配置，不表示构建行为不可见。每次生成都应产生类似下面的 report：

```text
build/generated/jniZero/debug/bindings.json
```

report 至少包含：

- 发现的 Java source。
- package、`@JNINamespace` 和 header basename。
- 生成的 Java/header 文件。
- 使用的生成器 revision 和固定 flags。

构建失败应明确指出 source root、冲突文件和修复方法。

## 分阶段实施

### DX-1：自动发现 façade

- 实现独立、可测试的 Java source discovery。
- 支持 `@NativeMethods` 和仅包含 `@CalledByNative` 的文件。
- 忽略注释、字符串和无 JNI 注解文件。
- 推导 header basename，检测同名 Java 文件冲突。
- 集中封装当前 generator flags。
- 输出稳定、有序的机器 binding report。

验收：给 façade 一个包含业务类、普通 Java 类和伪注解文本的 source root，只生成真实 JNI 类。

### DX-2：AGP 零配置接入

- `GenerateJniZeroTask` 的输入改为 source roots 和 façade。
- 默认使用当前模块 `src/main/java`，不要求 `bindingsFile`。
- source tree 中任意 Java 文件增删都能正确使任务失效。
- 删除 `JniZeroBindings` 解析逻辑和 `bindingsFile` extension。
- 保持公共 Variant Sources API、cacheable task 和 configuration cache。

验收：新增一个 JNI Java 类时不修改 Gradle；生成 Java proxy 自动进入对应 variant 编译。

### DX-3：CMake target 级接入

- 提供一次性的 `configure_jni_zero_target(target, java_root)`。
- CMake 调用同一 façade发现 source 并生成所有 header。
- 自动建立 Java source、façade、上游 generator 到 native target 的依赖。
- 自动添加 generated include directory。
- 删除 CMake 的手写 binding 清单解析。

验收：新增 JNI 类时不增加 CMake codegen 调用；现有 native target 自动获得新 header。

### DX-4：删除过渡清单

- 删除 `jni-zero-bindings.txt`。
- 将当前清单文档改为自动发现与诊断文档。
- Golden 更新任务从发现结果自动确定完整文件集合。
- binding report 只生成到 `build/`，不提交、不要求开发者维护。

验收：仓库中不存在任何需要逐 JNI 类维护的构建映射。

### DX-5：回归验证

新增自动发现专项测试：

- 真实 `@NativeMethods` 自动发现。
- 只有 `@CalledByNative` 的类自动发现。
- 无注解 Java 文件被忽略。
- 注释和字符串里的伪注解被忽略。
- 重复 header basename 明确失败。
- 新增/删除 JNI 类后不存在陈旧输出。
- source 变化正确使 Gradle task 和 CMake 配置失效。

继续执行现有验收：

- generator golden。
- C++ 正确/缺失/错误签名 compile fixtures。
- Debug 四 ABI。
- minified Release + R8 双向设备运行。
- configuration cache。
- 16 KB ELF/ZIP 对齐。

## 开发者体验验收标准

完成以上阶段后，必须同时满足：

1. 新增 JNI 类只修改 Java API 和 C++ 业务实现。
2. 不修改 Gradle、CMake、清单或 generator flags。
3. 删除 JNI 类后，生成代码不会残留。
4. 构建日志或 binding report 能解释每个生成文件来自哪里。
5. 重复类名、错误签名和缺失实现都在构建期给出明确错误。
6. 自动发现不扩大到 jar/AAR、外部依赖或未承诺的 variant 能力。

## 非目标

- 不把 source discovery 做成通用 Android classpath scanner。
- 不扫描 jar/AAR 或依赖模块。
- 不自动猜测一个 Java 类属于哪个多个 native target。
- 不为了零配置引入 AGP internal API。
- 不隐藏生成产物、上游 revision 或失败原因。

项目追求的是“业务开发零逐类映射、构建维护者仍可观察和审阅”，而不是不可诊断的隐式魔法。
