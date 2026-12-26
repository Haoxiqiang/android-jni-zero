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

## 精简模式

```bash
./gradlew -PjniZeroMinimal=true :app:assembleDebug :app:assembleRelease :app:check
JNI_ZERO_MINIMAL=1 ./scripts/verify_shared_jni_runtime.sh
JNI_ZERO_MINIMAL=1 ANDROID_SERIAL=emulator-5554 ./scripts/verify_release_jni_zero.sh "$ANDROID_HOME/platform-tools/adb"
```

精简示例使用独立的 golden，跳过依赖 STL 的完整模式编译矩阵。产物检查遍历 APK 内
每个 ABI 的动态库，检查 libc++ 打包、动态依赖和常见的未定义 C++ 运行时符号。
共享库导出和业务库链接关系默认检查 `arm64-v8a`，可用 `JNI_ZERO_VERIFY_ABI` 指定其他 ABI。
检查静态链接时还应核对目标的链接命令，确认包含 `-nostdlib++` 且未显式链接 `libc++_static.a`。
设备测试覆盖两种加载顺序、原生线程附加、Java 回调、整数装箱与拆箱。
验证完整模式前先去掉 `-PjniZeroMinimal=true` 重新构建。

## 覆盖层次

| 层次 | 检查内容 |
| --- | --- |
| JVM self-test | AST 解析、类型映射、诊断和 emitter 输出 |
| Golden | 各模块生成的 Java/C++ 文件是否发生未审阅变化 |
| NDK compile fixtures | 全类型签名与安全指针通过，缺失实现、错误指针类型和错误返回类型失败 |
| Android 构建 | Debug、Release、R8、多个 Android library 和 source set |
| 设备测试 | Java → C++ → Java、两种业务库加载顺序、native 线程类查找和指针生命周期 |
| 产物检查 | Debug fixture 隔离、APK/ELF 16 KB 对齐 |

生成器支持的类型是：

```text
void
boolean byte char short int long float double
String Object Object[]
boolean[] byte[] char[] short[] int[] long[] float[] double[]
```

`testdata/jni_zero/compile_test/JniStandardTypes.java` 和 `standard_types.cc` 同时覆盖
Java → C++ 与 C++ → Java。测试还会检查支持类型数量，新增类型时必须扩展矩阵。

负向用例覆盖方法重载、任意业务对象、错误安全指针方向、重复 header 名以及错误的
`@NativeMethods` 位置。诊断包含源码路径、行和列。

| 边界场景 | 预期结果 |
| --- | --- |
| 缺少 `JniPtr` 类型参数、`@Nullable self`、非法 `@JniType`、冲突的回调注解 | JVM 生成阶段报告源码位置 |
| C++ 实现声明返回 `std::nullptr_t` | NDK 拒绝该实现，声明为 `JniUniquePtr<T>` 的实现仍可返回空句柄 |
| 空 Java receiver、空自由函数参数 | Java proxy 对 `self` 抛出 `NullPointerException`，自由函数收到 C++ 空指针 |
| `boolean[]` 转 `std::vector<bool>`，输入为 null、空数组、1024 或 1025 个元素 | 前两种得到空数组，后两种完整往返并覆盖两种缓冲区路径 |
| 初始化前设置 ClassLoader，加载后替换 | native 线程使用初始 loader，首次构造器查找使用替换后的 loader，已缓存的回调继续使用其绑定 |
| 反向加载顺序启用 raw pointer hook，正向保持默认配置 | 正常释放、重复释放、假句柄和后续参数构造失败均保持预期 hook 计数，失败时保留原异常 |

## 设备与产物

Debug 标准类型矩阵：

```bash
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleDebug
ANDROID_SERIAL=emulator-5554 ./scripts/verify_debug_jni_matrix.sh "$ANDROID_SDK_ROOT/platform-tools/adb"
```

Release + R8：

```bash
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleRelease
ANDROID_SERIAL=emulator-5554 ./scripts/verify_release_jni_zero.sh "$ANDROID_SDK_ROOT/platform-tools/adb"
```

无需设备的检查：

```bash
./scripts/verify_16k_alignment.sh
./scripts/verify_jni_fixture_packaging.sh
./scripts/verify_shared_jni_runtime.sh
```

CI 固定 JDK 17、SDK 37.1、NDK `28.2.13676358` 和 CMake `3.22.1`。完整模式构建
`arm64-v8a` 并验证 configuration cache 复用。精简模式构建 NDK 默认的四个 ABI，
检查 Debug 和 Release APK 的依赖。两种模式都检查 arm64-v8a 的 16 KB 对齐。

外部消费工程使用独立的 Gradle 根目录，将 API 和运行库映射到仓库中的模块。
以下命令验证两个库、多个源集和 x86_64 ABI。设备脚本要求显式指定 ANDROID_SERIAL。

```sh
./gradlew -p testdata/consumer -PjniZeroAbis=x86_64 :jni-alpha:assembleDebug :jni-beta:assembleDebug --configuration-cache
```
