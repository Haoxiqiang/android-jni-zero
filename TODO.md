# Roadmap

本项目已经完成无 Python、零逐类映射的 AGP/JVM codegen 主链路。这里仅记录尚未实现、
且需要真实业务场景才能进入开发的能力；已完成历史由 Git 提交记录保存，不再维护大段
勾选清单。

## 按需能力

- [ ] 出现复杂类型调用后，为明确的类型增加 `@JniType` converter 和双向测试。
- [ ] 出现 flavor/build type 专属 JNI 后，增加 variant/source-set 选择。
- [ ] 业务测试需要 native mock 后，实现并验证 `setInstanceForTesting()`。
- [ ] 需要调用 system Java class 后，只生成实际使用 class 的 header。

新增能力必须同时满足：仓库内存在调用方、支持边界可明确描述、具有 JVM golden 或
C++ compile test，并在涉及运行时行为时补充 Android 设备测试。

## 维护事项

- 升级 AGP/Gradle 时，重新验证插件编译、直接 CMake task、configuration cache、
  Debug/Release、R8、golden 和设备运行。
- 更新 Chromium runtime 时，固定一个 revision，保持 vendor allowlist 和许可证，审阅
  生成协议差异并运行 16 KB alignment 检查。

## 非目标

- `GEN_JNI`、`generate-final`、multiplexing、hashed names。
- JAR/AAR 扫描、manual registration、dynamic feature、package rewriting。
- 通用 Maven plugin、AAR 或 Prefab 发布。
- 没有实际业务使用方的 Chromium conversions、兼容层或性能优化。
