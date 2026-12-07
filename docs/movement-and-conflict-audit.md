# ZoomFly、Fly/NoFall/AntiVoid 与 Rise MovementFix 对照

本文对照本地可得的参考源码，不把未找到的同名实现当作已验证事实。本地 corpus 中与 `ZoomFly` 同名的参考实现是 CZF B13 的 `VanillaZoomFly`；未找到 Rise 的同名 `ZoomFly`。Rise 部分使用 `rise-rotation` 归档中的 `RotationComponent`、`MovementFix` 和 `MoveUtil`。

## 1. ZoomFly 分阶段对照

### 参考实现（CZF B13 `VanillaZoomFly`）

参考文件：`D:\Code\OldDays\mc-client-sources\sources\CZF B13\Module\Modules\Movement\VanillaZoomFly.java`。

| 阶段 | 位置与速度 | `onGround` | 移动包 |
| --- | --- | --- | --- |
| 起飞/启用 | `motionY = 0.1`，不写本地 `posY` | 没有显式写本地 `onGround` | 立即发送一次 `C04(posX, posY + 3.100001, posZ, true)`；这是伪造的受伤/传送触发包 |
| 持续：PreUpdate | `motionY < 0` 时只把本地 `onGround` 设为 `true`；不潜行时 `motionY = 0`，潜行时也把 `onGround` 设为 `true` | 先读 `motionY`，按上一阶段结果写 `onGround` | 不在这里发包 |
| 持续：Move | 重写水平速度；初始 `10`，下落/速度条件后为 `1.5`、递减到 `0.3` | 使用 PreUpdate 写入的状态，不再按真实地形重新计算 | 由正常 walking update 发送 |
| 退出 | 只清 `motionX`、`motionZ`；不清 `motionY` | 不显式恢复 | 没有专用退出包；下一 tick 的正常 walking update 自行携带当前状态 |

参考实现的关键风险是：它在起飞时发送了一个高于本地玩家的 `C04(true)`，但没有同步本地位置；服务端看到的仍是“空中触发”，本地却继续按自己的位置计算。这个偏差必须在后续移动包/位置校正中被吸收。

### 本项目（`FlyController`）

实现文件：`../src/minecraft/cn/hanabi/features/FlyController.java`。

| 阶段 | 位置与速度 | `onGround` | 移动包 |
| --- | --- | --- | --- |
| 起飞/启用 | `tick()` 在切换为 ZoomFly 且地面、非液体时把 `lift` 置为真；`move()` 将 `motionY` 设为 `0.42` | 起飞前读取 `p.onGround`，不强制改写本地状态 | 不发送伪造的 `C04(true)`；由真实步行更新发包 |
| 持续 | 水平速度取 `zoomSpeed / 100`；Y 依次为 `lift ? .42 : jump ? .4 : sneak ? -.4 : 0`；清 `fallDistance` 后 `moveEntity`，地面静止时用 `-.001` 垂直偏移 | `moveEntity` 由真实碰撞重新建立 `onGround` | 正常 walking update |
| 退出 | `disabled()` 在 `flat` 时清 `motionX/Y/Z`；普通命中/校正不会发送专用退出包 | 不强制恢复；真实落地状态保留 | 下一 tick walking update；没有专用退出包 |

结论：两者共享“ZoomFly 是客户端运动重写”的框架，但本项目没有参考实现那种起飞伪 `C04(true)`，也没有在 PreUpdate 强制伪造 `onGround`。因此不能把参考实现的所有包序列直接套到本项目上；本项目更依赖 vanilla walking update 的真实状态。

## 2. Fly、NoFall、AntiVoid 同 tick 写者矩阵

### 稳定状态

`FlyController.ownsMotion()` 在 `flat` 为真或玩家 capability 正在飞行时返回真。`PlayerActions.voidFallMotion()`、`awaitingVoidRescue()`、`MultiplayerAbilities` 的整段保护逻辑都会检查 `flightOwnsMotion()`，因此稳定飞行时：

- Fly 负责 `motionX/Y/Z` 和 `moveEntity`；
- NoFall 不应发送 packet/motion 防摔包；
- AntiVoid 的 `void_brake` 不应改写 `motionY`，`guard_rescue` 也不应执行。

这一层并不是互斥失效；偶发问题集中在飞行尚未接管或刚退出的过渡 tick。

### 同一 tick 的潜在写者

