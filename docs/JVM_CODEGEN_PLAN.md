# AGP 内置 JVM Codegen 迁移计划

> 状态：核心迁移已完成。本文保留设计决策与验收边界；完成情况以 `TODO.md` 为准。

## 目标

生产构建不调用 Python，也不要求开发机安装 Python。当前工程使用到的 JNI Zero 解析和生成能力直接移植为纯 JVM codegen，并由 AGP plugin 的 cacheable task 在 Gradle 进程内调用。

最终构建链路：

```text
Java annotations
    -> GenerateJniZeroTask
    -> JVM parser / IR / emitters
    -> generated Java + C++ headers + binding report
    -> javac / R8 + CMake / NDK
```

CMake只消费 AGP 已生成的 header，不再运行 Python、Java CLI 或另一套 generator。

## 为什么不是调用 Python

- Python 环境、模块加载和进程启动都不属于 Android/AGP 的标准工具链。
- AGP 无法理解 Python 内部的输入输出关系，只能依赖外围声明保证增量正确。
- Python generator 与 Gradle task 分属两个错误模型，诊断对 Android 开发者不直接。
- 当前工程只需要 JNI Zero 的明确子集，完整保留上游通用生成器成本过高。
- 纯 JVM 实现可以直接使用 Gradle Provider、Worker、Build Cache 和 configuration cache。

上游 Python 在迁移期只作为行为参考；正常任务、CMake 和 CI 不调用它。JVM 输出通过已提交的 golden、C++ compile fixtures 和设备测试验证后，从 vendor allowlist 删除 Python 文件。

## 模块结构

```text
build-logic/
  jni-zero-codegen/
    src/main/java/dev/chromium/jnizero/codegen/
      JniZeroCodegen.java     稳定入口与生成流程编排
      JniSourceParser.java    JDK Java Compiler API -> IR
      Binding/Jni*.java       与 AGP/CMake 无关的 package-private JNI model
      JavaProxyEmitter.java   Java proxy emitter
      CppHeaderEmitter.java   shared/unshared header emitter
      CppMacroWriter.java     C++ 宏续行与格式约束
      BindingReportWriter.java 诊断 report
      StrictTemplate.java     零依赖命名占位符渲染器
    src/main/resources/dev/chromium/jnizero/codegen/templates/
      *.tpl                   可独立阅读的 Java/C++/JSON 输出骨架
  src/main/java/dev/chromium/jnizero/
    GenerateJniZeroTask.java  Gradle 输入输出与 codegen 调用
    JniZeroPlugin.java        AGP variant/source wiring
```

`jni-zero-codegen` 不依赖 AGP。AGP 插件依赖它并直接调用 Java API，这样解析/生成逻辑可以单元测试，也不会被 Gradle task 生命周期污染。

模板只定义输出结构，不包含循环、条件或表达式；所有语义判断保留在 typed emitter 中。模板维护约束见 `CODEGEN_TEMPLATES.md`。

## 支持子集

只移植当前承诺维护的语义：

- `@NativeMethods` nested interface。
- `@CalledByNative` static method。
- `@JNINamespace`。
- primitive、`String`，以及 runtime `JniInit` 使用的 `Object` / `Object[]`。
- per-file native methods。
- Java proxy、shared header、unshared header。
- `DEFINE_JNI` 的正确/缺失/错误签名检查。
- `JniInit` 所需 header。
- 确定性 Java proxy 输出；当前业务没有 testing override，因此不移植。

明确不移植：

- `generate-final`、`GEN_JNI`、multiplexing、hashed names。
- jar/AAR 扫描、manual registration。
- package rewriting、module_name、dynamic feature。
- 未出现业务调用的 conversions。

遇到未支持的注解、类型或声明形式时必须在生成阶段明确失败，不能退回 Python 或静默生成近似代码。

## 解析与中间模型

### Java AST

使用 JDK 17 的标准 Java Compiler Tree API（`JavacTask`、`CompilationUnitTree`、`ClassTree`、`MethodTree`）解析源码，不使用正则表达式发现注解，也不依赖 javac internal package。

只执行 parse，不要求 Android classpath 完整类型分析。支持类型由项目白名单解析；无法确定的类型直接报告 source、line、column 和声明。

### 稳定 IR

parser 输出与 Gradle、AGP 和文件模板无关的 immutable model，至少包含：

- package、Java class/name/path。
- JNI namespace。
- native/callback 方法、static/instance、参数和返回类型。
- Java type、JNI descriptor、C++ wrapper type。
- nullability 和测试 override 信息。
- header basename 与最终 symbol。

Java/C++ emitters 只能读取 IR，不重新解析源码。这样同一语义不会在两个 emitter 中重复判断。

## 分阶段实施

