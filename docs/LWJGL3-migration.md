# MCP 1.8.9 迁移到 LWJGL 3.4.3 的方案

首版目标是在 Windows x64 和 Java 8 上，用 LWJGL 3.4.3 启动现有 OptiFine 客户端，沿用玩家的键位配置，稳定进入单人世界。建议直接修改 MCP 源码，让 GLFW 管理窗口，只在键鼠输入处保留旧 API 的行为。下文的验收项均待原型验证。

## 为什么把兼容层放在输入处

当前 `src/minecraft` 中有 98 个 Java 文件直接引用 LWJGL，其中 24 个引用旧键鼠接口，7 个引用 `Display`，这些集合有重叠。窗口调用集中，可以逐处改成含义明确的方法。输入的影响则延伸到了源码之外：玩家的键位保存在配置文件里，GUI、游戏快捷键和鼠标视角也各自依赖不同的事件行为。

因此，首版只实现现有客户端实际使用的接口。适配代码放进项目自己的包，避免与 LWJGL 3 的同名类争用类路径。如果将来要让直接调用 LWJGL 2 的第三方模组原样加载，应单独评估二进制兼容范围。

## 模块设计

**窗口与 OptiFine。** 由一个 `GameWindow` 管理 GLFW 初始化、窗口句柄、OpenGL 上下文、事件轮询、交换缓冲、VSync 和退出清理。现有启动流程先创建窗口，随后 OptiFine 在初始化纹理期间为抗锯齿销毁并重建窗口。迁移时在首次建窗前读取 `gameSettings.ofAaLevel`，传入深度和采样参数，建窗后读取实际采样数。失败时先取消多重采样，再回退到默认深度配置。F11 切换复用窗口并恢复此前的窗口位置与尺寸；GUI 坐标取窗口逻辑尺寸，渲染视口取 framebuffer 像素尺寸，高 DPI 下显式换算。[客户端启动](../src/minecraft/net/minecraft/client/Minecraft.java) · [OptiFine 显示配置](../src/minecraft/net/optifine/Config.java)

**键盘与鼠标。** GLFW 回调负责记录事件，游戏 tick 按顺序消费；状态查询与事件读取分别保留。物理按键映射回旧键码，沿用鼠标按钮的旧绑定编号。文本回调把提交的字符交给当前输入框，GUI 对退格、回车和快捷键仍按键处理。打开聊天的按键、输入框中的文字和全局快捷键各有明确的消费位置，避免一次输入被处理两次。鼠标被游戏捕获时累计相对位移，打开菜单后使用绝对坐标；重新获得焦点时重置位移基准和可能残留的按键状态。[GUI 输入分发](../src/minecraft/net/minecraft/client/gui/GuiScreen.java) · [鼠标视角](../src/minecraft/net/minecraft/util/MouseHelper.java)

**渲染。** 保留现有固定管线可用的 OpenGL 上下文。创建并绑定上下文后初始化 `GL.createCapabilities()`，再迁移旧扩展查询和签名有差异的调用。字体仍使用 `glBegin`，区块上传仍使用顶点指针，首版沿用这些路径。GLU 和向量工具按实际使用保留透视投影、反投影、矩阵布局及缓冲区读写语义。[字体渲染](../src/minecraft/net/minecraft/client/gui/FontRenderer.java) · [顶点上传](../src/minecraft/net/minecraft/client/renderer/WorldVertexBufferUploader.java) · [扩展查询](../src/minecraft/net/minecraft/client/renderer/OpenGlHelper.java)

**声音。** 保留 Paulscode SoundSystem 和现有解码器，集中迁移 `LibraryLWJGLOpenAL`、`ChannelLWJGLOpenAL` 和 `SourceLWJGLOpenAL`。这三个类位于旧后端 jar 内，都引用了旧绑定。新后端负责打开设备、建立和绑定上下文、初始化能力表，以及在初始化失败或资源重载时按顺序释放已取得的资源。[声音后端注册](../src/minecraft/net/minecraft/client/audio/SoundManager.java)

## 实施顺序与验收

