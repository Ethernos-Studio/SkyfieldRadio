# Skyfield Radio — 架构与决策

## 1. 范围

先做 **MC 26.2 + Fabric**。核心物理/信号代码放在无 Minecraft 依赖的 Java 模块里，Minecraft 只是薄适配层。许可 Apache-2.0。

第一阶段垂直切片：**VHF/FM 手台 + 基地台**。

## 2. 模块

| 模块 | 职责 | 不负责 |
|---|---|---|
| `core` | 复数、FFT、滤波器、AGC、调制/解调、噪声、S 表、单位 | Minecraft |
| `propagation` | 真实米制距离；自由空间/VHF 视距与绕射；后续 HF 天波 | 方块坐标 |
| `antenna` | 导线几何、分段、MoM 近似、阻抗/SWR、远场方向图 | 渲染 |
| `rig` | 电台定义、频段/模式/功率规则，`evaluateTx()` | 网络包 |
| `fabric` | 方块/物品、BlockEntity、网络、Screen、能源接口 | 物理公式 |

纯 Java 模块的依赖方向只能是 `rig → propagation/antenna → core`。

## 3. 四条硬约束

### 3.1 可解释的校验

唯一入口：

```java
TxEvaluation evaluateTx(RigState rig, Target target);
```

返回 `OK` 或结构化原因 + 实际测量值：`NO_POWER(needEuPerTick=7.0, have=2.1)`、`SWR_TOO_HIGH(swr=3.2, limit=1.5, tunerMatched=false)`、`UNSUPPORTED_MODE(...)`。UI、命令、日志只渲染这个结果，禁止各写一套“操作被拒”。

### 3.2 逐机型 UI

`RadioDefinition` 内含 `PanelSpec`：显示屏尺寸/行数、旋钮、按钮、表头、菜单结构。**UI 参考该机型模型正视图的控件布局，但不把正视图当底图贴图**：屏幕使用自己清爽的原版风格面板，LCD、旋钮、按钮等按模型正视图上的大致位置排布（例如 LCD 在上方、大小旋钮在左、扬声器在右）。布局用 `PanelSpec` 的模型单位坐标描述，与机型模型保持对应；不做正视图图片背景。SDR 的大屏频谱/瀑布是后续特例。

### 3.3 频谱/瀑布来自信号

每个接收者有一个 `ReceiverPipeline`：

```
所有 TX 的复基带 × exp(j*2π*offset*t) → 接收机 IF 响应 → 求和 + 噪声
    ├→ 解调 → AGC → 音频
    └→ 加窗 FFT → PSD → 频谱/瀑布
```

频谱和音频必须消费同一份混合后的复基带。禁止从“附近电台列表”拼假峰。频率轴用 Hz 表示中心/跨度/RBW；窗函数和 averaging 进入 `SpectrumConfig`。

### 3.4 天线是几何

`AntennaGeometry` 是节点-导线-馈电点集合。求解器计算电流分布、馈点阻抗、50Ω SWR 和远场方向图；模板只是几何生成器。先做直线导线/偶极/倒 V；更复杂几何后续用 MoM。性能和精度边界写测试。

### 3.5 能源标准

Fabric 26.2 上使用 Team Reborn Energy 风格的标准 `EnergyStorage` 能力；不定义私有 EU。PA 消耗 = RF 输出 / PA 效率 + 静态功耗；从标准能源网络按 tick 扣。若以后做 NeoForge，适配层映射到 FE。

## 4. 第一阶段切片

1. `core`：VHF/FM 的复基带发射/接收、频偏响应、静噪、噪声（已完成并测试）。
2. `fabric`：可放置手台/基地台方块、标准能源、`PanelSpec` 驱动面板、发射校验与能源扣电（进行中，已有手台原型）。
3. 一个自由几何偶极天线，有 SWR/方向图结果。
4. 多发射机混频与音频输出；验收：手台在游戏里调偏频率，通带边缘可听度连续变差；走远后按米制传播衰减；S 表读数正确。
5. **SDR 阶段（推迟）**：频谱/瀑布直接画 `ReceiverPipeline` 的 PSD，用注入单音/双音对齐峰值和底噪。普通手台和基地台面板不显示频谱/瀑布。

### 2.4 阶段决策（2026-12-20）

频谱/瀑布的首次尝试（`TransceiverScreen` 临时校准信标条）用户实测 bug 较多，决定不把它继续塞进通用面板。推迟到 SDR 机型阶段一次性补齐：

- 通用手台/基地台面板只保留频率、模式、功率、S 表、状态与控件；
- `core` 里的 `Fft` / `SpectrumAnalyzer` / `WaterfallHistory` 及测试保留，作为 SDR 阶段的积木；
- 当前 `PanelService` 的临时校准信标和 `TransceiverScreen.drawSpectrum()` 应作为明天第一项清理工作移除。

## 5. 非目标（当前）

- 不做完整电磁场 FDTD。
- 不一次覆盖所有 HF 模式/数字协议/卫星。
- 不兼容 hamradio 的存档/方块/网络包；这是新模组。
- 不先做多加载器；Fabric 垂直切片跑通后再抽加载器抽象。

## 6. 参考

- VARadio：`crates/prop` 的真实公里链路、`crates/dsp`、逐接收者混音、IF 滤波、AGC 和测试。
- hamradio 3.0.5：天线几何、电离层/空间天气/流星、SGP4 等经验；不沿用其共享 RadioPanel、`freqMatch` 硬门限和私有 EU 设计。
