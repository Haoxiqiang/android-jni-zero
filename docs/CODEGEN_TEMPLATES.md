# JNI Zero JVM Codegen 模板维护指南

## 设计边界

`jni-zero-codegen` 将源码解析、JNI 中间模型和输出格式分开：

```text
Java source
    -> JniSourceParser
    -> Binding / JniMethod / JniParameter / JniType
    -> JavaProxyEmitter / CppHeaderEmitter / BindingReportWriter
    -> StrictTemplate
    -> generated Java / C++ / JSON
```

`JniZeroCodegen` 是唯一对 Gradle task 暴露的入口。模板是 classpath resource，不依赖工作目录、Python、AGP 或外部模板引擎。

## 模板规则

模板位于：

```text
build-logic/jni-zero-codegen/src/main/resources/
  dev/chromium/jnizero/codegen/templates/
```

模板只支持 `${name}` 命名占位符，刻意不支持循环、条件、表达式和 include：

- 输出骨架、固定缩进和固定换行写在模板中。
- 条件分支、集合遍历、JNI 类型选择写在 typed emitter 中。
- 缺失占位符、非法占位符和 emitter 传入的多余值都会使生成失败。
- 模板必须使用 UTF-8 和 LF，文件末尾换行属于生成契约。
- 不在 emitter 中重新拼接完整 Java/C++ 文件。

这种限制让模板可以按真实 Java、C++ 或 JSON 结构阅读，同时避免建立第二套业务逻辑语言。

## C++ 宏

`DEFINE_JNI_FOR_*` 的续行反斜杠只能由 `CppMacroWriter` 生成。Emitter 和模板提供不含续行符的 C++ 逻辑行：

- 禁止逻辑行包含 CR/LF。
- 禁止逻辑行自行以反斜杠结尾。
- `CppMacroWriter` 统一决定 `#define` 后的空格、每行续行符和宏后的空行。

这样可以避免反斜杠后的尾随空格、漏续行和 Java 字符串中的多层转义。

## 修改流程

新增或修改生成内容时：

1. 判断变化属于 JNI 语义还是输出结构。语义修改 model/emitter，结构修改模板。
2. 为新增占位符在 emitter 中提供明确命名的值，不向模板传递通用 map 或整个 model。
3. 运行纯 JVM contract tests：

   ```bash
   ./gradlew :build-logic:jni-zero-codegen:check
   ```

4. 运行 reviewed golden：

   ```bash
   ./gradlew :app:verifyJniZeroGolden
   ```

5. 只有生成协议有意变化时才更新 golden，并在评审中单独检查生成文件 diff。
6. JNI 类型或 C++ boundary 变化还必须运行 NDK compile fixtures 和设备 round-trip matrix。

## 选择新抽象的原则

- 重复的完整输出结构：增加或拆分 `.tpl`。
- 一到两行的动态片段：保留在 emitter，使用有语义的方法名。
- C++ 宏逻辑行：交给 `CppMacroWriter`。
- JNI 类型差异：扩展 `JniType` 并补齐标准类型矩阵。
- JSON 字符串：使用 `BindingReportWriter` 的 escaping，不直接插入未转义输入。

当前输出规模不引入 StringTemplate、Mustache 或 JavaPoet。只有出现多个复杂输出方言、嵌套子模板成为主要维护成本时，才重新评估第三方模板引擎。
