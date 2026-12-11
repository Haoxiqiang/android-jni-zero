# Roadmap

只在出现实际调用方后扩展支持范围：

- 复杂类型：按实际调用方扩展对象数组和集合转换。
- 安全指针：按实际调用方扩展跨 source set 的类型目录。
- variant 专属 JNI：支持 flavor/build type 的 source set 选择。
- native mock：实现并验证 `setInstanceForTesting()`。
- system Java class：只为实际使用的类生成 header。

新增能力至少需要一个仓库内用例和对应的生成器测试；涉及 C++ 签名或运行时行为时，
还要补充 NDK 编译或设备测试。

暂不计划支持：

- `GEN_JNI`、`generate-final`、multiplexing、hashed names；
- JAR/AAR 扫描、manual registration、dynamic feature、package rewriting；
- Maven plugin、AAR 或 Prefab 发布；
- 没有使用方的 Chromium conversions 和兼容层。
