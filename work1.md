\# WCCS Java 与移动端支持创作指南 v1.0



\*\*适用前提\*\*：WCCS 采用“C 核心 + 薄绑定”架构，`src/wccs.c` 是唯一算法事实来源。本指南覆盖 \*\*Java 桌面/JVM\*\* 与 \*\*移动端（Android / iOS）\*\* 两条分发路径，并给出跨平台框架（Flutter / KMP / React Native）的桥接策略。\*\*核心纪律不变\*\*：绑定层不得复制 WCCS 算法逻辑，不得在宿主侧生成随机索引，所有整数/定点运算必须留在 C 核心中。





\## 1. 架构总览：两条路径，一个约束



Java 和移动端在“如何触达 C 核心”上分叉，但共享同一个不可妥协的约束：\*\*RNG 必须留在 C 核心\*\*。



| 路径 | 目标运行时 | 绑定机制 | RNG 位置 |

|---|---|---|---|

| \*\*桌面 / JVM\*\* | JDK 22+ | \*\*Panama FFM\*\*（`jextract` 生成绑定） | C 核心（禁止 Java 侧注入 RNG 回调） |

| \*\*Android 原生\*\* | ART / NDK | \*\*JNI\*\*（手写或源生成） | C 核心 |

| \*\*iOS 原生\*\* | Objective-C / Swift | \*\*直接链接 C 静态库\*\* | C 核心 |

| \*\*Flutter\*\* | Dart VM | `dart:ffi` + FFIgen | C 核心 |

| \*\*KMP\*\* | Android ART + Kotlin/Native | JNI（Android）+ cinterop（iOS） | C 核心 |

| \*\*React Native\*\* | Hermes / JSC | Nitro Modules C++ JSI | C 核心 |



\*\*为什么禁止宿主侧注入 RNG\*\*：WCCS 的 L2 可复现目标要求“同 seed、同 stream 在所有语言产出逐位相同的索引序列”。一旦允许 Java/Kotlin/Dart 侧生成随机数再传入，PCG64 状态管理、`next\_u64` 的调用时机、整数溢出行为都会因语言而异，L2 立即失效。\*\*正确做法\*\*：C 核心内置 PCG64，绑定层只传 `seed` 和 `stream\_id`。如果某条路径被迫宿主注入（例如 KMP 的 Android JNI 路径在早期阶段），必须在 README 中降级为 L1 并显著标注。



Java 的 FFM 提供了 `Linker.upcallStub` 将 Java 方法转为 C 函数指针，\*\*但 WCCS 绑定层不应使用它来注入 RNG\*\*。`upcallStub` 适用于“C 回调 Java”的场景，而 WCCS 的 `wccs\_rng\_t` 是“Java 向 C 提供实现”——方向相反。即使通过 stub 实现，每次 `wccs\_sample` 都触发一次 C→Java→C 的栈切换，性能远低于让 C 核心自己管理 PCG64，且引入跨语言状态同步的脆弱性。





\## 2. Java 支持（JDK 22+ / Panama FFM）



\### 2.1 方案选择：FFM，不是 JNI/JNA



JNI 的 C 胶水维护成本、类型编组开销和崩溃风险，对于 WCCS 这种单次调用极短的函数（`wccs\_sample` 本身是微秒级操作）是过度负担。JNA 的固定调用开销在短调用场景下会直接吃掉算法收益。\*\*Panama FFM 是当前 Java 调用 C 库的官方演进方向\*\*，JDK 22 已 finalize（JEP 454），纯 Java 代码即可完成绑定，无需手写任何 C 胶水。对于 WCCS 的“薄绑定”原则，FFM 是最干净的匹配。



\*\*前提条件\*\*：JDK 22+，Gradle toolchain 设置 `JavaLanguageVersion.of(22)`，JVM 参数添加 `--enable-native-access=ALL-UNNAMED`（模块化项目在 `module-info.java` 中声明 `requires java.foreign;`）。



\### 2.2 绑定生成：`jextract` 是唯一正路



`jextract` 解析 `wccs.h`，自动生成使用 `MethodHandle` 和 `MemoryLayout` 的 Java 绑定。\*\*不要手写 FFM 的 `FunctionDescriptor` 和 `MemoryLayout`\*\*，那会把 ABI 变更的风险从生成器转移到人工维护。



```bash

jextract --source --output src/main/java \\

&#x20; -t wccs.ffi \\

&#x20; -l wccs \\

&#x20; /path/to/wccs.h

```



