# Hanabi 6.0

仅供怀旧。

使用 LWJGL 3.4.3 和 OptiFine 1.8.9 HD U M6 pre2，复用地形渲染列表，减少区块重建时的内存分配。

默认按右 Shift 打开模块界面，可在模块设置里更改快捷键。在聊天框输入 `.help` 查看客户端命令，例如 `.bind hud R` 或 `.prefix !`。操作键、单人规则和 1.8.9 物品兼容说明见[功能清单](docs/gameplay-modules.md)。

## 刀具外观

客户端内置了 Valorant Knife Pack 0.1.0 的六款刀具（WhiteFood 与 LesRaisins，原包标注 ARR）。在游戏选项中打开「武器皮肤」，或在世界内按 K 直接设置手持武器。左栏选择全部武器、所有剑、所有斧或具体武器，右栏点击皮肤即可保存并播放 3D 拔刀预览。可点「拔刀」「挥刀」「检视」重播或切换动作，连续点「挥刀」可看交替挥击。五种材质的剑和斧以及弓均可单独指定。单件设置优先于类别，类别优先于全部；「跟随上级」恢复继承，「原版外观」可让某件武器保留原貌。按 G 检视、左键挥刀、V 预览重击；剑可以正常格挡，弓在拉弦时显示原版蓄力动作。按键均可在控制设置中更改。模块只影响本机显示和声音。

额外刀包可以放入游戏目录的 `Hanabi/knife/`，重启后在同一个刀型菜单选择。支持 JAR 和 ZIP，按 `assets/<命名空间>/display/melee/<刀型>.json` 发现条目，读取其引用的 Bedrock 方块骨骼模型、数字关键帧动画、双手锚点、贴图、图标与音效。动作沿用内置包的 `draw`、`inspect`、`melee_1` 至 `melee_3` 等约定。外包按文件名顺序加载，同名资源由后加载的包覆盖。自定义 Lua 状态机和 MoLang 表达式暂不支持。

## 正版账号

点击主菜单右上角的「账号管理」。通过 Prism Launcher 启动时，「启动器账号」就是本次启动选择的玩家，可以随时从主菜单切回。

选择「添加微软账号」，点击设备码即可复制。点击「打开登录网页」，在 Microsoft 网页粘贴设备码并授权。默认使用 Prism Launcher 公开的应用 ID，微软授权页会显示 Prism Launcher。自行发布时可通过环境变量 `HANABI_MICROSOFT_CLIENT_ID` 指定自己的应用，之前添加的账号仍通过各自授权的应用刷新。[Prism 配置](https://github.com/PrismLauncher/PrismLauncher/blob/develop/CMakeLists.txt#L236-L244)

选择已保存的账号并点击「登录 / 切换」会刷新会话。授权失效时，重新添加同一账号即可。账号记录位于游戏目录的 `Hanabi/accounts.dat`，Windows 使用当前用户的 DPAPI 加密，Linux 和 macOS 使用仅当前用户可读写的文件。移除账号会删除此设备保存的授权记录。