| 阶段 | 改动与通过条件 |
| --- | --- |
| 1. 建立基线，切换依赖 | 先用现有 `recompile.bat`、`startclient.bat` 记录旧版编译、进世界和声音结果。为 MCP 与 Eclipse 统一固定 `lwjgl`、`lwjgl-glfw`、`lwjgl-opengl`、`lwjgl-openal` 及 Windows x64 natives 的版本。修改 MCP 对 `lwjgl_util` 的硬编码查找以及运行类路径，核对实际加载的 jar 和 DLL。 |
| 2. 进入主菜单 | 用真实 MCP 入口验证字体、背景和按钮。分别按关闭抗锯齿、开启抗锯齿启动，记录实际采样数。测试调整大小、高 DPI 下点击按钮，以及连续两次 F11 后恢复原窗口。 |
| 3. 进入单人世界 | 复用一份已有的键位配置，测试移动、鼠标视角、侧键、滚轮、聊天首字符、中文输入和长按退格。按住移动键切出再切回，检查卡键和首帧视角跳动。 |
| 4. 验证完整游戏路径 | 分别测试 VBO 开关、区块、物品、附魔界面和 OptiFine 光影。播放短音效及流式音乐，执行 F3+T 后再次播放，最后正常退出。若评价性能，在相同世界、视距和画面设置下比较迁移前后的帧时间。 |

依赖切换应覆盖三个入口：MCP 从版本清单发现库，编译与启动脚本据此拼接类路径，Eclipse 另有一份固定配置。第一轮原型以阶段 3 为界，先验证窗口、固定管线渲染与输入能在同一个游戏循环中正常工作。[库发现](../runtime/MinecraftDiscovery.py) · [MCP 编译与启动](../runtime/commands.py) · [Eclipse 类路径](../eclipse/Client/.classpath)

## 参考源码

三个检出目录位于 MCP 仓库同级的 `lwjgl-references/`。上游链接固定到本次评估的提交或标签。

- **legacy-lwjgl3**（`78643b2`）与目标游戏版本最接近。可借鉴 GLFW 键码表和输入队列。它的窗口实现接收 `PixelFormat` 却没有应用深度和采样参数，字符回调还会产生键码为 `-1` 的按下事件，这两处要结合本客户端重新实现。[窗口实现](https://github.com/Zarzelcow/legacy-lwjgl3/blob/78643b2/src/main/java/org/lwjgl/opengl/Display.kt) · [键盘回调](https://github.com/Zarzelcow/legacy-lwjgl3/blob/78643b2/src/main/java/com/github/zarzelcow/legacylwjgl3/implementation/glfw/GLFWKeyboardImplementation.java)
- **GTNH lwjgl3ify**（`abc5a05`）适合参考旧 API 的包边界、窗口状态恢复和 OpenAL 生命周期。此版本的窗口实现使用 SDL，移植到本项目时采用 GLFW 对应接口。[窗口状态](https://github.com/GTNewHorizons/lwjgl3ify/blob/abc5a05/src/main/java/org/lwjglx/opengl/Display.java) · [OpenAL 适配](https://github.com/GTNewHorizons/lwjgl3ify/blob/abc5a05/src/main/java/org/lwjglx/openal/AL.java)
- **LWJGL 官方源码**（`3.4.3`，`30fac9b`）用于核对最终方法签名、能力初始化和资源释放顺序。[3.4.3 源码](https://github.com/LWJGL/lwjgl3/tree/3.4.3) · [OpenAL 示例](https://github.com/LWJGL/lwjgl3/blob/3.4.3/modules/samples/src/test/java/org/lwjgl/demo/openal/ALCDemo.java)

## 当前实现

Gradle 使用 LWJGL 3.4.3 的 Core、GLFW、OpenGL 和 OpenAL 模块及对应平台的 natives。客户端沿用 Java 8 字节码。普通运行可用 `-PclientJavaHome=路径` 指定 Java 8，热重载进程继续使用 JBR。

- GLFW 创建兼容 OpenGL 上下文，首次建窗应用 OptiFine 的抗锯齿设置，并报告实际采样数。切换全屏复用窗口和上下文。GUI 缩放读取窗口逻辑尺寸，渲染使用 framebuffer 尺寸，鼠标坐标按两者的比例转换。
- 保留原有按键编号。物理按键与文本提交分开处理，打开聊天后可继续接收同一轮轮询中的输入。焦点切换清空残留按键和鼠标相对位移。
- 项目包内保留 LWJGL 2 的矩阵、向量与 GLU 工具。代码来自参考项目中的 LWJGL 旧版实现，源文件保留原许可。Paul Lamb 的 Paulscode OpenAL 后端来自项目原有的 `librarylwjglopenal:20100824`，本次改为 LWJGL 3 的设备、上下文与缓冲区调用。音频源、流式队列和解码器继续使用旧后端行为。许可随客户端资源一并打包。
- 旧 Realms 插件在主菜单加载时直接调用 LWJGL 2 的输入类。当前移除了 Realms 按钮和通知入口，普通多人游戏入口仍可用。

Windows 客户端已通过主菜单验收，OptiFine 纹理图集与 OpenAL 声音引擎完成初始化。接下来验证单人世界和运行中的热重载。