生成的绑定是纯 Java 接口，内部使用 `Linker.downcallHandle` 调用 C 函数。当 `wccs.h` 的 ABI 版本追加（只追加不修改）时，重新运行 `jextract` 即可，Java 侧代码无需大改。



\### 2.3 手柄生命周期：`Arena` + `AutoCloseable`



`wccs\_ctx` 是不透明句柄，必须由核心分配、核心释放。Java 侧用 `Arena.ofConfined()` 管理 FFM 内存，用 `AutoCloseable` 管理 WCCS 句柄的生命周期。



```java

import java.lang.foreign.\*;

import static wccs.ffi.wccs\_h.\*;



public final class Wccs implements AutoCloseable {

&#x20;   private final Arena arena;

&#x20;   private final MemorySegment ctx;



&#x20;   public Wccs(int n, long\[] weights, int L, long betaQ, long alphaQ,

&#x20;               int R, long seed, long streamId) {

&#x20;       this.arena = Arena.ofConfined();

&#x20;       MemorySegment wSeg = arena.allocateFrom(ValueLayout.JAVA\_LONG, weights);

&#x20;       MemorySegment errSeg = arena.allocate(ValueLayout.JAVA\_INT);

&#x20;       this.ctx = wccs\_new(n, wSeg, L, betaQ, alphaQ, R,

&#x20;                           seed, streamId, errSeg);

&#x20;       int err = errSeg.get(ValueLayout.JAVA\_INT, 0);

&#x20;       if (err != 0) throw new WccsException(err);

&#x20;   }



&#x20;   public int sample() {

&#x20;       MemorySegment errSeg = arena.allocate(ValueLayout.JAVA\_INT);

&#x20;       int idx = wccs\_sample(ctx, errSeg);

&#x20;       int err = errSeg.get(ValueLayout.JAVA\_INT, 0);

&#x20;       if (err != 0) throw new WccsException(err);

&#x20;       return idx;

&#x20;   }



&#x20;   @Override public void close() {

&#x20;       if (ctx != null) wccs\_free(ctx);

&#x20;       arena.close();

&#x20;   }

}

```



\*\*关键约束\*\*：

\- `Arena.ofConfined()` 是单线程作用域，确定性释放，与 WCCS `wccs\_ctx` 的线程不安全约束对齐。多线程场景每线程一个 `Wccs` 实例，各自持有独立的 `Arena`。

\- \*\*`errSeg` 不要在 `sample()` 中每次重新 `allocate`\*\*。应在构造函数中分配一次，在 `sample()` 中复用。每次 `sample` 都分配新 `MemorySegment` 会引入不必要的 GC 压力和 `Arena` 内部管理开销。

\- `close()` 先调 `wccs\_free` 释放 C 侧资源，再 `arena.close()` 释放 FFM 内存。顺序不能反。



\### 2.4 性能现实与批量路径



Panama FFM 的 downcall 开销在 JDK 22+ 已与 JNI 持平或更低，但\*\*WCCS 的单次 `sample` 本身极短，固定调用开销会成为主要成本\*\*。如果业务需要高频抽样，建议在 Java 侧提供 `sampleBatch(int\[] out, int offset, int count)`，在\*\*一次\*\* FFM 边界切换中完成多次核心调用。这比在 Java 循环中反复跨越 FFM 边界更高效。



\### 2.5 Java 包结构建议



```text

wccs-java/

├── src/main/java/wccs/

│   ├── Wccs.java              // AutoCloseable 封装

│   ├── WccsException.java      // 错误码映射

│   └── ffi/                    // jextract 生成，不手动修改

└── src/test/java/wccs/

&#x20;   └── WccsReproducibilityTest.java

```



\*\*命名空间\*\*：`wccs` 或 `io.github.yuanyuan5510.wccs`，与 GitHub 仓库对齐。





\## 3. 移动端原生 SDK



移动端分发的第一原则：\*\*先把原生库打对，再谈框架桥接\*\*。Android 和 iOS 的原生包是 Flutter / KMP / RN 的共同基础。



\### 3.1 Android：Prefab AAR，不是“zip 里塞 .so”



Android 官方自 AGP 4.0+ 集成 Prefab，这是分发含 C/C++ 库的 AAR 的标准方式。Prefab AAR 会暴露 CMake config，下游通过 `find\_package(wccs REQUIRED CONFIG)` 消费，\*\*不需要手动复制头文件和 `.so`\*\*。



\*\*`android/build.gradle.kts` 关键配置\*\*：



