# MCP 1.8.9 的 HarfBuzz 字体系统

菜单、HUD、聊天和输入框使用原版 `Minecraft.fontRendererObj`，附魔台使用银河字母字体。自定义界面可以通过 `Minecraft.getHarfBuzzFontRenderer()` 取得独立的矢量字体渲染器。字库、排版缓存和图形资源在首次使用该渲染器时加载。[独立字体包](../src/minecraft/net/minecraft/client/font/harfbuzz/HarfBuzzFontRenderer.java) · [原版渲染器](../src/minecraft/net/minecraft/client/gui/FontRenderer.java)

在 GUI 的绘制方法里可以同时调用两个渲染器。下面两行文字使用同一个屏幕坐标系。矢量字号接受小数，颜色使用 ARGB，`drawString` 返回正文右边缘的 X 坐标。

```java
Minecraft mc = Minecraft.getMinecraft();
mc.fontRendererObj.drawStringWithShadow("原版字体", 12, 12, 0xFFFFFFFF);

HarfBuzzFontRenderer font = mc.getHarfBuzzFontRenderer();
if (font.isAvailable()) {
    float size = 18.5f;
    float width = font.getStringWidth("矢量字体", size);
    font.drawString("矢量字体", 160 - width, 28, size, 0xFFFFFFFF, false);
}
```

导入 `net.minecraft.client.Minecraft` 和 `net.minecraft.client.font.harfbuzz.HarfBuzzFontRenderer`。在客户端渲染线程调用这些接口；同一个渲染器引用在资源重载后继续有效。自定义控件可以用相同的字号调用 `wrapToWidth`、`trimToWidth`、`getCaretX`、`getTextIndexAt` 和 `getSelectionSpans`。

## 使用与配置

在资源包中创建 `assets/minecraft/font/harfbuzz.properties`。属性按资源包优先级覆盖，只需填写要修改的项。选择资源包后可以用 `F3+T` 重载。下面的配置保留字偶距，关闭标准连字，并优先使用资源包内 TTC 的第 2 个字面。把自己的字体放在 `assets/minecraft/font/ui.ttc`，字面编号从 0 开始。

```properties
fonts=minecraft:font/ui.ttc#1,minecraft:font/harfbuzz/noto-cjk-sc.otf
features=kern=1,liga=0
```

| 属性 | 默认值及用法 |
| --- | --- |
| `fonts` | 默认按 Noto Sans、Noto Sans Arabic、Noto Sans Hebrew、Noto Sans CJK SC 的顺序查找字形簇。接受逗号分隔的资源路径，支持单色轮廓 TTF、OTF 及 TTC 的 `#字面编号`。 |
| `features` | 默认 `kern=1,liga=1`。可传逗号分隔的 OpenType 特性，由字体本身决定可用效果。 |
| `size` | 独立字体的默认字号，初始为 9 个逻辑像素。调用 `getDefaultSize()` 可读取资源包指定的字号。 |
| `backend` | `auto` 优先使用 OpenGL 3.3 GPU 曲线着色器，OpenGL 2.1 使用 CPU 图集。`cpu` 可在 Windows 上测试 Mac 的栅格化路径，`gpu` 显式要求 GPU 后端。 |
| `enabled` | 默认 `true`。设为 `false` 会释放独立字体的缓存和图形资源，`isAvailable()` 随后返回 `false`。原版字体始终由自己的资源包纹理控制。 |

配置或字体资源加载失败时，独立渲染器保留上次成功加载的资源。首次加载就失败时，`isAvailable()` 返回 `false`，自定义界面可显式使用 `mc.fontRendererObj` 绘制。原版界面始终使用自身的纹理、行高和测宽逻辑。[默认配置](../src/minecraft/assets/minecraft/font/harfbuzz.properties)

