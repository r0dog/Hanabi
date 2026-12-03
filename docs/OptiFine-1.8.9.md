# OptiFine 1.8.9 HD U M6 pre2 集成记录

## 源码与资源

本项目把 OptiFine 编入 MCP 客户端。版本标识为 `OptiFine_1.8.9_HD_U_M6_pre2`，`buildof.txt` 为 `20211101-204933`。输入来自同级 `of` 目录，包含已反编译的源码、原始预览版安装包和已应用差分补丁的 `.work/optifine-1.8.9-mod.jar`。

输入源码里的 Minecraft 类和成员仍使用混淆名。集成时使用同一批补丁字节码及本项目的 MCP 映射重新生成客户端源码，并将默认包的 `Config` 映射到 `net.optifine.Config`。已应用涉及 110 个原版 Minecraft 类的补丁，OptiFine 的运行实现编入同一客户端。运行入口是 MCP 的 `Start`。

客户端源码位于 `src/minecraft`。内置纹理、模型、着色器和语言文件位于 `src/minecraft/assets/minecraft`。其中 904 个资源文件和 1 个构建标识均已展开，包含安装包中以差分形式存放的内容。服务端使用原有源码。

## 运行行为与调整

| 位置 | 调整及影响 |
| --- | --- |
| `DefaultResourcePack` | 直接从客户端类路径读取已展开的 OptiFine 资源，随后沿用原版资源索引回退。MCP 启动时优先使用开发目录中的资源。存在性检查改为查找资源 URL，避免仅为判断纹理是否存在就打开输入流。这里不再调用安装器的类转换器。 |
| `TextureUtils.getImageSize` | 读取图片尺寸时用内存缓存保存图片头，并在结束时关闭缓存。多个 ImageIO 解码器尝试同一图片时，每次从起点开始读取。首个解码器失败时，后续解码器仍有机会识别图片。原始输入流由调用方管理。 |
| `TextureMap.detectMinimumSpriteSize` | 扫描图集时关闭每个输入流，包括异常路径。使用按宽度排序的计数表，在一次扫描中同时统计有效精灵数。保留向上取二次幂、最小 16 像素、跳过自定义加载器和不可读纹理，以及累计数严格大于阈值的选择规则。 |
| `TextureManager.loadTexture` | 发生 I/O 错误时只登记一次缺失纹理，并返回失败。其他异常仍生成包含原纹理类型的崩溃报告。 |
| 集合和匿名类 | 恢复反编译丢失的集合元素类型、循环变量捕获及反射调用目标；OptiFine 的链表显式实现 `Iterable`，沿用原有迭代顺序。按属性文件遍历的逻辑保留 `PropertiesOrdered` 的键顺序。 |

## 直编客户端的兼容层清理

- 移除了 Forge、LaunchWrapper、BetterFoliage 和独立 Shaders Mod 的探测和回调。世界加载、实体生成、区块图层、物品和图形渲染直接走 MCP 和 OptiFine 自带的路径。MCP 菜单使用现有的视频设置和光影入口。
- 自定义实体模型、容器名称、随机实体材质、村民职业和区块统计改用有类型的访问方法。模型烘焙直接使用 `ModelRotation`，移除了 Forge 专用模型接口、顶点管线和物品变体注册。
- 光影菜单通过 Java AWT 打开光影包目录和链接。F3 的 `Native` 行通过标准 JVM 缓冲池接口显示当前直接缓冲区用量，移除了 JVM 私有的最大容量读数。
- 保留按运行时元素类型分配数组的代码，以及 Minecraft 原有的 Gson、Realms 等动态接口。

## 验证与启动

在项目根目录运行 `gradlew.bat build` 编译两端，运行 `gradlew.bat runClientHot` 启动热重载客户端。进入「选项 → 视频设置」可检查光影、细节、品质和性能菜单。Gradle 与热重载用法见 [开发环境](../README.md)。

最初用 JDK 8 完成了两端全量编译。迁移后，Gradle 用现代 JDK 编译 Java 8 字节码。两端的 `Cartesian` 使用显式元素类型替换了反编译产生的强制转换，保留空输入返回一个空元组的行为。无界面检查按 SHA-256 校验了实际读出的 905 个资源，覆盖资源索引回退、缺失资源、损坏 PNG、空图集和 mipmap 分位边界，以及实体模型和模型旋转的直接调用。Gradle 热重载模式已验证能启动游戏窗口并加载 OptiFine 纹理图集。世界渲染和实际光影包效果留待游戏内测试。