```kotlin

android {

&#x20;   buildFeatures { prefab = true }

&#x20;   prefabPublishing {

&#x20;       create("wccs") {

&#x20;           headers = "src/main/cpp/wccs/include"

&#x20;       }

&#x20;   }

&#x20;   externalNativeBuild {

&#x20;       cmake { path = file("src/main/cpp/CMakeLists.txt") }

&#x20;   }

}

```



\*\*ABI 覆盖\*\*：至少 `arm64-v8a` 和 `x86\_64`（模拟器）。`armeabi-v7a` 按最低 API 决定是否保留。



\*\*16 KB 页对齐是硬性要求\*\*。Android 15+ 设备使用 16 KB 内存页，未对齐的 `.so` 会加载失败。如果 NDK 是 r27 或更低，必须在 `CMakeLists.txt` 中添加：



```cmake

target\_link\_options(wccs PRIVATE

&#x20;   "-Wl,-z,max-page-size=16384"

&#x20;   "-Wl,-z,common-page-size=16384")

```



NDK r28+ 默认 16 KB 对齐，但显式声明无害且能防止未来 NDK 降级。



\### 3.2 iOS：XCFramework + 静态库优先



XCFramework 是 Apple 的标准多平台二进制分发格式，合并真机（arm64）和模拟器（arm64/x86\_64）切片。SPM 的 `.binaryTarget` \*\*只引用已存在的 XCFramework，不会自动生成\*\*，必须手动用 `xcodebuild -create-xcframework` 构建。



```bash

\# 真机

xcodebuild archive -scheme wccs -destination "generic/platform=iOS" \\

&#x20; -archivePath archives/ios.xcarchive SKIP\_INSTALL=NO \\

&#x20; BUILD\_LIBRARY\_FOR\_DISTRIBUTION=YES MACH\_O\_TYPE=staticlib



\# 模拟器

xcodebuild archive -scheme wccs -destination "generic/platform=iOS Simulator" \\

&#x20; -archivePath archives/sim.xcarchive SKIP\_INSTALL=NO \\

&#x20; BUILD\_LIBRARY\_FOR\_DISTRIBUTION=YES MACH\_O\_TYPE=staticlib



\# 合并

xcodebuild -create-xcframework \\

&#x20; -archive archives/ios.xcarchive -framework wccs.framework \\

&#x20; -archive archives/sim.xcarchive -framework wccs.framework \\

&#x20; -output wccs.xcframework

```



\*\*静态库（`MACH\_O\_TYPE=staticlib`）优先\*\*：WCCS 是纯 C 库，没有动态加载的必要。静态链接避免动态库的签名、嵌入和运行时查找复杂度，也减少 App 启动时的依赖解析开销。`BUILD\_LIBRARY\_FOR\_DISTRIBUTION=YES` 是可分发二进制的强制要求。



\*\*SPM `Package.swift`\*\*：



```swift

.binaryTarget(name: "wccs", path: "./wccs.xcframework")

```



CocoaPods 的 podspec 中 `vendored\_frameworks = "wccs.xcframework"` 即可并行维护。





\## 4. 跨平台框架桥接（按优先级）



\### 4.1 Flutter（P1，路径最短）



Flutter 的 `dart:ffi` 直接调用 C ABI，不需要中间语言桥接。`flutter create --template=plugin\_ffi` 生成包含 Android Gradle、iOS podspec 和 C 源码目录的骨架。



\*\*Android 构建\*\*：`android/build.gradle` 中配置 CMake，将 WCCS 编译为 `.so` 随 AAR 打包；Dart 侧 `DynamicLibrary.open("libwccs.so")` 加载。



\*\*iOS 构建\*\*：podspec 中链接 `wccs.xcframework`（静态库）；Dart 侧 `DynamicLibrary.process()` 加载。



\*\*绑定生成\*\*：用 \*\*FFIgen\*\* 解析 `wccs.h`，自动生成 Dart 绑定，\*\*不要手写 FFI 签名\*\*。C 导出符号必须加 `\_\_attribute\_\_((visibility("default"))) \_\_attribute\_\_((used))`，防止链接优化剥离。



\### 4.2 KMP（P2，双路径，不要强行统一）



KMP 的 Android 和 iOS 运行时边界不同，\*\*不要试图用 `cinterop` 统一双端\*\*。



| 目标 | 路径 | 关键约束 |

|---|---|---|

| \*\*Android（ART）\*\* | 将 `.so` 放入 `jniLibs/<abi>/`，写 JNI 桥接或依赖 Kotlin 编译器自动生成 JNI | `cinterop` 生成的 `.klib` \*\*不能\*\*被普通 Android App 模块解析 |

