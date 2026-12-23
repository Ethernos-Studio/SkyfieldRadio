# Skyfield Radio — 架构

## 层级

```text
Groundwave (纯 Java / 共享库)
  DSP · 天线 · 传播 · 噪声 · 电台定义辅助 · BandShard · repeater core
                    ↑
Skyfield rig (纯 Java)
  机型定义 · 面板描述 · TxRules
                    ↑
Skyfield fabric (Minecraft 26.2 适配)
  方块/物品 · BlockEntity · 网络 · Screen · 音频/输入 · 电源与线缆
```

Groundwave 是独立仓库和独立 Fabric library mod；不能在 Skyfield JAR 内嵌套私有副本。Skyfield 的 `rig/` 不依赖 Minecraft；Minecraft 坐标、方块状态和网络包只存在于 `fabric/`。

## 稳定约定

### 服务器权威

- 电台发射状态、频率、功率、天线/馈线连接、能源、中继控制器状态和实际传播与解调都在服务端完成。
- 客户端 Screen 只请求动作和显示状态；不自行决定传播、S 表或发射资格。
- 客户端音频采集是 16 kHz、50 ms 一帧；服务端用 `MicFramer` 缓冲并重采样到 48 kHz 内部帧率，避免 tick 抖动变成掉帧。

### 可解释的发射校验

`TxRules.evaluate(...)` 是发射资格的唯一入口。拒绝结果带结构化 code 和测量值（频率、模式、功率、天线、SWR、供电等）；UI、网络和日志只展示这个结果。

### 机型与界面

- `RadioDefinition` 描述机型：ID、显示名、频段、模式、最大功率、接收功耗和 `PanelSpec`。
- `PanelSpec` 描述 archetype、显示行列与控件布局；界面不是按某个方块 ID 写死的条件分支。
- F1/F3 的 LCD 高度不同，世界空间读数由 `TransceiverRenderer` 按当前方块机型选择对应坐标。

### 射频与接线

- 天线是实际方块端点，有各自几何/方向图/SWR。当前有鞭状、手台胶棒、A-GP-144、A-GP-185；天线参数不能跨型号共用。
- 同轴馈线按长度计损耗；接收和发射使用各自的馈线长度，经由 DL-1 时还要把公共侧馈线计入。
- F3-151E 有独立 TX ANT / RX ANT 接口。可以接两副独立天线；也可以把 TX、RX 经同轴接到 DL-1 的 TX/RX 口，再由 DL-1 的 ANT 口接公共天线。
- DL-1 不是“放旁边”就生效的方块；未走线时不得启用异频收发同时工作。
- 中继控制器通过音频链路获取接收音频并注入发射音频；PTT/控制通过独立控制线连接。没有控制线的 RC-100 不应键控发射机。

### 能源

使用 Team Reborn Energy：
- `E` 是抽象单位，不是 SI 焦耳。
- 机器/线缆不主动从电源抽取；电源推送能量。
- 现实参考值仅用于开发文档：煤 4,000 E、木板 750 E。
- 玩家提示只显示 E 与百分比，不显示煤/木板换算。
- B-L2A 为 40,000 E；B-LiFePO48L 为 4,000,000 E。B-LiFePO48L 自动接入 Skyfield 电源线网络：适配器有余量时充电，适配器缓冲不足时电池主动回送；不依赖手动模式开关。

### 音频与中继

- 固定台/手台接收音频由服务端 `ReceptionService` 解码；监听者会话由 `AudioStreamService` 下发，客户端 `RadioAudio` 播放。
- 音频线（AVC-100 或 RC-100 方向）和同轴线/电源线是不同的连接类型。
- RC-100 使用默认超时、尾音、DTMF 与周期 Morse 台标；呼号可在其 GUI 修改。台标遵循可配置呼号的 Morse 模式。
- 发射时接收静音是半双工行为；异频 F3-151E 只有在有效 TX/RX 天线通路（独立天线或 DL-1）存在时才允许同时接收。

### 频谱

`core` 里的 FFT/频谱/瀑布积木保留给 SDR 阶段；普通手台/基地台面板不把频谱当主显示。未来 SDR 必须从同一份接收复基带派生音频和频谱。

## 模块

| 位置 | 职责 |
|---|---|
| `rig/` | RadioDefinition、PanelSpec、TxRules/TxEvaluation 等纯 Java 电台规则 |
| `fabric/` | 方块/物品、BlockEntity、Screen、网络、音频输入输出、线缆/电源/中继控制器适配 |
| `docs/` | 稳定设计文档、传播说明和 ADR |
| `model-draft/` | 模型草稿/生成工具；正式资产在 fabric resources |

纯 Java 信号、传播、噪声、BandShard 与 repeater core 位于同级仓库 Groundwave。

## 非目标

- 不在 Skyfield 内维护一套与 Groundwave 不同的 DSP 物理副本。
- 不把首版近似天线模型声称为完整 MoM/全波求解；后续 MoM 的阻抗/方向图数据应作为独立、可缓存的数据层接入。
- 不把 Minecraft 方块/网络代码混入纯 Java 仿真库。
