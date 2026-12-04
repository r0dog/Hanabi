# Hanabi 6.0 客户端命令

默认按右 Shift 打开 ClickGUI。

左上角显示 Hanabi Logo。右上角的功能列表按当前屏幕高度排列，放不下时用 +N 表示剩余数量。右 Shift 打开渲染分类的 HUD，可切换样式、动画和排序。在名单设置中搜索并勾选功能，黑名单隐藏所选项，白名单只显示所选项。「隐藏整个类别」在两种模式下都优先。

在各功能的「列表附加参数」中选择模式、数值或其他设置，当前值会跟在功能名后面。默认不附加参数。附加参数颜色在 HUD 中统一设置，默认为灰色。

Notifications 的三类提示可以分别开关。生命值降至上限的四分之一时，上方中央显示警告。进入世界或切换维度时，右上角显示目的地。切换功能时，右下角显示最近一次开关结果。

Classic 中右键模块行，AzureWare 中展开模块卡片，即可点击「快捷键」并按下新键。Esc 取消，Delete 或 Backspace 清除。ClickGUI 自身也可以改键。模块状态、设置、快捷键和命令前缀保存在游戏目录的 `Hanabi/config.json`。

在聊天框输入 `.help` 查看客户端命令。渲染分类的 Chat 为输入框和候选列表绘制半透明底色，默认不透明度为 38%，可单独调整。打开「显示聊天记录背景」后，可直接选择记录区的颜色和不透明度。

Text Shadows 控制原版和客户端字体的阴影。可选柔和、偏移、描边或无阴影，并自定义颜色、透明度和大小。关闭模块可恢复原版阴影。

| 命令示例 | 作用 |
|---|---|
| `.modules` | 按分类列出模块 ID |
| `.search fps` / `.enabled` | 搜索模块 / 列出已启用的模块 |
| `.enable fps` / `.disable fps` | 启用 / 关闭 FPS 显示 |
| `.settings fps` / `.get fps margin` | 查看模块的所有设置 / 读取单项 |
| `.set fps margin 12` / `.reset fps margin` | 修改边距 / 恢复该项默认值 |
| `.set fps label My FPS` | 文本可含空格，输入 `""` 可清空 |
| `.set fps color #55CCFF` | 设置纯色，也支持 `gradient #55CCFF #FFFFFF` 和 `rainbow 3000` |
| `.gui` | 打开 ClickGUI |
| `.toggle fps` | 切换 FPS 显示 |
| `.bind fps R` | 将 FPS 显示绑定到 R，省略 R 可查询当前绑定 |
| `.unbind fps` | 清除 FPS 的快捷键，也可用 `.bind fps none` |
| `.binds` | 列出所有已绑定的模块 |
| `.prefix !` | 将前缀改为 `!`，此后用 `!help` 查看命令，或用 `!prefix .` 恢复 |