| 模块/入口 | 位置 | `motionY` | `onGround` | 发包 |
| --- | --- | --- | --- | --- |
| `FlyController.move()` | 通过 `moveEntity` 更新 | 直接赋值 | `moveEntity` 后由碰撞重算 | 无直接发包 |
| `MultiplayerAbilities.tick()` 起飞 | 可能调用 `jump()` | `jump()` 写入 | 仅在 `jump()` 前读取 | `sendPlayerAbilities()` 的 `C13` |
| `MultiplayerAbilities.tick()` 退飞 | 不改位置 | 不改 | 不改 | 关闭飞行时的 `C13` |
| `MultiplayerAbilities` packet NoFall | 不改位置 | 不改 | 不改 | 直接 `C03(true)` |
| `MultiplayerAbilities` motion NoFall | 不改位置 | 不改 | 不改 | 直接 `C04(..., true)` |
| `MultiplayerAbilities` 水桶 NoFall | 不改位置 | 不改 | 不改 | 低头后的 `C08`；由同步门控制转向先后 |
| `LocalRules.packetNoFall()` / `motionNoFall()` | 不改位置 | 不改 | 不改 | 返回条件允许上面的 `C03/C04` |
| `PlayerActions.voidFallMotion()` | `moveEntity` 内改 dy | 可把 `motionY` 清零 | 由 `moveEntity` 重算 | 无直接发包 |
| `VoidRescue.tick()` | `setPositionAndUpdate()` | 清零 | 服务端执行位置更新 | 无直接客户端包 |
| `Disabler.five_sec` | `motionX/Y/Z = 0` | 清零 | 写 `false` | 可拦截后续 `C03` |

### 偶发冲突的代码依据

1. **条件不一致。** `LocalRules.packetNoFall()` 和 `motionNoFall()` 只检查 `capabilities.isFlying`，而调用方 `MultiplayerAbilities` 还检查 `flightOwnsMotion()`；`FlyController.ownsMotion()` 却可由 ZoomFly 的 `flat` 状态直接为真，此时 `capabilities.isFlying` 仍可能为假。这会造成“职责判断为 Fly、底层条件仍认为可 NoFall”的短暂窗口。
2. **起飞 tick 混合写入。** `MultiplayerAbilities.tick()` 可能在同一 tick 调用 `player.jump()`、设置 `capabilities.isFlying` 并发送 `C13`；接下来 `FlyController.move()` 或正常的 `moveEntityWithHeading()` 还要写一次垂直速度。`onGround` 的读取发生在 `jump()` 前后不同位置，不能保证所有模块看到同一快照。
3. **退出 tick 没有统一的所有权交接。** 参考实现退出时只清水平 motion；本项目退出时 `disabled()` 也会在 `flat` 情况下清 `motionX/Y/Z`，但随后 NoFall/AntiVoid 仍可以依据真实 `fallDistance`、`onGround` 和下坠状态介入。没有一份“退出后的第一 tick 由谁负责”的状态机。
4. **AntiVoid 位于不同层级。** `voidFallMotion()` 在 `EntityPlayerSP.moveEntity()` 内部执行，而 `FlyController` 自己会调用 `moveEntity()`；因此在过渡 tick 中，AntiVoid 可能在 Fly 重写后再修改 `dy`。稳定 Fly 因检查 `flightOwnsMotion()` 而跳过，退出时则可能重新进入。
5. **Disabler 直接竞争。** `Disabler.five_sec` 会在 tick 中写 `noClip`、`onGround`、`motionX/Y/Z`，没有加入 Fly/NoFall/AntiVoid 的所有权仲裁。

### 归因结论

这不是“Fly、NoFall、AntiVoid 三个稳定模块天然互斥失败”，而是**缺少单一移动所有权仲裁**：`FlyController`、`MultiplayerAbilities`、`PlayerActions`/`VoidRescue` 和 `Disabler` 各自独立读写 capability、`onGround`、`motionY` 与位置。偶发现象应由过渡 tick 的条件窗口解释，而不是由稳定飞行路径解释。

最小修复边界应是：

- 以 `flightOwnsMotion()` 作为统一的 Fly 所有权快照，并在同一 tick 内只计算一次；
- NoFall 的 packet/motion 条件必须和调用方使用同一所有权结果；
- Fly 起飞/退出时显式定义下一 tick 的 `onGround`、`motionY` 与位置交接；
- `Disabler.five_sec` 在 Fly 所有权成立时让出对 motion/`onGround` 的写入。

## 3. Rise MovementFix 与本项目

### 参考实现的行为

Rise 的 `RotationComponent` 在 `LookEvent` 中让镜头/准星使用攻击角度；在 `PreMotionEvent` 中覆盖发包 yaw/pitch 和 head，但不会把玩家本体 `rotationYaw` 强制写成攻击角度。`MovementFix` 分支如下：