| \*\*iOS（Kotlin/Native）\*\* | 对 `wccs.xcframework` 配置 `cinterop`，`.def` 文件按 iOS 目标循环挂载 | 不要在 `android` 块下写 cinterop |



\*\*iOS cinterop 的正确挂载方式\*\*：



```kotlin

listOf(iosX64(), iosArm64(), iosSimulatorArm64()).forEach { target ->

&#x20;   target.compilations.getByName("main") {

&#x20;       val wccsInterop by cinterops.creating {

&#x20;           defFile(project.file("src/nativeInterop/cinterop/wccs.def"))

&#x20;           packageName("org.wccs")

&#x20;           includeDirs(project.file("src/nativeInterop/cinterop/headers"))

&#x20;       }

&#x20;   }

}

```



`ios()` 是语法糖，不承载 cinterop 配置；必须遍历实际的 iOS 目标逐个挂载。用 `./gradlew tasks --group=interop` 验证 cinterop 任务是否被正确注册。



\*\*自动化工具\*\*：`CBindingKMP` 可以从 C 头文件自动生成 Android 的 JNI 包装和 iOS 的 cinterop 绑定，减少手写 glue 的量。但引入前需评估其与 WCCS ABI 版本的兼容性维护成本。



\### 4.3 React Native（P3，Nitro Modules）



Nitro Modules 是 RN 当前最干净的 C++ 优先方案：静态编译 JSI 绑定，支持 C++、Swift、Kotlin 实现，跨 Android 和 iOS 共享 C++ 逻辑。将 WCCS 的 C 核心编译为静态库链接进 Nitro 的 C++ 层，在 `HybridObject` 规范中定义 `sample(): number`，C++ 实现直接调用 `wccs\_sample`。Android 通过 fbjni 桥接，iOS 走 C++ → Swift 的零开销互操作。



RN 的版本兼容性和构建复杂度较高，\*\*在 Flutter 和 KMP 路径稳定后再投入\*\*。





\## 5. 跨平台可复现性约束（所有路径必须遵守）



\### 5.1 RNG 归属



| 路径 | RNG 实现 | 可复现级别 |

|---|---|---|

| Java FFM | \*\*C 核心内置 PCG64\*\*，Java 只传 seed/stream\_id | \*\*L2\*\*（跨语言一致） |

| Android JNI | C 核心内置 PCG64 | \*\*L2\*\* |

| iOS 静态库 | C 核心内置 PCG64 | \*\*L2\*\* |

| Flutter FFI | C 核心内置 PCG64 | \*\*L2\*\* |

| KMP Android | 优先 C 核心；若早期被迫 JNI 侧生成，\*\*降级 L1 并文档声明\*\* | L1 或 L2 |

| KMP iOS | C 核心内置 PCG64 | \*\*L2\*\* |

| RN Nitro | C 核心内置 PCG64 | \*\*L2\*\* |



\*\*唯一允许的例外\*\*是 KMP Android 在极端场景下需要与 Android 系统 RNG 交互（例如种子初始化），但 \*\*`wccs\_sample` 内部的随机消耗必须由 C 核心的 PCG64 完成\*\*。Java/Kotlin 侧的 `SecureRandom` 或 `Random` 绝不能出现在抽样热路径上。



\### 5.2 测试向量锁定



每个平台绑定必须对以下固定向量输出 SHA-256，并与 C 参考实现比对：



```text

seed=42, stream\_id=0, n=10, w=\[1]\*10,

L=3, beta\_q=0, alpha\_q=0, R=1000

前 100 个输出索引的 SHA-256: <expected>

```



如果某平台无法达到 L2（例如 KMP Android 被迫走 L1），该平台的测试向量降级为“同语言内可复现”，但跨语言比对仍然执行，差异必须在文档中显式声明原因。





\## 6. 测试矩阵



| 测试项 | Java FFM | Android AAR | iOS XCFramework | Flutter | KMP | RN |

|---|---|---|---|---|---|---|

| 固定向量 SHA-256 一致（L2） | ✅ 必须 | ✅ 必须 | ✅ 必须 | ✅ 必须 | Android 可能 L1 | ✅ 必须 |

| `L=1, beta=0` 连续不相同 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

| `total=0` 清冷却路径 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

| 手柄 `close()` / `dispose` 后无泄漏 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

| 16 KB 页对齐加载（Android 15+） | — | ✅ | — | ✅（Android） | ✅（Android） | ✅（Android） |

