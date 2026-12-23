# ADR-0004：中继台产品族（F3-151E / RC-100 / DL-1 / GP 天线 / B-LiFePO48L）

日期：2026-12-22  
状态：已实现（中继台产品族的第一版）；持续校正物理与交互细节

## 1. 范围

本轮目标是让 Skyfield 能组成一台基本可用的模拟 FM 中继台，并增加两种
地面平面天线和一个方块储能设备。F3-151 **不实现**，只实现支持异频双工的
**F3-151E**；两者不是同一机型。

新增产品：

- `F3-151E`：异频收发基地台，UHF/VHF 双频段 FM/NFM，可独立设置 RX/TX 频率。
- `RC-100`：中继控制台，支持定时台标、超时切断、DTMF、尾音消除。
- `DL-1`：双工器，无源三端口（TX / RX / ANT）。
- `B-LiFePO48L`：方块式 LiFePO4 储能，可临时存电。
- `A-GP-144`：λ/4 地面平面天线，4 根地网辐条。
- `A-GP-185`：5/8λ 地面平面天线，5 根地网辐条（按给定的近似模型实现）。

### 2.0 型号命名与最大功率规则

后续产品名按统一规则记录，不再凭图片编号猜功率：

```text
F{可用频段Hex}-{代际}{P_n}{P_k}[M手台|C车载|E扩展|L精简]
最大功率 P = P_n × 10^P_k W
```

可用频段是十六进制掩码，从高位到低位依次为 **MF=8、HF=4、UHF=2、VHF=1**
（可用频段相加）。因此：

- `F1-111`：频段 `1` = VHF only，代际 1，`P_n=1`、`P_k=1`，
  最大 `1 × 10^1 = 10 W`。
- `F1-111M`：与 F1-111 同频段/同功率，`M` 表示手台，最大 10 W。
- `F3-151E`：频段 `3` = VHF(1)+UHF(2)，第 1 代，`P_n=5`、`P_k=1`，
  最大 `5 × 10^1 = 50 W`；`E` 表示扩展双工型号。

后续新增电台必须先写出频段掩码、代际和 P_n/P_k 的解析结果；不能只写
“5/10/25 W”这类与型号无关的占位功率。

## 2. 关键决定

### 2.1 F3-151E 是双工电台，不是一个频率加一个按钮

新增独立的双工能力，不破坏现有 F1-111 / F1-111M：

- 电台状态至少包含：

  ```text
  rxFrequencyHz
  txFrequencyHz
  mode            FM / NFM（沿用现有模式）
  txPower         F3-151E 最大 50 W；按命名规则取 P_n=5、P_k=1
  rxAntennaPos
  txAntennaPos
  rxAudioPort / txAudioPort
  ```

- 接收链路始终使用 `rxFrequencyHz`，发射链路使用 `txFrequencyHz`。
- 现有单频电台的 `frequencyHz` 保持兼容；F3-151E 不复用“一个频率同时发收”。
- F3-151E 作为独立方块/物品机型注册，保留旧 `skyfield:transceiver` ID。
  旧机器、旧存档、NBT 和模型 ID 不改名。
- 默认中继偏移：VHF 可按 600 kHz、UHF 可按 5 MHz 预设；RX/TX 两端必须
  都落在电台允许的 U/V 频段内，并且不能等于同频；允许手动输入异频组合。
  初始频段范围沿用 Skyfield 的 2 m VHF，并新增 70 cm UHF（约 430–440 MHz）。

### 2.2 RC-100 通过音频线 + 控制线与 F3-151E 相连

当前实现用一条现有音频线建立 RX/TX 音频链路，再用一条控制线连接
RC-100 与发射机的控制接口：

```text
音频线：收发信机 ↔ RC-100（接收音频与转发音频）
控制线：RC-100 → 收发信机 PTT/控制接口（control_cable_2m/5m/10m/20m/50m）
```

控制线有独立物品系列、独立贴图和长度校验；没有控制线时 RC-100 不键控发射。
音频线使用 48 kHz 服务端音频帧。

连接 RC-100 后，F3-151E 的本地麦克风不参与转发，避免本地操作和控制器
同时灌入发射音频；发射 PTT 由 RC-100 统一控制。RC-100 被拆除或断电后，
恢复 F3-151E 原来的本地操作。

### 2.3 DL-1 用于“两台天线或一根共享天线”二选一

两种合法接线：

**基础双天线（推荐调试先用）**

