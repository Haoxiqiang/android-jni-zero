# TODO

本清单只服务当前独立工程。`P0` 是达到“脱离 Chromium checkout、可在本工程稳定复用”的必做项；可选能力只有出现真实业务需求才进入实现。

## P0：开发者无感知与无 Python 构建

- [x] 新建与 AGP 解耦的纯 JVM `jni-zero-codegen` 模块。
- [x] 使用 JDK Java Compiler Tree API 实现 parser 和稳定 JNI IR。
- [x] 默认发现模块 `src/main/java` 中真实使用 JNI Zero 注解的文件。
- [x] 忽略普通 Java 文件、注释和字符串中的伪注解。
- [x] 从 Java 文件名推导 header basename，并明确报告重复 basename。
- [x] 用 JVM emitter 生成 Java proxy，并通过现有 Java golden。
- [x] 用 JVM emitter 生成 shared/unshared headers 和 `JniInit` header。
- [x] 保持正确/缺失/错误签名 C++ compile fixtures 的现有行为。
- [x] `GenerateJniZeroTask` 进程内调用 JVM engine，删除 `ExecOperations`。
- [x] AGP task 同时输出 Java、headers 和 report，并接入 variant pre-build。
- [x] CMake改为只消费 generated headers，不调用任何 generator。
- [x] 生成有序的机器 binding report，仅用于诊断和测试。
- [x] 删除 `jni-zero-bindings.txt`、`JniZeroBindings` 和对应手写 DSL。
- [x] 删除 Gradle/CMake 的 Python调用和不再需要的 vendored Python文件。
- [x] 新增/删除 JNI 类时正确清理输出并使增量任务失效。
- [x] 添加自动发现的正向、忽略、伪注解和重复类名测试。
- [x] 对非法 `@NativeMethods` 容器、方法体、重载、默认 package 和不支持类型提供源码位置诊断。
- [x] 建立 JNI 标准类型双向覆盖矩阵：全部受支持 `Type` 的 proxy、descriptor、header、javac 与 NDK compile case。
- [x] 对全部 primitive array 和任意业务 object 保持明确的生成期负向覆盖。
- [x] 在 Debug APK/ART 上运行全部 12 个受支持类型的 Java → C++ → Java round-trip matrix。
- [x] 在无 Python、零逐类配置下复验 golden、直接 CMake task、四 ABI、R8、设备运行和 configuration cache。
- [x] 将 parser、JNI model、Java/C++/report emitter 从单体 `JniZeroCodegen` 中拆分。
- [x] 使用零依赖严格资源模板替代多行 Java/C++ 字符串拼接，模板禁止逻辑并校验缺失/多余占位符。
- [x] 使用 `CppMacroWriter` 统一生成 C++ 宏续行，禁止 emitter 手写 `\\\n`。
- [x] 为模板契约、特殊替换字符、宏续行与文件结尾补充 JVM 自测，并保持 reviewed golden 字节级一致。

## 已完成

- [x] 分析 Chromium JNI Zero README、本地生成器、GN rules、sample 与 runtime。
- [x] 创建 AGP / Gradle / CMake / NDK 示例。
- [x] 通过公共 Variant Sources API 注册每 variant Java 生成目录。
- [x] 实现 cacheable `GenerateJniZeroTask`。
- [x] 实现 CMake native header 生成依赖。
- [x] 接入 JNI Zero 最小 native runtime 与 `JniInit`。
- [x] 演示 `@NativeMethods`、`@CalledByNative`、`DEFINE_JNI` 和 `InitVM`。
- [x] 接入 Chromium R8 rules。
- [x] 验证四 ABI、JNI symbol、configuration cache 和 lint。
- [x] 在 16 KB page-size 模拟器完成双向 JNI 运行验证。
- [x] 明确本工程的支持边界、按需能力和非目标。

## P0：独立可用

- [x] 按实际使用文件建立 JNI Zero vendor allowlist。
- [x] 同步最小 Java API、C++ runtime 和 BSD `LICENSE` 到 `third_party/jni_zero`；JVM codegen 自研且不 vendor Python。
- [x] 增加 `REVISION`，记录并校验上游 Chromium revision。
- [x] 将 Gradle/CMake 输入切换为仓库内相对路径。
- [x] 删除正常构建对 `chromiumSrcDir` 和外部 Chromium checkout 的依赖。
- [x] 增加显式上游同步说明；普通构建禁止隐式联网或自动更新。
- [x] 用最小 binding 清单消除 Gradle/CMake 双重 source 声明（过渡实现）。
- [x] 让过渡实现中的新增 JNI 类只需要一条 binding 声明，不重复填写 generator flags。
- [x] 为已承诺能力添加 generator golden test。
- [x] 添加 C++ compile test，覆盖缺失实现和错误签名。
- [x] 添加 Release + R8 双向调用测试。
- [x] 在无 Chromium checkout、`.git`、`local.properties` 和既有构建目录的临时环境完成 Debug/Release 构建。
- [x] 建立最小 CI：JDK 17、arm64-v8a、configuration cache、16 KB ELF/ZIP 对齐。
- [x] 给 Gradle Wrapper 增加 distribution SHA-256。

## 业务迁移

- [x] 盘点本示例现有 JNI 边界和 native library 加载顺序。
- [x] 标记每个 Java object / native object 的 owner 与销毁路径；当前没有跨调用 native owner。
- [x] 选择无手工注册的 `JniZeroDemo` 作为叶子迁移基线。
- [x] Java 使用 nested `@NativeMethods`，C++ 按生成 header 实现。
- [x] 当前示例不存在遗留手写 `Java_*` glue 或 `RegisterNatives()`。
- [x] 为当前边界增加 compile、golden、R8 与设备运行验证。
- [x] 在 `docs/JNI_BOUNDARIES.md` 固化当前示例的边界、加载顺序和所有权；其他应用需重新盘点。

## 按需候选，不预先实现

- [ ] 有真实复杂类型调用时：为指定类型增加 `@JniType` converter 和测试。
- [x] 出现多个 Android library 时：增加模块级 source root 与 native target 分组，并验证独立生成、CMake target manifest、R8 consumer rules 与设备调用。
- [ ] 出现 flavor 专属 JNI 时：增加 variant/source-set 选择。
- [ ] 业务测试需要 native mock 时：验证并保留 `setInstanceForTesting()`。
- [ ] 需要调用 system Java class 时：只生成所需 class 的 header。

## 非目标

以下项目不再作为待完成事项：

- `GEN_JNI`、`generate-final`、multiplexing、hashed names。
- `from-jar`、预编译 AAR 扫描、manual registration。
- dynamic feature、isolated split、`module_name`。
- package prefix / renaming。
- 通用 Maven Plugin、AAR、Prefab 发布。
- 覆盖 Chromium 全部 conversions、构建模式和版本组合。
- 没有实际业务使用方的性能优化或兼容层。
