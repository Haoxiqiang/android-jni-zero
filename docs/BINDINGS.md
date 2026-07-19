# JNI Zero binding 清单

`jni-zero-bindings.txt` 是本工程业务 JNI 绑定的唯一构建声明。Gradle 用它确定需要生成 Java proxy 的源码和 header 名称；CMake 用同一行确定 C++ header、生成依赖和接收该 header 的 native target。

## 格式

每个非空、非注释行包含四个以 `|` 分隔的字段：

```text
java_source | header_basename | native_target | allow_private_called_by_natives
```

当前示例：

```text
app/src/main/java/com/example/jnizero/JniZeroDemo.java | JniZeroDemo | jni_zero_demo | true
```

字段含义：

| 字段 | 含义 | 约束 |
| --- | --- | --- |
| `java_source` | 包含 `@NativeMethods` / `@CalledByNative` 的 Java 源码 | 相对清单所在目录；必须存在于仓库内并以 `.java` 结尾 |
| `header_basename` | 生成的 `<name>_jni.h` / `<name>_shared_jni.h` 基名 | C/C++ identifier；清单内唯一 |
| `native_target` | 消费生成 header 的现有 CMake target | C/C++ identifier；调用清单配置函数前必须已经创建 |
| `allow_private_called_by_natives` | 是否传入 `--allow-private-called-by-natives` | 只能为 `true` 或 `false` |

Java namespace 不在清单重复声明，生成器直接读取源码中的 package 和 `@JNINamespace`；它们才是 JNI namespace 的唯一事实来源。

## 新增绑定

1. 编写 Java JNI API 和 C++ 业务实现。
2. 确认 C++ 实现所属的 CMake target 已存在。
3. 在 `jni-zero-bindings.txt` 增加一行。
4. C++ 包含 `<header_basename>_jni.h` 并实现生成签名。
5. 运行 `./gradlew :app:assembleDebug :app:verifyJniZeroGolden`。

不再修改 `jniZero.javaSources`，也不再为每个类复制 `add_jni_zero_codegen()` 或 generator flags。

新增 binding 会使 golden 校验报告新增文件。确认生成签名符合预期后，运行 `./gradlew :app:updateJniZeroGolden`，并在提交前审阅 `testdata/jni_zero/golden` 的完整 diff。

## 当前边界

- 清单只面向仓库自有 Java 源码，不扫描 jar/AAR。
- 所有 binding 当前必须使用相同的 `allow_private_called_by_natives` 值，因为 Gradle 在一次 generator 调用中批量处理源码。
- `native_target` 只负责绑定 codegen dependency 和 generated include directory，不负责创建或选择 C++ 业务源文件。
- build type/flavor 选择、多模块归属和 converter 不在当前格式中；出现真实业务需求后再扩展。
- Gradle 和 CMake 各自严格解析同一文本文件。任何一侧无法理解的行都会直接使构建失败。