```text
F3-151E RX ANT ──coax──> A-GP-144 (λ/4 GP)
F3-151E TX ANT ──coax──> A-GP-185 (5/8λ GP)
```

**单天线共享（需要 DL-1）**

```text
F3-151E TX ANT ──coax──> DL-1 TX
F3-151E RX ANT ──coax──> DL-1 RX
                             DL-1 ANT ──coax──> A-GP-185
```

DL-1 初始模型参数：

- 三个同轴端口：`TX`、`RX`、`ANT`
- 发射到接收方向提供高隔离度（初始按约 60–80 dB、频差相关衰减建模）
- TX/RX 通路各自有插入损耗（初值约 1–1.5 dB，待标定）
- 不做完整腔体滤波器的三维电磁仿真；隔离度不足会导致自激/减敏
- 双天线直连时不用 DL-1，也不应把 DL-1 的 ANT 端当普通馈线端点使用

建议单天线优先用 A-GP-185；如果工作频率落到其窄带宽外或需要更宽覆盖，
改用 A-GP-144。两副天线的设计频率/长度属于各自天线数据，**不能把
A-B-0487 / A-I-0487 的 0.487 m 电气长度套给 A-GP 系列**。

### 2.4 天线按型号数据化，不再使用一个全局几何常量

新增 `AntennaSpec` / 每型号几何数据：

```text
id
displayName
type                  DIPOLE / GROUND_PLANE
designFrequencyHz
electricalElementLengthMeters
radialCount
groundPlaneModel      approximate quarter-wave / five-eighth-wave
feedGeometry / gain / bandwidth
swr50(frequencyHz)
```

初始值：

- `A-GP-144`：λ/4 GP，4 根辐条，电长度由工作频率计算；初始覆盖 2 m 频段。
- `A-GP-185`：5/8λ GP，5 根辐条，按 5/8λ 近似编码/几何模型；同样覆盖 2 m。
- GP 天线的增益、仰角、带宽和 SWR 必须按型号查表/计算，不能复用 whip 的
  `AntennaBlockEntity.GEOMETRY` 常量。
- 型号后缀只负责命名；实际电气长度、设计频率和馈电模型是显式数据。

初始可先用简化模型（λ/4、5/8λ 细线近似 + 地网数量修正），并在文档/测试中
标注“近似值”，不冒充 MoM/全波仿真。

### 2.5 B-LiFePO48L 是储能节点（Team Reborn Energy 约定）

Team Reborn Energy 的 `E` 是 Fabric 能量 API 的约定单位，不是 SI 焦耳：
**1 个煤炭 = 4,000 E，1 个木板 = 750 E**。API 采用基于推送的电网：
**电源负责把能量 insert 到机器；机器和线缆不应从电源 extract 能量。**

之前的草案把 `1 E = 0.05 J` 当成 Team Reborn Energy 的换算并把
B-LiFePO48L 写成 44,236,800 E，这是错误的；那个注释只是 Skyfield 旧设备
的内部标定，不能拿来定义 TRE 储能。

作为独立方块：

- 容量初值统一按 TRE 档位：**4,000,000 E = 1,000 个煤炭 ≈ 5,333.33 个木板**
  （与 Tech Reborn MFE 的 4,000,000 E 同档）。现有手台
  **B-L2A 同步改为 40,000 E = 10 个煤炭 ≈ 53.33 个木板**（Batbox 档）。
  不再按 12.8 V / 48 Ah 或 11,100 mWh 直接换算成焦耳、Wh 或旧 E 数值；
  物理电芯规格只作设计背景，不作为 API 单位换算。
- 遵循被动推送：
  - **充电**：外部电源/适配器主动 `insert` 到电池的充电输入；电池只接受推送。
  - **放电**：电池作为电源，在自身服务端 tick 中主动通过 `Transaction`
    `insert` 给相连的适配器/负载；机器、线缆和设备不调用电池的 `extract` 来“索取”。
  - 对外暴露的侧配置只声明可接受方向的 insert，不把普通机器从储能源
    直接抽能作为设计路径。
- 允许的最大充/放功率初值仍按现有适配器上限约 1,000 E/t；实际取
  `min(上限, 网络/设备请求)`。不是发电机，不会凭空产生能量；拆下后掉落自身。
- 初始只需能量显示/状态 UI（能量、充放电方向、插线状态），不实现复杂
  SOC 曲线、温度和内阻保护；后续可作为中继台短时掉电续航。