### JVM-1：parser 与 IR

- 建立独立 `jni-zero-codegen` 模块。
- 自动扫描 `src/main/java`。
- 用 Java AST 发现真实注解，天然忽略注释和字符串。
- 建立 primitive、String、object/reference 类型白名单。
- 检测重复 header basename、重复 native 方法和不支持语法。
- 添加 parser 单元测试和位置明确的错误信息。

验收：对现有 `JniZeroDemo.java` 生成稳定 IR；普通类和伪注解不进入 IR。

### JVM-2：Java proxy emitter

- 生成 `<ClassName>Jni.java`。
- 覆盖 native declaration、Natives implementation、testing override、cast 和 imports。
- 输出顺序和换行固定。
- 与已提交 Java golden 逐字节比较。

验收：现有 App 在不调用 Python 的情况下完成 javac 和 R8。

### JVM-3：C++ header emitter

- 生成 shared/unshared headers。
- 生成 Java -> C++ boundary symbols 和 `DEFINE_JNI` compile checks。
- 生成 C++ -> Java class/method cache accessors。
- 生成 `JniInit` header。
- 与已提交 header golden 逐字节比较。

验收：现有正确实现编译成功；缺失实现和错误签名 fixtures 继续按预期失败。

### JVM-4：AGP 模块级分组生成

- `GenerateJniZeroTask` 直接调用 JVM codegen API，删除 `ExecOperations` 和 Python executable。
- 每个 module/source group 使用独立 cacheable generation task 输出 Java、headers 和 report；Debug/Release 使用同一语义和产物。
- `generateJniZero` 作为模块级 lifecycle 聚合 group、runtime 和 CMake metadata tasks。
- 所有 Android variants 通过公共 Sources API消费生成 Java。
- 生成任务接入 variant pre-build，使直接执行 CMake build task 时 header 也先生成。
- CMake只包含稳定 generated header 目录，删除所有 codegen custom command。

当前 AGP 8.13.2 的原生构建任务图已经确认 `configureCMake<Variant>` 依赖 `pre<Variant>Build`。实现时优先寻找公共 lifecycle hook；如果 AGP 没有公开 native generated-header API，则把唯一的 task-name adapter 隔离起来，增加精确 AGP 版本检查和 task-graph 集成测试，不把该兼容逻辑扩散到 codegen。

验收：`assembleDebug`、`assembleRelease` 和直接执行 `buildCMakeDebug[arm64-v8a]` 都不调用 Python且不会缺 header。

### JVM-5：移除 Python 生产依赖

- 删除 Gradle/CMake 的 `pythonExecutable`、`find_package(Python3)` 和 Python命令。
- 删除正常构建不再需要的 vendored `*.py` 与 `codegen/*.py`。
- 更新 allowlist、REVISION 同步说明和许可证清单。
- 删除 `jni-zero-bindings.txt` 和过渡 parser。
- Python parity 检查只在迁移完成前使用；最终 CI 不安装 Python。

验收：在 PATH 中没有 `python` / `python3` 的干净环境完成 Debug、Release、golden 和 C++ compile tests。

## CMake消费模型

AGP task 在每个 module 内生成稳定目录：

```text
build/generated/jniZero/groups/<group>/java/
build/generated/jniZero/groups/<group>/headers/
build/generated/jniZero/runtime/headers/
build/generated/jniZero/cmake/jni-zero-targets.cmake
build/reports/jniZero/groups/<group>.json
build/reports/jniZero/module.json
```

CMake只做三件事：

1. 检查 generated header directory 存在。
2. 在所有 mapped targets 声明后包含生成的 manifest，由 manifest 将各 group/runtime header 目录加入所属 target。
3. 编译业务 C++ 与 JNI Zero runtime。

CMake不解析 Java、不发现注解、不推导 header，也不启动任何 generator。

## AGP 兼容性策略

- codegen engine 与 AGP 完全解耦，只依赖 JDK 17 标准 API。
- AGP adapter 只负责 source roots、task inputs/outputs、variant Java source 和 pre-build 顺序。
- 只支持并验证项目固定的 AGP/Gradle 组合，不做宽泛兼容矩阵。
- AGP 升级必须通过插件编译、task graph、configuration cache、直接 CMake task 和完整 Android 验收。
- 禁止在 codegen engine 中引用 `com.android.build.gradle.internal.*`。

## 最终验收

- 开发者新增 JNI 类只修改 Java 和 C++。
- 构建日志与 report 列出自动发现和生成映射。
- Gradle/CMake/CI 均不调用 Python。
- APK 不包含 Python文件或 codegen 输入。
- Debug/Release、R8、四 ABI、16 KB、golden、compile fixtures 和设备双向调用全部通过。
