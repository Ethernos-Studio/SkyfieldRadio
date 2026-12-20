# ADR-0001：频谱/瀑布推迟到 SDR 阶段

日期：2026-12-20
状态：已接受

## 背景

第一版 `TransceiverScreen` 在 VHF 手台面板里放了一条基于临时校准信标的频谱条（`PanelService.calibrationReceiver`）。用户实测后认为图形问题较多，不值得现在继续堆；手台/基地台的核心体验应先放在控件、读数、音频、能源与天线上。

## 决策

- **普通手台/基地台面板不显示频谱/瀑布**。只保留频率、模式、功率、S 表、发射状态、控件与能源。
- 频谱/瀑布延后到 **SDR 机型** 阶段：SDR 自身才有大屏 panadapter/waterfall。
- 保留 `core` 的 FFT、`SpectrumAnalyzer`、`WaterfallHistory` 与单元测试，不推翻已有 DSP 基础。
- 近期清理项：删除 `PanelService` 的 `calibrationReceiver`、`snrDb`/`spectrum*`/`demoBeaconHz` 字段；删除 `TransceiverScreen.drawSpectrum()`；相关临时频谱 UI 不再随版本发布。

## 后果

- 手台/基地台垂直切片更聚焦，不把未成熟 UI 暴露给玩家。
- SDR 阶段需要重新定义大屏布局、帧率、FFT 档位、瀑布历史和交互，再实现。
