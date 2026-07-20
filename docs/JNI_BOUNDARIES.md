# 当前 JNI 边界与所有权

本文只盘点此独立示例仓库。其他应用接入插件时，必须为自己的 JNI 类重新盘点
library 加载、对象所有权和销毁路径，不能把本清单当成通用证明。

## 业务边界

| 方向 | Java 声明 | C++ 入口/调用 | 类型与所有权 |
|---|---|---|---|
| Java → C++ | `Natives.greet(String)` | `JNI_JniZeroDemo_Greet` | Java 持有输入 `String`；boundary 创建只在本次调用有效的 borrowed `JavaRef<jstring>`。返回值是 callback 创建的 local ref，经生成 glue `ReleaseLocal()` 交回 ART。 |
| Java → C++ | `Natives.add(int, int)` | `JNI_JniZeroDemo_Add` | 两个参数和返回值均为值类型，没有对象所有权或销毁动作。 |
| C++ → Java | `decorateInJava(String)` | `Java_JniZeroDemo_decorateInJava` | C++ 借用 `name` local ref；生成 accessor 返回 `ScopedJavaLocalRef<jstring>`，离开 native frame 前转交给 Java。 |
| Java → alpha C++ | `AlphaBridge.multiply/label` | `jni_zero_alpha` | Alpha Android library 独立拥有 API、header、native library 和 `.so`；`label` callback 返回 local ref。 |
| Java → beta core C++ | `BetaCoreBridge.subtract` | `jni_zero_beta_core` | Beta main source set 只向 core library 暴露自己的 header。 |
| Java → beta media C++ | `BetaMediaBridge.scale` | `jni_zero_beta_media` | Beta media source set 只向 media library 暴露自己的 header。 |

边界定义位于：

- Java：`app/src/main/java/com/example/jnizero/JniZeroDemo.java`
- C++：`app/src/main/cpp/native_bridge.cc`
- App report：`app/build/reports/jniZero/module.json`
- Alpha report：`libraries/jni-alpha/build/reports/jniZero/module.json`
- Beta report：`libraries/jni-beta/build/reports/jniZero/module.json`

此业务边界不保存 `jobject`、不传递 native pointer/handle，也不分配业务 native heap
对象，因此没有跨调用销毁协议。若未来增加 `long nativePtr` 或 global ref，必须在本表
增加唯一 owner、创建点、释放 API、重复释放策略和 Java lifecycle 触发点。

## Library 加载顺序

1. 首次主动使用各 Java bridge 时执行对应 static initializer。
2. App 与 libraries 分别加载 `jni_zero_demo`、`jni_zero_alpha`、`jni_zero_beta_core` 和
   `jni_zero_beta_media`。
3. 动态链接器分别调用各 `.so` 的 `JNI_OnLoad(JavaVM*, void*)`。
4. 每个 `JNI_OnLoad` 调用其 module-local `jni_zero::InitVM(vm)`，保存 borrowed `JavaVM*`，初始化
   JNI Zero 的 class/global references，并通过生成的 `JniInit_jni.h` 调用 Java 初始化。
5. `JNI_OnLoad` 返回 `JNI_VERSION_1_6` 后，对应生成 proxy 才会发起业务 native 调用。

JNI Zero runtime 内的 empty string/list/map 是进程生命周期 global refs，由 runtime
有意持有到进程退出；业务代码不拥有也不释放它们。当前各 `.so` 不共享业务 native
state，因此加载顺序没有跨 library 前置依赖。若未来共享 native owner 或 pointer，必须
改为显式共享 runtime/loader 设计并更新本表。

## 映射与注册方式

- Java proxy、JNI boundary symbol 和 callback accessor 全部由 AGP JVM codegen 生成。
- C++ 只实现 `JNI_<Class>_<Method>` 并调用 `DEFINE_JNI(JniZeroDemo)`。
- 不存在手写 `Java_<package>_*` glue、`RegisterNatives()` 或逐类 binding 清单。
- R8 通过 vendored `proguard.flags` 保留 native callback 所需成员。

## 当前验证

- JVM parser/emitter 自测与 reviewed golden。
- C++ 正确、缺失实现、错误返回类型 compile fixtures。
- Debug/Release arm64 CI，Release R8。
- 四 ABI 本地构建和直接 CMake task。
- 16 KB ZIP/ELF alignment。
- 模拟器中 Java → C++ → Java callback 与整数调用。

因此 `JniZeroDemo` 是当前仓库已经完成迁移的叶子边界，也是后续应用迁移时可复制的
最小模式；它不是对其他项目现存 JNI glue 的自动盘点。