- `BatteryItem` 已移除 `1 E = 0.05 J` / mWh 注释与旧容量；玩家物品提示只
  显示当前 E / 容量 E / 百分比。煤炭与木板只是开发者参考值，不再放进
  玩家提示。历史状态记录里的旧换算不再作为当前值。
- 与 Tech Reborn 发电机的量级复核（按项目 Wiki 截图）：

  | 发电机 | 输出 | 内置缓冲 |
  |---|---:|---:|
  | 固体燃料（1.17+） | 32 E/t（燃烧效率 10 E/t） | 10,000 E |
  | 热力（熔岩） | 16 E/t（60 E/mB） | — |
  | 水力 | 每个有效水面约 2 E/t | — |
  | 柴油 | 最高 128 E/t | — |
  | 基础太阳能 | 1 E/t（1.19+ 为 3 E/t） | 2,000 E（1.19+ 6,000 E） |
  | 高级/混合太阳能 | 12 E/t | 24,000 E |

  对照结果：
  - B-L2A **40,000 E** = TR Batbox 档；用固体燃料发电机 32 E/t 充满约
    1,250 tick（62.5 s），10W 发射 20 E/t 可工作约 2,000 tick（100 s）。
  - B-LiFePO48L **4,000,000 E** = TR MFE 档；32 E/t 充电约 125,000 tick
    （104 分钟）；F3-151E 满功率链路按 100 E/t 放电约 40,000 tick（33 分钟）。
  - 控制台与区块锚 32 E/t 与一台固体燃料发电机的最大输出同级；
    F1-111 的 10/20 E/t 低于一台固体燃料；F3-151E 的 50 W 档约 100 E/t，
    低于柴油机 128 E/t。适配器 100/360 E/t 是链路传递上限，不是发电机输出，
    实际输入仍受发电机上限约束。
  - 这些是游戏平衡量级，不把 E 标称为 SI 瓦特/焦耳。

## 3. RC-100 中继控制状态机

RC-100 是服务端权威的音频/控制节点，不依赖客户端常驻。其输入为：

- F3-151E RX 解调后的 PCM、squelch/载波状态、RX 信号质量
- 电源状态
- 控制面板或命令的配置

输出：

- 给 F3-151E 的 TX 音频 PCM
- F3-151E 的 TX PTT / 静音控制
- 状态、日志、面板显示

### 3.1 重复转发

```text
IDLE
  └─ RX 有效且 repeaterEnabled → RX_HOLD
RX_HOLD
  ├─ 持续有效 → 转发到 TX（经 tail guard 缓冲）
  └─ RX 消失 → TAIL（保持 tailMs，默认 400 ms）
TAIL
  └─ 到期 → TX 结束，回 IDLE；期间不转发接收噪声尾巴
```

- 当前保留接收门控/静噪后的音频转发与 `tailTicks` 控制；约 80–120 ms 的
  前瞻式尾音消除缓冲属于后续精化项。检测到 RX 结束后按 `tailMs` 保持 PTT，
  不把接收噪声尾巴作为新音频转发。
- 不添加默认 courtesy beep；可以留作未来配置。
- 连续发射计时在 RX_HOLD 中累加，TAIL 不计入用户超时。

### 3.2 超时切断

- `timeoutSeconds` 默认 180 s，可配置（最小建议 30 s）。
- 持续 RX 超过阈值：
  - 停止转发并立刻释放 TX
  - 锁定 repeater，直到 RX 信号消失一段时间（初始 2 s）或 DTMF 复位
  - 面板状态显示 `TIMEOUT`
- 超时不能靠用户继续按 PTT 绕过；需要新的 RX 静默/复位周期。

### 3.3 定时台标

- `identEnabled`、`identCallsign`、`identIntervalMinutes`（默认 10 分钟）
- 周期按“空闲/最近一次台标时间”计算；用户语音进行中不打断，等空闲窗口发。
- 台标使用 **Morse 电码**（700 Hz，50 ms 单位；实际由接收端/发射音频链生成），
  呼号可在 RC-100 GUI 修改（A–Z、0–9、`/`、`-`，最多 20 字符，随 NBT 持久化）。
  以后可加预录语音/WAV 台标。
- 发台标时由 RC-100 控制 F3-151E TX PTT，消耗 F3-151E 电量，并写日志。

### 3.4 DTMF

- 接收 RX 音频中标准 697–1633 Hz DTMF 矩阵；连续音最短约 40 ms，
  数字间静音最短约 40 ms；解码器放在 Groundwave 纯 Java 层，便于离线测试。
