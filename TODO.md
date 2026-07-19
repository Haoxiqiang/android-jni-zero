# TODO

本清单只服务当前独立工程。`P0` 是达到“脱离 Chromium checkout、可在本工程稳定复用”的必做项；可选能力只有出现真实业务需求才进入实现。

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
- [x] 同步最小 Python generator、Java API、C++ runtime 和 BSD `LICENSE` 到 `third_party/jni_zero`。
- [x] 增加 `REVISION`，记录并校验上游 Chromium revision。
- [x] 将 Gradle/CMake 输入切换为仓库内相对路径。
- [x] 删除正常构建对 `chromiumSrcDir` 和外部 Chromium checkout 的依赖。
- [x] 增加显式上游同步说明；普通构建禁止隐式联网或自动更新。
- [x] 定义一份最小 binding 清单，同时驱动 Gradle 与 CMake。
- [x] 让新增 JNI 类只需要一条 binding 声明，不重复填写 generator flags。
- [x] 为已承诺能力添加 generator golden test。
- [ ] 添加 C++ compile test，覆盖缺失实现和错误签名。
- [ ] 添加 Release + R8 双向调用测试。
- [ ] 在无 Chromium checkout 的干净环境完成 Debug/Release 构建。
- [ ] 建立最小 CI：JDK 17、arm64-v8a、configuration cache、16 KB ELF/ZIP 对齐。
- [ ] 给 Gradle Wrapper 增加 distribution SHA-256。

## 业务迁移

- [ ] 盘点本工程现有 JNI 边界和 native library 加载顺序。
- [ ] 标记每个 Java object / native object 的 owner 与销毁路径。
- [ ] 选择一个没有手工注册的叶子 JNI 调用作为首个迁移目标。
- [ ] Java 改为 nested `@NativeMethods`，C++ 按生成 header 实现。
- [ ] 每完成一组迁移即删除对应手写 JNI glue。
- [ ] 为每组迁移增加至少一个运行或编译期验证。
- [ ] 全部迁移完成后，文档中的 Java API 直接作为 JNI 边界说明。

## 按需候选，不预先实现

- [ ] 有真实复杂类型调用时：为指定类型增加 `@JniType` converter 和测试。
- [ ] 出现多个 Android library 时：扩展 binding 清单的模块归属。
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