- `OFF`：不修移动输入，也不在 Strafe/Jump 事件写角度；
- `NORMAL("Rise")`：`MoveInputEvent` 调用 `MoveUtil.fixMovement()`；Strafe 和 Jump 使用攻击 yaw；
- `TRADITIONAL`：Strafe 和 Jump 使用攻击 yaw；
- `BACKWARDS_SPRINT`：Jump 使用攻击 yaw；当攻击方向与实际移动方向夹角大于 45° 时取消疾跑。

因此 Rise 的默认 KillAura 移动修正是 `OFF`；它的视觉特点是镜头跟随攻击角度，而不是保持独立的鼠标视角。

### 本项目的行为

本项目的 `PlayerActions` 中：

- `always`：`movementYaw()` 返回鼠标视角 yaw；行走输入会按“视角 → 身体”的差值重映射；
- `ground_only`：地面与 `always` 相同，离地后使用身体/攻击 yaw；
- `off`：使用身体/攻击 yaw，不做视角重映射；
- `jumpYaw()`：RotationComponent 开启、view rotation active 且模式非 `off` 时，疾跑起跳冲量始终使用身体/攻击 yaw；`always` 的普通行走却使用镜头 yaw。

相机/准星在 active 时保持独立视角，不强制跟随攻击角度；这与 Rise 的 LookEvent 行为不同。

### 用户场景：按住 W，攻击侧向目标

假设玩家镜头朝北、目标在右侧（东），攻击角度约为东：

| 模式 | 镜头 | 攻击/发包 yaw | 输入 W 的去向 | 实际行进 | 起跳冲量 |
| --- | --- | --- | --- | --- | --- |
| `always` | 仍朝北 | 东 | 被重映射回北 | 接近平时向前走 | 朝东（身体/攻击方向） |
| `ground_only`（地面） | 仍朝北 | 东 | 同 `always` | 接近平时向前走 | 朝东 |
| `ground_only`（空中） | 仍朝北 | 东 | 不再重映射 | 朝东侧移 | 朝东 |
| `off` | 仍朝北 | 东 | 直接按身体/攻击方向解释 | 朝东侧移 | 朝东 |

### 结论

- 在 `always` 下“按前进键走起来与平时相同”是**预期行为**：该模式刻意把视角方向的 W 重映射回镜头方向，以免 KillAura 转身把玩家带偏。
- 但 `always` 的疾跑起跳仍朝攻击/身体方向，这与普通行走的手感不一致；这是当前实现的一个应说明的差异，不能仅凭“看起来正常”就判定所有路径一致。
- 如果用户期望的是“视角仍由鼠标控制、W 始终沿镜头方向”，应使用 `always`；如果期望“攻击方向就是移动方向”，应使用 `off`。

## 4. 转向同步门时序

`RotationComponent` 的 `sync_before_action` 开启时：

1. 本 tick 模块设置目标角度（例如低头、面向箱子、面向目标）；
2. 当前 tick 的 walking update 发送携带该角度的 `C03`；
3. 只有该包未被 Disabler 取消且 `getRotating()` 为真时，同步门才记录它携带的 yaw/pitch；
4. 下一 tick 的 `beforeWalkingUpdate` 才允许执行依赖该角度的交互；
5. 因而服务端先收到移动包中的角度，再收到 `C0A`/`C02`/`C08`。

关闭时：

1. 模块设置角度；
2. 当前 tick 的 `beforeWalkingUpdate` 立即执行交互；
3. 当前 tick walking update 随后发送移动包。

同步门只对会改变转向并随后执行动作的路径生效；普通手动点击、无需转向的模块动作不会被人为延迟。

Scaffold Telly 的转头同样受 `sync_before_action` 约束；`sync_path_actions` 默认开启，只是在转头已同步之外额外要求上一 tick 的移动包记录的 `onGround` 与当前状态一致。关闭 `sync_path_actions` 时仍要求转头同步，仅放宽着地快照，避免本地刚设角就起跳而服务端尚未看到转向。

## 5. 验证状态与未覆盖项

已完成的静态验证：

- `compileJava`、`compileTestJava` 通过；
- `FeatureCatalogTest` 与全量 `gradlew test` 通过；
- 暴击包偏移和 Step 包偏移有单元测试；
- 同一旋转角度的比较有单元测试。

尚未完成的运行时验证：

- 没有服务端抓包记录，无法确认具体反作弊对 `Edit Packet`、Step AAC、ZoomFly 过渡包的实际判定；
- `packets` 状态机已有单元测试，覆盖同 tick 放行、下一 tick 角度不一致、纯移动包和着地快照；真实 Disabler/freecam 组合仍需运行时抓包；
- `body_relative` 已从模式列表和语言键移除，避免继续暴露与 `off` 等价的伪模式。