随附字体按 SIL Open Font License 1.1 分发。[Noto Sans 字体来源](https://github.com/notofonts/noto-fonts/tree/ffebf8c1ee449e544955a7e813c54f9b73848eac) · [CJK 字体来源](https://github.com/notofonts/noto-cjk/tree/f8d157532fbfaeda587e826d4cd5b21a49186f7c) · [Noto 许可证](../src/minecraft/assets/minecraft/font/harfbuzz/LICENSE-Noto.txt) · [CJK 许可证](../src/minecraft/assets/minecraft/font/harfbuzz/LICENSE-Noto-CJK.txt)

## 平台与依赖

| 平台 | 窗口和字体后端 | 缩放行为 |
| --- | --- | --- |
| Windows / Linux | OpenGL 3.3 或更高的兼容模式。用 `hb-gpu` 将字形轮廓编码并上传，片元着色器计算边缘覆盖率。 | 同一份字形轮廓可用于不同字号和连续缩放。 |
| macOS | 向 GLFW 请求 OpenGL 2.1，使用默认 profile 提示。用 `hb-raster` 在 CPU 上生成 8 位透明度图，交给游戏的纹理绘制路径。 | 首次遇到某个字形和像素尺寸时栅格化；缓存命中后直接贴图。放大已有图像会变模糊，目标尺寸改变时需要重绘。 |

macOS 的系统 OpenGL 在 3.2 及以上仅提供核心模式，而 1.8.9 的世界和 GUI 仍使用固定管线。Gradle 在 macOS 上给客户端设置 `-XstartOnFirstThread`，GLFW 请求 2.1 上下文。该启动分支仍待 Mac 实机验收。[GLFW 上下文要求](https://www.glfw.org/docs/latest/window_guide.html#window_hints_ctx) · [HarfBuzz GPU](https://harfbuzz.github.io/harfbuzz-hb-gpu.html) · [HarfBuzz Raster](https://harfbuzz.github.io/harfbuzz-hb-raster.html)

Gradle 客户端使用 `org.lwjgl:lwjgl-harfbuzz:3.4.3` 及对应架构的 natives。已检查发布包，`natives-macos`（Intel x64）和 `natives-macos-arm64`（Apple Silicon）均包含 `libharfbuzz-raster.dylib`。Gradle 按构建 JVM 所在平台和架构选择 natives，启动用的 JVM 需与其一致。[项目依赖配置](../build.gradle) · [LWJGL 发布包](https://repo.maven.apache.org/maven2/org/lwjgl/lwjgl-harfbuzz/3.4.3/)

## 排版与游戏接入

- **字体与排版选项。** 从同一份字体资源读取 TTF、带 CFF 轮廓的 OTF 或指定字面的 TTC。字号接受小数。默认开启字偶距 `kern` 和标准连字 `liga`，实际效果取决于字体提供的特性。两端使用相同字体和回退顺序，避免同一行因系统字体不同而换行。
- **测量与绘制。** 独立渲染器解析 Minecraft 的 `§` 格式码并保留原文位置，用 ICU 处理双向文本和断行机会，用 HarfBuzz 取得字形、推进量和偏移。自定义控件的绘制、测宽、截断、点击和光标定位可以共用同一份排版结果。[排版实现](../src/minecraft/net/minecraft/client/font/harfbuzz/TextLayout.java)
- **Mac 字形缓存。** CPU 后端根据实际 framebuffer 像素计算字号，按字面、字形 ID 和目标像素尺寸缓存字形。颜色和阴影复用同一张透明度图。中文按需装入图集，纹理在渲染线程上传。独立渲染器在资源重载成功后释放上一代字形缓存和纹理。[CPU 后端](../src/minecraft/net/minecraft/client/font/harfbuzz/RasterPainter.java)

## 验证记录

拆分后在 Windows x64 客户端的同一帧内，依次绘制原版文字、HarfBuzz 文字和相同的原版文字。GPU 曲线和强制 CPU 图集两种模式均得到可见的矢量文字，上下两行原版文字的像素逐一相同。修改矢量字号与排版特性、禁用和重新启用独立字体后，原版行高、测宽及像素输出与初始基准一致。

排版回归测试随 `gradlew build` 运行。此前在 Windows x64 单人世界验证了 GPU 和强制 CPU 两条路径的像素输出、TTC 加载及内置 OptiFine 光影。以下性能数据来自拆分前的字体渲染测量。macOS、Linux 和第三方光影包仍待实机验证。

在 RTX 5060 Laptop 上启动三次游戏进程。每次向 640 × 180 的 framebuffer 连续绘制 16 行、共 384 个 10 px 字符，预热 30 轮，采样 120 轮。另测 32 组首次出现的汉字，每组 32 个、字号 14 px，首次绘制后立即再画一次。每次采样都等待 GPU 完成，计时包含 Java 提交和 GPU 绘制。下表给出三次运行各自统计量的范围，单位为毫秒。

| 字体后端 | 384 字热缓存 P50 | 384 字热缓存 P95 | 32 个新汉字 P95 | 重画相同汉字 P95 |
| --- | ---: | ---: | ---: | ---: |
| GPU 曲线 | 0.93–0.98 | 1.58–2.00 | 2.89–6.03 | 0.42–0.60 |
| CPU 图集 | 0.27–0.38 | 0.44–0.59 | 1.05–2.04 | 0.07–0.30 |

CPU 图集最大为 2048 × 2048，超过单页容量的超大字形会以较低采样尺寸绘制。GPU 曲线缓存最大 8 MiB，缓存容量还受驱动的纹理缓冲区上限约束。图集满时会先提交引用旧字形的批次，再复用空间。

以下数据来自前期 Windows x64 独立原型，使用 LWJGL 3.4.3、HarfBuzz 14.3.0。GPU 为 RTX 5060 Laptop，驱动返回 OpenGL 4.6 兼容模式。

| 项目 | 观察结果 |
| --- | --- |
| CPU 字形图 | 在没有创建 OpenGL 上下文的进程中，从 TTF、中文 TTC 和 CFF OTF 生成了带抗锯齿边缘的字形。测试字号为 12、23.5、48、192 px。微软雅黑的「中」在 23.5 px 时生成 21 × 24 像素的字形图。 |
| GPU 缩放 | 同一份字形轮廓只上传一次，在上述四个字号均读回了非空像素和抗锯齿边缘。 |
| 排版开关 | Times New Roman 的 `AV` 开启 `kern` 后，推进量从 2958 降到 2694 个字体单位。Calibri 的 `office` 开启 `liga` 后，从 6 个字形变为 4 个。 |
| GPU 绘制开销 | 预热后采 200 批，每批绘制 400 个相同的 12 px 汉字。「中」的 GPU 耗时 P50 / P95 为 0.035 / 0.037 ms，「警」为 0.120 / 0.132 ms。上表的游戏内测量另外覆盖了中文冷缓存。 |

## 原始工期估算与实机验收

实施前按一名熟悉 Java 和 OpenGL 的开发者估算，**Mac CPU 后端增加 3～6 人日**，连同公共排版和游戏内接入，首版累计 **2～3 人周**。Mac 测试机可用性和现有客户端在 macOS 上的首次启动是估算中的主要变数。

| 增量工作 | 预计投入 | 验收方式 |
| --- | --- | --- |
| 接入 natives、macOS 建窗和 CPU 栅格器 | 0.5～1 人日 | 在 Mac 上启动客户端；从资源加载 TTF、OTF、TTC，记录实际 OpenGL 版本并绘制首段文字。 |
| 图集、尺寸缓存、批量提交和重载 | 1.5～3 人日 | 重复绘制记分板时已缓存字形的栅格化次数为零；切换 GUI 缩放和资源包后字形清晰、基线正确；滚动大量中文时图集保持在设定上限内。 |
| Mac 实机与跨平台验收 | 1～2 人日 | 用相同字体和逻辑宽度比较 Windows 与 Mac 的换行、光标和点击位置；覆盖 Retina、小字号中文、格式码、连字和突然出现大量新字的聊天。分别记录热缓存和冷缓存的帧时间 P95。 |
