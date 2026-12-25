# ADR-0005：天线安装、支架/云台与 MPC-100 远程控制

日期：2026-12-25  
状态：设计与实施中（大改天线生命周期，分批落地）

## 1. 范围与不可破坏的既有约定

新增：

- 1.27 m 三脚架、1.96 m 三脚架
- 1 m 固定可调天线支架、2 m 固定可调天线支架
- 1 m 远程云台支架、2 m 远程云台支架
- 小型天线底座
- MPC-100 支架远控器

同时调整天线生命周期：

- 除 A-GP-144 / A-GP-185 仍可直接放置外，鞭状天线与固定八木改为
  **只能安装在支架或底座上的物品**。
- 天线世界指向、SWR、方向图、馈线端点和中继/双工器判断都必须以支架上的
  已安装天线状态为准；不能只改物品图标。
- GP 天线保留现有方块和独立模型/碰撞行为，不纳入本次安装槽重构。
- 旧世界中已经放置的鞭状/八木方块保留为 legacy 兼容端点，不再从创造栏
  提供新的方块物品；新物品只负责安装到支架。

## 2. 统一安装点模型

新增 `AntennaMountBlockEntity`（下称 mount BE）作为唯一的可安装天线端点：

```text
BlockPos mountPos
ItemStack antennaStack        // 空 = 未安装；只保存类型与必要状态
MountKind mountKind
float yawDeg, pitchDeg        // 目标姿态（服务器权威）
float prevYawDeg, prevPitchDeg
float heightMeters            // 升降高度（相对支架基准）
float prevHeightMeters
BlockPos remoteControllerPos  // 仅 remote 型号，可选
boolean trackingEnabled
TrackTarget trackTarget       // 坐标/实体/无线电源；见 §6
```

新方块 ID 草案：

- `skyfield:tripod_127`、`skyfield:tripod_196`
- `skyfield:antenna_mount_1m`、`skyfield:antenna_mount_2m`
- `skyfield:remote_mount_1m`、`skyfield:remote_mount_2m`
- `skyfield:small_antenna_base`
- `skyfield:mpc_100`

### 2.1 兼容已有收发信机/双工器代码

目前 `TransceiverBlockEntity.antennaPos` / `rxAntennaPos` 以及
`DuplexerBlockEntity.antennaPos` 都期待一个 `AntennaBlockEntity`。
重构后端点解析必须允许两种实现：

1. `AntennaBlockEntity`：GP / legacy 直接放置天线
2. `AntennaMountBlockEntity`：支架上装着的天线

统一返回“有效天线物理规格”（SWR 曲线、方向图、增益、电气长度与型号）和
实际馈电点坐标。`ReceivingService`、`PanelService`、`SkyfieldBridge`、
`CoaxialWireItem` 只依赖这个解析结果，不直接假定端点一定是 AntennaBlock。

## 3. 支架类型与约束

| 型号 | 底座/升降范围 | 方位 | 俯仰 | 安装限制 | 本地 GUI | 远程 |
|---|---|---|---|---|---|---|
| tripod_127 | 0–1.27 m 可调（含中柱伸出） | 可调 | 可调（推荐 -20°..+85°） | 鞭状/八木 | 是 | 否 |
| tripod_196 | 0–1.96 m 可调（含中柱伸出） | 可调 | 可调 | 鞭状/八木 | 是 | 否 |
| antenna_mount_1m | 0–1 m 可调 | 可调 | 可调 | 鞭状/八木 | 是 | 否 |
| antenna_mount_2m | 0–2 m 可调 | 可调 | 可调 | 鞭状/八木 | 是 | 否 |
| remote_mount_1m | 0–1 m 可调 | 可调 | 可调 | 鞭状/八木 | 是 | 是 |
| remote_mount_2m | 0–2 m 可调 | 可调 | 可调 | 鞭状/八木 | 是 | 是 |
| small_antenna_base | 固定 0 m | 固定/安装朝向 | 固定 | **仅 A-I-0487 鞭状** | 是 | 否 |
| GPs | 现有直接放置 | — | — | 不安装到支架 | 无 | — |

约束在服务端强制（GUI 只是入口）：

- 不能装入不兼容天线
- 空支架可以拆下/换装天线，拆下时掉落天线物品
- 破坏支架时同时返还天线和同轴馈线，避免吞物品
- 创造模式不产出支架/天线方块物品，但已接的同轴/控制线仍需返还
- 三脚架的腿架为静态底部，中央升降柱随高度伸出；可调支架/云台支架的立柱和
  头部也按高度、yaw、pitch 改变几何。不是只旋转天线本身。

## 4. GUI 与平滑运动

### 4.1 支架/三脚架 GUI

右键任何可调支架或三脚架打开自己的 Screen，显示：

- 已安装天线与兼容性
- 当前/目标方位角、俯仰角、升高高度
- 微调按钮（±1°/±5°，高度 ±0.05/±0.1 m）和滑条/数值输入
- 回正/回零、远程状态（remote 型号）

同样使用服务端权威 `PanelAction` 扩展操作：

`mount_yaw_delta`、`mount_pitch_delta`、`mount_height_delta`、`mount_zero`、
`mount_install`、`mount_remove`、`mpc_*`。

