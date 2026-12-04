# Hanabi 6.0 客户端命令

默认按右 Shift 打开 ClickGUI。

Classic 中右键模块行，AzureWare 中展开模块卡片，即可点击「快捷键」并按下新键。Esc 取消，Delete 或 Backspace 清除。ClickGUI 自身也可以改键。模块状态、设置、快捷键和命令前缀保存在游戏目录的 `Hanabi/config.json`。

在聊天框输入 `.help` 查看客户端命令，或用 `.help set` 查看某个命令的用法。输入前缀后，左下角的命令面板会列出候选项，行尾的淡色文字预览补全结果。用 ↑ / ↓ 选择，Tab 接受，也可点击候选行。鼠标悬停在列表上时可用滚轮选择。Esc 收起候选，Enter 提交输入框中的文字。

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