| 模拟器 + 真机切片可加载（iOS） | — | — | ✅ | ✅ | ✅ | ✅ |

| 多线程独立 `stream\_id` 无冲突 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

| 错误码映射一致 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |



\*\*Java 特有测试\*\*：`--enable-native-access=ALL-UNNAMED` 在 JDK 22+ 无警告；`Arena.ofConfined()` 跨线程调用抛出 `WrongThreadException`（预期行为，文档声明）。



\*\*移动端特有测试\*\*：Android 15+ 设备或模拟器上 `adb shell getconf PAGE\_SIZE` 返回 `16384`，WCCS `.so` 正常加载；iOS XCFramework 在真机（arm64）和模拟器（arm64/x86\_64）上分别跑通抽样。





\## 7. CI 与发布流水线



\### 7.1 分阶段构建



| 阶段 | 产出 | 触发 |

|---|---|---|

| \*\*核心构建\*\* | `libwccs.a` / `.so` / `.dylib` / `.dll` + `wccs.h` | 所有下游 |

| \*\*Java\*\* | `jextract` 生成绑定 + `mvn package` JAR | 核心通过 |

| \*\*Android\*\* | Prefab AAR（arm64-v8a, x86\_64） | 核心通过 + 16 KB 对齐验证 |

| \*\*iOS\*\* | XCFramework（device arm64 + simulator arm64/x86\_64） | 核心通过 |

| \*\*Flutter\*\* | `flutter build` + FFIgen 绑定 | Android AAR / iOS XCFramework 就绪 |

| \*\*KMP\*\* | Android JNI `.so` + iOS cinterop klib | 原生库就绪 |

| \*\*RN\*\* | Nitro 模块 + 平台 npm 包 | Android/iOS 原生就绪 |



\### 7.2 发布目标



| 平台 | 分发渠道 |

|---|---|

| Java | Maven Central（JAR + `jextract` 生成的源码） |

| Android | Maven Central（Prefab AAR） |

| iOS | SPM（Git tag + XCFramework）或 CocoaPods |

| Flutter | pub.dev（含 Android `.so` 和 iOS XCFramework） |

| KMP | Maven Central（klib + Android AAR） |

| RN | npm（根包 + 平台 optional packages） |





\## 8. 评审清单（Java / 移动端专用）



\- \[ ] \*\*RNG 在 C 核心\*\*：Java 侧没有 `upcallStub` 注入 RNG，Android JNI 没有在热路径调用 `SecureRandom`，KMP 没有在 `sample()` 中依赖 Kotlin RNG；

\- \[ ] Java 使用 `Arena.ofConfined()`，`close()` 先 `wccs\_free` 再 `arena.close()`，`errSeg` 复用而非每次分配；

\- \[ ] `jextract` 生成的绑定不手动修改，ABI 变更通过重新运行 `jextract` 同步；

\- \[ ] Android AAR 是 \*\*Prefab\*\* 格式，`prefab.json` 和 `module.json` 非空，下游 `find\_package(wccs REQUIRED CONFIG)` 可用；

\- \[ ] Android 所有 `.so` 通过 16 KB 页对齐验证（`zipalign -c -P 16` 或 `adb shell getconf PAGE\_SIZE` 后加载测试）；

\- \[ ] iOS XCFramework 包含 device arm64 和 simulator arm64/x86\_64，静态库优先；

\- \[ ] Flutter FFIgen 生成的 Dart 绑定不手写，C 符号有 `visibility("default")` 和 `used`；

\- \[ ] KMP 没有把 cinterop 配置写到 `android` 块下，iOS cinterop 遍历实际目标挂载；

\- \[ ] 所有平台的固定测试向量 SHA-256 与 C 参考一致（或 L1 降级声明已文档化）；

\- \[ ] 手柄在 Java/Kotlin/Swift/Dart 侧的生命周期由 `AutoCloseable` / `deinit` / `NativeFinalizer` / 显式 `dispose` 管理，不依赖 GC 释放 C 资源；

\- \[ ] 多线程场景每线程独立 `Wccs` 实例和独立 `stream\_id`，共享 `wccs\_ctx` 在文档中显式声明线程不安全。





\*\*一句话\*\*：Java 用 \*\*Panama FFM + jextract + Arena\*\*，移动端先做 \*\*Android Prefab AAR + iOS XCFramework\*\*，跨平台框架按 \*\*Flutter → KMP → RN\*\* 优先级逐步桥接；\*\*RNG 永远在 C 核心，16 KB 对齐和手柄生命周期是移动端的两个硬性门槛\*\*。

