# 测试

## 常用命令

只改生成器时先运行：

```bash
./gradlew -p build-logic :jni-zero-codegen:check
```

验证 app 的生成结果、C++ 签名和 Debug 构建：

```bash
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleDebug :app:check
```

验证所有示例模块和 Release/R8：

```bash
./gradlew \
  -PjniZeroAbis=arm64-v8a \
  :app:assembleDebug \
  :app:assembleRelease \
  :app:check \
  :libraries:jni-alpha:check \
  :libraries:jni-beta:check
```

## 覆盖层次

| 层次 | 检查内容 |
| --- | --- |
| JVM self-test | AST 解析、类型映射、诊断和 emitter 输出 |
| Golden | 各模块生成的 Java/C++ 文件是否发生未审阅变化 |
| NDK compile fixtures | 正确签名通过；缺失实现和错误返回类型失败 |
| Android 构建 | Debug、Release、R8、多个 Android library 和 source set |
| 设备测试 | Java → C++ → Java、标准类型和多个 `.so` 的实际加载 |
| 产物检查 | Debug fixture 隔离、APK/ELF 16 KB 对齐 |

生成器支持的类型是：

```text
void
boolean byte char short int long float double
String Object Object[]
```

`testdata/jni_zero/compile_test/JniStandardTypes.java` 和 `standard_types.cc` 同时覆盖
Java → C++ 与 C++ → Java。测试还会检查支持类型数量，新增类型时必须扩展矩阵。

负向用例覆盖不支持的声明，例如 instance callback、方法重载、primitive array、任意业务
object、重复 header 名，以及错误的 `@NativeMethods` 位置。诊断必须包含源码路径、行和列。

## 设备与产物

Debug 标准类型矩阵：

```bash
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleDebug
./scripts/verify_debug_jni_matrix.sh "$ANDROID_SDK_ROOT/platform-tools/adb"
```

Release + R8：

```bash
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleRelease
./scripts/verify_release_jni_zero.sh "$ANDROID_SDK_ROOT/platform-tools/adb"
```

无需设备的检查：

```bash
./scripts/verify_16k_alignment.sh
./scripts/verify_jni_fixture_packaging.sh
```

CI 固定 JDK 17、SDK 36、NDK `27.0.12077973` 和 CMake `3.22.1`，使用 arm64-v8a 构建，
并额外验证 configuration cache 复用。
