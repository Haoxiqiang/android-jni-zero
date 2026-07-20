# JNI Codegen 测试覆盖矩阵

本工程用“支持语义全覆盖”衡量 codegen 覆盖率：生成器 `Type` 模型中的每个类型必须同时
出现在 Java → C++ 和 C++ → Java 测试中。测试会反射检查 `Type` enum 数量；以后新增
类型但没有扩展矩阵时，测试立即失败。

这不是 Chromium 全功能覆盖声明。表外类型属于明确不支持的边界，必须由负向测试证明
生成阶段会拒绝，而不是生成近似或错误映射。

## 支持类型

| Java 类型 | JNI descriptor | Java native ABI | C++ boundary/wrapper | Java → C++ | C++ → Java |
|---|---|---|---|---|---|
| `void` | `V` | `void` | `void` | `doNothing()` | `callbackVoid()` |
| `boolean` | `Z` | `boolean` | `jboolean` / `bool` | round trip | callback call expression |
| `byte` | `B` | `byte` | `jbyte` / `int8_t` | round trip | callback call expression |
| `char` | `C` | `char` | `jchar` / `uint16_t` | round trip | callback call expression |
| `short` | `S` | `short` | `jshort` / `int16_t` | round trip | callback call expression |
| `int` | `I` | `int` | `jint` / `int32_t` | round trip | callback call expression |
| `long` | `J` | `long` | `jlong` / `int64_t` | round trip | callback call expression |
| `float` | `F` | `float` | `jfloat` / `float` | round trip | callback call expression |
| `double` | `D` | `double` | `jdouble` / `double` | round trip | callback call expression |
| `String` | `Ljava/lang/String;` | `Object` | `jobject` / `JavaRef<jstring>` | local-ref round trip | callback call expression |
| `Object` | `Ljava/lang/Object;` | `Object` | `jobject` / `JavaRef<jobject>` | local-ref round trip | callback call expression |
| `Object[]` | `[Ljava/lang/Object;` | `Object` | `jobject` / `JavaRef<jobjectArray>` | local-ref round trip | callback call expression |

每行同时验证：

1. AST → IR type/descriptor 选择。
2. `<Class>Jni.java` native declaration、override 参数/返回值和 reference cast。
3. 生成 Java proxy 与 fixture 源码一起通过 JDK 17 `javac`。
4. C++ JNI export boundary type。
5. `JNI_<Class>_<Method>` optional `JNIEnv*` 两条分派；primitive 交替覆盖有/无
   `JNIEnv*`，reference 覆盖带 `JNIEnv*`。
6. `@CalledByNative` descriptor、primitive call family、reference wrapper 参数与返回值。
7. Android NDK C++20 `try_compile` 编译真实 JVM codegen 输出的 header。
8. Debug APK 在 ART 上逐项执行 Java → C++ → Java round trip；primitive 使用边界值，
   reference 验证返回同一 Java object/array identity，void 验证 callback 次数。
9. APK class 清单断言 fixture/proxy 存在于 Debug、完全不存在于 Release。

fixture 源码是 `testdata/jni_zero/compile_test/JniStandardTypes.java` 和
`standard_types.cc`。Gradle 的 `generateJniZeroCompileFixtures` 直接调用生产 JVM engine，
输出到 `app/build/generated/jniZero/compileFixtures/`；CMake 不读取已提交的生成 header。

## 结构与失败覆盖

dependency-free JVM tests 还覆盖：

- 普通类、注释和字符串中的伪注解不会被发现。
- 重复 header basename 明确失败。
- `@NativeMethods` 只能标在 nested interface。
- 一个类只能有一个 `@NativeMethods` interface。
- native/callback 重载或重名明确失败。
- native 声明带方法体、native 类使用默认 package 明确失败。
- instance `@CalledByNative` 明确失败。
- 任意业务 object（以 `java.util.List` 为代表）明确失败。
- `boolean[]`、`byte[]`、`char[]`、`short[]`、`int[]`、`long[]`、`float[]`、
  `double[]` 全部明确失败。
- 缺失 C++ 实现、错误 C++ 返回类型必须编译失败，正确签名必须成功。
- 删除/新增源码时输出目录完整清理，binding report 数量稳定。

多模块集成矩阵还覆盖：

- `jni-alpha` Android library 的单 main source set/native library。
- `jni-beta` Android library 的 main/media 两个 source sets 和两个 native libraries。
- 每个 module 独立生成 Java、headers、runtime header、report 和 golden。
- 生成 CMake manifest 对 library 存在性进行检查，并只挂接所属 source-set headers。
- Library AAR consumer ProGuard rules 保留 `@CalledByNative` callback。
- Debug/Release 四 ABI APK 都打包 alpha、beta-core、beta-media 三个 `.so`；arm64 设备测试
  实际加载并调用这三个 library。
- ART 和 minified R8 Release 均返回四个跨 library 预期结果。

所有不支持声明的诊断都要求包含源码路径、行和列。未来要支持 primitive array 或
复杂 object 时，应先把对应负向用例改成双向正向矩阵，再实现 generator。

## 执行入口

```bash
./gradlew -p build-logic :jni-zero-codegen:check
./gradlew -PjniZeroAbis=arm64-v8a :app:assembleDebug :app:check
./scripts/verify_debug_jni_matrix.sh "$ANDROID_SDK_ROOT/platform-tools/adb"
```

第二条命令在 arm64 Debug CMake configure 阶段执行真实 NDK compile matrix。第三条在
设备或模拟器执行全部 12 类 round trip。CI 同时执行 Release/R8、configuration cache
复用和 16 KB alignment；Release 产物不包含标准类型 fixture 或生成 proxy。
