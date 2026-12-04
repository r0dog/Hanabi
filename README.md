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

## Hanabi 6.0

点击主菜单中央的 Hanabi 图标或按右 Shift 打开 ClickGUI。主菜单按钮的文字在悬停时显示。菜单帧率遵循视频设置中的帧率上限和垂直同步。

- **Classic** 使用 140 × 260 的分类面板。左键切换模块，右键模块或点击箭头打开 240 × 280 的设置窗口。拖动面板标题调整位置，点击顶部按钮重置布局。小窗口会等比缩放整套界面。
- **AzureWare** 通过 Classic 左上角的 AzureWare 按钮切换。顶部标签筛选分类，卡片开关控制模块，点击模块标题进入完整设置。界面使用 Hanabi 1.5.1 归档中的原始背景、导航、开关、控件贴图和 Comfortaa 字体。[资源来源](https://github.com/liaic/Hanabi/tree/5a673a4347f4f84f93c9bda94802fc01cbd7c8a4/Jars)
- **设置** 支持开关、带步长的滑块、模式、文本、颜色和物品选择。设置页的分组标题可折叠，Esc 返回上一级。帧率显示支持自定义标签、位置和渐变、彩虹或发光文字。物品计数支持按本地化名称或注册 ID 搜索，选择单个或多个物品及其变种。
- **配置** 自动保存到游戏目录的 `Hanabi/config.json`。现有模块开关和面板位置可继续读取，新增设置放在 `settings` 下，界面风格保存在 `clickGui`。

客户端入口在 `src/minecraft/cn/hanabi/Hanabi.java`。新模块继承 `ClientModule`，通过 `setting(分组, 设置, 显示条件)` 声明设置，再在客户端初始化时用 `ModuleManager.register` 注册。设置 ID 用于持久化，界面文字位于 `assets/hanabi/lang`。矢量字体配置见 [HarfBuzz 字体系统](docs/harfbuzz-fonts.md)。