- 初始默认命令（可配置）：

  ```text
  *       切换 repeater 允许/禁止转发
  #       立即发送一次台标
  ```

- DTMF 只影响中继控制，不把控制音转发到 TX（可通过 tail guard 消掉）。
- 以后可扩展为多位数管理码；本轮不引入复杂权限系统。

### 3.5 定时器/供电/日志

- RC-100 由 Skyfield 电源线供电，初值功耗建议 10–20 E/t（占位值）。
- F3-151E 与 RC-100 断电都使转发停止；B-LiFePO48L 可在电力网中短时供电。
- 每秒左右输出节流日志：RC 状态、RX/TX 频率、RX 是否打开、当前保持/
  超时/台标阶段、已转发秒数、DTMF 最近命令。

## 4. 与现有 Skyfield 代码的关系

实现时优先复用：

- `RadioDefinition`、`PanelSpec`：F3-151E 的机型和双工能力元数据
- `TransceiverBlockEntity` 的供电、天线、音频、P3 广播/日志基础设施
- `ReceptionService`：F3-151E 的 RX 频率接收路径
- `AudioStreamService`/`MicFramer`：服务端 48 kHz 音频帧
- `AntennaBlockEntity` 的天线连接/馈线/SWR 机械
- `PowerAdapterBlockEntity`：Skyfield 自家电源线网络
- Groundwave `DipoleGeometry`/`CwTone` 等纯 Java 计算

需要新增/拆出的最小接口：

- 双工电台状态与 TX/RX 频率校验
- 天线的每型号 `AntennaSpec`（不能继续全局常量几何）
- 服务端 `RepeaterController` 纯 Java 状态机（Groundwave 或 Skyfield rig）
- `RepeaterControllerBlockEntity`（RC-100）及两条音频线的端点绑定
- `DuplexerBlockEntity`（DL-1）三端口链路与隔离/损耗模型
- `StorageBlockEntity`（B-LiFePO48L）与电源线端点

现有 F1-111/F1-111M、旧天线和旧电源/馈线 ID 全部保留；本次新增 ID 建议：
`skyfield:p3_151e`、`skyfield:rc_100`、`skyfield:dl_1`、
`skyfield:b_lifepo48l`、`skyfield:agp_144`、`skyfield:agp_185`。

## 5. 实施顺序

1. 先写纯 Java 的 `DtmfDecoder`、`RepeaterController` 状态机和双工器/GP
   天线数据模型，写离线测试与日志。
2. 给 F3-151E 增加双工电台状态、面板和 TX/RX 两条接收/发射路径；
   验证同频互听静音、两路音频和功率/SWR。
3. 加 RC-100 块、两条音频线绑定、PTT/转发/尾音/超时/台标/DTMF；
   用无客户端得纯 Java 场景测试和服务器日志验证。
4. 加 DL-1、A-GP-144、A-GP-185、B-LiFePO48L；最后用两台客户端做
   双天线和单天线共享两种接线实测。

## 6. 本轮明确不做

- F3-151 与 F3-151E 两种机型均已实现；早期“只做 E 型号”的暂定不再适用。
- 不做完整三维天线电磁求解器或腔体滤波器 CAD 仿真。
- 不把 0.487 m 作为所有天线通用数据；只有 A-B-0487 与 A-I-0487 使用
  该 48.7 cm 电气长度。
- 不把 DL-1 隔离度、GP 增益或 RC-100 默认值当作已完成实测标定；它们仍是
  first-order/近似模型参数。

## 7. 实现状态

- 型号：F3-151（单频）与 F3-151E（异频双工）均已注册；F3 使用 U/V 双频、第 1 代、5/10/25/50 W。
- Groundwave：`DtmfDecoder`、`RepeaterController`、`GroundPlaneGeometry`、`DuplexerModel` 已接入。
- RC-100 方块、默认超时/尾音/DTMF/呼号 Morse 台标、GUI 与日志已接入；需音频线 + 控制线。
- F3-151E 有独立 TX ANT/RX ANT 接口；DL-1 为三端口同轴设备，TX/RX/ANT 需实际同轴线连接，不再按“旁边有方块”判定。
- A-GP-144/A-GP-185 已有独立模型/方向图/SWR；B-LiFePO48L 自动接入电源线网络，有独立 GUI。
- 模型 JSON 已独立可编辑；目前模型美术仍是占位/用户迭代版。MoM/全波天线求解尚未实现，当前为 first-order 模型 + 缓存接口预留。
