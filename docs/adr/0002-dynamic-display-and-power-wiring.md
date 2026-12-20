# ADR-0002：动态频率显示；电源适配器 + 自家电源线/馈线

日期：2026-12-20
状态：已接受，待实现

## 1. 动态显示

用户观察到 hamradio 的电台频率显示是动态的，并且没有供电时是黑的。源码确认了这个机制：

- `RadioDisplay.of(...)` 在 `powered == false` 或未调谐时返回 `OFF = (0, 0)`；`Device.refreshDisplay()` 用 `available(level, 1)`（有电）决定是否显示。
- 方块电台的 `DockRenderer` 在 `display.primary() > 0` 时才把一块 `*_readout` 的 ItemStack 叠到模型前面；`CustomModelData` 的字符串列表按频率逐字符选择数字模型。
- 手持台由 `RadioDisplay.apply()` 写 `CustomModelData`；`radio_panels.tsv` / `FrontPanels` 定义每台机型的屏幕位置。
- hamradio 为动态数字预生成了 7171 个 `models/dial/...` 小片（UV 指向 `dial_digits.png`）。这是批量生成，不是手摆。

Skyfield 采用同样原则，但不复制 7171 个预生成模型：

- LCD 贴图只保留暗底/边框，**不烘焙固定文字**（当前草案的 `transceiver_lcd.png` 需要拆开）。
- 只有有电且调谐/开机时才绘制动态读数；`energy == 0` 或控制台关闭时屏幕熄灭。
- 采用 **Mekanism 式世界空间文字叠加**（用户偏好，更简单且更接近原版风格）：`BlockEntityRenderer.submitText(...)` 直接往 LCD 正面上叠两行动态文字，不做 7171 个预生成 dial 模型。
  - 位置取模型里 LCD 正面：`lcd` cube 的 front 面为 `z=1.05`，范围 `[4.6,4.4] → [11.6,8.2]`（模型单位，1 单位 = 1/16 格）；文字平面稍微前移避免 z-fighting。
  - 需要跟随方块朝向旋转/平移矩阵（接入模型时顺便给 block 加 `FACING`）。
  - 用 `Font.width` 居中、`lineHeight` 与 LCD 面板高度（3.8/16 格）匹配缩放；两行分别为频率（如 `145.5000 MHz`）和模式/功率（如 `FM 5W`）。
  - 文字只读 BlockEntity 的 `energy` / `Tuning` 状态：无电或控制台关闭时不提交文字（黑屏），有电时每帧按当前值绘制。若字体渲染不满足像素风，可换成本地小位图。
- 普通手台/基地台不画频谱；频谱/瀑布仍只属于 SDR 阶段（ADR-0001）。

## 2. 电源：适配器隔离标准能源与自家线缆

用户指出普通模组的标准电缆直接接到半砖大小无线电不好看。决定：

- **`skyfield:power_adapter`（电源适配器）** 是唯一暴露 Team Reborn Energy `EnergyStorage.SIDED` 的方块，从任意面接受科技模组发电机/电池/电缆的推送。
- 适配器把能量送入 **Skyfield 自家电源线网络**；transceiver 不再直接注册 `EnergyStorage.SIDED`（当前原型直接暴露的能力迁移到适配器）。
- **自己的电源线**：按 hamradio 的做法，用线盘/端点连接，沿实际走线路径算长度；不是丑的“半砖电缆方块”。长度带来电阻/损耗和电流上限，超长/过载会降低发射可用功率。
- **自己的同轴馈线**：同样用端点连接 + 实际走线长度；按频率和线缆类型计算 dB 损耗（沿 hamradio 的 `RadioPhysics.coax` 思路）；连接到天线端口，SWR/天调按真实天线结果计算。
- 电源线和馈线是两套独立的连接类型，不能混接。
- **线路默认完全不渲染**（用户 2026-12-20 纠正）：连接是端点/物品链接，不是铺在天上的线块。只有玩家手持专用查线仪（或佩戴专用眼镜/装备）时，客户端才在两个端点之间画一条白色调试线；切到其他物品立即隐藏。hamradio 的 `CableRender` 也是独立的世界渲染批次，不是线缆方块模型。
- 已做完的 `skyfield:power_cable` 可见线块原型**被否决，待删除**；它只保留作为早期电力 BFS 的测试代码，不应作为最终电缆形态。

## 后果

- 现有原型的 `TransceiverBlockEntity.energyStorage` 与 `EnergyStorage.SIDED` 注册要迁移到适配器。
- 需要新增电源线/馈线的数据模型与物品（线盘或端点连接器）、路径长度计算与能量网络。
- 当前 `skyfield:transceiver` 的自带 SmallEnergyStorage 可作为暂时测试口，之后只保留适配器作为外部科技模组接口。
