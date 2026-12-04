# OldDays 开发环境

用 Gradle Wrapper 构建 Minecraft 1.8.9 客户端、OptiFine 和独立服务端。Gradle 9.9.3 需要 Java 17 或更高版本，源码仍编译为 Java 8 字节码。客户端源码在 `src/minecraft`，服务端源码在 `src/minecraft_server`。Gradle 根据固定的 Mojang 版本清单校验和下载缺失的依赖、原版资源和 natives。

## 构建和运行

Windows 和 Linux 客户端要求 OpenGL 3.3 或更高版本的兼容模式（Compatibility Profile）。macOS 启动分支请求 OpenGL 2.1，独立矢量字体在该平台使用 CPU 栅格化。macOS 实机验收仍待完成。

从项目根目录打开 PowerShell。游戏数据默认放在 `jars`，可用 `-PgameDir=路径` 指向另一份测试目录。在 IntelliJ IDEA 中直接打开项目根目录并导入 Gradle 模型。

| 用途 | 命令 |
| --- | --- |
| 完整构建 | `.\gradlew.bat build` |
| 启动客户端 | `.\gradlew.bat runClient` |
| 启动独立服务端 | `.\gradlew.bat runServer` |

服务端首次运行会生成 `jars/eula.txt`。接受协议后将 `eula=false` 改为 `eula=true`，再运行服务端。

## 热重载

已选用 JetBrains Runtime 的增强类重定义、HotswapAgent 2.0.5 和 Gradle 增量编译。仓库当前机器的 `.jdks/jbr` 指向现有 JetBrains Runtime。换机器时可设置 `JBR_HOME` 或为 `runClientHot` 传入 `-PjbrHome=路径`。用当前的 JetBrains Runtime 可同时满足 Gradle 与热重载进程的 JVM 要求。

在两个终端分别运行下面的命令。Gradle 监听保存事件并增量编译，HotswapAgent 将生成的类加载到正在运行的客户端。

```powershell
.\gradlew.bat runClientHot
.\gradlew.bat classes --continuous
```

| 方案 | 重载范围与代价 |
| --- | --- |
| 标准 JVM HotSwap / IDE 调试器 | 提交改动后可快速替换现有方法体。增加、删除成员和修改签名需要其它机制。 |
| JetBrains Runtime + HotswapAgent | 保留 JVM 和当前游戏状态，可覆盖方法体及许多类结构改动。实测保存到生效约 1.9 秒和 1.0 秒，分别对应方法体与新增字段、方法。耗时取决于 Gradle 需要重新编译的依赖范围。 |
| 重启 JVM | 重新创建运行状态，适合改动类层次、启动参数、依赖和 natives，或重新执行游戏启动时的注册和初始化。代价是重新加载客户端和世界。 |

纹理、语言文件和模型由游戏缓存。保存后等 Gradle 完成资源处理，再按 `F3+T` 重载游戏资源。已创建的对象不会重新执行构造器，注册表和 GPU 状态也有各自的初始化时机。验证启动流程、改动依赖或重载失败后请重启客户端。

参考 [Gradle 9.9.3](https://docs.gradle.org/9.9.3/release-notes.html)、[Gradle 持续构建](https://docs.gradle.org/current/userguide/continuous_builds.html)、[JetBrains Runtime](https://github.com/JetBrains/JetBrainsRuntime)、[HotswapAgent](https://github.com/HotswapProjects/HotswapAgent/releases/tag/RELEASE-2.0.5) 和 [标准 JVM 类重定义限制](https://docs.oracle.com/en/java/javase/26/docs/specs/jvmti.html)。

详细的 OptiFine 集成行为记录在 [OptiFine-1.8.9.md](docs/OptiFine-1.8.9.md)。

字体批处理、光影回退和性能对比用法见 [渲染性能](docs/render-performance.md)。

游戏界面默认使用原版字体。自定义界面可通过 `Minecraft.getHarfBuzzFontRenderer()` 同时绘制矢量文字。调用示例与资源包配置见 [HarfBuzz 字体系统](docs/harfbuzz-fonts.md)。
