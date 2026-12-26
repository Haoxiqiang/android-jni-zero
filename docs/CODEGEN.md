# Codegen

`build-logic/jni-zero-codegen` 是与 AGP 解耦的纯 JVM 模块。Gradle task 只负责准备输入和
输出目录，生成逻辑统一从 `JniZeroCodegen` 进入。

```text
JniSourceParser
  -> Binding / JniMethod / JniParameter / JniType
  -> JavaProxyEmitter / CppHeaderEmitter / BindingReportWriter
  -> StrictTemplate
```

## 模板

模板位于：

```text
build-logic/jni-zero-codegen/src/main/resources/
  dev/chromium/jnizero/codegen/templates/
```

`StrictTemplate` 只支持 `${name}` 占位符。循环、条件和类型选择留在 emitter 中。缺少、
拼错或多传占位符都会使生成失败。

模板保存文件结构、缩进和固定文本。model 区分 Java 类型、JNI descriptor、proxy ABI 和 C++ 类型，
emitter 处理方法调用、转换及指针生命周期。C++ 宏的续行符统一由
`CppMacroWriter` 添加，避免尾随空格和转义错误。

## 修改生成协议

1. 类型、descriptor 或调用约定的变化放在 model/emitter。
2. 文件结构和固定文本的变化放在模板。
3. 运行 JVM self-test：

   ```bash
   ./gradlew -p build-logic :jni-zero-codegen:check
   ```

4. 验证各模块 golden：

   ```bash
   ./gradlew :app:verifyJniZeroGolden
   ./gradlew -PjniZeroMinimal=true :app:verifyJniZeroGolden
   ./gradlew :libraries:jni-alpha:verifyJniZeroGolden
   ./gradlew :libraries:jni-beta:verifyJniZeroGolden
   ./gradlew :jni-zero-api:verifyJniZeroRuntimeGolden
   ```

5. 生成协议有意变化时才运行 `updateJniZeroGolden`，并单独审阅生成文件 diff。
   示例应用的完整模式使用 `app/src/test/jniZeroGolden`，精简模式使用
   `app/src/test/jniZeroMinimalGolden`。更新精简模式时也要传入 `-PjniZeroMinimal=true`。

涉及 JNI 类型或 C++ boundary 的改动还要运行 NDK compile fixtures 和设备类型矩阵，见
[TESTING.md](TESTING.md)。
