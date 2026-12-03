# 渲染性能与兼容性

## 字体批处理

在「选项 → 视频设置 → 性能」切换「字体批处理」。开关立即生效，保存到 `optionsof.txt`，默认关闭。启用光影包时，界面显示「光影回退」，所有字形沿用旧的立即模式绘制。关闭光影包后恢复玩家的批处理设置。

普通渲染会按连续字形使用的纹理页和颜色合并绘制，遇到下划线、删除线、格式颜色变化或字符串结束时提交已有字形。阴影和正文各自绘制，短字符串保留原路径。这个改动主要减少聊天、菜单、记分板和 F3 文字的 OpenGL 调用，地形、实体、粒子、光影和世界模拟使用各自原有的渲染流程。

## 看哪里耗时

- **地形与区块更新**。区块会走显示列表或 VBO。现有 OptiFine 区域渲染还能在适用的 VBO 路径中合并提交。固定视距和位置比较 VBO 开关，转身和跑图时再观察区块构建、可见性和上传的尖峰。
- **实体与粒子**。空旷场景和高密度实体场景分别观察。两者差异较大时，用 F3 的分析图或 JFR 确认 CPU 花在实体提交、粒子更新，还是客户端或集成服务端的 tick。
- **HUD 与文字**。固定场景打开同一份记分板、聊天记录或 F3 界面，切换字体批处理比较。一次 24 字形且颜色和纹理页相同的绘制可从 24 次字形提交合并为 1 次，阴影另算。
- **GPU 负载与等待**。分辨率、抗锯齿、光影阴影和后处理会影响 GPU。VSync 与限帧也会影响看到的总帧时间，比较时保持设置一致。

`Alt+F3` 打开 OptiFine 帧时间图，显示地形、区块更新与上传、可见性、tick 和回收等类别。`Shift+F3` 打开 Minecraft 的 CPU 分析图。分析具体 Java 热点时可用 JDK 的 `jcmd <PID> JFR.start settings=profile duration=30s filename=render.jfr`。JFR 的 CPU 采样和游戏的计时图需要结合查看，GPU 阶段耗时需要独立的 GPU 时间测量。

## 对比方法

在同一个存档和位置预热后，各记录两段相同长度的帧。先用相同光影、分辨率和距离比较字体批处理关与开，再单独比较 VBO 或区域渲染。以中位帧时间和 P95 帧时间为主要指标。光影开启时字体批处理自动回退，可以直接比较开关前后的兼容性。

目前没有实测提升数据。若一帧是 10 ms，文字渲染占其中 1 ms，且批处理把文字成本减半，总帧时间才会到约 9.5 ms，也就是约 5% 帧率提升。文字较少，或 GPU 已满载的场景，预期整帧收益较小。

参考 [Khronos OpenGL 缓冲区与同步](https://wikis.khronos.org/opengl/Synchronization)、[NVIDIA 图形管线性能](https://developer.nvidia.com/gpugems/gpugems/part-v-performance-and-practicalities/chapter-28-graphics-pipeline-performance) 和 [Oracle JFR 性能分析](https://docs.oracle.com/en/java/javase/22/troubleshoot/troubleshoot-performance-issues-using-jfr.html)。
