# Skyfield Radio

独立的新 Minecraft 业余无线电模组。目标不是复刻 hamradio 的方块列表，而是做一条**信号级仿真链**：

- 接收机通带里的真实复基带信号同时决定音频、SNR、S 表和频谱/瀑布；
- 每台电台有自己的面板定义，不再共用一套 UI；
- 天线是由用户布置的导线几何，不是预设下拉菜单；
- 电力从一开始就走 MC 26.2 Fabric 生态的标准能源接口；
- 发射校验返回带测量值的原因，不再只有“操作被拒”。

许可：Apache-2.0（见 `LICENSE`）。设计参考 VARadio（同样 Apache-2.0）和 hamradio 3.0.7（Apache-2.0）。

## Groundwave 共用仿真库

纯 Java 的信号、射频、天线与传播物理已抽取到同级独立工程 `../groundwave`（`dev.groundwave:groundwave:0.1.0-SNAPSHOT`）。Skyfield 通过 Gradle 复合构建引用它，Minecraft 方块、能源、UI 与电台定义仍留在本仓库。两仓库需保持同级目录结构。`core/`、`antenna/`、`propagation/` 不再在本仓库内维护。

## 当前状态

第一阶段骨架：

- `core/`：纯 Java 的信号核心（无 Minecraft 依赖）。已有复数、radix-2 FFT、复低通 IF 滤波器、FM 基带调制/鉴频、AWGN、SNR、带迟滞的静噪门、S 表换算、`FmReceiver` 接收切片，以及 Hann 加窗、相干增益校正的 `SpectrumAnalyzer` 和 `WaterfallHistory`；**15 个单元测试**约束频谱 bin 方向、通带功率、相邻信道衰减、频偏导致 SNR 下降、静噪门迟滞和瀑布历史。
- `fabric/`：MC 26.2 + Fabric Loader 0.20.1 适配层。`skyfield:transceiver` 方块有 BlockEntity，并通过 **Team Reborn Energy 5.0.0** 的 `EnergyStorage.SIDED` 暴露标准 `SimpleEnergyStorage`（100,000 容量，1,000/t 输入输出，随 NBT 保存，nested JAR 打包）。右键方块会由 `PanelService` 发送状态 JSON，客户端 `TransceiverScreen` 按 `PanelSpec` 的 archetype/rows/cols 渲染，支持 VFO ±12.5 kHz、FM/NFM 切换和功率切换；发射状态由 `TxRules.evaluate()` 生成（目前因无天线系统显示 NO_ANTENNA）。
- **频谱图已决定延期到 SDR 阶段再做**。目前 `TransceiverScreen` 里那个基于 145.5 MHz 临时校准信标的频谱条只是实验，用户实测问题较多；它会从普通手台/基地台面板移除，等有专用 SDR 机型时再连同瀑布一起重做（见 `docs/adr/0001-defer-spectrum-waterfall-to-sdr.md`）。
- `rig/`：纯 Java 的电台定义、`PanelSpec` 逐机型面板描述，以及唯一发射校验入口 `TxRules.evaluate()`——拒绝时带结构化 code、实际测量值和限制值（频率/模式/功率/无天线/SWR/供电不足）。
- `docs/architecture.md`：模块划分、信号链、UI/天线/能源/规则的决策。
- VHF/FM 垂直切片仍在后续提交；当前进度与明天入口见 `docs/status-2026-12-20.md`。
- **模型草案**：`model-draft/` 里有 Skyfield VHF-1 桌面收发信机的 16×16 像素贴图、block model JSON 和 `preview_sheet.png`；目前只是预览，尚未接入方块。启动脚本：`model-draft/generate_model.py`。
- 用户已手动小改 `model-draft/.../transceiver_draft.json`，**以此文件为准**，不要用生成脚本覆盖。
- 设计决定见 ADR-0002：频率显示动态化、断电熄灭；Team Reborn Energy 只接 `power_adapter`，再用 Skyfield 自家电源线与同轴馈线（hamradio 式端点连接 + 走线长度）连接电台/天线。

```powershell
$env:JAVA_HOME = '<jdk-25>'
.\gradlew :core:test :fabric:build
```

## 阅读顺序

1. `docs/architecture.md`
2. `core/src/main/java/skyfield/core/signal/`
3. `core/src/test/java/skyfield/core/signal/FftTest.java`
