# Skyfield Radio

Skyfield Radio 是面向 Minecraft 26.2 / Fabric 的业余无线电模组。它把收发信机、天线、馈线、电源、中继控制台和定向音频链做成可放置、可接线、可测试的游戏系统；射频/音频物理由独立的纯 Java 库 [Groundwave](../groundwave) 承担。

许可：Apache-2.0。

> ## ⚠️ 接线铁律：严禁“附近自动绑定 / 隔空配对”
> **凡是设计要求物理连线的链路（同轴馈线、控制线/PTT、音频线、电源线），必须通过对应的线缆物品实际走线建立连接，并校验线缆长度、端口占用与线缆所有权。**
>
> - **严禁**在代码或 GUI 中提供“自动搜索附近设备并绑定”“一键配对最近电台”之类的隔空连接按钮或逻辑；也严禁放置即自动与邻近设备建立控制/射频链路。
> - GUI **只**用于显示连接状态、设置本机参数（如呼号、速度、模式）和**断开**已有连接；建立物理连接的动作只能发生在线缆物品与具体方块端点的交互上。
> - 唯一例外是文档明确规定的无线链路（例如 [ADR-0005](docs/adr/0005-antenna-mounts-and-rotators.md) 中 MPC-100 按用户输入的蓝牙 ID 遥控云台），且不得以此为由省略射频/PTT/音频/供电线缆。
> - 详见 [ADR-0006：物理接线铁律](docs/adr/0006-physical-wiring-no-proximity-binding.md)。

## 设计方向

- **服务器权威**：电台状态、传播、调制解调、中继转发和功耗在服务端完成，客户端只负责采集、播放、渲染和输入。
- **信号级仿真**：接收端处理复基带、IF 滤波、FM 鉴频、AGC/静噪和噪声，而不是按距离直接播放文件。
- **真实接线（强制）**：天线、同轴馈线、DL-1 双工器、音频线、控制线和电源线都要按接口与走线连接；信标、中继台等辅助设备同样必须拉控制线，绝不允许“附近自动绑定电台”（见上方铁律与 [ADR-0006](docs/adr/0006-physical-wiring-no-proximity-binding.md)）。
- **可解释的射频模型**：自由空间、地形绕射、光滑地球绕射、反射、噪声、SWR、馈线损耗、双工器损耗和共信道捕获都进入链路预算或接收判决。
- **数据驱动**：机型由 `RadioDefinition`/`PanelSpec` 描述；新天线使用独立几何数据，而不是所有天线共用一个常量。

## 产品与功能

- 收发信机：
  - `F1-111` 基地台、`F1-111M` 手台
  - `F3-151`、支持异频双工的 `F3-151E`
- 天线：
  - `A-I-0487` 鞭状天线、`A-B-0487` 手台胶棒天线
  - `A-GP-144` λ/4 地面平面天线（4 根地网）
  - `A-GP-185` 5/8λ 地面平面天线（5 根地网）
- 中继设备：
  - `RC-100` 中继控制台：转发、超时、尾音保持、DTMF、周期 Morse 台标
  - `DL-1` 三端口同轴双工器，支持 TX/RX 共用一根天线
  - 控制线系列（2/5/10/20/50 m）
- 电网与储能：
  - PB-1 / PB-1 Pro 电源适配器、电源集线器、电源线与同轴馈线
  - B-L2A 手台电池、电池充电器
  - B-LiFePO48L 方块储能，自动接入 Skyfield 电源线网络
- 其他：自动语音控制台、音频线、线缆工具、区块锚、Jade 提示、跨模组桥接。

## 仓库结构

| 路径 | 内容 |
|---|---|
| `rig/` | 电台定义、面板描述、发射规则与校验（纯 Java） |
| `fabric/` | Minecraft 方块、BlockEntity、网络、Screen、能源接口、音频适配 |
| `docs/` | 架构、传播模型、ADR 与实现细节 |
| `model-draft/` | 早期模型草稿；正式资源在 `fabric/src/main/resources/assets/skyfield` |

纯 Java 的 DSP、天线、传播、电离层、噪声和 repeater core 在 Groundwave 中维护。两个仓库需要放在同一级目录，Skyfield 通过 Gradle 复合构建引用 Groundwave。运行游戏时 Groundwave 以独立 Fabric library mod 安装，不能被嵌进 Skyfield JAR。

## 构建

要求 Java 25，以及可用的 Minecraft 26.2 / Fabric 工具链。先确保同级存在 Groundwave：

```powershell
$env:JAVA_HOME = '<jdk-25>'
.\gradlew :rig:test :fabric:build
```

也可以先构建 Groundwave：

```powershell
cd ../groundwave
.\gradlew test build
```

## 文档

- [架构与约束](docs/architecture.md)
- [传播与接收模型](docs/propagation-model.md)
- [ADR-0004：中继台产品族与接线](docs/adr/0004-repeater-products.md)
- [ADR-0006：物理接线铁律（禁止附近自动绑定）](docs/adr/0006-physical-wiring-no-proximity-binding.md)
- `docs/adr/0001`~`0003`：早期架构决策；部分已被后续实现推进，但保留为历史记录
- `docs/status-2026-12-20.md`：2026-12-20 的开发日志，仅作历史存档，不代表当前状态

Groundwave 的模块与 API 说明见 [Groundwave README](../groundwave/README.md)。
