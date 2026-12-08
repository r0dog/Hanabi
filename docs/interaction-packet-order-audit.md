# KillAura 与 Scaffold 发包时序分析

以 Hanabi 提交 `1fe4945` 和 Minecraft 1.8.9 的手动输入路径为基线。**KillAura 的挥手与攻击、Scaffold 的放置与挥手，各自的相对顺序符合原版；两组交互现在也与手动输入一样，排在移动包之前。**

## 原版输入与模块执行阶段

手动左键攻击和右键放置由 `Minecraft.runTick()` 在输入阶段处理。之后，世界实体更新触发本地玩家的步行更新，由 `onUpdateWalkingPlayer()` 将 `C03` 系列移动包交给网络层。这里比较的是同一个客户端 tick 内正常步行路径的调用及入队顺序。 [输入阶段](../src/minecraft/net/minecraft/client/Minecraft.java#L2028-L2055) · [世界实体更新](../src/minecraft/net/minecraft/client/Minecraft.java#L2094) · [移动包入队](../src/minecraft/net/minecraft/client/entity/EntityPlayerSP.java#L240-L254)

两个模块都通过 `ActionRotation.afterMovement(Task, Runnable)` 登记交互。**该交互在 `beforeWalkingUpdate` 事件中执行（`EntityPlayerSP.onUpdateWalkingPlayer()` 之前），因此与手动输入处于同一阶段，排在本次 `C03` 移动包之前。** [步行更新事件](../src/minecraft/net/minecraft/client/entity/EntityPlayerSP.java#L184-L186) · [监听器注册](../src/minecraft/cn/hanabi/Hanabi.java#L69-L71) · [交互回调](../src/minecraft/cn/hanabi/features/ActionRotation.java#L258-L300)

回调按 `Task` 使用 `LinkedHashMap` 合并：同一任务在等待同步期间只保留最新一次动作，不会每 tick 累积一个 `Runnable`。等待时还会冻结该动作提交时的目标角度；移动中的目标不会持续改写角度，把“等到的角度”与“待执行动作”错开。若更高优先级任务接管，会丢弃低优先级待办；Scaffold、KillAura、ChestAura、PlayerActions 关闭或目标失效时也会清理对应槽位。 [待办队列](../src/minecraft/cn/hanabi/features/ActionRotation.java#L30-L32) · [优先级与冻结](../src/minecraft/cn/hanabi/features/ActionRotation.java#L126-L150) · [入队与执行](../src/minecraft/cn/hanabi/features/ActionRotation.java#L258-L322)

`RotationComponent` 的 `sync_before_action` 默认开启。开启时，动作只认**实际通过出站包管线且未被 Disabler 取消的 `C03` 系列包**：包内 `getRotating()` 为真时才记录 yaw/pitch，纯移动包只更新 `onGround` 和移动 tick。若动作同时改变了本地角度，本次 `beforeWalkingUpdate` 不会执行，等下一 tick 的移动包携带一致角度后再执行；因此包顺序是“携带转向的 `C03`/`C05` → 下一 tick `C0A`/`C02`/`C08` → 下一 tick 移动包”。关闭时会恢复原来的同 tick 行为，即“本地设角 → 当前 tick 交互包 → 当前 tick 移动包”。这项等待只影响需要服务端认可转向的动作，不会阻止普通的手动点击。

> 这里验证的是**客户端已实际发出该旋转包**，不是服务器已处理并回执。Minecraft 1.8.9 没有“角度已确认”的回执包；服务端处理时序只能由协议顺序推断。若 Disabler 或其他出站监听器取消包，状态不会前进，动作会继续等待。

这条门也覆盖 AutoClicker：AimAssist 本 tick 改角后，自动点击不会直接注入按键，而是排到同一动作队列。包被 Disabler 取消时，`packets` 状态不会更新，动作继续留在队列中；freecam 没有正常步行包时也不会误放行。

ChestAura 也已并入同一队列：扫描到目标或已有当前目标时都会先 `face()`，再登记 `afterMovement()`；由 `beforeWalkingUpdate` 在条件满足后点击，不再使用 `afterWalkingUpdate` 旁路。这样“等待同步”的点击和放置/攻击一样，始终排在当前 tick 移动包之前。 [ChestAura 瞄准与点击](../src/minecraft/cn/hanabi/features/ChestAura.java#L194-L204)

> 修复前，`afterMovement()` 登记的交互由 `afterWalkingUpdate` 的 `movementSent()` 触发，排在移动包之后。GrimAC 的 `Post` 会记录移动包之后收到的交互包并在可靠 tick 条件下报告，这正是偏差来源。现已改为在 `beforeWalkingUpdate` 执行，与 vanilla 输入阶段一致。

## KillAura

- **普通攻击。** 在默认关闭 `auto_block` 的情况下，模块先调用 `swingItem()`，再调用 `attackEntity()`，对应 `C0A` 挥手包早于 `C02 ATTACK`，与 1.8 的 `PacketOrderB`（先挥手再攻击）一致。控制器如果发现手持槽位尚未同步，仍可能在攻击前发出 `C09`。 [攻击回调](../src/minecraft/cn/hanabi/features/KillAura.java#L149-L165) · [挥手](../src/minecraft/net/minecraft/client/entity/EntityPlayerSP.java#L319-L323) · [攻击](../src/minecraft/net/minecraft/client/multiplayer/PlayerControllerMP.java#L496-L499)
- **自动格挡的动作合并。** 启用 `auto_block` 且模块已持剑格挡时，攻击前先 `releaseBlock()` 发送 `C07 RELEASE_USE_ITEM`，然后挥手、攻击。**攻击命中后不再在同一次回调里重新举剑**：否则会在 `C02 ATTACK` 之后紧跟一个 `C08`，落入 `PacketOrderJ`（攻击后未伴随交互即使用物品）的组合。重新举剑留到下一次未攻击的 tick。 [格挡状态判断](../src/minecraft/cn/hanabi/features/KillAura.java#L58-L94) · [攻击回调](../src/minecraft/cn/hanabi/features/KillAura.java#L151-L169) · [使用物品](../src/minecraft/net/minecraft/client/multiplayer/PlayerControllerMP.java#L460-L467) · [释放使用](../src/minecraft/net/minecraft/client/multiplayer/PlayerControllerMP.java#L577-L581)

## Scaffold

- **放置的阶段偏差。** 命中校验通过后，放置走 `onPlayerRightClick()`，由控制器发送 `C08`。控制器返回成功时，模块再发送 `C0A` 挥手。放置与挥手的相对顺序与手动右键一致，两者都在 `beforeWalkingUpdate` 中执行，排在移动包之前。 [放置调度](../src/minecraft/cn/hanabi/features/Scaffold.java#L106-L116) · [命中校验](../src/minecraft/cn/hanabi/features/Scaffold.java#L332-L348) · [手动放置](../src/minecraft/net/minecraft/client/Minecraft.java#L1504-L1511)
- **临时换槽跨 tick 恢复。** 材料位于不同快捷栏槽位时，`useFace(..., keepSlot=true)` 会切到材料槽并保持选中，成功路径为 `C09 切换 → C08 放置 → C0A 挥手`。**恢复原槽推迟到桥接结束的后续 tick**，使恢复用的 `C09` 与放置的 `C08` 之间至少隔一个移动包，避免落入 `PacketOrderE`（在冲突动作中切换手持槽）。这样无论放置成功或失败，恢复包都不与放置共享同一窗口。 [临时槽位处理](../src/minecraft/cn/hanabi/features/BuildingActions.java#L252-L281) · [槽位恢复](../src/minecraft/cn/hanabi/features/Scaffold.java#L57-L67) · [槽位同步](../src/minecraft/net/minecraft/client/multiplayer/PlayerControllerMP.java#L380-L393)

## GrimAC 对照与验证范围

对照 GrimAC `2.0` 分支的 `e42fa43`。其 `PacketOrderB` 对 1.8 的攻击按先挥手的顺序检查。`Post` 记录移动包后收到的相关交互，并在有效事务回执和 tick 可靠性条件满足时报告。自动格挡的攻击后使用物品，以及 Scaffold 放置后立即换槽，也分别属于实验性 `PacketOrderJ` 和 `PacketOrderE` 涉及的组合。 [PacketOrderB](https://github.com/GrimAnticheat/Grim/blob/e42fa4384d745c05feb06070c3b5def67df0c993/common/src/main/java/ac/grim/grimac/checks/impl/packetorder/PacketOrderB.java#L18-L25) · [Post](https://github.com/GrimAnticheat/Grim/blob/e42fa4384d745c05feb06070c3b5def67df0c993/common/src/main/java/ac/grim/grimac/checks/impl/misc/Post.java) · [PacketOrderJ](https://github.com/GrimAnticheat/Grim/blob/e42fa4384d745c05feb06070c3b5def67df0c993/common/src/main/java/ac/grim/grimac/checks/impl/packetorder/PacketOrderJ.java#L12-L34) · [PacketOrderE](https://github.com/GrimAnticheat/Grim/blob/e42fa4384d745c05feb06070c3b5def67df0c993/common/src/main/java/ac/grim/grimac/checks/impl/packetorder/PacketOrderE.java#L53-L98)

以上结论来自客户端与 GrimAC 源码对照。已通过的回环多人冒烟测试验证了功能运行，本次没有服务端抓包或 GrimAC 告警记录，因此实际告警情况仍未确认。