角度合法性限制由 `MountKind` 数据表统一约束；所有动作都校验与方块的距离
（远程控制器另按链路校验）。

### 4.2 平滑移动/旋转

- BE 同时保存 `prev*` 和目标 `*`；每个服务端 tick 以有限速率向目标逼近
  （初始约 3°/tick 方位、2°/tick 俯仰、0.05 m/tick 高度；远程可按 1–3°/tick）。
- 方位角走最短弧，跨 ±180° 不能整圈反转。
- 同步时同时下发 `prev/current` 和 `GameTime`；客户端 BER 在 partial tick 内插值，
  不靠每 tick 重建方块或发送模型。
- 滑条只写目标，实际姿态由上述物理速率逼近；断电/未供电时停止运动。

### 4.3 BER 渲染

所有可调支架、三脚架、云台支架及其已安装天线都通过 BER 渲染动态部分：

每类支架有 `MountVisualSpec`：

```text
staticBaseModel      // 三脚架的腿架、固定底座；或支架底部
columnModel          // 可伸缩中柱/立柱（按高度沿 Y 伸展或分段滑动）
headModel            // 方位旋转头/俯仰云台（按 yaw 和 pitch 旋转）
antennaAnchor        // 天线馈电点/模型基座相对 head 的位置
heightRange / yawRange / pitchRange
```

渲染流程：

- 读取 mount BE 插值后的 yaw/pitch/height
- 先画不动的底座/脚架
- 中柱/可调支架模型按高度缩放或滑移，体现三脚架高度调节
- 头部模型绕 Y 轴 yaw、绕水平轴 pitch
- 已安装天线模型挂在头部 anchor 上一起随 yaw/pitch 转动
- 通过 `SubmitNodeCollector` 提交模型；服务端不参与渲染
- 静态碰撞和模型底线不随动画改变；可动部分的瞄准/交互由 mount GUI 完成

**变化的不只是天线模型**：三脚架/可调支架/云台支架自己的中柱、头部和姿态
都会在 BER 中随调参平滑变化；静态方块模型只保存不动的底部外形。

这要求把当前各自作为方块模型的八木/鞭状模型抽出为“支架安装模型”，
而 GP 保留自己的 block model/多格碰撞。

## 5. MPC-100 支架远控器

新增独立方块/物品 `skyfield:mpc_100` 与 `Mpc100BlockEntity`：

- 通过线缆/配对界面绑定一个或多个 remote mount（初始协议支持 1 个主
  remote mount + 可选从站，数据可扩展）
- GUI 显示远程支架的方位/俯仰/高度、在线状态和链路状态
- 支持：
  - 远程角度/高度设定（与本地支架同样的限位/速率）
  - 归零/预设位
  - 追踪模式开关
- 远程控制由服务端执行并做权限/距离/链路校验；MPC-100 断开或超出范围时
  不再接受新指令，支架保持最后位置。

## 6. 天线追踪

追踪不是客户端转镜头，而是由服务端根据目标坐标计算方位/俯仰，并交给
remote mount 的限位、速率与平滑机制执行：

```text
target = 玩家/坐标/（后续可扩展到发射源或轨道目标）
azimuth = atan2(dx, -dz) 相对天线零位
elevation = atan2(dy, horizontal)
命令 yaw/pitch → 限位 → 平滑步进 → BER
```

第一版先支持玩家与固定坐标目标；每个 tick 限制最大转动速率，目标在
最大转向范围内否则报 `OUT_OF_RANGE`。后续可把卫星 TLE 目标接到同一接口。

## 7. 射频语义变化

- 安装后，天线方向图使用 mount 的实时 yaw/pitch（而不是方块 FACING）。
- 馈电点高度 = 支架基准高度 + heightMeters + 天线自身几何基准。
- SWR/增益/电气长度由已安装天线型号决定；支架只决定位置与指向。
- 同轴连接端点仍属于 mount/base 方块；GP 继续属于 GP 方块。
- 远端 `MPC-100`/remote mount 的链路评估与天线 RF 链路分开，不把控制链路
  误算进射频增益。

## 8. 实施顺序

1. 添加 MountKind 数据表、`AntennaMountBlockEntity`、安装/拆卸/返还与
   服务端姿态步进；写纯 Java 的限位/最短弧/速率测试。
2. 把鞭状与三款八木的 BlockItem 改用 `MountedAntennaItem`；GP 不变。
3. 扩展天线端点解析，让现有收发信机/双路接收/双工器/中继控制器全部能从
   mount 取到有效天线规格。
4. 添加各支架方块、模型/贴图和 GUI；实现 `MountSlewer` + BER 平滑插值。
5. 添加 MPC-100、远程绑定、追踪计算和 GUI。
6. 最后做游戏内验证：GUI 限位、旋转插值、同轴/控制线、物品返还、
   creative 不掉落、旧 GP/legacy 端点回归。

## 9. 明确不做

- 不把 GP-144/GP-185 改成必须上支架：用户明确要求它们是例外。
- 不在第一版实现真实机械 PID/伺服模型；使用确定性限速与最短弧，后续可替换。
- 不把“追踪”客户端渲染成假的转镜头；必须由服务端状态改变射频方向图。
